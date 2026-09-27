package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.entity.HunterCrossedEntity;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.mixin.EntityNavigationAccessor;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedNavigationRequest;
import com.branrod.crossednomad.village.VillagePressureManager;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;

public class VillagerFleeCrossedGoal extends Goal {
	private static final double NORMAL_NOTICE_RANGE = 24.0D;
	private static final double HUNTER_NOTICE_RANGE = 32.0D;
	private static final double LEADER_NOTICE_RANGE = 40.0D;
	private static final double PANIC_DISTANCE_SQUARED = 64.0D;
	private static final double WALL_AWARE_DISTANCE_SQUARED = 144.0D;
	private static final int SCAN_INTERVAL_TICKS = 20;
	private static final int SHELTER_RADIUS = 16;
	private static final int SHELTER_VERTICAL_RADIUS = 4;
	private static final int AWAY_SEARCH_ATTEMPTS = 32;
	private static final int CONTINUE_THREAT_SCAN_INTERVAL_TICKS = 40;
	private static final int MAX_SHELTER_BLOCK_CHECKS = 4096;
	private static final int MAX_SHELTER_ANCHORS_CHECKED = 96;
	private static final int MAX_SHELTER_CANDIDATES = 64;
	// Leave half of the global 16-probe tick budget available for a reachable
	// away fallback when every promising shelter candidate is sealed.
	private static final int MAX_SHELTER_PATH_CHECKS = 8;
	private static final int MAX_AWAY_PATH_CHECKS = 12;
	private static final int MAX_MOVE_START_ATTEMPTS = 3;
	private static final int MOVE_RETRY_DELAY_TICKS = 12;
	private static final int INITIAL_SCAN_PHASES = 4;
	private static final int MAX_FLEE_TICKS = 160;
	private static final double FLEE_SPEED = 0.55D;
	private static final double PANIC_SPEED = 0.72D;
	private static final double ARRIVAL_DISTANCE_SQUARED = 4.0D;

	private final VillagerEntity villager;
	private AbstractCrossedEntity threat;
	private BlockPos fleeTarget;
	private Path fleePath;
	private ServerWorld fleeWorld;
	private long fleeRequestRevision = -1L;
	private long nextScanTick;
	private long nextContinueThreatScanTick;
	private long nextMoveRetryTick;
	private int fleeTicks;
	private int moveStartAttempts;
	private boolean panic;
	private boolean reselectedAfterNavigationFailure;

	public VillagerFleeCrossedGoal(VillagerEntity villager) {
		this.villager = villager;
		this.nextScanTick = villager.getWorld().getTime() + initialScanDelayTicks(villager.getUuid());
		this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
	}

	@Override
	public boolean canStart() {
		if (!(this.villager.getWorld() instanceof ServerWorld world) || this.villager.isBaby()) {
			return false;
		}

		long worldTime = world.getTime();

		if (worldTime < this.nextScanTick) {
			return false;
		}

		this.threat = findNearestThreat(world).orElse(null);

		if (this.threat == null) {
			scheduleNormalScan(worldTime);
			return false;
		}

		if (!VillagePressureManager.tryAcquireVillagerFearWork(world)) {
			this.nextScanTick = worldTime + budgetRetryDelayTicks(this.villager.getUuid());
			this.threat = null;
			return false;
		}

		this.panic = this.villager.squaredDistanceTo(this.threat) <= PANIC_DISTANCE_SQUARED;
		VillagePressureManager.VillagerPathProbeBudget pathBudget = VillagePressureManager.createVillagerPathProbeBudget(world);
		FleeDestination destination = findShelterTarget(world, pathBudget).orElse(null);

		if (destination == null && !pathBudget.isExhausted()) {
			destination = findAwayTarget(world, pathBudget).orElse(null);
		}
		// Flee-path selection is safety critical and therefore gets first use of the
		// bounded A* budget. Bell warning may use whatever capacity remains.
		VillagePressureManager.tryWarnFromVillager(this.villager, this.threat, pathBudget);

		if (destination == null) {
			this.fleeTarget = null;
			this.fleePath = null;
			if (pathBudget.isExhausted()) {
				this.nextScanTick = worldTime + budgetRetryDelayTicks(this.villager.getUuid());
			} else {
				scheduleNormalScan(worldTime);
			}
			return false;
		}

		this.fleeTarget = destination.pos();
		this.fleePath = destination.path();
		this.fleeWorld = world;
		this.fleeRequestRevision = -1L;
		scheduleNormalScan(worldTime);
		return true;
	}

