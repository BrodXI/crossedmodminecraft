package com.branrod.crossednomad.entity.ai;

import java.util.EnumSet;
import java.util.Optional;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.village.VillagePressureManager;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

public class CrossedInvestigateVillageWarningGoal extends Goal {
	private static final int WARNING_SEARCH_RANGE = 72;
	private static final int WARNING_CHECK_INTERVAL_TICKS = 80;
	private static final int PATH_RECHECK_TICKS = 35;
	private static final int TARGET_SELECTION_RETRY_TICKS = 20;
	private static final int SEARCH_DURATION_TICKS = 360;
	private static final int COMPLETED_WARNING_COOLDOWN_TICKS = 600;
	private static final int SEARCH_RADIUS = 12;
	private static final int SEARCH_VERTICAL_RADIUS = 5;
	private static final int SEARCH_POSITION_ATTEMPTS = 16;
	private static final int MAX_FAILED_PATH_ATTEMPTS = 5;
	private static final double ARRIVAL_DISTANCE_SQUARED = 20.25D;

	private final AbstractCrossedEntity mob;
	private BlockPos warningPos;
	private BlockPos moveTarget;
	private long nextWarningCheckTick;
	private int nextPathTick;
	private int nextTargetSelectionTick;
	private int failedPathAttempts;
	private int searchTicks;
	private boolean searching;
	private boolean pathNeedsRefresh;

	public CrossedInvestigateVillageWarningGoal(AbstractCrossedEntity mob) {
		this.mob = mob;
		this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
	}

	@Override
	public boolean canStart() {
		if (this.mob.getTarget() != null
				|| this.mob.hasActiveLastKnownTargetSearch()
				|| this.mob.hasActiveHuntingPartyInvestigation()
				|| !(this.mob.getWorld() instanceof ServerWorld world)) {
			return false;
		}

		long worldTime = world.getTime();

		if (worldTime < this.nextWarningCheckTick) {
			return false;
		}

		this.nextWarningCheckTick = worldTime + WARNING_CHECK_INTERVAL_TICKS + this.mob.getRandom().nextInt(50);
		Optional<BlockPos> warning = VillagePressureManager.findRecentWarning(world, this.mob.getBlockPos(), WARNING_SEARCH_RANGE);

		if (warning.isEmpty()) {
			return false;
		}

		this.warningPos = CrossedNavigationHelper.findNearestReachableGroundPos(this.mob, warning.get(), 10, SEARCH_VERTICAL_RADIUS)
				.orElse(null);

		if (this.warningPos == null) {
			return false;
		}

		return true;
	}

	@Override
	public boolean shouldContinue() {
		return this.mob.getTarget() == null
				&& !this.mob.hasActiveLastKnownTargetSearch()
				&& !this.mob.hasActiveHuntingPartyInvestigation()
				&& this.warningPos != null
				&& this.mob.hasActiveVillageWarningInvestigation()
				&& this.failedPathAttempts <= MAX_FAILED_PATH_ATTEMPTS
				&& (!this.searching || this.searchTicks < SEARCH_DURATION_TICKS);
	}

	@Override
	public void start() {
		this.mob.setVillageWarningInvestigationTarget(this.warningPos, 700L);
		this.moveTarget = null;
		this.nextPathTick = 0;
		this.nextTargetSelectionTick = 0;
		this.failedPathAttempts = 0;
		this.searchTicks = 0;
		this.searching = false;
		this.pathNeedsRefresh = false;
	}

	@Override
	public void stop() {
		boolean completedSearch = this.searching && this.searchTicks >= SEARCH_DURATION_TICKS;
		if (completedSearch) {
			this.mob.clearVillageWarningInvestigation();

			if (this.mob.getWorld() instanceof ServerWorld world) {
				// A warning is shared evidence, so do not delete it globally when one
				// Crossed finishes searching. Keep this investigator from immediately
				// selecting the same warning again for the rest of its natural lifetime.
				this.nextWarningCheckTick = Math.max(
						this.nextWarningCheckTick,
						world.getTime() + COMPLETED_WARNING_COOLDOWN_TICKS);
			}
		}

		this.warningPos = null;
		this.moveTarget = null;
		this.nextPathTick = 0;
		this.nextTargetSelectionTick = 0;
		this.failedPathAttempts = 0;
		this.searchTicks = 0;
		this.searching = false;
		this.pathNeedsRefresh = false;
	}

	@Override
	public void tick() {
		if (this.warningPos == null) {
			return;
		}

		tickCooldowns();

		if (!this.searching && isCloseTo(this.warningPos)) {
			this.searching = true;
			this.moveTarget = null;
			this.nextPathTick = 0;
			this.nextTargetSelectionTick = 0;
			this.pathNeedsRefresh = false;
		}

		if (this.searching) {
			this.searchTicks++;
		}

		if (this.moveTarget != null && isCloseTo(this.moveTarget)) {
			this.moveTarget = null;
			this.nextPathTick = 0;
			this.nextTargetSelectionTick = 0;
			this.pathNeedsRefresh = false;
		}

		if (this.moveTarget == null) {
			if (this.nextTargetSelectionTick > 0) {
				return;
			}

			this.moveTarget = this.searching ? pickSearchTarget().orElse(null) : this.warningPos;
			this.nextPathTick = 0;
			this.pathNeedsRefresh = this.moveTarget != null;
		}

		if (this.moveTarget == null) {
			recordFailure();
			this.nextTargetSelectionTick = TARGET_SELECTION_RETRY_TICKS + this.mob.getRandom().nextInt(15);
			return;
		}

		this.mob.getLookControl().lookAt(
				this.moveTarget.getX() + 0.5D,
				this.moveTarget.getY() + 0.5D,
				this.moveTarget.getZ() + 0.5D,
				22.0F,
				22.0F);
		moveTo(this.moveTarget);
	}

	private Optional<BlockPos> pickSearchTarget() {
		return CrossedNavigationHelper.pickSearchPosAround(
				this.mob,
				this.warningPos,
				SEARCH_RADIUS,
				SEARCH_VERTICAL_RADIUS,
				SEARCH_POSITION_ATTEMPTS);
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
			recordFailure();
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

	private void recordFailure() {
		this.failedPathAttempts++;
		this.pathNeedsRefresh = true;
		this.nextPathTick = PATH_RECHECK_TICKS + this.mob.getRandom().nextInt(25);

		if (this.failedPathAttempts > MAX_FAILED_PATH_ATTEMPTS) {
			this.mob.clearVillageWarningInvestigation();

			if (this.mob.getWorld() instanceof ServerWorld world) {
				this.nextWarningCheckTick = world.getTime() + WARNING_CHECK_INTERVAL_TICKS + this.mob.getRandom().nextInt(50);
			}
		}
	}

	private boolean isCloseTo(BlockPos pos) {
		return this.mob.squaredDistanceTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D) <= ARRIVAL_DISTANCE_SQUARED;
	}
}
