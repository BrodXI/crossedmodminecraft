package com.branrod.crossednomad.entity.ai;

import java.util.EnumSet;
import java.util.Optional;

import com.branrod.crossednomad.cohesion.CrewCohesionManager;
import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

public class CrossedInvestigateAreaGoal extends Goal {
	private static final double CLOSE_TO_AREA_DISTANCE_SQUARED = 100.0D;
	private static final int FAR_PATH_RECHECK_TICKS = 90;
	private static final int SEARCH_PATH_RECHECK_TICKS = 55;
	private static final int INITIAL_PATH_STAGGER_TICKS = 35;
	private static final int MAX_FAILURE_BACKOFF_TICKS = 180;
	private static final int SEARCH_RADIUS = 12;
	private static final int SEARCH_VERTICAL_RADIUS = 5;
	private static final int SEARCH_POSITION_ATTEMPTS = 6;
	private static final int FALLBACK_AFTER_FAILED_ATTEMPTS = 2;
	private static final int FALLBACK_RADIUS = 4;
	private static final int MAX_FAILED_PATH_ATTEMPTS = 10;
	private static final int MAX_TRAVEL_WITHOUT_PROGRESS_TICKS = 1200;

	private final AbstractCrossedEntity mob;
	private BlockPos investigationSource;
	private BlockPos targetArea;
	private BlockPos moveTarget;
	private int nextPathTick;
	private int failedPathAttempts;
	private boolean searchingArea;
	private double bestDistanceSquared;
	private long lastProgressTick;
	private long nextStallReportTick;
	private long nextUnresolvedTargetRetryTick;

	public CrossedInvestigateAreaGoal(AbstractCrossedEntity mob) {
		this.mob = mob;
		this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
	}

	@Override
	public boolean canStart() {
		return this.mob.getTarget() == null
				&& this.mob.hasActiveHuntingPartyInvestigation()
				&& this.mob.getWorld().getTime() >= this.nextUnresolvedTargetRetryTick;
	}

	@Override
	public boolean shouldContinue() {
		return this.mob.getTarget() == null
				&& this.mob.hasActiveHuntingPartyInvestigation()
				&& this.targetArea != null;
	}

	@Override
	public void start() {
		this.investigationSource = this.mob.getHuntingPartyInvestigationTarget();
		this.targetArea = resolveTargetArea(this.investigationSource);
		this.moveTarget = this.targetArea;
		this.nextPathTick = getInitialPathStaggerTicks();
		this.failedPathAttempts = 0;
		this.searchingArea = false;
		this.bestDistanceSquared = Double.MAX_VALUE;
		this.lastProgressTick = this.mob.getWorld().getTime();
		this.nextStallReportTick = 0L;

		if (this.targetArea == null) {
			CrewCohesionManager.reportSearchFailed(this.mob);
			this.nextUnresolvedTargetRetryTick = this.mob.getWorld().getTime() + MAX_FAILURE_BACKOFF_TICKS;
		} else {
			this.nextUnresolvedTargetRetryTick = 0L;
		}
	}

	@Override
	public void stop() {
		this.investigationSource = null;
		this.targetArea = null;
		this.moveTarget = null;
		this.nextPathTick = 0;
		this.failedPathAttempts = 0;
		this.searchingArea = false;
		this.bestDistanceSquared = Double.MAX_VALUE;
		this.lastProgressTick = 0L;
		this.nextStallReportTick = 0L;
	}

