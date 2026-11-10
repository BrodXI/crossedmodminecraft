package com.branrod.crossednomad.entity.ai;

import net.minecraft.util.math.BlockPos;

/**
 * Phase 3C: reconcile the real grounded position with a previously certified route edge.
 * The replay's larger landing radius is permission to COMPLETE one safe physical jump;
 * it is not permission to pretend the next A* edge starts from an unrelated block.
 */
final class CrossedLandingTransition {
	private CrossedLandingTransition() { }

	enum Outcome { ADVANCE, SAFE_REPLAN, UNSAFE_ABORT }

	static Outcome decide(BlockPos plannedStand, BlockPos actualSafeStand,
			boolean grounded, boolean plannedStandStillSafe, double actorX, double actorZ) {
		if (!grounded || plannedStand == null || actualSafeStand == null) {
			return Outcome.UNSAFE_ABORT;
		}
		if (actualSafeStand.equals(plannedStand)) {
			return plannedStandStillSafe ? Outcome.ADVANCE : Outcome.UNSAFE_ABORT;
		}
		int dx = Math.abs(plannedStand.getX() - actualSafeStand.getX());
		int dy = Math.abs(plannedStand.getY() - actualSafeStand.getY());
		int dz = Math.abs(plannedStand.getZ() - actualSafeStand.getZ());
		if (dx > 1 || dy > 1 || dz > 1) {
			return Outcome.UNSAFE_ABORT;
		}
		// Surface support resolution can choose a neighboring logical feet cell when
		// the body overlaps two safe surfaces. Continue only if the real body center
		// is already inside the planned stand and that support remains world-proven.
		boolean overPlannedCell = Math.floor(actorX) == plannedStand.getX()
				&& Math.floor(actorZ) == plannedStand.getZ()
				&& dy == 0;
		if (overPlannedCell && plannedStandStillSafe) {
			return Outcome.ADVANCE;
		}
		// A genuinely off-center safe touchdown deserves a new route from the real
		// stand, not an invented next action from the obsolete planned origin.
		return Outcome.SAFE_REPLAN;
	}
}
