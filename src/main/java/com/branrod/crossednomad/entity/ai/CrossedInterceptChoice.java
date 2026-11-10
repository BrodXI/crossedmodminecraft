package com.branrod.crossednomad.entity.ai;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Phase 4B: cheap, conservative target-course gate for one future supported A* endpoint.
 * This class does no world reads. The caller must certify the candidate's loaded safe stand
 * and complete physical route before ever committing movement.
 */
final class CrossedInterceptChoice {
	private static final double MIN_COURSE_SPEED = 0.075D;
	private static final double MIN_PURSUIT_GAP = 5.0D;
	private static final double MAX_PURSUIT_GAP = 22.0D;
	private static final int MAX_LEAD_CELLS = 4;
	private static final int MAX_ALLOWED_GOAL_DRIFT = 3;

	private CrossedInterceptChoice() { }

	static BlockPos select(BlockPos live, BlockPos predicted, Vec3d targetVelocity,
			Vec3d pursuer, boolean visiblyTracked) {
		if (live == null) { return null; }
		if (!visiblyTracked || predicted == null || targetVelocity == null || pursuer == null
				|| targetVelocity.horizontalLength() < MIN_COURSE_SPEED
				|| live.getY() != predicted.getY()) {
			return live;
		}
		double gap = Math.hypot(live.getX() + 0.5D - pursuer.x, live.getZ() + 0.5D - pursuer.z);
		if (gap < MIN_PURSUIT_GAP || gap > MAX_PURSUIT_GAP) {
			return live;
		}
		int dx = predicted.getX() - live.getX();
		int dz = predicted.getZ() - live.getZ();
		double lead = Math.hypot(dx, dz);
		if (lead < 1.0D || lead > MAX_LEAD_CELLS + 0.5D
				|| dx * targetVelocity.x + dz * targetVelocity.z <= 0.0D) {
			return live;
		}
		return predicted;
	}

	/** Replanning is mandatory when a real course change invalidates the frozen intercept. */
	static boolean stillOnInterceptCourse(BlockPos frozen, BlockPos newlyPredicted) {
		return frozen != null && newlyPredicted != null
				&& Math.abs(frozen.getX() - newlyPredicted.getX()) <= MAX_ALLOWED_GOAL_DRIFT
				&& Math.abs(frozen.getZ() - newlyPredicted.getZ()) <= MAX_ALLOWED_GOAL_DRIFT
				&& Math.abs(frozen.getY() - newlyPredicted.getY()) <= 1;
	}

	/**
	 * A stopped/reversing runner must not continue toward the obsolete ahead-of-player
	 * stand just because their current block is within the spatial drift tolerance.
	 */
	static boolean stillMovingTowardIntercept(
			BlockPos frozen, BlockPos renewed, BlockPos live, Vec3d velocity) {
		if (live == null || renewed == null || renewed.equals(live) || velocity == null
				|| velocity.horizontalLength() < MIN_COURSE_SPEED
				|| !stillOnInterceptCourse(frozen, renewed)) {
			return false;
		}
		return (frozen.getX() - live.getX()) * velocity.x
				+ (frozen.getZ() - live.getZ()) * velocity.z > 0.0D;
	}
}
