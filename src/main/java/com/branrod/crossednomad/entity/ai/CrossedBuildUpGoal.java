package com.branrod.crossednomad.entity.ai;

import java.util.Arrays;
import java.util.EnumSet;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;

/**
 * Lets every archetype place a bounded gap bridge while reserving vertical
 * cobblestone stairs for the builder-capable Hunter and Named Crew tiers.
 */
public class CrossedBuildUpGoal extends Goal {
	// Keep this aligned with CrossedBreakBlockGoal's above-melee deferral threshold.
	private static final double BUILD_VERTICAL_THRESHOLD = 1.85D;
	private static final double CONTINUE_VERTICAL_THRESHOLD = 0.5D;
	private static final double MELEE_HANDOFF_MAX_VERTICAL_DIFFERENCE = 1.25D;
	private static final double CLOSE_HORIZONTAL_DISTANCE_SQUARED = 100.0D;
	private static final double TARGET_TOO_FAR_SQUARED = 196.0D;
	private static final double GAP_BRIDGE_HORIZONTAL_DISTANCE_SQUARED = 144.0D;
	private static final double GAP_BRIDGE_VERTICAL_TOLERANCE = 1.25D;
	private static final int MAX_BRIDGE_SCAN_BLOCKS = 12;
	private static final int FAILED_ATTEMPT_COOLDOWN_TICKS = 12;
	private static final int EXHAUSTED_ATTEMPT_COOLDOWN_TICKS = 100;
	private static final int CLIMB_TIMEOUT_TICKS = 60;
	private static final int CLIMB_DRIFT_GRACE_TICKS = 4;
	private static final int CLIMB_REPATH_TICKS = 8;
	private static final int APPROACH_TIMEOUT_TICKS = 60;
	private static final int APPROACH_REPATH_TICKS = 12;
	private static final int MAX_CONSECUTIVE_BLOCKED_STEPS = 4;
	private static final int PATH_RECHECK_TICKS = 20;
	private static final int GAP_BRIDGE_RECHECK_TICKS = 6;
	private static final int BUILD_NEED_CONFIRM_TICKS = 24;
	private static final int IDLE_BUILD_NEED_CONFIRM_TICKS = 8;
	private static final double BUILD_PROBE_PROGRESS_DELTA_SQUARED = 0.5D;
	private static final int MAX_CLIMB_FALL_BLOCKS = 1;
	private static final double STAND_REACH_HORIZONTAL = 0.45D;
	private static final double STABLE_FOOTING_REACH_HORIZONTAL = 0.45D;
	private static final double CLIMB_JUMP_HORIZONTAL_DISTANCE_SQUARED = 2.25D;
	private static final double MAX_CLIMB_DRIFT_DISTANCE_SQUARED = 9.0D;
	private static final double NAV_SPEED = 1.05D;

	private enum Phase {
		APPROACH,
		BUILDING,
		CLIMBING
	}

	private final AbstractCrossedEntity mob;
	private LivingEntity target;
	private Phase phase = Phase.APPROACH;
	private Direction staircaseAxis;
	private int buildTicks;
	private int climbTicks;
	private int approachTicks;
	private int stepCount;
	private int baseBlockY;
	private long nextAttemptTime;
	private int consecutiveBlockedSteps;
	private BlockPos lastPlacedBlock;
	private BlockPos currentStandTarget;
	private BlockPos lastStableFeet;
	private PlacementCandidate pendingPlacement;
	private BlockPos pendingTargetColumn;
	private long nextPathCheckTime;
	private boolean lastPathReachedTarget;
	private LivingEntity pathCheckTarget;
	private LivingEntity buildProbeTarget;
	private double lastBuildProbeDistanceSquared = -1.0D;
	private int lastBuildProbeY;
	private int buildProbeBlockedTicks;
	private long nextDecisionDebugTime;
	private boolean bridgeMode;
	private Direction bridgeDirection;
	private long nextGapBridgeCheckTime;

	public CrossedBuildUpGoal(AbstractCrossedEntity mob) {
		this.mob = mob;
		this.setControls(EnumSet.of(Control.MOVE, Control.LOOK, Control.JUMP));
	}