	@Override
	public boolean shouldContinue() {
		if (!(this.villager.getWorld() instanceof ServerWorld)
				|| this.villager.getWorld() != this.fleeWorld
				|| this.fleeTarget == null
				|| this.fleeTicks > MAX_FLEE_TICKS) {
			return false;
		}

		if (ownsFleeMovement() && !this.villager.getNavigation().isIdle()) {
			return true;
		}

		if (this.villager.squaredDistanceTo(
				this.fleeTarget.getX() + 0.5D,
				this.fleeTarget.getY(),
				this.fleeTarget.getZ() + 0.5D) <= ARRIVAL_DISTANCE_SQUARED) {
			return false;
		}

		if (this.threat != null && this.threat.isAlive()
				&& this.villager.squaredDistanceTo(this.threat) <= LEADER_NOTICE_RANGE * LEADER_NOTICE_RANGE) {
			return true;
		}

		ServerWorld world = (ServerWorld) this.villager.getWorld();
		long worldTime = world.getTime();

		if (worldTime < this.nextContinueThreatScanTick) {
			return false;
		}

		this.nextContinueThreatScanTick = worldTime + CONTINUE_THREAT_SCAN_INTERVAL_TICKS + this.villager.getRandom().nextInt(20);
		return findNearestThreat(world).isPresent();
	}

	@Override
	public void start() {
		((CrossedNavigationRequest) this.villager.getNavigation()).crossedNomad$trackFleeRequests(true);
		this.fleeTicks = 0;
		this.moveStartAttempts = 0;
		this.nextMoveRetryTick = 0L;
		this.reselectedAfterNavigationFailure = false;
		this.nextContinueThreatScanTick = this.villager.getWorld().getTime() + CONTINUE_THREAT_SCAN_INTERVAL_TICKS;
		moveToTarget();
	}

	@Override
	public void stop() {
		((CrossedNavigationRequest) this.villager.getNavigation()).crossedNomad$trackFleeRequests(false);
		this.threat = null;
		this.fleeTarget = null;
		this.fleePath = null;
		this.fleeWorld = null;
		this.fleeRequestRevision = -1L;
		this.nextContinueThreatScanTick = 0L;
		this.nextMoveRetryTick = 0L;
		this.fleeTicks = 0;
		this.moveStartAttempts = 0;
		this.panic = false;
		this.reselectedAfterNavigationFailure = false;
	}

