package com.branrod.crossednomad.pressure;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import com.branrod.crossednomad.village.VillagePressureManager;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

public final class ActivitySignManager {
	private static final String STATE_KEY = "crossed_nomad_activity_signs";
	private static final int CLEANUP_INTERVAL_TICKS = 200;
	private static final int MAX_STORED_SIGNS = 512;
	private static final int MERGE_DISTANCE_SQUARED = 64;
	private static boolean registered;

	private ActivitySignManager() {
	}

	public static void register() {
		if (registered) {
			return;
		}

		registered = true;
		ServerTickEvents.END_SERVER_TICK.register(ActivitySignManager::tick);
		UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
			if (world instanceof ServerWorld serverWorld && hand == Hand.MAIN_HAND && !player.isSpectator()) {
				BlockPos pos = hitResult.getBlockPos();
				BlockState state = world.getBlockState(pos);
				ItemStack stack = player.getStackInHand(hand);
				if (state.isOf(Blocks.BELL)) {
					recordSign(serverWorld, pos, ActivitySign.Type.ALARM, 8.0D);
				} else if (state.isOf(Blocks.TNT) && (stack.isOf(Items.FLINT_AND_STEEL) || stack.isOf(Items.FIRE_CHARGE))) {
					recordSign(serverWorld, pos, ActivitySign.Type.EXPLOSION, 18.0D);
				}
			}
			return ActionResult.PASS;
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamageTaken, damageTaken, blocked) -> {
			Entity attacker = source.getAttacker();
			if (damageTaken > 0.0F && attacker != null && attacker != entity && entity.getWorld() instanceof ServerWorld world) {
				double noise = Math.min(10.0D, 1.0D + damageTaken * 0.4D)
						+ (entity instanceof IronGolemEntity || attacker instanceof IronGolemEntity ? 5.0D : 0.0D);
				recordSign(world, entity.getBlockPos(), ActivitySign.Type.COMBAT, Math.max(3.0D, noise * 0.75D));
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.getWorld() instanceof ServerWorld world && source.getAttacker() != null) {
				recordSign(world, entity.getBlockPos(), ActivitySign.Type.MOB_KILL, entity instanceof IronGolemEntity ? 12.0D
						: entity instanceof VillagerEntity ? 10.0D : entity instanceof ServerPlayerEntity ? 8.0D : 4.0D);
			}
		});
	}

	/** Crossed smashing things is as audible as anything a survivor does. */
	public static void recordCrossedBlockBreak(ServerWorld world, BlockPos pos, BlockState state) {
		recordSign(world, pos, ActivitySign.Type.CROSSED_BREAK, VillagePressureManager.isVillageSignBlock(state) ? 11.0D : 7.0D);
	}

	public static void recordSign(ServerWorld world, BlockPos pos, ActivitySign.Type type, double strength) {
		recordSign(world, pos, type, strength, null);
	}

	public static void recordSign(ServerWorld world, BlockPos pos, ActivitySign.Type type, double strength, UUID playerUuid) {
		if (!PressureSettings.isActivitySignsEnabled() || strength <= 0.05D) {
			return;
		}

		ActivitySignState state = getState(world.getServer());
		long worldTime = world.getTime();
		long lifetime = getLifetimeTicks(type);

		if (state.addOrReinforce(new ActivitySign(
				world.getRegistryKey().getValue().toString(),
				pos,
				type,
				strength,
				worldTime,
				worldTime + lifetime,
				playerUuid), worldTime, lifetime)) {
			state.markDirty();
		}
	}

	public static Optional<ActivitySign> findBestSign(ServerWorld world, BlockPos origin, int maxDistanceBlocks, long worldTime) {
		return findBestSign(world, origin, maxDistanceBlocks, worldTime, sign -> true);
	}

	/** @param worthIt which signs count at all for whoever is asking */
	public static Optional<ActivitySign> findBestSign(ServerWorld world, BlockPos origin, int maxDistanceBlocks, long worldTime, Predicate<ActivitySign> worthIt) {
		if (!PressureSettings.isActivitySignsEnabled()) {
			return Optional.empty();
		}

		ActivitySignState state = getState(world.getServer());
		double maxDistanceSquared = maxDistanceBlocks * maxDistanceBlocks;
		String dimension = world.getRegistryKey().getValue().toString();
		ScoredSign best = null;

		for (ActivitySign sign : state.signs) {
			if (!dimension.equals(sign.getDimension()) || sign.isExpired(worldTime) || !worthIt.test(sign)) {
				continue;
			}

			ScoredSign scored = scoreSign(world, origin, sign, worldTime, maxDistanceSquared);

			if (scored != null && (best == null || scored.score() > best.score())) {
				best = scored;
			}
		}

		return best == null ? Optional.empty() : Optional.of(best.sign());
	}

	public static List<ActivitySign> getNearbySigns(ServerWorld world, BlockPos origin, int radiusBlocks, int limit) {
		if (!PressureSettings.isActivitySignsEnabled()) {
			return List.of();
		}

		ActivitySignState state = getState(world.getServer());
		long worldTime = world.getTime();
		double radiusSquared = radiusBlocks * radiusBlocks;
		String dimension = world.getRegistryKey().getValue().toString();
		List<ActivitySign> signs = new ArrayList<>();

		for (ActivitySign sign : state.signs) {
			if (dimension.equals(sign.getDimension())
					&& !sign.isExpired(worldTime)
					&& sign.getPos().getSquaredDistance(origin) <= radiusSquared) {
				signs.add(sign);
			}
		}

		signs.sort(Comparator.comparingDouble(sign -> sign.getPos().getSquaredDistance(origin)));
		return signs.size() <= limit ? signs : new ArrayList<>(signs.subList(0, limit));
	}

	public static void discardSign(ServerWorld world, ActivitySign sign) {
		ActivitySignState state = getState(world.getServer());

		if (state.remove(sign)) {
			state.markDirty();
		}
	}

	private static void tick(MinecraftServer server) {
		long worldTime = server.getOverworld().getTime();

		if (server.getTicks() % CLEANUP_INTERVAL_TICKS != 0) {
			return;
		}

		ActivitySignState state = getState(server);

		if (state.cleanup(worldTime)) {
			state.markDirty();
		}
	}

	private static ScoredSign scoreSign(ServerWorld world, BlockPos origin, ActivitySign sign, long worldTime, double maxDistanceSquared) {
		double distanceSquared = sign.getPos().getSquaredDistance(origin);

		if (distanceSquared > maxDistanceSquared) {
			return null;
		}

		double strength = sign.getEffectiveStrength(worldTime);

		if (strength <= 0.05D) {
			return null;
		}

		double score = strength * typeWeight(sign.getType());

		if (world.isRaining() && world.hasRain(sign.getPos())) {
			score *= 0.55D;
		}

		if (!world.getFluidState(sign.getPos()).isEmpty() || !world.getFluidState(sign.getPos().down()).isEmpty()) {
			score *= 0.70D;
		}

		score -= Math.sqrt(distanceSquared) / 9.0D;

		return score >= 1.25D ? new ScoredSign(sign, score) : null;
	}

	private static double typeWeight(ActivitySign.Type type) {
		return switch (type) {
			case EXPLOSION -> 1.65D;
			case MOB_KILL, COMBAT -> 1.40D;
			case ALARM -> 1.30D;
			case CROSSED_BREAK -> 1.15D;
		};
	}

	private static long getLifetimeTicks(ActivitySign.Type type) {
		long lifetime = switch (type) {
			case COMBAT, MOB_KILL, CROSSED_BREAK -> 8000L;
			case EXPLOSION -> 12000L;
			case ALARM -> 1000L;
		};
		return Math.min(lifetime, PressureSettings.getActivitySignMaxAgeTicks());
	}

	private static ActivitySignState getState(MinecraftServer server) {
		return server.getOverworld().getPersistentStateManager().getOrCreate(ActivitySignState.TYPE, STATE_KEY);
	}

	private record ScoredSign(ActivitySign sign, double score) {
	}

	private static final class ActivitySignState extends PersistentState {
		private static final Type<ActivitySignState> TYPE = new Type<>(ActivitySignState::new, ActivitySignState::fromNbt, null);

		private final List<ActivitySign> signs = new ArrayList<>();

		private boolean addOrReinforce(ActivitySign sign, long worldTime, long lifetimeTicks) {
			for (ActivitySign existing : this.signs) {
				if (existing.getType() == sign.getType()
						&& existing.getDimension().equals(sign.getDimension())
						&& !existing.isExpired(worldTime)
						&& existing.getPos().getSquaredDistance(sign.getPos()) <= MERGE_DISTANCE_SQUARED) {
					existing.reinforce(sign.getPos(), sign.getStrength(), worldTime, lifetimeTicks);
					return true;
				}
			}

			this.signs.add(sign);
			pruneOverflow();
			return true;
		}

		private boolean cleanup(long worldTime) {
			boolean changed = false;
			Iterator<ActivitySign> iterator = this.signs.iterator();

			while (iterator.hasNext()) {
				if (iterator.next().isExpired(worldTime)) {
					iterator.remove();
					changed = true;
				}
			}

			return pruneOverflow() || changed;
		}

		private boolean remove(ActivitySign sign) {
			return this.signs.remove(sign);
		}

		private boolean pruneOverflow() {
			if (this.signs.size() <= MAX_STORED_SIGNS) {
				return false;
			}

			this.signs.sort(Comparator.comparingLong(ActivitySign::getExpiresAtTick));
			while (this.signs.size() > MAX_STORED_SIGNS) {
				this.signs.remove(0);
			}

			return true;
		}

		@Override
		public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			NbtList signList = new NbtList();

			for (ActivitySign sign : this.signs) {
				signList.add(sign.writeNbt());
			}

			nbt.put("Signs", signList);
			return nbt;
		}

		private static ActivitySignState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			ActivitySignState state = new ActivitySignState();
			NbtList signList = nbt.getList("Signs", NbtElement.COMPOUND_TYPE);

			for (int i = 0; i < signList.size(); i++) {
				ActivitySign sign = ActivitySign.fromNbt(signList.getCompound(i));
				if (sign != null) {
					state.signs.add(sign);
				}
			}

			state.pruneOverflow();
			return state;
		}
	}
}