	@Override
	public boolean canStart() {
		World world = this.mob.getWorld();
		this.bridgeMode = false;
		this.bridgeDirection = null;

		if (world.isClient() || (!this.mob.canBuildToReach() && !this.mob.canBridgeGaps())) {
			return false;
		}

		LivingEntity target = this.mob.getTarget();

		if (!isValidBuildTarget(target)) {
			resetBuildFailures();
			return false;
		}

		if (world.getTime() < this.nextAttemptTime || this.mob.isBuildUpCoolingDown()) {
			debugDecision("waiting for build cooldown (goal=%s, entity=%s)", this.nextAttemptTime, this.mob.getBuildUpBlockedUntil());
			return false;
		}

		if (!world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) {
			debugDecision("blocked because mobGriefing=false");
			return false;
		}

		if (this.mob.getBuildBlocksAvailable() <= 0) {
			debugDecision("blocked because build budget is empty");
			return false;
		}

		boolean elevatedBuildNeeded = this.mob.canBuildToReach()
				&& isBuilderStillNeeded(target, CLOSE_HORIZONTAL_DISTANCE_SQUARED);
		boolean possibleGapBridge = this.mob.canBridgeGaps() && isPossibleGapBridgeTarget(target);

		if (!elevatedBuildNeeded && !possibleGapBridge) {
			debugDecision("not needed (horizontal=%.2f, vertical=%.2f, attackRange=%s)",
					horizontalDistanceSquared(this.mob.getBlockPos(), target.getBlockPos()),
					target.getY() - this.mob.getY(),
					isReadyForMeleeHandoff(target));
			resetBuildFailures();
			return false;
		}

		// Building is a last-resort access tool. A usable natural detour should win
		// over leaving permanent cobblestone in terrain the mob could already cross.
		if (canReachTargetNormally(target)) {
			debugDecision("normal path or existing approach remains usable");
			resetBuildFailures();
			return false;
		}

		BridgePlan bridgePlan = possibleGapBridge ? findGapBridgePlan(this.mob.getBlockPos(), target) : null;

		if (!elevatedBuildNeeded && bridgePlan == null) {
			this.nextAttemptTime = world.getTime() + FAILED_ATTEMPT_COOLDOWN_TICKS;
			debugDecision("no bounded same-height gap with a reachable landing");
			return false;
		}

		if (bridgePlan == null && !isBuildNeedConfirmed(target)) {
			debugDecision("waiting for blocked-chase confirmation (%s ticks, navigationIdle=%s, collision=%s)",
					this.buildProbeBlockedTicks,
					this.mob.getNavigation().isIdle(),
					this.mob.horizontalCollision);
			return false;
		}

		if (this.consecutiveBlockedSteps >= MAX_CONSECUTIVE_BLOCKED_STEPS) {
			this.nextAttemptTime = world.getTime() + EXHAUSTED_ATTEMPT_COOLDOWN_TICKS;
			this.mob.delayBuildUpUntil(this.nextAttemptTime);
			this.consecutiveBlockedSteps = 0;
			debugDecision("cooling down after repeated blocked build steps");
			return false;
		}

		this.target = target;
		this.bridgeMode = !elevatedBuildNeeded && bridgePlan != null;
		this.bridgeDirection = bridgePlan == null ? null : bridgePlan.direction();
		debugDecision("eligible; beginning finite %s with %s blocks",
				this.bridgeMode ? "gap bridge" : "staircase",
				this.mob.getBuildBlocksAvailable());
		return true;
	}

	@Override
	public boolean shouldContinue() {
		World world = this.mob.getWorld();

		if (!isValidBuildTarget(this.target)
				|| this.mob.getTarget() != this.target
				|| this.target.getWorld() != world
				|| !world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) {
			return false;
		}

		if (!isBuilderStillNeeded(this.target, TARGET_TOO_FAR_SQUARED)
				&& !(this.bridgeMode && isPossibleGapBridgeTarget(this.target))) {
			return false;
		}

		if (this.phase != Phase.CLIMBING && this.mob.getBuildBlocksAvailable() <= 0) {
			return false;
		}

		if (this.phase != Phase.CLIMBING) {
			if (this.bridgeMode) {
				if (canReachTargetNormally(this.target)) {
					return false;
				}

				// A pending placement is already validated in tickBuilding. Avoid scanning
				// the whole gap every tick while the placement animation is warming up.
				if (this.pendingPlacement == null
						&& world.getTime() >= this.nextGapBridgeCheckTime
						&& findGapBridgePlan(this.mob.getBlockPos(), this.target) == null) {
					return false;
				}
			} else if (canReachTargetNormally(this.target)) {
				return false;
			}
		}

		return true;
	}

	@Override
	public boolean shouldRunEveryTick() {
		return true;
	}

	@Override
	public void start() {
		this.staircaseAxis = this.bridgeDirection == null ? computeStaircaseAxis() : this.bridgeDirection;
		this.phase = this.bridgeMode ? Phase.BUILDING : Phase.APPROACH;
		this.buildTicks = 0;
		this.stepCount = 0;
		this.baseBlockY = this.mob.getBlockY();
		this.climbTicks = 0;
		this.approachTicks = 0;
		this.lastPlacedBlock = null;
		this.currentStandTarget = null;
		this.lastStableFeet = this.mob.getBlockPos().toImmutable();
		this.pendingPlacement = null;
		this.pendingTargetColumn = null;
		this.nextGapBridgeCheckTime = 0L;
		this.mob.getNavigation().stop();
		debug("started %s toward %s along axis %s (budget %s)",
				this.bridgeMode ? "bridging" : "building",
				this.target.getBlockPos(), this.staircaseAxis, this.mob.getBuildBlocksAvailable());
	}

	@Override
	public void stop() {
		this.phase = Phase.APPROACH;
		this.buildTicks = 0;
		this.stepCount = 0;
		this.climbTicks = 0;
		this.approachTicks = 0;
		this.staircaseAxis = null;
		this.target = null;
		this.lastPlacedBlock = null;
		this.currentStandTarget = null;
		this.lastStableFeet = null;
		this.pendingPlacement = null;
		this.pendingTargetColumn = null;
		this.bridgeMode = false;
		this.bridgeDirection = null;
		this.nextGapBridgeCheckTime = 0L;
		this.mob.getNavigation().stop();
	}

	@Override
	public void tick() {
		if (this.target == null) {
			return;
		}

		World world = this.mob.getWorld();

		switch (this.phase) {
			case APPROACH -> tickApproach(world);
			case CLIMBING -> tickClimbing(world);
			default -> tickBuilding(world);
		}
	}

