package com.branrod.crossednomad.pressure;

import java.util.LinkedList;
import java.util.List;
import java.util.ListIterator;
import java.util.Optional;
import java.util.UUID;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.entity.ScatteredCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameRules;
import net.minecraft.world.PersistentState;

public final class VillagerConversionManager {
	private static final int MIN_CONVERSION_DELAY_TICKS = 100;
	private static final int MAX_CONVERSION_DELAY_TICKS = 200;
	private static final int SPAWN_SEARCH_RADIUS = 4;
	private static final int SPAWN_VERTICAL_RADIUS = 4;
	private static final int MAX_PENDING_LIFETIME_TICKS = 1200;
	private static final int MAX_SPAWN_ATTEMPTS = 5;
	private static final int INITIAL_RETRY_DELAY_TICKS = 20;
	private static final int MAX_RETRY_DELAY_TICKS = 160;
	private static final String STATE_KEY = "crossed_nomad_villager_conversions";
	private static boolean registered;

	private VillagerConversionManager() {
	}

	public static void register() {
		if (registered) {
			return;
		}

		registered = true;
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof VillagerEntity villager
					&& PressureSettings.isVillagerConversionEnabled()
					&& entity.getWorld() instanceof ServerWorld world
					&& !villager.isBaby()
					&& world.getDifficulty() != Difficulty.PEACEFUL
					&& source.getAttacker() instanceof AbstractCrossedEntity crossed
					&& crossed.getRandom().nextFloat() < crossed.getVillagerConversionChance()) {
				scheduleConversion(world, villager.getUuid(), villager.getBlockPos());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(VillagerConversionManager::tick);
	}

	private static void scheduleConversion(ServerWorld world, UUID villagerUuid, BlockPos deathPos) {
		ConversionState state = getState(world.getServer());
		int delay = world.getRandom().nextBetween(MIN_CONVERSION_DELAY_TICKS, MAX_CONVERSION_DELAY_TICKS);
		PendingConversion conversion = new PendingConversion(
				world.getRegistryKey().getValue().toString(),
				villagerUuid,
				deathPos.toImmutable(),
				world.getTime() + delay,
				world.getTime() + MAX_PENDING_LIFETIME_TICKS);
		if (addPendingIfAbsent(state.pendingConversions, conversion)) {
			state.markDirty();
		}
	}

	static boolean addPendingIfAbsent(List<PendingConversion> pending, PendingConversion candidate) {
		if (pending == null || candidate == null) {
			return false;
		}

		for (PendingConversion existing : pending) {
			if (existing.villagerUuid().equals(candidate.villagerUuid())) {
				return false;
			}
		}

		pending.add(candidate);
		return true;
	}

	private static void tick(MinecraftServer server) {
		ConversionState state = getState(server);

		if (state.pendingConversions.isEmpty()) {
			return;
		}

		boolean changed = false;
		ListIterator<PendingConversion> iterator = state.pendingConversions.listIterator();

		while (iterator.hasNext()) {
			PendingConversion conversion = iterator.next();
			ServerWorld world = findWorld(server, conversion.dimension());

			if (world == null) {
				iterator.remove();
				changed = true;
				continue;
			}

			if (hasInvalidPendingSchedule(world.getTime(), conversion.convertAtTick(), conversion.expiresAtTick())) {
				iterator.remove();
				changed = true;
				continue;
			}

			if (world.getTime() < conversion.convertAtTick()) {
				continue;
			}

			if (shouldDiscardPendingConversion(
					world.getTime(),
					conversion.expiresAtTick(),
					world.getDifficulty(),
					world.getGameRules().getBoolean(GameRules.DO_MOB_SPAWNING))) {
				iterator.remove();
				changed = true;
				continue;
			}

			if (!world.isChunkLoaded(new ChunkPos(conversion.deathPos()).toLong())) {
				continue;
			}

			if (trySpawnConvertedCrossed(world, conversion.deathPos())) {
				iterator.remove();
				changed = true;
				continue;
			}

			int failedAttempts = conversion.failedAttempts() + 1;
			long nextAttemptTick = world.getTime() + retryDelayTicks(failedAttempts);

			if (shouldAbandonAfterFailedAttempt(failedAttempts, nextAttemptTick, conversion.expiresAtTick())) {
				iterator.remove();
			} else {
				iterator.set(conversion.afterFailedAttempt(nextAttemptTick, failedAttempts));
			}

			changed = true;
		}

		if (changed) {
			state.markDirty();
		}
	}

	static boolean shouldDiscardPendingConversion(
			long worldTime,
			long expiresAtTick,
			Difficulty difficulty,
			boolean doMobSpawning) {
		return worldTime > expiresAtTick
				|| difficulty == Difficulty.PEACEFUL
					|| !doMobSpawning;
	}

	static int retryDelayTicks(int failedAttempts) {
		int exponent = Math.min(3, Math.max(0, failedAttempts - 1));
		return Math.min(MAX_RETRY_DELAY_TICKS, INITIAL_RETRY_DELAY_TICKS << exponent);
	}

	static boolean shouldAbandonAfterFailedAttempt(int failedAttempts, long nextAttemptTick, long expiresAtTick) {
		return failedAttempts >= MAX_SPAWN_ATTEMPTS || nextAttemptTick > expiresAtTick;
	}

	static boolean hasInvalidPendingSchedule(long worldTime, long convertAtTick, long expiresAtTick) {
		long maximumFutureDeadline = saturatedAdd(worldTime, MAX_PENDING_LIFETIME_TICKS);
		return worldTime > expiresAtTick
				|| convertAtTick > expiresAtTick
				|| convertAtTick > maximumFutureDeadline
				|| expiresAtTick > maximumFutureDeadline;
	}

