package com.branrod.crossednomad.entity.ai;

import java.util.EnumSet;
import java.util.Optional;

import com.branrod.crossednomad.cohesion.CrewCohesionManager;
import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.util.math.BlockPos;

public class CrossedSearchLastKnownTargetGoal extends Goal {
	private static final double ARRIVAL_DISTANCE_SQUARED = 20.25D;
	private static final int PATH_RECHECK_TICKS = 35;
	private static final int TARGET_SELECTION_RETRY_TICKS = 20;
	private static final int SEARCH_VERTICAL_RADIUS = 4;
	private static final int SEARCH_POSITION_ATTEMPTS = 18;

	private final AbstractCrossedEntity mob;
	private BlockPos searchCenter;
	private BlockPos currentSearchTarget;
	private int nextPathTick;
	private int nextTargetSelectionTick;
	private int failedPathAttempts;
	private boolean searchingArea;
	private boolean pathNeedsRefresh;

	public CrossedSearchLastKnownTargetGoal(AbstractCrossedEntity mob) {
		this.mob = mob;
		this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
	}

	@Override
	public boolean canStart() {
		return this.mob.getTarget() == null && this.mob.hasActiveLastKnownTargetSearch();
	}

	@Override
	public boolean shouldContinue() {
		return this.mob.getTarget() == null
				&& this.mob.hasActiveLastKnownTargetSearch()
				&& this.searchCenter != null
				&& this.failedPathAttempts <= this.mob.getEffectiveMaxLastKnownSearchPathFailures();
	}

	@Override
	public void start() {
		this.searchCenter = resolveSearchCenter();
		this.currentSearchTarget = null;
		this.nextPathTick = 0;
		this.nextTargetSelectionTick = 0;
		this.failedPathAttempts = 0;
		this.searchingArea = false;
		this.pathNeedsRefresh = false;

		if (this.searchCenter == null) {
			this.mob.clearLastKnownTargetSearch();
		}
	}

	@Override
	public void stop() {
		this.searchCenter = null;
		this.currentSearchTarget = null;
		this.nextPathTick = 0;
		this.nextTargetSelectionTick = 0;
		this.failedPathAttempts = 0;
		this.searchingArea = false;
		this.pathNeedsRefresh = false;
	}

	@Override
	public void tick() {
		if (this.searchCenter == null) {
			return;
		}

		tickCooldowns();

		if (!this.searchingArea && isCloseTo(this.searchCenter)) {
			this.searchingArea = true;
			this.currentSearchTarget = null;
			this.nextPathTick = 0;
			this.nextTargetSelectionTick = 0;
			this.pathNeedsRefresh = false;
		}

		if (this.currentSearchTarget != null && isCloseTo(this.currentSearchTarget)) {
			this.currentSearchTarget = null;
			this.nextPathTick = 0;
			this.nextTargetSelectionTick = 0;
			this.pathNeedsRefresh = false;
		}

		if (this.currentSearchTarget == null) {
			if (this.nextTargetSelectionTick > 0) {
				return;
			}

			this.currentSearchTarget = pickNextSearchTarget();
			this.nextPathTick = 0;
			this.pathNeedsRefresh = this.currentSearchTarget != null;
		}

		if (this.currentSearchTarget == null) {
			recordFailure(false);
			this.nextTargetSelectionTick = TARGET_SELECTION_RETRY_TICKS + this.mob.getRandom().nextInt(15);
			return;
		}

		this.mob.getLookControl().lookAt(
				this.currentSearchTarget.getX() + 0.5D,
				this.currentSearchTarget.getY() + 0.5D,
				this.currentSearchTarget.getZ() + 0.5D,
				22.0F,
				22.0F);
		moveTo(this.currentSearchTarget);
	}

	private BlockPos resolveSearchCenter() {
		BlockPos lastKnownTargetPos = this.mob.getLastKnownTargetPos();

		if (lastKnownTargetPos == null) {
			return null;
		}

		return CrossedNavigationHelper.findNearestReachableGroundPos(this.mob, lastKnownTargetPos, 8, SEARCH_VERTICAL_RADIUS)
				.orElse(null);
	}

	private BlockPos pickNextSearchTarget() {
		if (!this.searchingArea) {
			return this.searchCenter;
		}

		Optional<BlockPos> searchPos = CrossedNavigationHelper.pickSearchPosAround(
				this.mob,
				this.searchCenter,
				this.mob.getEffectiveLastKnownSearchRadius(),
				SEARCH_VERTICAL_RADIUS,
				SEARCH_POSITION_ATTEMPTS);
		return searchPos.orElse(this.searchCenter);
	}

	private void moveTo(BlockPos pos) {
		if (this.nextPathTick > 0) {
			return;
		}

		if (!this.pathNeedsRefresh && !this.mob.getNavigation().isIdle()) {
			this.nextPathTick = PATH_RECHECK_TICKS + this.mob.getRandom().nextInt(25);
			return;
		}

		this.nextPathTick = PATH_RECHECK_TICKS + this.mob.getRandom().nextInt(25);
		Path path = this.mob.getNavigation().findPathTo(pos, 0);

		if (path == null || !path.reachesTarget()
				|| !this.mob.getNavigation().startMovingAlong(path, this.mob.getEffectiveHuntingPartyInvestigateSpeed())) {
			recordFailure(true);
			return;
		}

		this.pathNeedsRefresh = false;
		this.failedPathAttempts = 0;
	}

	private void tickCooldowns() {
		if (this.nextPathTick > 0) {
			this.nextPathTick--;
		}

		if (this.nextTargetSelectionTick > 0) {
			this.nextTargetSelectionTick--;
		}
	}

	private void recordFailure(boolean reportPathFailure) {
		this.failedPathAttempts++;
		this.pathNeedsRefresh = true;
		this.nextPathTick = PATH_RECHECK_TICKS + this.mob.getRandom().nextInt(25);

		if (reportPathFailure) {
			CrewCohesionManager.reportPathFailure(this.mob);
		}

		if (this.failedPathAttempts > this.mob.getEffectiveMaxLastKnownSearchPathFailures()) {
			CrewCohesionManager.reportSearchFailed(this.mob);
			this.mob.clearLastKnownTargetSearch();
		}
	}

	private boolean isCloseTo(BlockPos pos) {
		return this.mob.squaredDistanceTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D) <= ARRIVAL_DISTANCE_SQUARED;
	}
}