	private void tickApproach(World world) {
		this.approachTicks++;

		BlockPos targetPos = this.target.getBlockPos();
		double horizontalDistanceSquared = horizontalDistanceSquared(this.mob.getBlockPos(), targetPos);
		int desiredRadius = getDesiredApproachRadius();
		double minimumRadius = Math.max(1.0D, desiredRadius - 0.75D);
		double maximumRadius = desiredRadius + 0.75D;

		if (horizontalDistanceSquared >= minimumRadius * minimumRadius
				&& horizontalDistanceSquared <= maximumRadius * maximumRadius) {
			beginBuilding();
			return;
		}

		if (this.approachTicks == 1 || this.approachTicks % APPROACH_REPATH_TICKS == 0) {
			CrossedNavigationHelper.findBestReachableApproachPath(
					this.mob,
					targetPos,
					desiredRadius,
					Math.min(4, desiredRadius + 1),
					6)
					.ifPresentOrElse(
							approach -> this.mob.getNavigation().startMovingAlong(approach.path(), NAV_SPEED),
							() -> moveTowardFallbackApproach(targetPos, desiredRadius));
		}

		if (this.approachTicks > APPROACH_TIMEOUT_TICKS) {
			debug("approach timed out, building from current position");
			beginBuilding();
		}
	}

	private int getDesiredApproachRadius() {
		int verticalRise = (int) Math.ceil(Math.max(0.0D, this.target.getY() - this.mob.getY()));
		return Math.max(2, Math.min(4, verticalRise));
	}

	private void moveTowardFallbackApproach(BlockPos targetPos, int desiredRadius) {
		double targetCenterX = targetPos.getX() + 0.5D;
		double targetCenterZ = targetPos.getZ() + 0.5D;
		double offsetX = this.mob.getX() - targetCenterX;
		double offsetZ = this.mob.getZ() - targetCenterZ;
		double length = Math.sqrt(offsetX * offsetX + offsetZ * offsetZ);

		if (length < 0.01D) {
			offsetX = this.mob.getHorizontalFacing().getOpposite().getOffsetX();
			offsetZ = this.mob.getHorizontalFacing().getOpposite().getOffsetZ();
			length = 1.0D;
		}

		this.mob.getNavigation().startMovingTo(
				targetCenterX + offsetX / length * desiredRadius,
				this.mob.getY(),
				targetCenterZ + offsetZ / length * desiredRadius,
				NAV_SPEED);
	}

	private void beginBuilding() {
		this.phase = Phase.BUILDING;
		this.buildTicks = 0;
		BlockPos mobFeet = this.mob.getBlockPos();

		if (isBuildFootingSafe(this.mob.getWorld(), mobFeet)) {
			this.lastStableFeet = mobFeet.toImmutable();
		}

		this.mob.getNavigation().stop();
	}

	private void tickBuilding(World world) {
		BlockPos mobFeet = this.mob.getBlockPos();

		if (this.pendingPlacement != null && hasTargetColumnChanged()) {
			debug("target column moved; replanning pending build step");
			this.pendingPlacement = null;
			this.pendingTargetColumn = null;
			this.buildTicks = 0;
			this.nextGapBridgeCheckTime = 0L;
		}

		if (this.pendingPlacement == null) {
			BlockPos reusableStand = this.bridgeMode
					? findReusableBridgeStand(mobFeet)
					: findReusableAdjacentStep(mobFeet);

			if (reusableStand != null) {
				this.lastPlacedBlock = reusableStand.down().toImmutable();
				this.currentStandTarget = reusableStand.toImmutable();
				this.phase = Phase.CLIMBING;
				this.climbTicks = 0;
				this.mob.getNavigation().stop();
				debug("reusing existing cobblestone step at %s toward stand %s",
						this.lastPlacedBlock, this.currentStandTarget);
				steerTowardStandTarget();
				return;
			}

			this.pendingPlacement = choosePlacementCandidate(mobFeet);
			this.pendingTargetColumn = this.target.getBlockPos().toImmutable();
		}

		PlacementCandidate placement = this.pendingPlacement;

		if (placement == null) {
			failBuildStep(world, "no valid placement cell");
			return;
		}

		BlockPos placePos = placement.pos();

		if (!isPlacementCandidateStillValid(world, placement)) {
			failBuildStep(world, "planned placement became blocked at " + placePos);
			return;
		}

		this.mob.getNavigation().stop();
		this.mob.getLookControl().lookAt(
				placePos.getX() + 0.5D,
				placePos.getY() + 0.5D,
				placePos.getZ() + 0.5D,
				30.0F,
				30.0F);

		this.buildTicks++;

		if (this.buildTicks % 5 == 0) {
			this.mob.swingHand(Hand.MAIN_HAND);
		}

		if (this.buildTicks < this.mob.getBuildBlockTicks()) {
			return;
		}

		if (!world.setBlockState(placePos, Blocks.COBBLESTONE.getDefaultState(), Block.NOTIFY_ALL)) {
			failBuildStep(world, "failed to place cobblestone at " + placePos);
			return;
		}

		this.mob.playSound(SoundEvents.BLOCK_STONE_PLACE, 0.8F, 0.8F + this.mob.getRandom().nextFloat() * 0.4F);
		this.mob.consumeBuildBlock();
		this.lastPlacedBlock = placePos.toImmutable();
		this.currentStandTarget = placement.standPos();
		this.baseBlockY = this.mob.getBlockY();
		this.pendingPlacement = null;
		this.pendingTargetColumn = null;
		invalidateNormalPathCheck();
		this.nextGapBridgeCheckTime = world.getTime() + GAP_BRIDGE_RECHECK_TICKS;

		debug("placed cobblestone at %s toward stand %s (budget now %s)",
				placePos, this.currentStandTarget, this.mob.getBuildBlocksAvailable());

		this.phase = Phase.CLIMBING;
		this.climbTicks = 0;
		this.mob.getNavigation().stop();
		if (this.climbTicks == 1 || this.climbTicks % CLIMB_REPATH_TICKS == 0) {
			this.mob.getNavigation().startMovingTo(
					this.currentStandTarget.getX() + 0.5D,
					this.currentStandTarget.getY(),
					this.currentStandTarget.getZ() + 0.5D,
					NAV_SPEED);
		}

		steerTowardStandTarget();
	}