	@Override
	public void tick() {
		this.fleeTicks++;

		if (this.threat != null && this.threat.isAlive()) {
			this.villager.getLookControl().lookAt(this.threat, 20.0F, 20.0F);
		}

		if (this.fleeTicks % 40 == 0 && this.villager.getWorld() instanceof ServerWorld world) {
			findNearestThreat(world).ifPresent(crossed -> {
				this.threat = crossed;
				this.panic = this.villager.squaredDistanceTo(crossed) <= PANIC_DISTANCE_SQUARED;
			});
		}

		if ((!ownsFleeMovement() || this.villager.getNavigation().isIdle())
				&& this.villager.getWorld() instanceof ServerWorld world) {
			// A newer command (not vanilla's internal path recalculation) displaced us.
			// Reuse verified work only on that event, without spending retry/A* admission.
			if (this.fleeRequestRevision >= 0L && !ownsFleeMovement()) {
				if (retainedPathUsable(world) && startVerifiedPath(this.fleePath)) {
					return;
				}
			}
			this.fleePath = null;
			this.fleeRequestRevision = -1L;
			if (world.getTime() < this.nextMoveRetryTick) {
				return;
			}

			if (this.moveStartAttempts < MAX_MOVE_START_ATTEMPTS) {
				moveToTarget();
				return;
			}

			if (this.reselectedAfterNavigationFailure) {
				this.fleeTarget = null;
				this.fleePath = null;
				return;
			}

			this.reselectedAfterNavigationFailure = true;
			VillagePressureManager.VillagerPathProbeBudget pathBudget = VillagePressureManager.createVillagerPathProbeBudget(world);
			FleeDestination replacement = findAwayTarget(world, pathBudget).orElse(null);

				if (replacement == null) {
					if (pathBudget.isExhausted()) {
						this.nextMoveRetryTick = world.getTime() + budgetRetryDelayTicks(this.villager.getUuid());
						this.moveStartAttempts = MAX_MOVE_START_ATTEMPTS;
						this.reselectedAfterNavigationFailure = false;
						return;
				}
				this.fleeTarget = null;
				this.fleePath = null;
				return;
			}

			this.fleeTarget = replacement.pos();
			this.fleePath = replacement.path();
			this.fleeWorld = world;
			this.moveStartAttempts = 0;
			moveToTarget();
		}
	}

	private Optional<AbstractCrossedEntity> findNearestThreat(ServerWorld world) {
		Box searchBox = this.villager.getBoundingBox().expand(LEADER_NOTICE_RANGE, 8.0D, LEADER_NOTICE_RANGE);
		AbstractCrossedEntity closest = null;
		double closestDistance = Double.MAX_VALUE;

		for (AbstractCrossedEntity crossed : world.getEntitiesByClass(AbstractCrossedEntity.class, searchBox, AbstractCrossedEntity::isAlive)) {
			double noticeRange = getNoticeRange(crossed);
			double distance = this.villager.squaredDistanceTo(crossed);

			if (distance > noticeRange * noticeRange || distance >= closestDistance) {
				continue;
			}

			if (!this.villager.getVisibilityCache().canSee(crossed) && distance > WALL_AWARE_DISTANCE_SQUARED) {
				continue;
			}

			closest = crossed;
			closestDistance = distance;
		}

		return Optional.ofNullable(closest);
	}