	private static long saturatedAdd(long value, long amount) {
		return value > Long.MAX_VALUE - amount ? Long.MAX_VALUE : value + amount;
	}

	private static boolean trySpawnConvertedCrossed(ServerWorld world, BlockPos deathPos) {
		if (world.getDifficulty() == Difficulty.PEACEFUL) {
			return false;
		}

		Optional<BlockPos> spawnPos = findSpawnPos(world, deathPos);

		if (spawnPos.isEmpty()) {
			return false;
		}

		ScatteredCrossedEntity crossed = ModEntities.SCATTERED_CROSSED.create(world);

		if (crossed == null) {
			return false;
		}

		BlockPos pos = spawnPos.get();
		crossed.refreshPositionAndAngles(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, world.getRandom().nextFloat() * 360.0F, 0.0F);
		crossed.initialize(world, world.getLocalDifficulty(pos), SpawnReason.CONVERSION, null);
		crossed.makeConvertedVillagerCrossed();

		for (EquipmentSlot slot : EquipmentSlot.values()) {
			crossed.equipStack(slot, ItemStack.EMPTY);
			crossed.setEquipmentDropChance(slot, 0.0F);
		}

		if (world.spawnEntity(crossed)) {
			DisturbanceManager.recordVillagerConversion(world, pos);
			return true;
		}

		return false;
	}

	private static Optional<BlockPos> findSpawnPos(ServerWorld world, BlockPos deathPos) {
		for (int distance = 0; distance <= SPAWN_SEARCH_RADIUS; distance++) {
			for (int dx = -distance; dx <= distance; dx++) {
				for (int dz = -distance; dz <= distance; dz++) {
					if (Math.abs(dx) != distance && Math.abs(dz) != distance) {
						continue;
					}

					for (int dy = -SPAWN_VERTICAL_RADIUS; dy <= SPAWN_VERTICAL_RADIUS; dy++) {
						BlockPos candidate = deathPos.add(dx, dy, dz);

						if (world.isChunkLoaded(new ChunkPos(candidate).toLong()) && CrossedNavigationHelper.isValidGroundPos(world, candidate)) {
							return Optional.of(candidate.toImmutable());
						}
					}
				}
			}
		}

		return Optional.empty();
	}

	private static ServerWorld findWorld(MinecraftServer server, String dimension) {
		for (ServerWorld world : server.getWorlds()) {
			if (world.getRegistryKey().getValue().toString().equals(dimension)) {
				return world;
			}
		}

		return null;
	}

	private static ConversionState getState(MinecraftServer server) {
		return server.getOverworld().getPersistentStateManager().getOrCreate(ConversionState.TYPE, STATE_KEY);
	}

	static record PendingConversion(
			String dimension,
			UUID villagerUuid,
			BlockPos deathPos,
			long convertAtTick,
			long expiresAtTick,
			int failedAttempts) {
		PendingConversion(String dimension, UUID villagerUuid, BlockPos deathPos, long convertAtTick, long expiresAtTick) {
			this(dimension, villagerUuid, deathPos, convertAtTick, expiresAtTick, 0);
		}

		PendingConversion afterFailedAttempt(long nextAttemptTick, int failures) {
			return new PendingConversion(
					this.dimension,
					this.villagerUuid,
					this.deathPos,
					nextAttemptTick,
					this.expiresAtTick,
					failures);
		}

		NbtCompound writeNbt() {
			NbtCompound nbt = new NbtCompound();
			nbt.putString("Dimension", this.dimension);
			nbt.putUuid("Villager", this.villagerUuid);
			nbt.putInt("X", this.deathPos.getX());
			nbt.putInt("Y", this.deathPos.getY());
			nbt.putInt("Z", this.deathPos.getZ());
			nbt.putLong("ConvertAt", this.convertAtTick);
			nbt.putLong("ExpiresAt", this.expiresAtTick);
			nbt.putInt("FailedAttempts", this.failedAttempts);
			return nbt;
		}

		static PendingConversion fromNbt(NbtCompound nbt) {
			if (!nbt.containsUuid("Villager") || !nbt.contains("Dimension")) {
				return null;
			}

			long convertAt = nbt.getLong("ConvertAt");
			long expiresAt = nbt.contains("ExpiresAt")
					? nbt.getLong("ExpiresAt")
					: saturatedAdd(convertAt, MAX_PENDING_LIFETIME_TICKS - MAX_CONVERSION_DELAY_TICKS);
			int failedAttempts = nbt.contains("FailedAttempts")
					? Math.max(0, Math.min(MAX_SPAWN_ATTEMPTS - 1, nbt.getInt("FailedAttempts")))
					: 0;
			return new PendingConversion(
					nbt.getString("Dimension"),
					nbt.getUuid("Villager"),
					new BlockPos(nbt.getInt("X"), nbt.getInt("Y"), nbt.getInt("Z")),
					convertAt,
					expiresAt,
					failedAttempts);
		}
	}

	private static final class ConversionState extends PersistentState {
		private static final Type<ConversionState> TYPE = new Type<>(ConversionState::new, ConversionState::fromNbt, null);
		private final List<PendingConversion> pendingConversions = new LinkedList<>();

		@Override
		public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			NbtList list = new NbtList();
			for (PendingConversion conversion : this.pendingConversions) {
				list.add(conversion.writeNbt());
			}
			nbt.put("Pending", list);
			return nbt;
		}

		private static ConversionState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			ConversionState state = new ConversionState();
			NbtList list = nbt.getList("Pending", NbtElement.COMPOUND_TYPE);

			for (int i = 0; i < list.size(); i++) {
				PendingConversion conversion = PendingConversion.fromNbt(list.getCompound(i));
				addPendingIfAbsent(state.pendingConversions, conversion);
			}

			return state;
		}
	}
}
