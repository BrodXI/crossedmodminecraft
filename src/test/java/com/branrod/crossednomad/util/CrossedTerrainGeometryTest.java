package com.branrod.crossednomad.util;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class CrossedTerrainGeometryTest {
	@Test
	void portalsCobwebsAndClimbablesInvalidateGravityOnlyFalls() {
		assertTrue(CrossedTerrainGeometry.fallAlteringClassification(true, false, false, false));
		assertTrue(CrossedTerrainGeometry.fallAlteringClassification(false, true, false, false));
		assertTrue(CrossedTerrainGeometry.fallAlteringClassification(false, false, true, false));
		assertTrue(CrossedTerrainGeometry.fallAlteringClassification(false, false, false, true));
		assertFalse(CrossedTerrainGeometry.fallAlteringClassification(false, false, false, false));
	}

	@Test
	void bouncingSupportsCannotBeAtomicDropLandings() {
		assertTrue(CrossedTerrainGeometry.bouncingLandingClassification(true, false));
		assertTrue(CrossedTerrainGeometry.bouncingLandingClassification(false, true));
		assertTrue(CrossedTerrainGeometry.bouncingLandingClassification(true, true));
		assertFalse(CrossedTerrainGeometry.bouncingLandingClassification(false, false));
	}
}
