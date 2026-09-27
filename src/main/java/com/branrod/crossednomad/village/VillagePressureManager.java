package com.branrod.crossednomad.village;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.pressure.ActivitySign;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.pressure.DisturbanceManager;
import com.branrod.crossednomad.pressure.HeatManager;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.BellBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.poi.PointOfInterest;
import net.minecraft.world.poi.PointOfInterestStorage;
import net.minecraft.world.poi.PointOfInterestTypes;

public final class VillagePressureManager {
	private static final int BELL_WARNING_COOLDOWN_TICKS = 600;
	private static final int RECENT_WARNING_LIFETIME_TICKS = 600;
	private static final int WARNING_CLEANUP_INTERVAL_TICKS = 100;
	private static final int VILLAGER_WARNING_SEARCH_COOLDOWN_TICKS = 80;
	private static final int BELL_SEARCH_RADIUS = 16;
	private static final int BELL_SEARCH_VERTICAL_RADIUS = 5;
	private static final int MAX_BELL_CANDIDATES = 12;
	private static final int MAX_BELL_PATH_CHECKS = 12;
	static final int MAX_VILLAGER_FEAR_WORK_ADMISSIONS_PER_SERVER_TICK = 4;
	private static final int MAX_VILLAGER_PATH_PROBES_PER_SERVER_TICK = 16;
	private static final int PATH_BUDGET_RETRY_PHASES = 4;
	private static final Map<WorldPos, Long> BELL_COOLDOWNS = new HashMap<>();
	private static final Map<UUID, Long> VILLAGER_WARNING_SEARCH_COOLDOWNS = new HashMap<>();
	private static final List<VillageWarning> RECENT_WARNINGS = new LinkedList<>();
	private static final SharedTickBudget VILLAGER_FEAR_WORK_BUDGET =
			new SharedTickBudget(MAX_VILLAGER_FEAR_WORK_ADMISSIONS_PER_SERVER_TICK);
	private static final SharedTickBudget VILLAGER_PATH_PROBE_BUDGET =
			new SharedTickBudget(MAX_VILLAGER_PATH_PROBES_PER_SERVER_TICK);
	private static boolean registered;

	private VillagePressureManager() {
	}

