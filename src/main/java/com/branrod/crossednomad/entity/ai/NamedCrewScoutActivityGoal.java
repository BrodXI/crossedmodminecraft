package com.branrod.crossednomad.entity.ai;

import java.util.EnumSet;
import java.util.Optional;

import com.branrod.crossednomad.cohesion.CohesionState;
import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.pressure.ActivitySign;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

public class NamedCrewScoutActivityGoal extends Goal {
	private static final int MAX_SIGN_DISTANCE_BLOCKS = 80;
	private static final int SIGN_CHECK_INTERVAL_TICKS = 100;
	private static final int PATH_RECHECK_TICKS = 35;
	private static final int TARGET_SELECTION_RETRY_TICKS = 20;
	private static final int SEARCH_DURATION_TICKS = 360;
	private static final int SEARCH_RADIUS = 12;
	private static final int SEARCH_VERTICAL_RADIUS = 5;
	private static final int SEARCH_POSITION_ATTEMPTS = 14;
	private static final int MAX_FAILED_PATH_ATTEMPTS = 5;
	private static final int GOAL_TIMEOUT_TICKS = 700;
	private static final double ARRIVAL_DISTANCE_SQUARED = 20.25D;
	private static final double MAX_LEADER_DISTANCE_SQUARED = 900.0D;

	private final AbstractCrossedEntity scout;
	private ActivitySign activitySign;
	private BlockPos investigationPos;
	private BlockPos searchPos;
	private int nextPathTick;
	private int nextTargetSelectionTick;
	private int searchTicks;
	private int failedPathAttempts;
	private long nextSignCheckTick;
	private long goalStartedTick;
	private boolean searching;
	private boolean pathNeedsRefresh;

	public NamedCrewScoutActivityGoal(AbstractCrossedEntity scout) {
		this.scout = scout;
		this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
	}

	@Override
	public boolean canStart() {
		if (!PressureSettings.areCrewRolesEnabled()
				|| !PressureSettings.isActivitySignsEnabled()
				|| this.scout.getCrewRole() != CrewRole.SCOUT
				|| this.scout.getCohesionState().isChaoticOrWorse()
				|| this.scout.getTarget() != null
				|| this.scout.isTravelingToHuntingGoal()
				|| this.scout.hasActiveLastKnownTargetSearch()
				|| !isNearLeader()
				|| !(this.scout.getWorld() instanceof ServerWorld world)) {
			return false;
		}

		long worldTime = world.getTime();

		if (worldTime < this.nextSignCheckTick) {
			return false;
		}

		this.nextSignCheckTick = worldTime + PressureSettings.getHunterActivityScanIntervalTicks() + this.scout.getRandom().nextInt(50);
		Optional<ActivitySign> sign = ActivitySignManager.findBestSign(world, this.scout.getBlockPos(), MAX_SIGN_DISTANCE_BLOCKS, worldTime);

		if (sign.isEmpty()) {
			return false;
		}

		this.activitySign = sign.get();
		this.investigationPos = CrossedNavigationHelper.findNearestReachableGroundPos(this.scout, this.activitySign.getPos(), 10, SEARCH_VERTICAL_RADIUS)
				.orElse(null);

		if (this.investigationPos == null) {
			ActivitySignManager.discardSign(world, this.activitySign);
			this.activitySign = null;
			return false;
		}

		return true;
	}

	@Override
	public boolean shouldContinue() {
		if (!PressureSettings.areCrewRolesEnabled()
				|| !PressureSettings.isActivitySignsEnabled()
				|| this.scout.getCrewRole() != CrewRole.SCOUT
				|| this.scout.getCohesionState().isChaoticOrWorse()
				|| this.scout.getTarget() != null
				|| this.scout.isTravelingToHuntingGoal()
				|| this.scout.hasActiveLastKnownTargetSearch()
				|| !isNearLeader()) {
			return false;
		}

		if (!(this.scout.getWorld() instanceof ServerWorld world)
				|| this.activitySign == null
				|| this.investigationPos == null
				|| this.activitySign.isExpired(world.getTime())
				|| world.getTime() - this.goalStartedTick > GOAL_TIMEOUT_TICKS
				|| this.failedPathAttempts > MAX_FAILED_PATH_ATTEMPTS) {
			return false;
		}

		return !this.searching || this.searchTicks < Math.max(120, PressureSettings.getHunterSearchDurationTicks() * 3 / 4);
	}

	@Override
	public void start() {
		this.searching = false;
		this.searchTicks = 0;
		this.nextPathTick = 0;
		this.nextTargetSelectionTick = 0;
		this.failedPathAttempts = 0;
		this.goalStartedTick = this.scout.getWorld().getTime();
		this.searchPos = null;
		this.pathNeedsRefresh = true;
	}

