package com.branrod.crossednomad.pressure;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.BlockState;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.PersistentState;

public final class ActivitySignManager {
	private static final String STATE_KEY = "crossed_nomad_activity_signs";
	private static final int CLEANUP_INTERVAL_TICKS = 200;
	private static final int HIGH_TRACE_INTERVAL_TICKS = 100;
	private static final int MAX_STORED_SIGNS = 512;
	private static final int MERGE_DISTANCE_SQUARED = 64;
	private static final int PRESSURE_SCAN_CHUNK_RADIUS = 5;
	private static boolean registered;

	private ActivitySignManager() {
	}

	public static void register() {
		if (registered) {
			return;
		}

		registered = true;
		ServerTickEvents.END_SERVER_TICK.register(ActivitySignManager::tick);
	}

	public static void recordPlayerActivity(ServerPlayerEntity player, ActivitySign.Type type, double strength) {
		recordPlayerActivity(player, player.getBlockPos(), type, strength);
	}

	public static void recordPlayerActivity(ServerPlayerEntity player, BlockPos pos, ActivitySign.Type type, double strength) {
		if (!PressureSettings.isActivitySignsEnabled() || player.isSpectator()) {
			return;
		}

		double adjustedStrength = applyWeatherAndWaterPenalty(player.getServerWorld(), pos, player, strength);
		recordSign(player.getServerWorld(), pos, type, adjustedStrength, player.getUuid());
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
		if (!PressureSettings.isActivitySignsEnabled()) {
			return Optional.empty();
		}

		ActivitySignState state = getState(world.getServer());
		double maxDistanceSquared = maxDistanceBlocks * maxDistanceBlocks;
		String dimension = world.getRegistryKey().getValue().toString();
		ScoredSign best = null;

		for (ActivitySign sign : state.signs) {
			if (!dimension.equals(sign.getDimension()) || sign.isExpired(worldTime)) {
				continue;
			}

			ScoredSign scored = scoreSign(world, origin, sign, worldTime, maxDistanceSquared);

			if (scored != null && (best == null || scored.score() > best.score())) {
				best = scored;
			}
		}

		for (ActivitySign virtualSign : getPressureSigns(world, origin, maxDistanceBlocks, worldTime)) {
			ScoredSign scored = scoreSign(world, origin, virtualSign, worldTime, maxDistanceSquared);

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

		if (PressureSettings.isActivitySignsEnabled() && server.getTicks() % HIGH_TRACE_INTERVAL_TICKS == 0) {
			recordHighTraceSigns(server);
		}

		if (server.getTicks() % CLEANUP_INTERVAL_TICKS != 0) {
			return;
		}

		ActivitySignState state = getState(server);

		if (state.cleanup(worldTime)) {
			state.markDirty();
		}
	}

	private static void recordHighTraceSigns(MinecraftServer server) {
		for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
			double trace = TraceManager.getTrace(player);

			if (player.isSpectator() || trace < 40.0D) {
				continue;
			}

			Random random = player.getRandom();
			int offsetRadius = trace >= 75.0D ? 14 : 8;
			BlockPos vaguePos = player.getBlockPos().add(
					random.nextBetween(-offsetRadius, offsetRadius),
					0,
					random.nextBetween(-offsetRadius, offsetRadius));
			double strength = Math.min(9.0D, 1.5D + (trace - 40.0D) * 0.12D);
			recordPlayerActivity(player, vaguePos, ActivitySign.Type.TRACE, strength);
		}
	}