	private Optional<FleeDestination> findShelterTarget(
			ServerWorld world,
			VillagePressureManager.VillagerPathProbeBudget pathBudget) {
		BlockPos origin = this.villager.getBlockPos();
		int anchorsChecked = 0;
		int blocksChecked = 0;
		// Block states are canonical; tags cannot reload during this synchronous
		// search. Cache classification only, preserving candidate and path budgets.
		Map<BlockState, Boolean> anchorKinds = new IdentityHashMap<>();
		Map<BlockPos, Double> candidateScores = new HashMap<>();

		shelterScan:
		for (int distance = 0; distance <= SHELTER_RADIUS; distance++) {
			for (int verticalStep = 0; verticalStep <= SHELTER_VERTICAL_RADIUS * 2; verticalStep++) {
				int dy = shelterVerticalOffset(verticalStep);
				for (int dx = -distance; dx <= distance; dx++) {
					for (int dz = -distance; dz <= distance; dz++) {
						if (Math.abs(dx) != distance && Math.abs(dz) != distance) {
							continue;
						}

						if (blocksChecked++ >= MAX_SHELTER_BLOCK_CHECKS) {
							break shelterScan;
						}

						BlockPos anchor = origin.add(dx, dy, dz);
						BlockState state = world.getBlockState(anchor);

						if (!anchorKinds.computeIfAbsent(state, VillagerFleeCrossedGoal::isShelterAnchor)) {
							continue;
						}

						if (++anchorsChecked > MAX_SHELTER_ANCHORS_CHECKED) {
							break shelterScan;
						}

						for (Direction direction : Direction.Type.HORIZONTAL) {
							for (int candidateDy = -2; candidateDy <= 1; candidateDy++) {
								BlockPos candidate = anchor.offset(direction).add(0, candidateDy, 0);

								if (!CrossedNavigationHelper.isValidGroundPos(world, candidate)) {
									continue;
								}

									BlockPos immutableCandidate = candidate.toImmutable();
									double score = getShelterPreScore(immutableCandidate, state);
									if (hasRoof(world, immutableCandidate)) {
										// Roof quality must participate in the bounded pre-sort. Applying
										// it only after pathfinding can spend every allowed probe on
										// inferior unroofed stands before the preferred shelter is seen.
										score -= 34.0D;
									}
									candidateScores.merge(immutableCandidate, score, Math::min);
							}
						}
					}
				}
			}
		}

		List<Map.Entry<BlockPos, Double>> candidates = new ArrayList<>(candidateScores.entrySet());
		candidates.sort(Comparator
				.comparingDouble((Map.Entry<BlockPos, Double> entry) -> entry.getValue())
				.thenComparingLong(entry -> entry.getKey().asLong()));
		int[] pathChecks = {0};

		FleeDestination best = null;
		double bestScore = Double.MAX_VALUE;

		for (int i = 0; i < Math.min(MAX_SHELTER_CANDIDATES, candidates.size()); i++) {
				Optional<FleeDestination> reachable = findReachableDestination(
						candidates.get(i).getKey(),
						pathChecks,
						MAX_SHELTER_PATH_CHECKS,
						pathBudget);

				if (reachable.isPresent()) {
					double score = candidates.get(i).getValue();

					if (score < bestScore) {
					best = reachable.get();
					bestScore = score;
				}
			}

			if (pathChecks[0] >= MAX_SHELTER_PATH_CHECKS) {
				break;
			}
		}

		return Optional.ofNullable(best);
	}

	private Optional<FleeDestination> findAwayTarget(
			ServerWorld world,
			VillagePressureManager.VillagerPathProbeBudget pathBudget) {
		if (this.threat == null) {
			return Optional.empty();
		}

		Random random = this.villager.getRandom();
		BlockPos origin = this.villager.getBlockPos();
		double currentThreatDistance = this.villager.squaredDistanceTo(this.threat);
		Map<BlockPos, Double> candidateScores = new HashMap<>();
		double awayX = origin.getX() + 0.5D - this.threat.getX();
		double awayZ = origin.getZ() + 0.5D - this.threat.getZ();
		double awayLength = Math.hypot(awayX, awayZ);
		if (awayLength > 0.001D) {
			double unitX = awayX / awayLength;
			double unitZ = awayZ / awayLength;
			double perpendicularX = -unitZ;
			double perpendicularZ = unitX;
			for (int distance : new int[]{6, 10, 14}) {
				for (int lateral : new int[]{0, -3, 3}) {
					BlockPos raw = origin.add(
							(int) Math.round(unitX * distance + perpendicularX * lateral),
							0,
							(int) Math.round(unitZ * distance + perpendicularZ * lateral));
					addAwayCandidate(world, raw, origin, currentThreatDistance, candidateScores);
				}
			}
		}

		for (int i = 0; i < AWAY_SEARCH_ATTEMPTS; i++) {
			BlockPos raw = origin.add(random.nextBetween(-14, 14), random.nextBetween(-3, 3), random.nextBetween(-14, 14));
			addAwayCandidate(world, raw, origin, currentThreatDistance, candidateScores);
		}

		List<Map.Entry<BlockPos, Double>> candidates = new ArrayList<>(candidateScores.entrySet());
		candidates.sort(Comparator
				.comparingDouble((Map.Entry<BlockPos, Double> entry) -> entry.getValue())
				.thenComparingLong(entry -> entry.getKey().asLong()));
		int[] pathChecks = {0};

		for (Map.Entry<BlockPos, Double> candidate : candidates) {
			Optional<FleeDestination> reachable = findReachableDestination(
					candidate.getKey(),
					pathChecks,
					MAX_AWAY_PATH_CHECKS,
					pathBudget);

			if (reachable.isPresent()) {
				return reachable;
			}

			if (pathChecks[0] >= MAX_AWAY_PATH_CHECKS) {
				break;
			}
		}

		return Optional.empty();
	}