	@Override
	public void stop() {
		this.activitySign = null;
		this.investigationPos = null;
		this.searchPos = null;
		this.searchTicks = 0;
		this.nextPathTick = 0;
		this.nextTargetSelectionTick = 0;
		this.failedPathAttempts = 0;
		this.goalStartedTick = 0L;
		this.searching = false;
		this.pathNeedsRefresh = false;
	}

	@Override
	public void tick() {
		if (this.investigationPos == null) {
			return;
		}

		tickCooldowns();

		if (!this.searching && this.scout.squaredDistanceTo(
				this.investigationPos.getX() + 0.5D,
				this.investigationPos.getY(),
				this.investigationPos.getZ() + 0.5D) <= ARRIVAL_DISTANCE_SQUARED) {
			this.searching = true;
			this.nextPathTick = 0;
			this.nextTargetSelectionTick = 0;
			this.searchPos = null;
			this.pathNeedsRefresh = false;
		}

		if (this.searching) {
			this.searchTicks++;
			tickSearch();
		} else {
			lookAt(this.investigationPos);
			moveTo(this.investigationPos);
		}
	}

	private void tickSearch() {
		if (this.searchPos != null && this.scout.squaredDistanceTo(
				this.searchPos.getX() + 0.5D,
				this.searchPos.getY(),
				this.searchPos.getZ() + 0.5D) <= ARRIVAL_DISTANCE_SQUARED) {
			this.searchPos = null;
			this.nextPathTick = 0;
			this.nextTargetSelectionTick = 0;
			this.pathNeedsRefresh = false;
		}

		if (this.searchPos == null) {
			if (this.nextTargetSelectionTick > 0) {
				return;
			}

			this.searchPos = CrossedNavigationHelper.pickSearchPosAround(
					this.scout,
					this.investigationPos,
					SEARCH_RADIUS,
					SEARCH_VERTICAL_RADIUS,
					SEARCH_POSITION_ATTEMPTS).orElse(null);
			this.nextPathTick = 0;
			this.pathNeedsRefresh = this.searchPos != null;
		}

		if (this.searchPos == null) {
			recordFailure();
			this.nextTargetSelectionTick = TARGET_SELECTION_RETRY_TICKS + this.scout.getRandom().nextInt(15);
			return;
		}

		lookAt(this.searchPos);
		moveTo(this.searchPos);
	}

	private void moveTo(BlockPos pos) {
		if (this.nextPathTick > 0) {
			return;
		}

		if (!this.pathNeedsRefresh && !this.scout.getNavigation().isIdle()) {
			this.nextPathTick = getPathRecheckTicks() + this.scout.getRandom().nextInt(25);
			return;
		}

		this.nextPathTick = getPathRecheckTicks() + this.scout.getRandom().nextInt(25);
		Path path = this.scout.getNavigation().findPathTo(pos, 0);

		if (path == null || !path.reachesTarget()
				|| !this.scout.getNavigation().startMovingAlong(path, getMoveSpeed())) {
			recordFailure();
			return;
		}

		this.pathNeedsRefresh = false;
		this.failedPathAttempts = 0;
	}

	private void lookAt(BlockPos pos) {
		this.scout.getLookControl().lookAt(
				pos.getX() + 0.5D,
				pos.getY() + 0.5D,
				pos.getZ() + 0.5D,
				22.0F,
				22.0F);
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
		this.nextPathTick = getPathRecheckTicks() + this.scout.getRandom().nextInt(25);

		if (this.failedPathAttempts > MAX_FAILED_PATH_ATTEMPTS
				&& this.scout.getWorld() instanceof ServerWorld world) {
			this.nextSignCheckTick = world.getTime()
					+ Math.max(SIGN_CHECK_INTERVAL_TICKS, PressureSettings.getHunterActivityScanIntervalTicks())
					+ this.scout.getRandom().nextInt(50);
		}
	}

	private boolean isNearLeader() {
		AbstractCrossedEntity leader = this.scout.getCrewLeader();
		return leader == null || this.scout.squaredDistanceTo(leader) <= MAX_LEADER_DISTANCE_SQUARED;
	}

	private int getPathRecheckTicks() {
		return this.scout.getCohesionState() == CohesionState.STRAINED ? 55 : PATH_RECHECK_TICKS;
	}

	private double getMoveSpeed() {
		return this.scout.getCohesionState() == CohesionState.STRAINED ? 0.98D : 1.10D;
	}
}
