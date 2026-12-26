package com.branrod.crossednomad.entity.ai;

/**
 * Vanilla land kinematics for one actor, used to time a jump so the body is already above a
 * one-block ledge when it arrives, instead of colliding with the face and climbing from rest.
 *
 * <p>From LivingEntity.travel (1.21.1): a grounded tick moves {@code v + a}, then keeps 0.546 of it on
 * ordinary blocks; an airborne tick keeps 0.91. After a 0.42 jump the feet reach +0.42, +0.753 and
 * +1.001 on the first three ticks, and Entity.move resolves Y before X/Z, so a one-block face may be
 * crossed during the third tick but not before it.</p>
 */
final class CrossedJumpTiming {
	static final double GROUND_DRAG = 0.6D * 0.91D;
	static final double AIR_DRAG = 0.91D;
	static final double INPUT_SCALE = 0.98D;
	/** Vanilla sprinting-player air acceleration: 0.02 * 1.3 * 0.98. */
	static final double PLAYER_AIR_ACCELERATION = 0.025480000D;
	static final double SPRINT_JUMP_IMPULSE = 0.2D;
	/** Flat tread needed past the ledge before a sprint jump may commit to landing on it. */
	static final double SPRINT_LANDING_ROOM = 2.3D;

	enum Decision { RUN, JUMP, SPRINT_JUMP }

	private CrossedJumpTiming() { }

	/** Steady ground speed of a mob whose movementSpeed and forward input are both {@code movementSpeed}. */
	static double groundAcceleration(double movementSpeed) {
		return movementSpeed * movementSpeed * INPUT_SCALE;
	}

	static double steadyGroundSpeed(double movementSpeed) {
		return groundAcceleration(movementSpeed) / (1.0D - GROUND_DRAG);
	}

	/** The movementSpeed whose steady run leaves this velocity after drag; what a body already has in hand. */
	static double movementSpeedCarrying(double velocity) {
		return velocity > 0.0D ? Math.sqrt(velocity * (1.0D - GROUND_DRAG) / (GROUND_DRAG * INPUT_SCALE)) : 0.0D;
	}

	/**
	 * Off-ground speed that lets a mob hold, but never exceed, its own running pace in the air, capped
	 * at what a sprinting player's input provides. Vanilla multiplies it by the mob's forward input.
	 */
	static float airSpeed(double movementSpeed) {
		if (!(movementSpeed > 0.0D)) {
			return 0.02F;
		}
		double hold = steadyGroundSpeed(movementSpeed) * (1.0D - AIR_DRAG);
		double wanted = Math.min(PLAYER_AIR_ACCELERATION, hold);
		return (float) Math.max(0.02D, wanted / (movementSpeed * INPUT_SCALE));
	}

	/**
	 * @param velocity   current horizontal speed toward the ledge (after last tick's drag)
	 * @param movementSpeed commanded movementSpeed for this tick
	 * @param riseAt     distance until the body touches the ledge
	 * @param sprintRoom whether the ground past the ledge can absorb a sprint jump
	 */
	static Decision decide(double velocity, double movementSpeed, double riseAt, boolean sprintRoom) {
		if (!(riseAt < Double.POSITIVE_INFINITY)) {
			return Decision.RUN;
		}
		double run = Math.max(0.0D, velocity) + groundAcceleration(movementSpeed);
		double air = Math.min(PLAYER_AIR_ACCELERATION, steadyGroundSpeed(movementSpeed) * (1.0D - AIR_DRAG));
		double sprintReach = twoTickReach(run + SPRINT_JUMP_IMPULSE, air);
		if (sprintRoom && riseAt >= sprintReach) {
			// Waiting one more tick would arrive too early for the higher speed.
			return riseAt - run < sprintReach ? Decision.SPRINT_JUMP : Decision.RUN;
		}
		return riseAt - run < twoTickReach(run, air) ? Decision.JUMP : Decision.RUN;
	}

	private static double twoTickReach(double firstMove, double air) {
		return firstMove + firstMove * GROUND_DRAG + air;
	}
}