	public static void register() {
		if (registered) {
			return;
		}

		registered = true;
		ServerTickEvents.END_SERVER_TICK.register(VillagePressureManager::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
	}

	public static void tryWarnFromVillager(VillagerEntity villager, AbstractCrossedEntity threat) {
		if (!(villager.getWorld() instanceof ServerWorld world) || threat == null || !threat.isAlive()) {
			return;
		}

		long worldTime = world.getTime();
		UUID villagerUuid = villager.getUuid();
		if (VILLAGER_WARNING_SEARCH_COOLDOWNS.getOrDefault(villagerUuid, 0L) > worldTime) {
			return;
		}

		if (!tryAcquireVillagerFearWork(world)) {
			VILLAGER_WARNING_SEARCH_COOLDOWNS.put(
					villagerUuid,
					worldTime + pathBudgetRetryDelayTicks(villagerUuid));
			return;
		}

		tryWarnFromVillager(villager, threat, createVillagerPathProbeBudget(world));
	}

	public static void tryWarnFromVillager(
			VillagerEntity villager,
			AbstractCrossedEntity threat,
			VillagerPathProbeBudget pathBudget) {
		if (!(villager.getWorld() instanceof ServerWorld world)
				|| threat == null
				|| !threat.isAlive()
				|| pathBudget == null) {
			return;
		}

		long worldTime = world.getTime();
		UUID villagerUuid = villager.getUuid();

		if (VILLAGER_WARNING_SEARCH_COOLDOWNS.getOrDefault(villagerUuid, 0L) > worldTime) {
			return;
		}

		if (pathBudget.isExhausted()) {
			Optional<BellTarget> currentStandBell = findCurrentStandBell(world, villager, worldTime);
			// Preserve the exact exhausted-budget retry deadline and RNG stream without
			// spending POI discovery/path-search work that cannot acquire another probe.
			int retryDelay = warningSearchDelayTicks(
					villagerUuid,
					true,
					villager.getRandom().nextInt(40));
			VILLAGER_WARNING_SEARCH_COOLDOWNS.put(villagerUuid, worldTime + retryDelay);
			currentStandBell.ifPresent(bell -> ringBell(world, villager, threat, bell));
			return;
		}

		Optional<BellTarget> reachableBell = findReachableBell(world, villager, pathBudget);
		int retryDelay = warningSearchDelayTicks(
				villagerUuid,
				pathBudget.isExhausted(),
				villager.getRandom().nextInt(40));
		VILLAGER_WARNING_SEARCH_COOLDOWNS.put(villagerUuid, worldTime + retryDelay);
		reachableBell.ifPresent(bell -> ringBell(world, villager, threat, bell));
	}

	public static VillagerPathProbeBudget createVillagerPathProbeBudget(ServerWorld world) {
		return new VillagerPathProbeBudget(world);
	}

	public static boolean tryAcquireVillagerFearWork(ServerWorld world) {
		return world != null && VILLAGER_FEAR_WORK_BUDGET.tryAcquire(world.getServer().getTicks());
	}

	public static int pathBudgetRetryDelayTicks(UUID villagerUuid) {
		return 1 + Math.floorMod(villagerUuid.hashCode(), PATH_BUDGET_RETRY_PHASES);
	}

	static int warningSearchDelayTicks(UUID villagerUuid, boolean pathBudgetExhausted, int normalJitter) {
		return pathBudgetExhausted
				? pathBudgetRetryDelayTicks(villagerUuid)
				: VILLAGER_WARNING_SEARCH_COOLDOWN_TICKS + Math.max(0, Math.min(39, normalJitter));
	}

	public static Optional<BlockPos> findRecentWarning(ServerWorld world, BlockPos origin, int radiusBlocks) {
		long worldTime = world.getTime();
		double radiusSquared = radiusBlocks * radiusBlocks;
		String dimension = world.getRegistryKey().getValue().toString();
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;

		for (VillageWarning warning : RECENT_WARNINGS) {
			if (!dimension.equals(warning.dimension()) || warning.isExpired(worldTime)) {
				continue;
			}

			double distance = warning.pos().getSquaredDistance(origin);

			if (distance <= radiusSquared && distance < bestDistance) {
				best = warning.pos();
				bestDistance = distance;
			}
		}

		return Optional.ofNullable(best);
	}

	public static boolean isVillageSignBlock(BlockState state) {
		return state.isIn(BlockTags.BEDS)
				|| state.isOf(Blocks.BELL)
				|| state.isIn(BlockTags.CROPS)
				|| state.isOf(Blocks.FARMLAND)
				|| CrossedBlockBreakHelper.isDoorLike(state)
				|| isVillageLight(state)
				|| isWorkstationBlock(state);
	}

	public static boolean isVillageDisruptionTarget(BlockState state) {
		return isVillageSignBlock(state)
				&& !state.isOf(Blocks.CHEST)
				&& !state.isOf(Blocks.TRAPPED_CHEST)
				&& !state.isOf(Blocks.ENDER_CHEST)
				&& !state.isOf(Blocks.BARREL);
	}

	public static boolean hasNearbyVillageSign(ServerWorld world, BlockPos origin, int radiusBlocks) {
		BlockPos min = origin.add(-radiusBlocks, -4, -radiusBlocks);
		BlockPos max = origin.add(radiusBlocks, 5, radiusBlocks);
		ChunkPos minChunk = new ChunkPos(min);
		ChunkPos maxChunk = new ChunkPos(max);

		for (int chunkX = minChunk.x; chunkX <= maxChunk.x; chunkX++) {
			for (int chunkZ = minChunk.z; chunkZ <= maxChunk.z; chunkZ++) {
				if (!world.isChunkLoaded(new ChunkPos(chunkX, chunkZ).toLong())) {
					continue;
				}

				int startX = Math.max(min.getX(), chunkX << 4);
				int endX = Math.min(max.getX(), (chunkX << 4) + 15);
				int startZ = Math.max(min.getZ(), chunkZ << 4);
				int endZ = Math.min(max.getZ(), (chunkZ << 4) + 15);

				for (BlockPos pos : BlockPos.iterate(
						new BlockPos(startX, min.getY(), startZ),
						new BlockPos(endX, max.getY(), endZ))) {
					if (isVillageSignBlock(world.getBlockState(pos))) {
						return true;
					}
				}
			}
		}

		return false;
	}

	private static Optional<BellTarget> findReachableBell(
			ServerWorld world,
			VillagerEntity villager,
			VillagerPathProbeBudget pathBudget) {
		long worldTime = world.getTime();
		BlockPos origin = villager.getBlockPos();
		int[] pathChecks = {0};

		return world.getPointOfInterestStorage()
				.getInSquare(
						entry -> entry.matchesKey(PointOfInterestTypes.MEETING),
						origin,
						BELL_SEARCH_RADIUS,
							PointOfInterestStorage.OccupationStatus.ANY)
					.map(PointOfInterest::getPos)
					.filter(pos -> Math.abs(pos.getY() - origin.getY()) <= BELL_SEARCH_VERTICAL_RADIUS)
					.filter(pos -> world.isChunkLoaded(new ChunkPos(pos).toLong()))
					.filter(pos -> world.getBlockState(pos).isOf(Blocks.BELL))
					.filter(pos -> !isBellOnCooldown(world, pos, worldTime))
					.sorted(Comparator.comparingDouble(origin::getSquaredDistance))
					.limit(MAX_BELL_CANDIDATES)
					.map(pos -> findReachableBellTarget(world, villager, pos, pathChecks, pathBudget))
					.flatMap(Optional::stream)
						.findFirst();
	}

	private static Optional<BellTarget> findCurrentStandBell(
			ServerWorld world,
			VillagerEntity villager,
			long worldTime) {
		BlockPos currentStand = villager.getBlockPos();
		if (!CrossedNavigationHelper.isValidGroundPos(world, currentStand)) {
			return Optional.empty();
		}

		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Direction direction : Direction.Type.HORIZONTAL) {
			for (int dy = -2; dy <= 1; dy++) {
				BlockPos bellPos = currentStand.offset(direction.getOpposite()).add(0, -dy, 0);
				if (!world.isChunkLoaded(new ChunkPos(bellPos).toLong())
						|| !world.getBlockState(bellPos).isOf(Blocks.BELL)
						|| world.getPointOfInterestStorage().getType(bellPos)
								.filter(entry -> entry.matchesKey(PointOfInterestTypes.MEETING))
								.isEmpty()
						|| isBellOnCooldown(world, bellPos, worldTime)) {
					continue;
				}

				double distance = currentStand.getSquaredDistance(bellPos);
				if (distance < bestDistance) {
					best = bellPos.toImmutable();
					bestDistance = distance;
				}
			}
		}

		return best == null ? Optional.empty() : Optional.of(new BellTarget(best));
	}