	private void tickClimbing(World world) {
		this.climbTicks++;

		if (this.lastPlacedBlock == null || this.currentStandTarget == null) {
			failBuildStep(world, "missing climb target");
			return;
		}

		if (!isPlacedBlockStillSolid(world, this.lastPlacedBlock)) {
			failBuildStep(world, "placed block was removed at " + this.lastPlacedBlock);
			return;
		}

		BlockPos mobFeet = this.mob.getBlockPos();

		if (CrossedBreachPlanner.hasFluidColumn(world, mobFeet) || this.mob.getBlockY() < this.baseBlockY - MAX_CLIMB_FALL_BLOCKS) {
			failBuildStep(world, "builder slipped into unsafe footing while climbing");
			return;
		}

		if (isAtStandTarget(this.currentStandTarget) && CrossedBreachPlanner.hasSafeRouteFloor(world, this.currentStandTarget)) {
			completeClimb(this.currentStandTarget);
			return;
		}

		BlockPos recoveredStableFeet = findRecoverableStableFeet(world, mobFeet);

		if (recoveredStableFeet != null) {
			debug("re-anchored climb from planned stand %s to nearby stable feet %s", this.currentStandTarget, recoveredStableFeet);
			completeClimb(recoveredStableFeet);
			return;
		}

		if (this.climbTicks > CLIMB_DRIFT_GRACE_TICKS
				&& horizontalDistanceSquared(mobFeet, this.currentStandTarget) > MAX_CLIMB_DRIFT_DISTANCE_SQUARED) {
			failBuildStep(world, "builder drifted away from planned stand " + this.currentStandTarget);
			return;
		}

		if (this.climbTicks == 1 || this.climbTicks % CLIMB_REPATH_TICKS == 0) {
			this.mob.getNavigation().startMovingTo(
					this.currentStandTarget.getX() + 0.5D,
					this.currentStandTarget.getY(),
					this.currentStandTarget.getZ() + 0.5D,
					NAV_SPEED);
		}

		steerTowardStandTarget();

		if (this.climbTicks > CLIMB_TIMEOUT_TICKS) {
			failBuildStep(world, "climb timed out at planned stand " + this.currentStandTarget);
		}
	}

	private PlacementCandidate choosePlacementCandidate(BlockPos mobFeet) {
		World world = this.mob.getWorld();

		if (!isBuildFootingSafe(world, mobFeet)) {
			return null;
		}

		if (this.bridgeMode) {
			return chooseBridgePlacementCandidate(world, mobFeet);
		}

		PlacementCandidate best = null;
		Direction[] directions = rankedDirections(mobFeet);

		for (int i = 0; i < directions.length; i++) {
			Direction dir = directions[i];
			PlacementCandidate candidate = scorePlacementCandidate(world, mobFeet, mobFeet.offset(dir), dir, i);

			if (candidate != null && (best == null || candidate.score() < best.score())) {
				best = candidate;
			}
		}

		return best;
	}

	private PlacementCandidate chooseBridgePlacementCandidate(World world, BlockPos mobFeet) {
		BridgePlan plan = findGapBridgePlan(mobFeet, this.target);

		if (plan == null) {
			return null;
		}

		this.bridgeDirection = plan.direction();
		this.staircaseAxis = plan.direction();
		BlockPos stand = mobFeet.offset(plan.direction());
		BlockPos placePos = stand.down();

		if (!isInsidePlacementBounds(world, placePos)
				|| isTargetColumn(placePos)
				|| !isPlacementVolumeClear(world, placePos)
				|| !isReplaceableBridgeFloor(world, placePos)
				|| !CrossedBreachPlanner.isOpenColumn(world, stand)
				|| CrossedBreachPlanner.hasFluidColumn(world, stand)
				|| !isCompactNextStand(stand)) {
			return null;
		}

		int score = (int) Math.round(horizontalDistanceSquared(stand, this.target.getBlockPos()) * 6.0D);
		score += unsafeDropEdges(world, stand, placePos) * 3;
		return new PlacementCandidate(placePos.toImmutable(), stand.toImmutable(), plan.direction(), score);
	}

	private BridgePlan findGapBridgePlan(BlockPos mobFeet, LivingEntity target) {
		if (target == null
				|| Math.abs(target.getY() - this.mob.getY()) > GAP_BRIDGE_VERTICAL_TOLERANCE
				|| horizontalDistanceSquared(mobFeet, target.getBlockPos()) > GAP_BRIDGE_HORIZONTAL_DISTANCE_SQUARED
				|| !isBuildFootingSafe(this.mob.getWorld(), mobFeet)) {
			return null;
		}

		World world = this.mob.getWorld();
		int availableBlocks = Math.min(MAX_BRIDGE_SCAN_BLOCKS, this.mob.getBuildBlocksAvailable());

		if (availableBlocks <= 0) {
			return null;
		}

		double currentTargetDistance = horizontalDistanceSquared(mobFeet, target.getBlockPos());
		BridgePlan bestPlan = null;
		Direction[] directions = rankedDirections(mobFeet);

		for (int directionRank = 0; directionRank < directions.length; directionRank++) {
			Direction direction = directions[directionRank];
			int gapBlocks = 0;

			for (int distance = 1; distance <= availableBlocks + 1; distance++) {
				BlockPos stand = mobFeet.offset(direction, distance);
				BlockPos floor = stand.down();

				if (!isInsidePlacementBounds(world, floor)
						|| !CrossedBreachPlanner.isOpenColumn(world, stand)
						|| CrossedBreachPlanner.hasFluidColumn(world, stand)) {
					break;
				}

				BlockState floorState = world.getBlockState(floor);

				if (!floorState.getFluidState().isEmpty()) {
					break;
				}

				if (!floorState.getCollisionShape(world, floor).isEmpty()) {
					if (gapBlocks > 0 && gapBlocks <= availableBlocks) {
						double firstStandDistance = horizontalDistanceSquared(mobFeet.offset(direction), target.getBlockPos());
						double landingDistance = horizontalDistanceSquared(stand, target.getBlockPos());

						// A bridge must advance toward the target. This prevents a nearby side
						// ravine from consuming cobblestone when it does not improve the chase.
						if (firstStandDistance + 0.01D < currentTargetDistance
								&& landingDistance + 0.01D < currentTargetDistance) {
							int score = (int) Math.round(landingDistance * 20.0D)
									+ gapBlocks * 8
									+ directionRank * 3;
							BridgePlan candidate = new BridgePlan(direction, gapBlocks, stand.toImmutable(), score);

							if (bestPlan == null || candidate.score() < bestPlan.score()) {
								bestPlan = candidate;
							}
						}
					}

					break;
				}

				if (!floorState.isAir()) {
					break;
				}

				gapBlocks++;
			}
		}

		return bestPlan;
	}