	private void addAwayCandidate(
			ServerWorld world,
			BlockPos raw,
			BlockPos origin,
			double currentThreatDistance,
			Map<BlockPos, Double> candidateScores) {
		Optional<BlockPos> grounded = CrossedNavigationHelper.findNearestLoadedGroundPos(world, raw, 2, 3);
		if (grounded.isEmpty()) {
			return;
		}
		BlockPos candidate = grounded.get();
		double threatDistance = squaredDistanceFromThreat(candidate);
		if (threatDistance <= currentThreatDistance + 16.0D) {
			return;
		}
		double score = origin.getSquaredDistance(candidate) * 0.15D - threatDistance * 0.45D;
		if (hasRoof(world, candidate)) {
			score -= 20.0D;
		}
		candidateScores.merge(candidate.toImmutable(), score, Math::min);
	}

	private boolean moveToTarget() {
		if (this.fleeTarget == null) {
			return false;
		}

		if (this.villager.getBlockPos().equals(this.fleeTarget)) {
			return true;
		}

		if (this.moveStartAttempts >= MAX_MOVE_START_ATTEMPTS) {
			return false;
		}

		this.moveStartAttempts++;
		Path path = this.fleePath;
		this.fleePath = null;

		if (path == null || !path.reachesTarget()) {
			if (!(this.villager.getWorld() instanceof ServerWorld world)) {
				this.moveStartAttempts--;
				return false;
			}
			VillagePressureManager.VillagerPathProbeBudget pathBudget = VillagePressureManager.createVillagerPathProbeBudget(
					world);
			if (!pathBudget.tryAcquire()) {
				this.nextMoveRetryTick = this.villager.getWorld().getTime() + budgetRetryDelayTicks(this.villager.getUuid());
				this.moveStartAttempts--;
				return false;
			}
			path = CrossedNaturalPathProbe.findFreshPathTo(this.villager, this.fleeTarget, 0);
		}

		boolean started = path != null && path.reachesTarget() && startVerifiedPath(path);

		if (!started) {
			this.nextMoveRetryTick = this.villager.getWorld().getTime() + MOVE_RETRY_DELAY_TICKS;
		}

		return started;
	}

	private boolean ownsFleeMovement() {
		return this.fleeRequestRevision >= 0L
				&& this.fleeRequestRevision == ((CrossedNavigationRequest) this.villager.getNavigation())
						.crossedNomad$getRequestRevision();
	}

	private boolean startVerifiedPath(Path path) {
		if (!this.villager.getNavigation().startMovingAlong(path, this.panic ? PANIC_SPEED : FLEE_SPEED)) {
			return false;
		}
		this.fleePath = this.villager.getNavigation().getCurrentPath();
		// startMovingAlong does not update vanilla's recalculation destination.
		EntityNavigationAccessor navigation = (EntityNavigationAccessor) this.villager.getNavigation();
		navigation.crossedNomad$setCurrentTarget(this.fleeTarget);
		navigation.crossedNomad$setCurrentDistance(0);
		this.fleeRequestRevision = ((CrossedNavigationRequest) this.villager.getNavigation())
				.crossedNomad$getRequestRevision();
		return true;
	}