	private static Optional<BellTarget> findReachableBellTarget(
			ServerWorld world,
			VillagerEntity villager,
			BlockPos bellPos,
			int[] pathChecks,
			VillagerPathProbeBudget pathBudget) {
		for (Direction direction : Direction.Type.HORIZONTAL) {
			BlockPos standPos = bellPos.offset(direction);

			for (int dy = -2; dy <= 1; dy++) {
				BlockPos candidate = standPos.add(0, dy, 0);

				if (!CrossedNavigationHelper.isValidGroundPos(world, candidate)) {
					continue;
				}

				if (villager.getBlockPos().equals(candidate)) {
					return Optional.of(new BellTarget(bellPos.toImmutable()));
				}

				if (pathChecks[0] >= MAX_BELL_PATH_CHECKS) {
					return Optional.empty();
				}

				if (!pathBudget.tryAcquire()) {
					return Optional.empty();
				}

				pathChecks[0]++;
				Path path = CrossedNaturalPathProbe.findFreshPathTo(villager, candidate, 0);

				if (path != null && path.reachesTarget()) {
					return Optional.of(new BellTarget(bellPos.toImmutable()));
				}
			}
		}

		return Optional.empty();
	}

	private static void ringBell(ServerWorld world, VillagerEntity villager, AbstractCrossedEntity threat, BellTarget bell) {
		BlockState state = world.getBlockState(bell.pos());

		if (!(state.getBlock() instanceof BellBlock bellBlock)) {
			return;
		}

		Direction direction = Direction.getFacing(
				threat.getX() - (bell.pos().getX() + 0.5D),
				0.0D,
				threat.getZ() - (bell.pos().getZ() + 0.5D));

		if (bellBlock.ring(villager, world, bell.pos(), direction)) {
			long worldTime = world.getTime();
				BELL_COOLDOWNS.put(WorldPos.from(world, bell.pos()), worldTime + BELL_WARNING_COOLDOWN_TICKS);
				RECENT_WARNINGS.add(new VillageWarning(world.getRegistryKey().getValue().toString(), bell.pos(), worldTime + RECENT_WARNING_LIFETIME_TICKS));
				HeatManager.recordVillageBellWarning(world, bell.pos());
				DisturbanceManager.recordVillageBellWarning(world, bell.pos());
				// One warning event produces one activity sign. Heat/disturbance helpers only
				// update their own pressure dimensions so reinforcement is not applied three times.
				ActivitySignManager.recordSign(world, bell.pos(), ActivitySign.Type.DISTURBANCE, 11.0D);
			}
	}

