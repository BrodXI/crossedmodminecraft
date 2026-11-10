package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CrossedGroundPaceTest {
	@Test
	void rampsIntoStraightRunningWithoutInstantMaxSpeed() {
		double speed = 0.0D;
		for (int tick = 0; tick < 6; tick++) {
			double next = CrossedGroundPace.next(speed, 1.16D, 8.0D, 0.0F, true).speed();
			assertTrue(next >= speed && next - speed <= 0.26D, "bounded gradual acceleration");
			speed = next;
		}
		assertTrue(speed > 1.16D, "open supported straight corridor can exceed ordinary walking pace");
		assertTrue(speed <= 1.16D * 1.08D + 1.0E-7D);
	}

	@Test
	void brakesBeforeSharpCornerButNotEveryStraightWaypoint() {
		double straight = CrossedGroundPace.next(1.16D, 1.16D, 4.0D, 0, false).speed();
		double reverse = CrossedGroundPace.next(straight, 1.16D, 4.0D, 170.0F, false).speed();
		double straightWaypoint = CrossedGroundPace.next(straight, 1.16D, 0.4D, 0.0F, false).speed();
		double tightWaypoint = CrossedGroundPace.next(straight, 1.16D, 0.4D, 75.0F, false).speed();
		assertTrue(reverse < straight && tightWaypoint < straight);
		assertEquals(straight, straightWaypoint, 1.0E-8D,
				"a short straight path node is not the final stop in a continuous chase");
		assertEquals(75.0F, CrossedGroundPace.next(straight, 1.16D, 4.0D, 10.0F, false).maxTurnDegrees());
	}

	@Test
	void invalidOrZeroMotionNeverCreatesVelocity() {
		assertEquals(0.0D, CrossedGroundPace.next(Double.NaN, 1.16D, 5, 0, true).speed());
		assertEquals(0.0D, CrossedGroundPace.next(1, 0, 5, 0, true).speed());
		assertEquals(0.0D, CrossedGroundPace.next(1, Double.POSITIVE_INFINITY, 5, 0, true).speed());
	}
}