	private boolean isReplaceableBridgeFloor(World world, BlockPos pos) {
		BlockState state = world.getBlockState(pos);
		return state.isAir();
	}

	private BlockPos findReusableAdjacentStep(BlockPos mobFeet) {
		if (this.target == null) {
			return null;
		}

		World world = this.mob.getWorld();
		double currentTargetDistance = horizontalDistanceSquared(mobFeet, this.target.getBlockPos());
		BlockPos bestStand = null;
		double bestScore = Double.MAX_VALUE;

		for (Direction direction : Direction.Type.HORIZONTAL) {
			BlockPos stepBlock = mobFeet.offset(direction);
			BlockPos stand = stepBlock.up();
			BlockState state = world.getBlockState(stepBlock);

			if (!state.isOf(Blocks.COBBLESTONE)
					|| isTargetColumn(stepBlock)
					|| !CrossedBreachPlanner.isOpenColumn(world, stand)
					|| !CrossedBreachPlanner.hasSafeRouteFloor(world, stand)
					|| !world.getOtherEntities(this.mob, new Box(stand)).isEmpty()) {
				continue;
			}

			double nextTargetDistance = horizontalDistanceSquared(stand, this.target.getBlockPos());

			if (nextTargetDistance > currentTargetDistance + 2.25D) {
				continue;
			}

			double score = nextTargetDistance + unsafeDropEdges(world, stand, stepBlock) * 2.0D;

			if (this.lastStableFeet != null) {
				score += horizontalDistanceSquared(this.lastStableFeet, stand) * 0.25D;
			}

			if (score < bestScore) {
				bestScore = score;
				bestStand = stand.toImmutable();
			}
		}

		return bestStand;
	}

	private BlockPos findReusableBridgeStand(BlockPos mobFeet) {
		if (this.target == null) {
			return null;
		}

		World world = this.mob.getWorld();
		double currentTargetDistance = horizontalDistanceSquared(mobFeet, this.target.getBlockPos());

		for (Direction direction : rankedDirections(mobFeet)) {
			BlockPos stand = mobFeet.offset(direction);
			BlockPos floor = stand.down();

			if (world.getBlockState(floor).isOf(Blocks.COBBLESTONE)
					&& CrossedBreachPlanner.isOpenColumn(world, stand)
					&& CrossedBreachPlanner.hasSafeRouteFloor(world, stand)
					&& horizontalDistanceSquared(stand, this.target.getBlockPos()) <= currentTargetDistance + 0.01D
					&& world.getOtherEntities(this.mob, new Box(stand)).isEmpty()) {
				return stand.toImmutable();
			}
		}

		return null;
	}

	private Direction[] rankedDirections(BlockPos mobFeet) {
		Direction[] directions = new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
		Direction activeAxis = this.staircaseAxis;

		if (activeAxis == null) {
			LivingEntity activeTarget = this.target != null ? this.target : this.mob.getTarget();
			activeAxis = activeTarget == null
					? this.mob.getHorizontalFacing()
					: computeAxis(mobFeet, activeTarget.getBlockPos());
		}

		LivingEntity activeTarget = this.target != null ? this.target : this.mob.getTarget();
		BlockPos activeTargetPos = activeTarget == null
				? mobFeet.offset(activeAxis, 8)
				: activeTarget.getBlockPos();

		Direction zig = this.stepCount % 2 == 0 ? activeAxis : activeAxis.getOpposite();
		Direction zag = zig.getOpposite();

		Arrays.sort(directions, (a, b) -> {
			int distanceCompare = Double.compare(
					horizontalDistanceSquared(mobFeet.offset(a), activeTargetPos),
					horizontalDistanceSquared(mobFeet.offset(b), activeTargetPos));

			if (distanceCompare != 0) {
				return distanceCompare;
			}

			return Integer.compare(directionTieBreak(a, zig, zag), directionTieBreak(b, zig, zag));
		});

		return directions;
	}

	private int directionTieBreak(Direction direction, Direction zig, Direction zag) {
		if (direction == zig) {
			return 0;
		}

		if (direction == zag) {
			return 3;
		}

		return 1;
	}

	private Direction computeStaircaseAxis() {
		return computeAxis(this.mob.getBlockPos(), this.target.getBlockPos());
	}

