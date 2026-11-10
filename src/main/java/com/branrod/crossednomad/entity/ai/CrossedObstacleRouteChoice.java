package com.branrod.crossednomad.entity.ai;

/**
 * Phase 1C: do not sacrifice a certified complete walk for an unproved partial natural action.
 * A direct, fully world-certified climb needs a substantial ETA advantage to replace a walk;
 * a failed/denied search is UNKNOWN, never permission to mutate terrain.
 */
final class CrossedObstacleRouteChoice {
	private static final double CLIMB_REQUIRED_WALK_TIME_RATIO = 0.80D;

	private CrossedObstacleRouteChoice() {
	}

	static boolean preferCertifiedClimb(double walkTicks, double climbTicks, boolean certifiedComplete) {
		return certifiedComplete && Double.isFinite(walkTicks) && walkTicks > 0.0D
				&& Double.isFinite(climbTicks) && climbTicks > 0.0D
				&& climbTicks < walkTicks * CLIMB_REQUIRED_WALK_TIME_RATIO;
	}
}
