package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CrossedGroundCorridorTest {
	private static final double HALF = 0.3D;

	/** Height of each block column; NaN is a bottomless void. */
	private interface Heights { double at(int x, int z); }

	private static CrossedGroundCorridor.Terrain terrain(Heights heights) {
		return (x, z, footprint, feet, maxDrop, out) -> {
			double top = heights.at(x, z);
			out.ceiling = Double.POSITIVE_INFINITY;
			out.surface = Double.NEGATIVE_INFINITY;
			if (Double.isNaN(top) || top < feet - maxDrop) {
				return true;
			}
			if (top > feet + CrossedGroundCorridor.MAX_RISE) {
				out.surface = feet;
				out.ceiling = feet;
			} else {
				out.surface = top;
			}
			return true;
		};
	}

	private static CrossedGroundCorridor.Result run(Heights heights, double x, double z, double targetX, double targetZ) {
		return CrossedGroundCorridor.sweep(terrain(heights), x, 0.0D, z, targetX, targetZ, 32.0D, 3, HALF);
	}

	@Test
	void openGroundIsCertifiedToTheTargetWithoutAJump() {
		CrossedGroundCorridor.Result result = run((x, z) -> 0, 0.5D, 0.5D, 12.5D, 5.5D);
		assertTrue(result.complete());
		assertEquals(13.0D, result.clear(), 1.0E-6D);
		assertEquals(Double.POSITIVE_INFINITY, result.riseAt());
	}

	@Test
	void reportsWhereTheBodyTouchesTheFirstTwoLedges() {
		CrossedGroundCorridor.Result result = run((x, z) -> x >= 8 ? 2 : x >= 4 ? 1 : 0, 0.5D, 0.5D, 12.5D, 0.5D);
		assertTrue(result.complete());
		assertEquals(4.0D - HALF - 0.5D, result.riseAt(), 1.0E-6D);
		assertEquals(8.0D - HALF - 0.5D, result.nextRiseAt(), 1.0E-6D);
		assertEquals(2.0D, result.endFeet());
	}

	@Test
	void runsOffSurvivableDropsButNeverDeeperOnes() {
		assertTrue(run((x, z) -> x >= 4 ? -3 : 0, 0.5D, 0.5D, 9.5D, 0.5D).complete());
		CrossedGroundCorridor.Result cliff = run((x, z) -> x >= 4 ? -4 : 0, 0.5D, 0.5D, 9.5D, 0.5D);
		assertFalse(cliff.complete());
		assertTrue(cliff.noFloor());
		assertTrue(cliff.clear() <= 3.5D, "the certified travel must end while the body centre is still carried");
	}

	@Test
	void wallsEndTheRunAsObstaclesNotAsMissingFloor() {
		CrossedGroundCorridor.Result wall = run((x, z) -> x == 5 ? 2 : 0, 0.5D, 0.5D, 9.5D, 0.5D);
		assertFalse(wall.complete());
		assertFalse(wall.noFloor());
		assertTrue(wall.clear() < 5.0D - HALF);
	}

	@Test
	void doesNotCutADiagonalAcrossAVoidCorner() {
		Heights corner = (x, z) -> x >= 3 && z <= 2 ? Double.NaN : 0;
		assertFalse(run(corner, 1.5D, 1.5D, 5.5D, 4.5D).complete());
		assertTrue(run(corner, 1.5D, 3.5D, 5.5D, 3.5D).complete(), "the supported way round stays available");
	}

	@Test
	void aBodyOverhangingALipMayStepBackOntoIt() {
		Heights ledge = (x, z) -> x >= 1 ? Double.NaN : 0;
		assertTrue(run(ledge, 1.2D, 0.5D, 0.5D, 0.5D).complete());
		assertFalse(run(ledge, 1.2D, 0.5D, 3.5D, 0.5D).complete());
	}

	@Test
	void reportsWhereHalfTheBodyHangsOverAVoid() {
		Heights seam = (x, z) -> x == 4 && z <= 1 ? Double.NaN : 0;
		CrossedGroundCorridor.Result lip = run(seam, 0.5D, 2.1D, 8.5D, 2.1D);
		assertTrue(lip.complete(), "the centre itself stays on the floor");
		assertEquals(4.0D - HALF - 0.5D, lip.overhangAt(), 0.36D);
		assertEquals(Double.POSITIVE_INFINITY, run(seam, 0.5D, 2.35D, 8.5D, 2.35D).overhangAt());
	}

	@Test
	void aDiagonalChainOfSingleStepsHangsOverItsVoidCorners() {
		Heights stairs = (x, z) -> x == z ? -x : Double.NaN;
		assertTrue(run(stairs, 0.5D, 0.5D, 2.5D, 2.5D).overhangAt() < 1.0D);
	}

	@Test
	void aLedgeOnlyTheBodysSideMeetsIsACornerNotAStep() {
		Heights corner = (x, z) -> x <= 2 && z >= 1 && z <= 3 ? 1 : 0;
		CrossedGroundCorridor.Result graze = run(corner, 3.16D, 0.5D, 3.16D, 6.5D);
		assertFalse(graze.complete());
		assertFalse(graze.noFloor());
		assertTrue(run(corner, 3.35D, 0.5D, 3.35D, 6.5D).complete());
		assertTrue(run(corner, 2.5D, 0.5D, 2.5D, 6.5D).complete(), "a ledge under the centre is still jumped");
	}

	@Test
	void invalidInputIsNeverCertified() {
		assertFalse(run((x, z) -> 0, 0.5D, 0.5D, Double.NaN, 0.5D).complete());
	}
}