	private static Direction computeAxis(BlockPos mobPos, BlockPos targetPos) {
		int dx = targetPos.getX() - mobPos.getX();
		int dz = targetPos.getZ() - mobPos.getZ();

		if (Math.abs(dx) >= Math.abs(dz)) {
			return dx >= 0 ? Direction.EAST : Direction.WEST;
		}

		return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
	}

	private PlacementCandidate scorePlacementCandidate(World world, BlockPos mobFeet, BlockPos placePos, Direction direction, int rank) {
		if (!isInsidePlacementBounds(world, placePos) || isTargetColumn(placePos) || !isPlacementVolumeClear(world, placePos)) {
			return null;
		}

		BlockState state = world.getBlockState(placePos);

		if (!state.getFluidState().isEmpty()) {
			return null;
		}

		// Execution only permits air so the planning pass must use the same rule.
		// Otherwise tall grass/crops are selected, animated, and then guaranteed to
		// fail validation without ever making progress.
		if (!state.isAir()) {
			return null;
		}

		BlockPos stand = placePos.up();

		if (CrossedBreachPlanner.hasFluidColumn(world, placePos)
				|| CrossedBreachPlanner.hasFluidColumn(world, stand)
				|| !CrossedBreachPlanner.isOpenColumn(world, stand)
				|| !isCompactNextStand(stand)) {
			return null;
		}

		boolean finalHandoffBand = isInFinalHandoffBand();
		int score = finalHandoffBand ? rank : rank * 10;
		double currentTargetDistance = horizontalDistanceSquared(mobFeet, this.target.getBlockPos());
		double nextTargetDistance = horizontalDistanceSquared(stand, this.target.getBlockPos());
		score += (int) Math.round(nextTargetDistance * (finalHandoffBand ? 24.0D : 6.0D));

		if (finalHandoffBand) {
			score += isAdjacentToTargetColumn(stand) ? -80 : 80;
		}

		if (nextTargetDistance > currentTargetDistance) {
			score += finalHandoffBand ? 48 : 24;
		}

		if (this.lastStableFeet != null) {
			score += (int) Math.round(horizontalDistanceSquared(this.lastStableFeet, stand) * (finalHandoffBand ? 2.0D : 4.0D));
		}

		score += unsafeDropEdges(world, stand, placePos) * (finalHandoffBand ? 4 : 8);
		score += direction == (this.stepCount % 2 == 0 ? this.staircaseAxis : this.staircaseAxis.getOpposite()) ? 0 : finalHandoffBand ? 2 : 6;
		return new PlacementCandidate(placePos.toImmutable(), stand.toImmutable(), direction, score);
	}

	private boolean isBuildFootingSafe(World world, BlockPos mobFeet) {
		if (CrossedBreachPlanner.hasFluidColumn(world, mobFeet) || !CrossedBreachPlanner.hasSafeRouteFloor(world, mobFeet)) {
			return false;
		}

		return this.stepCount <= 0
				|| this.lastStableFeet == null
				|| mobFeet.equals(this.lastStableFeet)
						&& isNearBlockCenter(this.lastStableFeet, STABLE_FOOTING_REACH_HORIZONTAL);
	}

	private boolean isCompactNextStand(BlockPos stand) {
		return this.stepCount <= 0
				|| this.lastStableFeet == null
				|| horizontalDistanceSquared(this.lastStableFeet, stand) <= 2.25D;
	}

	private boolean isInsidePlacementBounds(World world, BlockPos placePos) {
		return (!(world instanceof ServerWorld serverWorld) || serverWorld.isChunkLoaded(new ChunkPos(placePos).toLong()))
				&& world.getWorldBorder().contains(placePos)
				&& placePos.getY() > world.getBottomY()
				&& placePos.getY() < world.getTopY() - 2;
	}

	private boolean isPlacementCandidateStillValid(World world, PlacementCandidate placement) {
		BlockPos placePos = placement.pos();
		BlockPos stand = placement.standPos();
		BlockState state = world.getBlockState(placePos);

		return isInsidePlacementBounds(world, placePos)
				&& !isTargetColumn(placePos)
				&& state.isAir()
				&& isPlacementVolumeClear(world, placePos)
				&& !CrossedBreachPlanner.hasFluidColumn(world, stand)
				&& CrossedBreachPlanner.isOpenColumn(world, stand)
				&& isCompactNextStand(stand);
	}

	private boolean isPlacementVolumeClear(World world, BlockPos placePos) {
		return world.getOtherEntities(this.mob, new Box(placePos)).isEmpty();
	}

	private boolean hasTargetColumnChanged() {
		if (this.target == null || this.pendingTargetColumn == null) {
			return false;
		}

		BlockPos current = this.target.getBlockPos();
		return current.getY() != this.pendingTargetColumn.getY()
				|| horizontalDistanceSquared(current, this.pendingTargetColumn) > 1.0D;
	}

	private boolean isTargetColumn(BlockPos placePos) {
		if (this.target == null) {
			return false;
		}

		BlockPos targetPos = this.target.getBlockPos();
		return placePos.getX() == targetPos.getX() && placePos.getZ() == targetPos.getZ();
	}

	private boolean isAdjacentToTargetColumn(BlockPos pos) {
		if (this.target == null) {
			return false;
		}

		return horizontalDistanceSquared(pos, this.target.getBlockPos()) <= 1.0D;
	}

	private boolean isPlacedBlockStillSolid(World world, BlockPos pos) {
		BlockState state = world.getBlockState(pos);
		return state.getFluidState().isEmpty() && !state.getCollisionShape(world, pos).isEmpty();
	}