	@Override
	public void tick() {
		BlockPos activeTarget = this.mob.getHuntingPartyInvestigationTarget();

		if (activeTarget == null) {
			return;
		}

		if (this.investigationSource == null || !this.investigationSource.equals(activeTarget)) {
			this.investigationSource = activeTarget.toImmutable();
			this.targetArea = resolveTargetArea(this.investigationSource);
			this.moveTarget = this.targetArea;
			this.nextPathTick = getInitialPathStaggerTicks();
			this.failedPathAttempts = 0;
			this.searchingArea = false;
			this.bestDistanceSquared = Double.MAX_VALUE;
			this.lastProgressTick = this.mob.getWorld().getTime();
			this.nextStallReportTick = 0L;

			if (this.targetArea == null) {
				CrewCohesionManager.reportSearchFailed(this.mob);
				this.nextUnresolvedTargetRetryTick = this.mob.getWorld().getTime() + MAX_FAILURE_BACKOFF_TICKS;
				return;
			}
			this.nextUnresolvedTargetRetryTick = 0L;
		}

		if (this.targetArea == null) {
			return;
		}

		long now = this.mob.getWorld().getTime();
		boolean terrainAccessActive = this.mob.isTerrainAccessActive();

		double distanceSquared = this.mob.squaredDistanceTo(
				this.targetArea.getX() + 0.5D,
				this.targetArea.getY(),
				this.targetArea.getZ() + 0.5D);
		boolean closeToArea = distanceSquared <= CLOSE_TO_AREA_DISTANCE_SQUARED;

		if (distanceSquared + 9.0D < this.bestDistanceSquared) {
			this.bestDistanceSquared = distanceSquared;
			this.lastProgressTick = now;
		}

		TravelWatchdogDecision watchdogDecision = travelWatchdogDecision(
				closeToArea,
				this.failedPathAttempts,
				now - this.lastProgressTick,
				now,
				this.nextStallReportTick);
		if (watchdogDecision == TravelWatchdogDecision.REPORT_STALLED) {
			CrewCohesionManager.reportSearchFailed(this.mob);
			this.nextStallReportTick = now + MAX_FAILURE_BACKOFF_TICKS;
		}

		if (terrainAccessActive) {
			// Normally impossible because TerrainAccess has the higher-priority copy
			// of MOVE/LOOK. Keep this defensive guard so scheduler changes cannot make
			// the two navigators race or spend path failures simultaneously.
			return;
		}

		if (closeToArea) {
			this.mob.markHuntingPartyInvestigationReached();
			this.searchingArea = true;
		}

		if (this.moveTarget == null
				|| this.mob.squaredDistanceTo(this.moveTarget.getX() + 0.5D, this.moveTarget.getY(), this.moveTarget.getZ() + 0.5D) <= CLOSE_TO_AREA_DISTANCE_SQUARED
				|| (this.nextPathTick <= 0 && this.mob.getNavigation().isIdle())) {
			this.moveTarget = closeToArea ? getSearchPosition(this.targetArea).orElse(this.targetArea) : getTravelTarget();
		}

		if (this.moveTarget == null) {
			this.failedPathAttempts = Math.min(
					MAX_FAILED_PATH_ATTEMPTS + 1,
					this.failedPathAttempts + 1);
			return;
		}

		this.mob.getLookControl().lookAt(
				this.moveTarget.getX() + 0.5D,
				this.moveTarget.getY() + 0.5D,
				this.moveTarget.getZ() + 0.5D,
				20.0F,
				20.0F);
		moveTo(this.moveTarget);
	}

	private BlockPos resolveTargetArea(BlockPos target) {
		if (target == null) {
			return null;
		}

		// Persisted investigation coordinates may refer to a cave wall, a block that
		// changed since save, or an unloaded chunk. Resolve only a nearby loaded
		// ground cell. An unresolved/unloaded target backs off and remains under the
		// entity's natural/hard objective deadline instead of being cleared here.
		BlockPos resolved = CrossedNavigationHelper.findNearestLoadedGroundPos(
				this.mob.getWorld(),
				target,
				FALLBACK_RADIUS,
				SEARCH_VERTICAL_RADIUS).orElse(null);
		return selectLoadedInvestigationTarget(
				target,
				resolved,
				isExactTargetLoaded(target));
	}

