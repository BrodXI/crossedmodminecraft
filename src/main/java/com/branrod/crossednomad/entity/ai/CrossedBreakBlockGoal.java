package com.branrod.crossednomad.entity.ai;

import java.util.EnumSet;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.cohesion.CrewCohesionManager;
import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedBreachPlanner.BreachJob;
import com.branrod.crossednomad.entity.ai.CrossedBreachPlanner.BreachJobType;
import com.branrod.crossednomad.entity.ai.CrossedBreachPlanner.BreachObjective;
import com.branrod.crossednomad.pressure.DisturbanceManager;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import com.branrod.crossednomad.util.CrossedBreachCoordinator;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;

public class CrossedBreakBlockGoal extends Goal {
	private static final int BLOCK_BREAK_WORLD_EVENT = 2001;
	private static final int FAILED_ATTEMPT_COOLDOWN_TICKS = 14;
	private static final int FOLLOW_UP_WINDOW_TICKS = 80;
	private static final int JOB_TIMEOUT_GRACE_TICKS = 40;
	private static final int CHASE_RECHECK_TICKS = 6;
	private static final int PATH_RECHECK_TICKS = 14;
	private static final double MELEE_REACH_DISTANCE_SQUARED = 4.0D;
	private static final double CLOSE_BLOCKED_TARGET_DISTANCE_SQUARED = 25.0D;
	private static final double CLOSE_VERTICAL_TARGET_HORIZONTAL_DISTANCE_SQUARED = 16.0D;
	private static final double BUILDER_DEFER_HORIZONTAL_DISTANCE_SQUARED = 36.0D;
	private static final double UNREACHABLE_VERTICAL_DIFFERENCE = 1.85D;
	private static final double BUILDER_DEFER_VERTICAL_DIFFERENCE = 0.5D;
	private static final double MELEE_HANDOFF_MAX_VERTICAL_DIFFERENCE = 1.25D;
	private static final double MAX_BREAK_DISTANCE_SQUARED = 12.25D;
	private static final double MAX_BREAK_TARGET_DISTANCE_SQUARED = 1024.0D;
	private static final double MAX_OBJECTIVE_DRIFT_SQUARED = 16.0D;
	private static final double STUCK_MOVEMENT_EPSILON_SQUARED = 0.0025D;

	private final AbstractCrossedEntity mob;
	private BreachJob currentJob;
	private LivingEntity breakTarget;
	private BlockPos breakObjectivePos;
	private BlockPos followUpBlock;
	private BlockPos followUpObjectivePos;
	private long followUpUntil;
	private long jobExpiresAt;
	private int breakTicks;
	private int requiredTicks;
	private int lastProgress = -1;
	private boolean hasLastPosition;
	private double lastX;
	private double lastZ;
	private long blockedSinceTime = -1L;
	private long nextAttemptTime;
	private long nextReachableCheckTime;
	private boolean lastReachableNormally;
	private double lastObjectiveDistanceSquared = -1.0D;
	private int notClosingTicks;
	private BlockPos progressObjectivePos;
	private int consecutiveBreaks;
	private long nextDecisionDebugTime;

	public CrossedBreakBlockGoal(AbstractCrossedEntity mob) {
		this.mob = mob;
		this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
	}

	@Override
	public boolean canStart() {
		World world = this.mob.getWorld();
		BreachObjective objective = getBreachObjective();

		if (world.isClient()
				|| world.getTime() < this.nextAttemptTime
				|| !PressureSettings.isBlockBreakingEnabled()
				|| !PressureSettings.isBreachPlannerEnabled()
				|| !world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)
				|| objective == null
				|| isObjectiveTooFar(objective.pos())) {
			return false;
		}

		LivingEntity target = objective.target();
		boolean canSeeTarget = target != null && this.mob.getVisibilityCache().canSee(target);
		boolean urgentBreak = target != null && shouldUseUrgentBreaking(target, canSeeTarget);
		boolean followUp = hasActiveFollowUp(world, objective.pos());
		boolean immediateBlocker = hasImmediateUsefulBlocker(objective.pos());

