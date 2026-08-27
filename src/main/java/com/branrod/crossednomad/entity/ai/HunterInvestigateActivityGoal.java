package com.branrod.crossednomad.entity.ai;

import java.util.EnumSet;
import java.util.Optional;

import com.branrod.crossednomad.entity.HunterCrossedEntity;
import com.branrod.crossednomad.pressure.ActivitySign;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

public class HunterInvestigateActivityGoal extends Goal {
	private static final int MAX_SIGN_DISTANCE_BLOCKS = 96;
	private static final int SIGN_CHECK_INTERVAL_TICKS = 80;
	private static final int PATH_RECHECK_TICKS = 35;
	private static final int TARGET_SELECTION_RETRY_TICKS = 20;
	private static final int SEARCH_DURATION_TICKS = 520;
	private static final int SEARCH_RADIUS = 14;
	private static final int SEARCH_VERTICAL_RADIUS = 5;
	private static final int SEARCH_POSITION_ATTEMPTS = 18;
	private static final int MAX_FAILED_PATH_ATTEMPTS = 6;
	private static final int GOAL_TIMEOUT_TICKS = 900;
	private static final double ARRIVAL_DISTANCE_SQUARED = 20.25D;

	private final HunterCrossedEntity hunter;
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

	public HunterInvestigateActivityGoal(HunterCrossedEntity hunter) {
		this.hunter = hunter;
		this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
	}

	@Override
	public boolean canStart() {
		if (!PressureSettings.isHunterTrackingEnabled()
				|| !PressureSettings.isActivitySignsEnabled()
				|| this.hunter.getTarget() != null
				|| this.hunter.isTravelingToHuntingGoal()
				|| this.hunter.hasActiveLastKnownTargetSearch()
				|| !(this.hunter.getWorld() instanceof ServerWorld world)) {
			return false;
		}

		long worldTime = world.getTime();

		if (worldTime < this.nextSignCheckTick) {
			return false;
		}

		this.nextSignCheckTick = worldTime + PressureSettings.getHunterActivityScanIntervalTicks() + this.hunter.getRandom().nextInt(40);
		Optional<ActivitySign> sign = ActivitySignManager.findBestSign(world, this.hunter.getBlockPos(), MAX_SIGN_DISTANCE_BLOCKS, worldTime);

		if (sign.isEmpty()) {
			return false;
		}

		this.activitySign = sign.get();
		this.investigationPos = CrossedNavigationHelper.findNearestReachableGroundPos(this.hunter, this.activitySign.getPos(), 10, SEARCH_VERTICAL_RADIUS)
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
		if (!PressureSettings.isHunterTrackingEnabled()
				|| !PressureSettings.isActivitySignsEnabled()
				|| this.hunter.getTarget() != null
				|| this.hunter.isTravelingToHuntingGoal()
				|| this.hunter.hasActiveLastKnownTargetSearch()) {
			return false;
		}

		if (!(this.hunter.getWorld() instanceof ServerWorld world)
				|| this.activitySign == null
				|| this.investigationPos == null
				|| this.activitySign.isExpired(world.getTime())
				|| world.getTime() - this.goalStartedTick > GOAL_TIMEOUT_TICKS
				|| this.failedPathAttempts > MAX_FAILED_PATH_ATTEMPTS) {
			return false;
		}

		return !this.searching || this.searchTicks < PressureSettings.getHunterSearchDurationTicks();
	}

	@Override
	public void start() {
		this.searching = false;
		this.searchTicks = 0;
		this.nextPathTick = 0;
		this.nextTargetSelectionTick = 0;
		this.failedPathAttempts = 0;
		this.goalStartedTick = this.hunter.getWorld().getTime();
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

		if (!this.searching && this.hunter.squaredDistanceTo(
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
			this.pathNeedsRefresh = this.pathNeedsRefresh || this.hunter.getNavigation().isIdle();
			moveTo(this.investigationPos);
		}
	}

	private void tickSearch() {
		if (this.searchPos != null && this.hunter.squaredDistanceTo(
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

			this.searchPos = getSearchPosition(this.investigationPos).orElse(null);
			this.nextPathTick = 0;
			this.pathNeedsRefresh = this.searchPos != null;
		}

		if (this.searchPos == null) {
			recordFailure();
			this.nextTargetSelectionTick = TARGET_SELECTION_RETRY_TICKS + this.hunter.getRandom().nextInt(15);
			return;
		}

		lookAt(this.searchPos);
		moveTo(this.searchPos);
	}

	private void moveTo(BlockPos pos) {
		if (this.nextPathTick > 0) {
			return;
		}

		if (!this.pathNeedsRefresh && !this.hunter.getNavigation().isIdle()) {
			this.nextPathTick = PATH_RECHECK_TICKS + this.hunter.getRandom().nextInt(25);
			return;
		}

		this.nextPathTick = PATH_RECHECK_TICKS + this.hunter.getRandom().nextInt(25);
		Path path = this.hunter.getNavigation().findPathTo(pos, 0);

		if (path == null || !path.reachesTarget()
				|| !this.hunter.getNavigation().startMovingAlong(path, this.hunter.getActivityInvestigationSpeed())) {
			recordFailure();
			return;
		}

		this.pathNeedsRefresh = false;
		this.failedPathAttempts = 0;
	}

	private void lookAt(BlockPos pos) {
		this.hunter.getLookControl().lookAt(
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
		this.nextPathTick = PATH_RECHECK_TICKS + this.hunter.getRandom().nextInt(25);

		if (this.failedPathAttempts > MAX_FAILED_PATH_ATTEMPTS
				&& this.hunter.getWorld() instanceof ServerWorld world) {
			this.nextSignCheckTick = world.getTime()
					+ Math.max(SIGN_CHECK_INTERVAL_TICKS, PressureSettings.getHunterActivityScanIntervalTicks())
					+ this.hunter.getRandom().nextInt(40);
		}
	}

	private Optional<BlockPos> getSearchPosition(BlockPos center) {
		return CrossedNavigationHelper.pickSearchPosAround(
				this.hunter,
				center,
				SEARCH_RADIUS,
				SEARCH_VERTICAL_RADIUS,
				SEARCH_POSITION_ATTEMPTS);
	}
}