	private boolean isReadyForMeleeHandoff(LivingEntity target) {
		return target != null
				&& target.getY() - this.mob.getY() <= MELEE_HANDOFF_MAX_VERTICAL_DIFFERENCE
				&& this.mob.isInAttackRange(target)
				&& this.mob.getVisibilityCache().canSee(target);
	}

	private boolean isBuilderStillNeeded(LivingEntity target, double maxHorizontalDistanceSquared) {
		return isValidBuildTarget(target)
				&& horizontalDistanceSquared(this.mob.getBlockPos(), target.getBlockPos()) <= maxHorizontalDistanceSquared
				&& isTargetMeaningfullyAbove(target)
				&& !isReadyForMeleeHandoff(target);
	}

	private boolean isPossibleGapBridgeTarget(LivingEntity target) {
		return isValidBuildTarget(target)
				&& Math.abs(target.getY() - this.mob.getY()) <= GAP_BRIDGE_VERTICAL_TOLERANCE
				&& horizontalDistanceSquared(this.mob.getBlockPos(), target.getBlockPos()) <= GAP_BRIDGE_HORIZONTAL_DISTANCE_SQUARED
				&& !isReadyForMeleeHandoff(target);
	}

	private boolean canReachTargetNormally(LivingEntity target) {
		World world = this.mob.getWorld();

		if (target != this.pathCheckTarget) {
			this.pathCheckTarget = target;
			this.nextPathCheckTime = 0L;
			this.lastPathReachedTarget = false;
		}

		if (world.getTime() < this.nextPathCheckTime) {
			return this.lastPathReachedTarget;
		}

		this.nextPathCheckTime = world.getTime() + PATH_RECHECK_TICKS;
		Path path = this.mob.getNavigation().findPathTo(target, 1);
		this.lastPathReachedTarget = CrossedNavigationHelper.isPathUsableForMelee(this.mob, path, target)
				// Sample the melee-adjacent ring as well as nearby terrain. Starting at
				// radius two could never satisfy isUsableNormalApproach's melee handoff
				// range, which made a valid side approach look unavailable.
				|| CrossedNavigationHelper.findBestReachableApproachPath(this.mob, target.getBlockPos(), 1, 4)
						.map(approach -> isUsableNormalApproach(approach.targetPos(), target))
						.orElse(false);
		return this.lastPathReachedTarget;
	}

	private boolean isUsableNormalApproach(BlockPos approach, LivingEntity target) {
		BlockPos targetPos = target.getBlockPos();
		return Math.abs(approach.getY() - targetPos.getY()) <= 1
				&& horizontalDistanceSquared(approach, targetPos) <= 2.25D;
	}

	private boolean isBuildNeedConfirmed(LivingEntity target) {
		double distanceSquared = this.mob.squaredDistanceTo(target);
		int mobY = this.mob.getBlockY();

		if (target != this.buildProbeTarget || this.lastBuildProbeDistanceSquared < 0.0D) {
			this.buildProbeTarget = target;
			this.lastBuildProbeDistanceSquared = distanceSquared;
			this.lastBuildProbeY = mobY;
			this.buildProbeBlockedTicks = 0;
			return false;
		}

		boolean madeProgress = mobY > this.lastBuildProbeY
				|| distanceSquared < this.lastBuildProbeDistanceSquared - BUILD_PROBE_PROGRESS_DELTA_SQUARED;

		if (madeProgress) {
			this.buildProbeBlockedTicks = 0;
		} else {
			this.buildProbeBlockedTicks++;
		}

		this.lastBuildProbeDistanceSquared = distanceSquared;
		this.lastBuildProbeY = mobY;
		int requiredTicks = this.mob.horizontalCollision || this.mob.getNavigation().isIdle()
				? IDLE_BUILD_NEED_CONFIRM_TICKS
				: BUILD_NEED_CONFIRM_TICKS;
		return this.buildProbeBlockedTicks >= requiredTicks;
	}

	private boolean isInFinalHandoffBand() {
		return this.target != null
				&& !isReadyForMeleeHandoff(this.target)
				&& isTargetMeaningfullyAbove(this.target)
				&& !isTargetAboveBuildThreshold(this.target);
	}

	private boolean isTargetAboveBuildThreshold(LivingEntity target) {
		return target.getY() - this.mob.getY() > BUILD_VERTICAL_THRESHOLD;
	}

	private boolean isTargetMeaningfullyAbove(LivingEntity target) {
		return target.getY() - this.mob.getY() > CONTINUE_VERTICAL_THRESHOLD;
	}

	private static boolean isValidBuildTarget(LivingEntity target) {
		return target instanceof PlayerEntity player && target.isAlive() && !target.isRemoved() && !player.isSpectator() && !player.isCreative();
	}

	private BlockPos findRecoverableStableFeet(World world, BlockPos mobFeet) {
		if (this.lastStableFeet == null || this.currentStandTarget == null || this.target == null) {
			return null;
		}

		if (mobFeet.equals(this.currentStandTarget)
				|| mobFeet.getY() != this.currentStandTarget.getY()
				|| horizontalDistanceSquared(mobFeet, this.currentStandTarget) > 2.25D
				|| !isCompactNextStand(mobFeet)
				|| !isNearBlockCenter(mobFeet, STABLE_FOOTING_REACH_HORIZONTAL)
				|| CrossedBreachPlanner.hasFluidColumn(world, mobFeet)
				|| !CrossedBreachPlanner.hasSafeRouteFloor(world, mobFeet)) {
			return null;
		}

		double previousTargetDistance = horizontalDistanceSquared(this.lastStableFeet, this.target.getBlockPos());
		double recoveredTargetDistance = horizontalDistanceSquared(mobFeet, this.target.getBlockPos());

		if (recoveredTargetDistance > previousTargetDistance + 0.01D) {
			return null;
		}

		return mobFeet.toImmutable();
	}