		if (target != null && isReadyForMeleeHandoff(target)) {
			clearFollowUp();
			resetBlockedTracking();
			resetObjectiveProgress();
			debugDecision("melee handoff is already usable");
			return false;
		}

		// If this mob can still build to a towered player and vanilla melee cannot take over, defer to the
		// build goal registered in the same slot. Without this, route-blocker and
		// support-fallback jobs would break the pillar's side/base — useless for non-gravity blocks like
		// dirt/wood and a waste of the slot that starves the build goal. Non-builders fall through to
		// the normal break logic (support collapse still works for sand/gravel pillars).
		if (shouldDeferToBuilder(target)) {
			debugDecision("deferred to builder for elevated target");
			return false;
		}

		if (!followUp && !immediateBlocker && canReachNormally(objective, canSeeTarget, urgentBreak)) {
			debugDecision("normal chase path remains usable");
			resetBlockedTracking();
			resetObjectiveProgress();
			return false;
		}

		boolean notClosingDistance = updateObjectiveProgress(objective.pos());
		boolean pathBlocked = followUp || immediateBlocker || isPathBlocked(objective, canSeeTarget, urgentBreak, notClosingDistance);
		int blockedTicks = followUp ? Integer.MAX_VALUE : updateBlockedTicks(pathBlocked, immediateBlocker || shouldIgnoreSmallMovement(canSeeTarget, urgentBreak));
		int warmupTicks = getEffectiveWarmupTicks(urgentBreak, immediateBlocker);

		if (!pathBlocked || blockedTicks < warmupTicks) {
			debugDecision("waiting for useful blocker (blocked=%s, ticks=%s/%s, immediate=%s, visible=%s)",
					pathBlocked, blockedTicks, warmupTicks, immediateBlocker, canSeeTarget);
			return false;
		}

		if (!urgentBreak && !followUp && !immediateBlocker && this.mob.getRandom().nextFloat() > this.mob.getEffectiveBlockBreakAttemptChance()) {
			this.nextAttemptTime = world.getTime() + FAILED_ATTEMPT_COOLDOWN_TICKS;
			debugDecision("skipped optional breach attempt; short retry cooldown");
			return false;
		}

		this.currentJob = CrossedBreachPlanner.findJob(
				this.mob,
				objective,
				canSeeTarget,
				urgentBreak || immediateBlocker,
				followUp ? this.followUpBlock : null).orElse(null);

		if (this.currentJob == null) {
			clearFollowUp();
			this.nextAttemptTime = world.getTime() + FAILED_ATTEMPT_COOLDOWN_TICKS;
			CrewCohesionManager.reportPathFailure(this.mob);
			debugDecision("planner found no useful, protected-safe breach job");
			return false;
		}

		this.breakObjectivePos = objective.pos();
		this.requiredTicks = this.currentJob.type() == BreachJobType.OPEN_ENTRY ? 0 : this.mob.getEffectiveBlockBreakTicks(this.currentJob.tier());

		if (this.requiredTicks == Integer.MAX_VALUE) {
			this.currentJob = null;
			clearFollowUp();
			this.nextAttemptTime = world.getTime() + PressureSettings.getBreachRecoveryTicks();
			debugDecision("selected block is not breakable at current settings");
			return false;
		}