	private boolean retainedPathUsable(ServerWorld world) {
		Path path = this.fleePath;
		if (world != this.fleeWorld || path == null || path.isFinished() || !path.reachesTarget()
				|| !path.getTarget().equals(this.fleeTarget)
				|| this.villager.getPos().squaredDistanceTo(path.getNodePosition(this.villager)) > 4.0D) {
			return false;
		}
		// Only revalidate on displacement. No path search or world/chunk loading.
		for (int i = path.getCurrentNodeIndex(); i < path.getLength(); i++) {
			BlockPos pos = path.getNodePos(i);
			if (!world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)
					|| !CrossedNavigationHelper.isValidGroundPos(world, pos)) {
				return false;
			}
		}
		return true;
	}

	private Optional<FleeDestination> findReachableDestination(
			BlockPos pos,
			int[] pathChecks,
			int maxPathChecks,
			VillagePressureManager.VillagerPathProbeBudget pathBudget) {
		if (this.villager.getBlockPos().equals(pos)) {
			return Optional.of(new FleeDestination(pos.toImmutable(), null));
		}

		if (pathChecks[0] >= maxPathChecks) {
			return Optional.empty();
		}

		if (!pathBudget.tryAcquire()) {
			return Optional.empty();
		}

		pathChecks[0]++;
		Path path = CrossedNaturalPathProbe.findFreshPathTo(this.villager, pos, 0);
		return path != null && path.reachesTarget()
				? Optional.of(new FleeDestination(pos.toImmutable(), path))
				: Optional.empty();
	}

	static int shelterVerticalOffset(int verticalStep) {
		return verticalStep == 0
				? 0
				: ((verticalStep + 1) / 2) * (verticalStep % 2 == 1 ? 1 : -1);
	}

	static int initialScanDelayTicks(java.util.UUID villagerUuid) {
		return Math.floorMod(villagerUuid.hashCode(), INITIAL_SCAN_PHASES);
	}

	static int budgetRetryDelayTicks(java.util.UUID villagerUuid) {
		return VillagePressureManager.pathBudgetRetryDelayTicks(villagerUuid);
	}

	private void scheduleNormalScan(long worldTime) {
		this.nextScanTick = worldTime + SCAN_INTERVAL_TICKS + this.villager.getRandom().nextInt(20);
	}

	private double getShelterPreScore(BlockPos candidate, BlockState anchorState) {
		double score = this.villager.getBlockPos().getSquaredDistance(candidate) * 0.12D - squaredDistanceFromThreat(candidate) * 0.38D;

		if (anchorState.isIn(BlockTags.BEDS) || CrossedBlockBreakHelper.isDoorLike(anchorState)) {
			score -= 24.0D;
		}

		if (anchorState.isOf(Blocks.BELL)) {
			score -= 16.0D;
		}

		if (VillagePressureManager.isVillageSignBlock(anchorState)) {
			score -= 8.0D;
		}

		return score;
	}

	private double squaredDistanceFromThreat(BlockPos pos) {
		if (this.threat == null) {
			return 0.0D;
		}

		double dx = this.threat.getX() - (pos.getX() + 0.5D);
		double dy = this.threat.getY() - pos.getY();
		double dz = this.threat.getZ() - (pos.getZ() + 0.5D);
		return dx * dx + dy * dy + dz * dz;
	}

	private static boolean hasRoof(ServerWorld world, BlockPos feetPos) {
		for (int y = 2; y <= 6; y++) {
			BlockPos pos = feetPos.up(y);
			BlockState state = world.getBlockState(pos);

			if (!state.getCollisionShape(world, pos).isEmpty()) {
				return true;
			}
		}

		return false;
	}

	private static boolean isShelterAnchor(BlockState state) {
		return state.isIn(BlockTags.BEDS)
				|| state.isOf(Blocks.BELL)
				|| CrossedBlockBreakHelper.isDoorLike(state)
				|| (VillagePressureManager.isVillageSignBlock(state) && !state.isIn(BlockTags.CROPS) && !state.isOf(Blocks.FARMLAND));
	}

	private static double getNoticeRange(AbstractCrossedEntity crossed) {
		if (crossed.isHuntLeader() || crossed instanceof NamedCrewCrossedEntity) {
			return LEADER_NOTICE_RANGE;
		}

		if (crossed instanceof HunterCrossedEntity) {
			return HUNTER_NOTICE_RANGE;
		}

		return NORMAL_NOTICE_RANGE;
	}

	private record FleeDestination(BlockPos pos, Path path) {
	}
}