	static BlockPos selectLoadedInvestigationTarget(
			BlockPos exactTarget,
			BlockPos resolvedGround,
			boolean exactTargetLoaded) {
		if (resolvedGround != null) {
			return resolvedGround.toImmutable();
		}

		// A thick roof, bunker, or cave-in can legitimately have no standable cell
		// in the small resolution ring. Keep the exact loaded objective in that case
		// so the higher-priority terrain goal gets its bounded stall window and may
		// breach toward it. An unloaded exact target is never retained: doing so would
		// turn the investigation goal into an accidental chunk loader.
		return exactTargetLoaded && exactTarget != null ? exactTarget.toImmutable() : null;
	}

	private boolean isExactTargetLoaded(BlockPos target) {
		return target != null
				&& this.mob.getWorld() instanceof ServerWorld world
				&& world.isInBuildLimit(target)
				&& world.getWorldBorder().contains(target)
				&& world.isChunkLoaded(new ChunkPos(target).toLong());
	}

	private Optional<BlockPos> getSearchPosition(BlockPos target) {
		return CrossedNavigationHelper.pickSearchPosAround(
				this.mob,
				target,
				SEARCH_RADIUS,
				SEARCH_VERTICAL_RADIUS,
				SEARCH_POSITION_ATTEMPTS);
	}

	private void moveTo(BlockPos pos) {
		if (this.nextPathTick-- > 0) {
			return;
		}

		Path path = this.mob.getNavigation().findPathTo(pos, 0);
		boolean pathStarted = path != null
				&& path.reachesTarget()
				&& this.mob.getNavigation().startMovingAlong(path, this.mob.getEffectiveHuntingPartyInvestigateSpeed());

		if (pathStarted) {
			this.failedPathAttempts = 0;
			this.nextPathTick = getPathRecheckTicks();
		} else {
			this.failedPathAttempts = Math.min(
					MAX_FAILED_PATH_ATTEMPTS + 1,
					this.failedPathAttempts + 1);
			this.nextPathTick = getFailureBackoffTicks();

			if (this.failedPathAttempts == 1 || this.failedPathAttempts % 3 == 0) {
				CrewCohesionManager.reportPathFailure(this.mob);
			}
		}
	}

	private BlockPos getTravelTarget() {
		if (this.failedPathAttempts < FALLBACK_AFTER_FAILED_ATTEMPTS) {
			return this.targetArea;
		}

		return CrossedNavigationHelper.findNearestLoadedGroundPos(
				this.mob.getWorld(),
				this.targetArea,
				FALLBACK_RADIUS,
				SEARCH_VERTICAL_RADIUS).orElse(this.targetArea);
	}

	private int getInitialPathStaggerTicks() {
		return Math.floorMod(this.mob.getId(), INITIAL_PATH_STAGGER_TICKS) + this.mob.getRandom().nextInt(10);
	}

	private int getPathRecheckTicks() {
		int baseTicks = this.searchingArea ? SEARCH_PATH_RECHECK_TICKS : FAR_PATH_RECHECK_TICKS;
		return baseTicks + Math.floorMod(this.mob.getId(), 35) + this.mob.getRandom().nextInt(20);
	}

	private int getFailureBackoffTicks() {
		int baseTicks = Math.min(MAX_FAILURE_BACKOFF_TICKS, 35 + this.failedPathAttempts * 25);
		return baseTicks + Math.floorMod(this.mob.getId(), 30) + this.mob.getRandom().nextInt(20);
	}

	static TravelWatchdogDecision travelWatchdogDecision(
			boolean closeToArea,
			int failedPathAttempts,
			long ticksWithoutProgress,
			long now,
			long nextReportTick) {
		boolean watchdogExceeded = failedPathAttempts > MAX_FAILED_PATH_ATTEMPTS
				|| ticksWithoutProgress > MAX_TRAVEL_WITHOUT_PROGRESS_TICKS;
		return !closeToArea
				&& watchdogExceeded
				&& now >= nextReportTick
				? TravelWatchdogDecision.REPORT_STALLED
				: TravelWatchdogDecision.CONTINUE;
	}

	enum TravelWatchdogDecision {
		CONTINUE,
		REPORT_STALLED
	}
}
