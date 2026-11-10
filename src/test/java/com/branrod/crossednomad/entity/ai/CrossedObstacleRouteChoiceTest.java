package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class CrossedObstacleRouteChoiceTest {
	@Test
	void certifiedDirectClimbBeatsLongSafeWalkaround() {
		assertTrue(CrossedObstacleRouteChoice.preferCertifiedClimb(130.0D, 43.0D, true));
	}

	@Test
	void shortWalkRemainsPreferredAndMarginalClimbDoesNotThrash() {
		assertFalse(CrossedObstacleRouteChoice.preferCertifiedClimb(40.0D, 43.0D, true));
		assertFalse(CrossedObstacleRouteChoice.preferCertifiedClimb(50.0D, 43.0D, true));
	}

	@Test
	void partialClimbAndUnknownCostsCannotDisplaceSafeDetour() {
		assertFalse(CrossedObstacleRouteChoice.preferCertifiedClimb(200.0D, 15.0D, false));
		assertFalse(CrossedObstacleRouteChoice.preferCertifiedClimb(200.0D, Double.NaN, true));
		assertFalse(CrossedObstacleRouteChoice.preferCertifiedClimb(Double.POSITIVE_INFINITY, 20.0D, true));
		assertFalse(CrossedObstacleRouteChoice.preferCertifiedClimb(0.0D, 20.0D, true));
	}
}