	private void completeClimb(BlockPos stableFeet) {
		this.stepCount++;
		this.lastStableFeet = stableFeet.toImmutable();
		this.lastPlacedBlock = null;
		this.currentStandTarget = null;
		this.phase = Phase.BUILDING;
		this.buildTicks = 0;
		this.consecutiveBlockedSteps = 0;
		this.mob.clearBuildUpDelay();
		invalidateNormalPathCheck();
		this.nextGapBridgeCheckTime = 0L;
	}

	private void steerTowardStandTarget() {
		if (this.currentStandTarget == null) {
			return;
		}

		this.mob.getMoveControl().moveTo(
				this.currentStandTarget.getX() + 0.5D,
				this.currentStandTarget.getY(),
				this.currentStandTarget.getZ() + 0.5D,
				NAV_SPEED);

		if (this.currentStandTarget.getY() > this.mob.getBlockY()
				&& horizontalDistanceSquaredToCenter(this.currentStandTarget) <= CLIMB_JUMP_HORIZONTAL_DISTANCE_SQUARED) {
			this.mob.getJumpControl().setActive();
		}
	}

	private boolean isAtStandTarget(BlockPos stand) {
		return this.mob.getBlockPos().equals(stand) && isNearBlockCenter(stand, STAND_REACH_HORIZONTAL);
	}

	private boolean isNearBlockCenter(BlockPos pos, double horizontalReach) {
		double targetX = pos.getX() + 0.5D;
		double targetZ = pos.getZ() + 0.5D;
		return Math.abs(this.mob.getX() - targetX) <= horizontalReach
				&& Math.abs(this.mob.getZ() - targetZ) <= horizontalReach;
	}

	private double horizontalDistanceSquaredToCenter(BlockPos pos) {
		double dx = this.mob.getX() - (pos.getX() + 0.5D);
		double dz = this.mob.getZ() - (pos.getZ() + 0.5D);
		return dx * dx + dz * dz;
	}

	private int unsafeDropEdges(World world, BlockPos stand, BlockPos plannedBlock) {
		int unsafe = 0;

		for (Direction direction : Direction.Type.HORIZONTAL) {
			BlockPos floor = stand.offset(direction).down();

			if (!floor.equals(plannedBlock) && !hasSolidWithin(world, floor, 2)) {
				unsafe++;
			}
		}

		return unsafe;
	}

	private boolean hasSolidWithin(World world, BlockPos start, int depth) {
		for (int dy = 0; dy <= depth; dy++) {
			BlockPos pos = start.down(dy);

			if (!isInsidePlacementBounds(world, pos)) {
				return false;
			}

			BlockState state = world.getBlockState(pos);

			if (!state.getFluidState().isEmpty()) {
				return false;
			}

			if (!state.getCollisionShape(world, pos).isEmpty()) {
				return true;
			}
		}

		return false;
	}

	private void failBuildStep(World world, String reason) {
		this.consecutiveBlockedSteps++;
		int failedAttempts = this.consecutiveBlockedSteps;
		boolean exhausted = this.consecutiveBlockedSteps >= MAX_CONSECUTIVE_BLOCKED_STEPS;
		this.nextAttemptTime = world.getTime() + (exhausted ? EXHAUSTED_ATTEMPT_COOLDOWN_TICKS : FAILED_ATTEMPT_COOLDOWN_TICKS);

		if (exhausted) {
			this.mob.delayBuildUpUntil(this.nextAttemptTime);
			this.consecutiveBlockedSteps = 0;
		}

		debug("%s (attempts %s/%s%s)", reason, failedAttempts, MAX_CONSECUTIVE_BLOCKED_STEPS, exhausted ? ", cooling down" : "");
		this.stop();
	}

	private void resetBuildFailures() {
		this.consecutiveBlockedSteps = 0;
		this.mob.clearBuildUpDelay();
		this.buildProbeTarget = null;
		this.lastBuildProbeDistanceSquared = -1.0D;
		this.buildProbeBlockedTicks = 0;
	}

	private void invalidateNormalPathCheck() {
		this.nextPathCheckTime = 0L;
		this.lastPathReachedTarget = false;
	}

	private static double horizontalDistanceSquared(BlockPos a, BlockPos b) {
		double dx = a.getX() - b.getX();
		double dz = a.getZ() - b.getZ();
		return dx * dx + dz * dz;
	}

	private void debugDecision(String format, Object... args) {
		if (!PressureSettings.isDebugLoggingEnabled()) {
			return;
		}

		String decision = String.format(java.util.Locale.ROOT, format, args);
		long now = this.mob.getWorld().getTime();

		if (now < this.nextDecisionDebugTime) {
			return;
		}

		this.nextDecisionDebugTime = now + 40L;
		debug("decision: %s", decision);
	}

	private void debug(String format, Object... args) {
		if (PressureSettings.isDebugLoggingEnabled()) {
			CrossedNomad.LOGGER.info(
					"[BuildUpDebug] mob={} id={} pos={} target={} :: {}",
					this.mob.getType().getUntranslatedName(),
					this.mob.getId(),
					this.mob.getBlockPos().toShortString(),
					this.mob.getTarget() == null ? "none" : this.mob.getTarget().getBlockPos().toShortString(),
					String.format(java.util.Locale.ROOT, format, args));
		}
	}

	private record PlacementCandidate(BlockPos pos, BlockPos standPos, Direction direction, int score) {
	}

	private record BridgePlan(Direction direction, int gapBlocks, BlockPos landing, int score) {
	}
}