	private static List<ActivitySign> getPressureSigns(ServerWorld world, BlockPos origin, int maxDistanceBlocks, long worldTime) {
		List<ActivitySign> signs = new ArrayList<>();
		ChunkPos center = new ChunkPos(origin);
		int radius = Math.min(PRESSURE_SCAN_CHUNK_RADIUS, Math.max(1, (maxDistanceBlocks + 15) / 16));
		String dimension = world.getRegistryKey().getValue().toString();

		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				ChunkPos chunk = new ChunkPos(center.x + dx, center.z + dz);
				BlockPos pos = getChunkSurfacePos(world, chunk, origin.getY());
				double heat = HeatManager.getHeat(world, chunk);
				double disturbance = DisturbanceManager.getDisturbance(world, chunk);
				double traceResidue = TraceResidueManager.getResidue(world, chunk);

				if (heat >= 150.0D) {
					signs.add(new ActivitySign(dimension, pos, ActivitySign.Type.HEAT, Math.min(24.0D, heat / 35.0D), worldTime, worldTime + 600L, null));
				}

				if (disturbance >= 80.0D) {
					signs.add(new ActivitySign(dimension, pos, ActivitySign.Type.DISTURBANCE, Math.min(30.0D, disturbance / 28.0D), worldTime, worldTime + 400L, null));
				}

				if (traceResidue >= 2.0D) {
					signs.add(new ActivitySign(dimension, pos, ActivitySign.Type.TRACE_RESIDUE, Math.min(16.0D, traceResidue * 1.6D), worldTime, worldTime + 300L, null));
				}
			}
		}

		return signs;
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
			score *= sign.getType() == ActivitySign.Type.TRACE || sign.getType() == ActivitySign.Type.TRACE_RESIDUE ? 0.30D : 0.70D;
		}

		score -= Math.sqrt(distanceSquared) / 9.0D;

		return score >= 1.25D ? new ScoredSign(sign, score) : null;
	}

	private static double typeWeight(ActivitySign.Type type) {
		return switch (type) {
			case EXPLOSION -> 1.65D;
			case MOB_KILL, COMBAT -> 1.40D;
			case DISTURBANCE -> 1.30D;
			case BED, STORAGE, FURNACE, LIGHT, FARM -> 1.22D;
			case BLOCK_BREAK, CROSSED_BREAK -> 1.15D;
			case HEAT, HUNT_GOAL -> 1.10D;
			case TRACE, TRACE_RESIDUE, BLOCK_PLACE -> 1.0D;
		};
	}

	private static double applyWeatherAndWaterPenalty(ServerWorld world, BlockPos pos, ServerPlayerEntity player, double strength) {
		double adjustedStrength = strength;

		if (world.isRaining() && world.hasRain(pos)) {
			adjustedStrength *= 0.60D;
		}

		if (player.isTouchingWater() || player.isSubmergedInWater() || player.isSwimming()) {
			adjustedStrength *= 0.35D;
		}

		return adjustedStrength;
	}

	private static long getLifetimeTicks(ActivitySign.Type type) {
		long lifetime = switch (type) {
			case TRACE, TRACE_RESIDUE -> 2400L;
			case BLOCK_PLACE, BLOCK_BREAK -> 6000L;
			case COMBAT, MOB_KILL, CROSSED_BREAK -> 8000L;
			case EXPLOSION -> 12000L;
			case BED, STORAGE, FURNACE, LIGHT, FARM, HUNT_GOAL -> 14000L;
			case HEAT, DISTURBANCE -> 1000L;
		};
		return Math.min(lifetime, PressureSettings.getActivitySignMaxAgeTicks());
	}

	private static BlockPos getChunkSurfacePos(ServerWorld world, ChunkPos chunk, int fallbackY) {
		int x = chunk.getStartX() + 8;
		int z = chunk.getStartZ() + 8;
		int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
		return y > world.getBottomY() ? new BlockPos(x, y, z) : new BlockPos(x, fallbackY, z);
	}

	static ActivitySign.Type getBaseActivityType(BlockState state) {
		if (state.isIn(BlockTags.BEDS)) {
			return ActivitySign.Type.BED;
		}

		if (state.isIn(BlockTags.CAMPFIRES) || state.getLuminance() >= 8) {
			return ActivitySign.Type.LIGHT;
		}

		if (state.isIn(BlockTags.CROPS)) {
			return ActivitySign.Type.FARM;
		}

		return ActivitySign.Type.BLOCK_PLACE;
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
				state.signs.add(ActivitySign.fromNbt(signList.getCompound(i)));
			}

			state.pruneOverflow();
			return state;
		}
	}
}
