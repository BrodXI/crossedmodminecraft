package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CrossedJumpTimingTest {
	/** Named chase movementSpeed: 0.30 attribute at 1.16. */
	private static final double MOVEMENT = 0.348D;

	@Test
	void steadySpeedMatchesTheMeasuredNamedPace() {
		assertEquals(0.2614D, CrossedJumpTiming.steadyGroundSpeed(MOVEMENT), 5.0E-4D);
	}

	@Test
	void airInputNeverExceedsASprintingPlayersOrTheRunningPace() {
		for (double movement = 0.1D; movement <= 0.6D; movement += 0.05D) {
			double acceleration = CrossedJumpTiming.airSpeed(movement) * movement * CrossedJumpTiming.INPUT_SCALE;
			assertTrue(acceleration <= Math.max(CrossedJumpTiming.PLAYER_AIR_ACCELERATION,
					0.02D * movement * CrossedJumpTiming.INPUT_SCALE) + 1.0E-9D);
		}
		assertEquals(0.02F, CrossedJumpTiming.airSpeed(0.0D), 0.0F);
	}

	@Test
	void levelGroundNeverJumps() {
		assertEquals(CrossedJumpTiming.Decision.RUN,
				CrossedJumpTiming.decide(0.14D, MOVEMENT, Double.POSITIVE_INFINITY, true));
	}

	/** From any phase of a steady run, the body must be above the ledge before it reaches the face. */
	@Test
	void aRunningBodyClearsTheLedgeWithoutTouchingItsFace() {
		double carried = CrossedJumpTiming.steadyGroundSpeed(MOVEMENT) * CrossedJumpTiming.GROUND_DRAG;
		for (boolean sprintRoom : new boolean[] {false, true}) {
			for (double start = 6.0D; start < 6.3D; start += 0.01D) {
				double left = start;
				double velocity = carried;
				CrossedJumpTiming.Decision decision;
				while ((decision = CrossedJumpTiming.decide(velocity, MOVEMENT, left, sprintRoom))
						== CrossedJumpTiming.Decision.RUN) {
					double step = velocity + CrossedJumpTiming.groundAcceleration(MOVEMENT);
					left -= step;
					velocity = step * CrossedJumpTiming.GROUND_DRAG;
					assertTrue(left > 0.0D, "ran into the ledge before jumping");
				}
				double move = velocity + CrossedJumpTiming.groundAcceleration(MOVEMENT)
						+ (decision == CrossedJumpTiming.Decision.SPRINT_JUMP ? CrossedJumpTiming.SPRINT_JUMP_IMPULSE : 0.0D);
				double air = CrossedJumpTiming.airSpeed(MOVEMENT) * MOVEMENT * CrossedJumpTiming.INPUT_SCALE;
				double afterTwo = left - move - (move * CrossedJumpTiming.GROUND_DRAG + air);
				assertTrue(afterTwo >= -1.0E-6D, "touched the face while still below +1.0: " + afterTwo);
				assertTrue(afterTwo < 0.75D, "jumped needlessly early: " + afterTwo);
			}
		}
	}

	@Test
	void interceptSolvesTheMeetingPointAndStaysBounded() {
		assertEquals(18.0D, CrossedPursuitSteering.interceptTicks(10, 0, 0, 0.2D, 0.26D), 1.0E-9D);
		double crossing = CrossedPursuitSteering.interceptTicks(2.0D, 0.0D, 0.0D, 0.1D, 0.26D);
		assertEquals(0.26D * crossing, Math.hypot(2.0D, 0.1D * crossing), 1.0E-6D);
		assertEquals(2.0D / 0.26D, CrossedPursuitSteering.interceptTicks(2.0D, 0.0D, 0.3D, 0.0D, 0.26D), 1.0E-9D,
				"a faster runner has no meeting point; lead only by the closing horizon");
		assertEquals(0.0D, CrossedPursuitSteering.interceptTicks(5, 0, 0.1D, 0, 0.0D));
	}

	@Test
	void carriedPaceIsTheOneThatWouldHoldTheSameRun() {
		double movementSpeed = 0.37D;
		double afterDrag = CrossedJumpTiming.steadyGroundSpeed(movementSpeed) * CrossedJumpTiming.GROUND_DRAG;
		assertEquals(movementSpeed, CrossedJumpTiming.movementSpeedCarrying(afterDrag), 1.0E-9D);
		assertEquals(0.0D, CrossedJumpTiming.movementSpeedCarrying(-0.1D));
	}
}
