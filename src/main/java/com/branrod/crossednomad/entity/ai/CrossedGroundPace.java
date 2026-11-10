package com.branrod.crossednomad.entity.ai;

/**
 * Phase 3A bounded ground speed/heading policy. The MoveControl adapter supplies
 * physical movement, gravity and collisions; these values never write velocity.
 */
final class CrossedGroundPace {
	private CrossedGroundPace() { }

	record Step(double speed, float maxTurnDegrees) { }

	static Step next(double previous, double requested, double distance, float headingError,
			boolean fastCorridor) {
		if (!Double.isFinite(previous) || !Double.isFinite(requested) || requested <= 0.0D
				|| !Double.isFinite(distance) || distance < 0.0D
				|| !Float.isFinite(headingError)) {
			return new Step(0.0D, 90.0F);
		}
		double error = Math.min(180.0D, Math.abs(headingError));
		// Ease through real ground corners. Do not attempt tight turns at full
		// sprint speed, or retain a high old speed across a sharp reversal.
		double turnFactor = error > 115.0D ? 0.50D
				: error > 65.0D ? 0.70D : error > 30.0D ? 0.87D : 1.0D;
		// Vanilla pathfinding streams nearby one-cell waypoints during a long
		// chase. Braking for every near waypoint destroys average pursuit pace;
		// only brake at a near waypoint when the heading actually changes.
		double braking = error > 25.0D && distance < 0.8D ? 0.84D : 1.0D;
		// Only a separately certified broad, supported ground corridor may
		// gain a modest pace bonus; sprint remains a Minecraft movement state.
		double bonus = fastCorridor && error < 25.0D && distance > 1.4D ? 1.08D : 1.0D;
		double target = requested * turnFactor * braking * bonus;
		double prior = Math.max(0.0D, Math.min(previous, requested * 1.08D));
		double accel = Math.max(0.09D, requested * 0.22D);
		double brake = Math.max(0.15D, requested * 0.35D);
		double next = target > prior ? Math.min(target, prior + accel)
				: Math.max(target, prior - brake);
		return new Step(Math.max(0.0D, Math.min(next, requested * 1.08D)), 75.0F);
	}
}