		debug("selected {} job at {} ({}) because {} scored {} as {}",
				this.currentJob.type(),
				this.currentJob.blockPos(),
				describeBlock(world.getBlockState(this.currentJob.blockPos())),
				this.currentJob.reason(),
				this.currentJob.score(),
				this.currentJob.tier());
		return true;
	}

	@Override
	public boolean shouldContinue() {
		World world = this.mob.getWorld();
		BreachObjective objective = getBreachObjective();

		if (objective == null
				|| this.currentJob == null
				|| this.breakObjectivePos == null
				|| world.getTime() > this.jobExpiresAt
				|| !PressureSettings.isBlockBreakingEnabled()
				|| !PressureSettings.isBreachPlannerEnabled()
				|| !world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)
				|| isObjectiveTooFar(objective.pos())
				|| objective.pos().getSquaredDistance(this.breakObjectivePos) > MAX_OBJECTIVE_DRIFT_SQUARED
				|| isTooFarFromBreakBlock(this.currentJob.blockPos())) {
			return false;
		}

		if (this.currentJob.type() == BreachJobType.OPEN_ENTRY) {
			return false;
		}

		LivingEntity target = objective.target();

		if (this.breakTarget != null && target != this.breakTarget) {
			return false;
		}

		if (!CrossedBreachPlanner.isJobStillValid(this.mob, this.currentJob)) {
			return false;
		}

		return target == null || !isTargetReachableForMelee(target, this.mob.getVisibilityCache().canSee(target));
	}

	@Override
	public boolean shouldRunEveryTick() {
		return true;
	}

	@Override
	public void start() {
		this.breakTarget = this.mob.getTarget();
		this.breakTicks = 0;
		this.lastProgress = -1;
		this.jobExpiresAt = this.mob.getWorld().getTime()
				+ Math.max(this.currentJob.timeoutTicks(), (long) this.requiredTicks + JOB_TIMEOUT_GRACE_TICKS);

		if (this.currentJob.type() == BreachJobType.OPEN_ENTRY) {
			if (CrossedBreachPlanner.tryOpenEntry(this.mob, this.currentJob.blockPos())) {
				debug("opened entry at {} because {}", this.currentJob.blockPos(), this.currentJob.reason());
			}
			this.nextAttemptTime = this.mob.getWorld().getTime() + FAILED_ATTEMPT_COOLDOWN_TICKS;
			clearFollowUp();
			return;
		}

		setBlockProgress(0);
		CrossedBreachCoordinator.claim(this.mob, this.currentJob.blockPos(), this.breakObjectivePos, this.currentJob.type().name());
		this.mob.getNavigation().stop();
		debug("started {} at {} because {}", this.currentJob.type(), this.currentJob.blockPos(), this.currentJob.reason());
	}

	@Override
	public void stop() {
		if (this.currentJob != null) {
			this.nextAttemptTime = Math.max(
					this.nextAttemptTime,
					this.mob.getWorld().getTime() + FAILED_ATTEMPT_COOLDOWN_TICKS);
		}

		setBlockProgress(-1);
		this.breakTarget = null;
		this.breakObjectivePos = null;
		this.currentJob = null;
		this.breakTicks = 0;
		this.requiredTicks = 0;
		this.lastProgress = -1;
		this.jobExpiresAt = 0L;
		CrossedBreachCoordinator.release(this.mob);
		resetBlockedTracking();
		resetObjectiveProgress();
	}

	@Override
	public void tick() {
		if (this.currentJob == null || this.currentJob.type() == BreachJobType.OPEN_ENTRY) {
			return;
		}

		World world = this.mob.getWorld();
		BlockPos targetBlock = this.currentJob.blockPos();
		BlockState state = world.getBlockState(targetBlock);

		if (shouldInterruptForChase()) {
			debug("interrupted {} at {} because normal chase became possible", this.currentJob.type(), targetBlock);
			clearFollowUp();
			this.nextAttemptTime = world.getTime() + FAILED_ATTEMPT_COOLDOWN_TICKS;
			this.stop();
			return;
		}

		if (!CrossedBreachPlanner.isJobStillValid(this.mob, this.currentJob)
				|| CrossedBlockBreakHelper.getBreakTier(world, targetBlock, this.mob.canBreakMediumBlocks()) == BreakTier.NONE
				|| isTooFarFromBreakBlock(targetBlock)) {
			this.stop();
			return;
		}

		this.mob.getNavigation().stop();
		CrossedBreachCoordinator.claim(this.mob, targetBlock, this.breakObjectivePos, this.currentJob.type().name());
		this.mob.getLookControl().lookAt(
				targetBlock.getX() + 0.5D,
				targetBlock.getY() + 0.5D,
				targetBlock.getZ() + 0.5D,
				30.0F,
				30.0F);

		this.breakTicks++;

		if (this.breakTicks % 10 == 0) {
			this.breakTicks += Math.min(2, Math.max(0, CrossedBreachCoordinator.countNearbyBreakers(world, targetBlock, 2) - 1));
		}

		if (this.breakTicks % 15 == 0) {
			this.mob.swingHand(Hand.MAIN_HAND);
		}

		setBlockProgress(Math.min(9, (int) ((this.breakTicks / (float) this.requiredTicks) * 10.0F)));

		if (this.breakTicks >= this.requiredTicks && world instanceof ServerWorld serverWorld) {
			BlockPos followUp = this.currentJob.followUpBlockPos();
			BlockPos objectivePos = this.breakObjectivePos;
			boolean broken = world.breakBlock(targetBlock, false, this.mob, 512);

			if (broken) {
				serverWorld.syncWorldEvent(null, BLOCK_BREAK_WORLD_EVENT, targetBlock, Block.getRawIdFromState(state));
				DisturbanceManager.recordCrossedBlockBreak(serverWorld, targetBlock, state);
				this.consecutiveBreaks++;

				if (this.consecutiveBreaks >= PressureSettings.getMaxConsecutiveBreachBlocks()) {
					clearFollowUp();
					this.nextAttemptTime = world.getTime() + PressureSettings.getBreachRecoveryTicks();
					this.consecutiveBreaks = 0;
				} else {
					scheduleFollowUpIfNeeded(followUp, objectivePos, world);
					this.nextAttemptTime = world.getTime() + FAILED_ATTEMPT_COOLDOWN_TICKS;
				}

				debug("completed {} at {} ({}) because {}", this.currentJob.type(), targetBlock, describeBlock(state), this.currentJob.reason());
			} else {
				clearFollowUp();
				this.nextAttemptTime = world.getTime() + PressureSettings.getBreachRecoveryTicks();
			}
			this.stop();
		}
	}

	private BreachObjective getBreachObjective() {
		LivingEntity target = this.mob.getTarget();

		if (isValidLivingBreakTarget(target)) {
			return new BreachObjective(target, target.getBlockPos());
		}

		BlockPos goalPos = this.mob.getActiveBreachGoalPos();

		if (goalPos == null) {
			return null;
		}

		return new BreachObjective(null, goalPos.toImmutable());
	}

	private boolean isValidLivingBreakTarget(LivingEntity target) {
		if (target == null || !target.isAlive() || target.isRemoved()) {
			return false;
		}

		return !(target instanceof PlayerEntity player) || (!player.isSpectator() && !player.isCreative());
	}

	private boolean isPathBlocked(BreachObjective objective, boolean canSeeTarget, boolean urgentBreak, boolean notClosingDistance) {
		return this.mob.horizontalCollision
				|| urgentBreak
				|| notClosingDistance
				|| (this.mob.getNavigation().isIdle() && (!canSeeTarget || this.mob.squaredDistanceTo(
						objective.pos().getX() + 0.5D,
						objective.pos().getY(),
						objective.pos().getZ() + 0.5D) > 9.0D));
	}

	private boolean canReachNormally(BreachObjective objective, boolean canSeeTarget, boolean urgentBreak) {
		if (urgentBreak) {
			return false;
		}

		LivingEntity target = objective.target();

		if (target != null && isTargetReachableForMelee(target, canSeeTarget)) {
			return true;
		}

		World world = this.mob.getWorld();

		if (world.getTime() < this.nextReachableCheckTime) {
			return this.lastReachableNormally;
		}

		this.nextReachableCheckTime = world.getTime() + PATH_RECHECK_TICKS;
		Path path = target != null ? this.mob.getNavigation().findPathTo(target, 1) : this.mob.getNavigation().findPathTo(objective.pos(), 0);
		boolean usablePath = target != null
				? CrossedNavigationHelper.isPathUsableForMelee(this.mob, path, target)
				: path != null && path.reachesTarget();
		boolean directObstacle = hasImmediateClosedObstacleToward(objective.pos());

		// A door or fence beside the mob is not evidence that the selected path is
		// blocked. Only defer a reachable path when the mob is actually colliding
		// with a closed obstacle in the direction of the objective.
		this.lastReachableNormally = usablePath && !(directObstacle && this.mob.horizontalCollision);
		return this.lastReachableNormally;
	}

	private boolean hasImmediateClosedObstacleToward(BlockPos objectivePos) {
		BlockPos feet = this.mob.getBlockPos();
		BlockPos pos = feet.offset(DirectionEntry.primaryToward(this.mob, objectivePos));
		BlockState state = this.mob.getWorld().getBlockState(pos);
		BlockState headState = this.mob.getWorld().getBlockState(pos.up());
		return isClosedObstacle(state) || isClosedObstacle(headState);
	}

	private boolean shouldInterruptForChase() {
		if (this.breakTarget == null || this.breakTicks % CHASE_RECHECK_TICKS != 0) {
			return false;
		}

		if (!isValidLivingBreakTarget(this.breakTarget)) {
			return true;
		}

		if (!this.mob.getVisibilityCache().canSee(this.breakTarget) || isTargetAboveMeleeReach(this.breakTarget)) {
			return false;
		}

		if (this.breakObjectivePos != null && hasImmediateUsefulBlocker(this.breakObjectivePos)) {
			return false;
		}

		if (this.mob.squaredDistanceTo(this.breakTarget) <= MELEE_REACH_DISTANCE_SQUARED) {
			return true;
		}

		Path path = this.mob.getNavigation().findPathTo(this.breakTarget, 1);
		return CrossedNavigationHelper.isPathUsableForMelee(this.mob, path, this.breakTarget)
				&& !(this.mob.horizontalCollision && hasImmediateClosedObstacleToward(this.breakTarget.getBlockPos()));
	}

	private void scheduleFollowUpIfNeeded(BlockPos followUp, BlockPos objectivePos, World world) {
		if (followUp == null || objectivePos == null) {
			clearFollowUp();
			return;
		}

		if (CrossedBreachPlanner.findFollowUpJob(this.mob, followUp, objectivePos).isPresent()) {
			this.followUpBlock = followUp.toImmutable();
			this.followUpObjectivePos = objectivePos.toImmutable();
			this.followUpUntil = world.getTime() + FOLLOW_UP_WINDOW_TICKS;
		} else {
			clearFollowUp();
		}
	}

	private boolean hasActiveFollowUp(World world, BlockPos currentObjectivePos) {
		if (this.followUpBlock == null || this.followUpObjectivePos == null || world.getTime() > this.followUpUntil) {
			clearFollowUp();
			return false;
		}

		if (currentObjectivePos == null
				|| currentObjectivePos.getSquaredDistance(this.followUpObjectivePos) > MAX_OBJECTIVE_DRIFT_SQUARED) {
			debug("cleared stale follow-up at {} because objective moved from {} to {}",
					this.followUpBlock, this.followUpObjectivePos, currentObjectivePos);
			clearFollowUp();
			return false;
		}

		return CrossedBreachPlanner.findFollowUpJob(this.mob, this.followUpBlock, this.followUpObjectivePos).isPresent();
	}

	private void clearFollowUp() {
		this.followUpBlock = null;
		this.followUpObjectivePos = null;
		this.followUpUntil = -1L;
	}

	private boolean updateObjectiveProgress(BlockPos objectivePos) {
		if (this.progressObjectivePos == null || this.progressObjectivePos.getSquaredDistance(objectivePos) > 4.0D) {
			this.progressObjectivePos = objectivePos.toImmutable();
			this.lastObjectiveDistanceSquared = -1.0D;
			this.notClosingTicks = 0;
		}

		double distanceSquared = this.mob.squaredDistanceTo(
				objectivePos.getX() + 0.5D,
				objectivePos.getY(),
				objectivePos.getZ() + 0.5D);

		if (this.lastObjectiveDistanceSquared < 0.0D || distanceSquared < this.lastObjectiveDistanceSquared - 0.75D) {
			this.notClosingTicks = 0;
		} else {
			this.notClosingTicks++;
		}

		this.lastObjectiveDistanceSquared = distanceSquared;
		return this.notClosingTicks >= 45;
	}

	private void resetObjectiveProgress() {
		this.progressObjectivePos = null;
		this.lastObjectiveDistanceSquared = -1.0D;
		this.notClosingTicks = 0;
	}

	private int updateBlockedTicks(boolean pathIsBlocked, boolean ignoreSmallMovement) {
		if (!pathIsBlocked) {
			resetBlockedTracking();
			return 0;
		}

		long time = this.mob.getWorld().getTime();

		if (!this.hasLastPosition) {
			this.hasLastPosition = true;
			this.lastX = this.mob.getX();
			this.lastZ = this.mob.getZ();
			this.blockedSinceTime = time;
			return 0;
		}

		double deltaX = this.mob.getX() - this.lastX;
		double deltaZ = this.mob.getZ() - this.lastZ;
		this.lastX = this.mob.getX();
		this.lastZ = this.mob.getZ();

		if (!ignoreSmallMovement && deltaX * deltaX + deltaZ * deltaZ > STUCK_MOVEMENT_EPSILON_SQUARED) {
			this.blockedSinceTime = time;
			return 0;
		}

		if (this.blockedSinceTime < 0L) {
			this.blockedSinceTime = time;
		}

		return (int) Math.min(Integer.MAX_VALUE, time - this.blockedSinceTime);
	}

	private void resetBlockedTracking() {
		this.hasLastPosition = false;
		this.blockedSinceTime = -1L;
	}

	private boolean shouldIgnoreSmallMovement(boolean canSeeTarget, boolean urgentBreak) {
		return this.mob.getNavigation().isIdle() && (!canSeeTarget || urgentBreak);
	}

	private int getEffectiveWarmupTicks(boolean urgentBreak, boolean immediateBlocker) {
		int warmupTicks = this.mob.getEffectiveBlockBreakWarmupTicks(urgentBreak);

		if (immediateBlocker) {
			warmupTicks = Math.min(warmupTicks, Math.max(6, this.mob.getEffectiveBlockBreakWarmupTicks(true)));
		}

		return warmupTicks;
	}

	private boolean hasImmediateUsefulBlocker(BlockPos objectivePos) {
		World world = this.mob.getWorld();
		BlockPos feet = this.mob.getBlockPos();

		BlockPos front = feet.offset(DirectionEntry.primaryToward(this.mob, objectivePos));
		return isUsefulImmediateBlocker(world, front) || isUsefulImmediateBlocker(world, front.up());
	}

	private boolean isUsefulImmediateBlocker(World world, BlockPos pos) {
		if (world instanceof ServerWorld serverWorld && !serverWorld.isChunkLoaded(new ChunkPos(pos).toLong())) {
			return false;
		}

		BlockState state = world.getBlockState(pos);

		if (state.isAir() || state.getFluidState().isEmpty() == false || CrossedBreachPlanner.isOpenEntrance(state)) {
			return false;
		}

		if (CrossedBlockBreakHelper.getBreakTier(world, pos, this.mob.canBreakMediumBlocks()) == BreakTier.NONE) {
			return false;
		}

		return isClosedObstacle(state)
				|| CrossedBlockBreakHelper.isGlassLike(state)
				|| CrossedBlockBreakHelper.getBreakTier(world, pos, this.mob.canBreakMediumBlocks()) == BreakTier.WEAK
				|| this.mob.canBreakMediumBlocks();
	}

	private boolean shouldUseUrgentBreaking(LivingEntity target, boolean canSeeTarget) {
		return isTargetAboveMeleeReach(target)
				|| (!canSeeTarget && this.mob.squaredDistanceTo(target) <= CLOSE_BLOCKED_TARGET_DISTANCE_SQUARED);
	}

	private boolean isTargetReachableForMelee(LivingEntity target, boolean canSeeTarget) {
		return canSeeTarget
				&& !isTargetAboveMeleeReach(target)
				&& this.mob.squaredDistanceTo(target) <= MELEE_REACH_DISTANCE_SQUARED;
	}

	private boolean isTargetAboveMeleeReach(LivingEntity target) {
		return target.getY() - this.mob.getY() > UNREACHABLE_VERTICAL_DIFFERENCE
				&& horizontalSquaredDistanceTo(target) <= CLOSE_VERTICAL_TARGET_HORIZONTAL_DISTANCE_SQUARED;
	}

	private boolean shouldDeferToBuilder(LivingEntity target) {
		return this.mob.canBuildToReach()
				&& this.mob.getBuildBlocksAvailable() > 0
				&& !this.mob.isBuildUpCoolingDown()
				&& isValidPlayerBuildTarget(target)
				&& target.getY() - this.mob.getY() > BUILDER_DEFER_VERTICAL_DIFFERENCE
				&& horizontalSquaredDistanceTo(target) <= BUILDER_DEFER_HORIZONTAL_DISTANCE_SQUARED
				&& !isReadyForMeleeHandoff(target);
	}

	private boolean isReadyForMeleeHandoff(LivingEntity target) {
		return target != null
				&& target.getY() - this.mob.getY() <= MELEE_HANDOFF_MAX_VERTICAL_DIFFERENCE
				&& this.mob.isInAttackRange(target)
				&& this.mob.getVisibilityCache().canSee(target);
	}

	private static boolean isValidPlayerBuildTarget(LivingEntity target) {
		return target instanceof PlayerEntity player && target.isAlive() && !target.isRemoved() && !player.isSpectator() && !player.isCreative();
	}

	private double horizontalSquaredDistanceTo(LivingEntity target) {
		double deltaX = target.getX() - this.mob.getX();
		double deltaZ = target.getZ() - this.mob.getZ();
		return deltaX * deltaX + deltaZ * deltaZ;
	}

	private boolean isObjectiveTooFar(BlockPos pos) {
		return this.mob.squaredDistanceTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D) > MAX_BREAK_TARGET_DISTANCE_SQUARED;
	}

	private boolean isTooFarFromBreakBlock(BlockPos pos) {
		return this.mob.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > MAX_BREAK_DISTANCE_SQUARED;
	}

	private void setBlockProgress(int progress) {
		if (this.currentJob != null && this.currentJob.type() != BreachJobType.OPEN_ENTRY && progress != this.lastProgress) {
			this.mob.getWorld().setBlockBreakingInfo(this.mob.getId(), this.currentJob.blockPos(), progress);
			this.lastProgress = progress;
		}
	}

	private static boolean isClosedObstacle(BlockState state) {
		return !CrossedBreachPlanner.isOpenEntrance(state)
				&& (CrossedBlockBreakHelper.isDoorOrTrapdoorLike(state) || CrossedBlockBreakHelper.isFenceLike(state));
	}

	private void debugDecision(String message, Object... args) {
		if (!PressureSettings.isDebugLoggingEnabled()) {
			return;
		}

		String decision = String.format(java.util.Locale.ROOT, message.replace("{}", "%s"), args);
		long now = this.mob.getWorld().getTime();

		if (now < this.nextDecisionDebugTime) {
			return;
		}

		this.nextDecisionDebugTime = now + 40L;
		debug("decision: {}", decision);
	}

	private void debug(String message, Object... args) {
		if (PressureSettings.isDebugLoggingEnabled()) {
			Object[] logArgs = new Object[4 + args.length];
			logArgs[0] = this.mob.getType().getUntranslatedName();
			logArgs[1] = this.mob.getId();
			logArgs[2] = this.mob.getBlockPos().toShortString();
			logArgs[3] = this.mob.getTarget() == null ? "none" : this.mob.getTarget().getBlockPos().toShortString();
			System.arraycopy(args, 0, logArgs, 4, args.length);
			CrossedNomad.LOGGER.info(
					"[BlockBreakDebug] mob={} id={} pos={} target={} :: " + message,
					logArgs);
		}
	}

	private static String describeBlock(BlockState state) {
		return Registries.BLOCK.getId(state.getBlock()).toString();
	}

	private static final class DirectionEntry {
		private DirectionEntry() {
		}

		private static net.minecraft.util.math.Direction primaryToward(AbstractCrossedEntity mob, BlockPos objectivePos) {
			double deltaX = objectivePos.getX() + 0.5D - mob.getX();
			double deltaZ = objectivePos.getZ() + 0.5D - mob.getZ();

			if (Math.abs(deltaX) > Math.abs(deltaZ)) {
				return deltaX > 0.0D ? net.minecraft.util.math.Direction.EAST : net.minecraft.util.math.Direction.WEST;
			}

			return deltaZ > 0.0D ? net.minecraft.util.math.Direction.SOUTH : net.minecraft.util.math.Direction.NORTH;
		}
	}
}