	private static boolean isBellOnCooldown(ServerWorld world, BlockPos pos, long worldTime) {
		return BELL_COOLDOWNS.getOrDefault(WorldPos.from(world, pos), 0L) > worldTime;
	}

	private static boolean isVillageLight(BlockState state) {
		Block block = state.getBlock();
		return state.isIn(BlockTags.CAMPFIRES)
				|| block == Blocks.TORCH
				|| block == Blocks.WALL_TORCH
				|| block == Blocks.SOUL_TORCH
				|| block == Blocks.SOUL_WALL_TORCH
				|| block == Blocks.LANTERN
				|| block == Blocks.SOUL_LANTERN
				|| block == Blocks.JACK_O_LANTERN
				|| state.getLuminance() >= 8;
	}

	private static boolean isWorkstationBlock(BlockState state) {
		Block block = state.getBlock();
		return block == Blocks.CRAFTING_TABLE
				|| block == Blocks.FLETCHING_TABLE
				|| block == Blocks.CARTOGRAPHY_TABLE
				|| block == Blocks.SMITHING_TABLE
				|| block == Blocks.STONECUTTER
				|| block == Blocks.GRINDSTONE
				|| block == Blocks.LOOM
				|| block == Blocks.LECTERN
				|| block == Blocks.COMPOSTER
				|| block == Blocks.CAULDRON
				|| block == Blocks.BREWING_STAND
				|| block == Blocks.BLAST_FURNACE
				|| block == Blocks.SMOKER
				|| block == Blocks.FURNACE;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTicks() % WARNING_CLEANUP_INTERVAL_TICKS != 0) {
			return;
		}

		long worldTime = server.getOverworld().getTime();
		BELL_COOLDOWNS.entrySet().removeIf(entry -> entry.getValue() <= worldTime);
		VILLAGER_WARNING_SEARCH_COOLDOWNS.entrySet().removeIf(entry -> entry.getValue() <= worldTime);
		Iterator<VillageWarning> iterator = RECENT_WARNINGS.iterator();

		while (iterator.hasNext()) {
			if (iterator.next().isExpired(worldTime)) {
				iterator.remove();
			}
		}
	}

	private static void clear() {
		BELL_COOLDOWNS.clear();
		VILLAGER_WARNING_SEARCH_COOLDOWNS.clear();
		RECENT_WARNINGS.clear();
		VILLAGER_FEAR_WORK_BUDGET.clear();
		VILLAGER_PATH_PROBE_BUDGET.clear();
	}

	public static final class VillagerPathProbeBudget {
		private final ServerWorld world;
		private boolean exhausted;

		private VillagerPathProbeBudget(ServerWorld world) {
			this.world = world;
		}

		public boolean tryAcquire() {
			if (this.exhausted) {
				return false;
			}

			if (this.world == null || !VILLAGER_PATH_PROBE_BUDGET.tryAcquire(this.world.getServer().getTicks())) {
				this.exhausted = true;
				return false;
			}

			return true;
		}

		public boolean isExhausted() {
			return this.exhausted;
		}
	}

	static final class SharedTickBudget {
		private final int maxPerTick;
		private long serverTick = Long.MIN_VALUE;
		private int used;

		SharedTickBudget(int maxPerTick) {
			this.maxPerTick = Math.max(1, maxPerTick);
		}

		boolean tryAcquire(long currentServerTick) {
			if (currentServerTick != this.serverTick) {
				this.serverTick = currentServerTick;
				this.used = 0;
			}

			if (this.used >= this.maxPerTick) {
				return false;
			}

			this.used++;
			return true;
		}

		int used() {
			return this.used;
		}

		void clear() {
			this.serverTick = Long.MIN_VALUE;
			this.used = 0;
		}
	}

	private record BellTarget(BlockPos pos) {
	}

	private record VillageWarning(String dimension, BlockPos pos, long expiresAtTick) {
		private boolean isExpired(long worldTime) {
			return worldTime >= this.expiresAtTick;
		}
	}

	private record WorldPos(String dimension, BlockPos pos) {
		private static WorldPos from(ServerWorld world, BlockPos pos) {
			return new WorldPos(world.getRegistryKey().getValue().toString(), pos.toImmutable());
		}
	}
}
