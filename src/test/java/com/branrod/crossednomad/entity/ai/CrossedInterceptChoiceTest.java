package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

final class CrossedInterceptChoiceTest {
	private static final BlockPos PLAYER = new BlockPos(10, 70, 0);

	@Test
	void phase4BTracksRunningCourseAheadOfPlayerRatherThanFollowingCurrentFootprint() {
		assertEquals(new BlockPos(13, 70, 0),
				CrossedInterceptChoice.select(PLAYER, new BlockPos(13, 70, 0),
						new Vec3d(0.25D, 0.0D, 0.0D), new Vec3d(0.5D, 70.0D, 0.5D), true));
	}

	@Test
	void phase4BDoesNotLeadInvisibleStationaryNearOrImplausiblyFarTargets() {
		BlockPos forecast = PLAYER.east(3);
		Vec3d playerSpeed = new Vec3d(0.25D, 0.0D, 0.0D);
		assertEquals(PLAYER, CrossedInterceptChoice.select(
				PLAYER, forecast, playerSpeed, new Vec3d(0.5D, 70, 0.5D), false));
		assertEquals(PLAYER, CrossedInterceptChoice.select(
				PLAYER, forecast, Vec3d.ZERO, new Vec3d(0.5D, 70, 0.5D), true));
		assertEquals(PLAYER, CrossedInterceptChoice.select(
				PLAYER, forecast, playerSpeed, new Vec3d(8.5D, 70, 0.5D), true));
		assertEquals(PLAYER, CrossedInterceptChoice.select(
				PLAYER, forecast, playerSpeed, new Vec3d(-100, 70, 0.5D), true));
		assertEquals(PLAYER, CrossedInterceptChoice.select(
				PLAYER, PLAYER.east(8), playerSpeed, new Vec3d(0.5D, 70, 0.5D), true));
	}

	@Test
	void phase4BCourseReversalRejectsStaleLeadAndTriggersBoundedReplan() {
		assertEquals(PLAYER, CrossedInterceptChoice.select(
				PLAYER, PLAYER.east(3), new Vec3d(-0.25D, 0, 0),
				new Vec3d(0.5D, 70, 0.5D), true));
		assertFalse(CrossedInterceptChoice.stillOnInterceptCourse(PLAYER.east(4), PLAYER.west(1)),
				"FIRST WRONG TRANSITION: a sudden player cutback must invalidate the old ahead-of-player route");
		assertTrue(CrossedInterceptChoice.stillOnInterceptCourse(PLAYER.east(4), PLAYER.east(2)),
				"minor course jitter must not reset an otherwise useful intercept route");
		assertFalse(CrossedInterceptChoice.stillMovingTowardIntercept(
				PLAYER.east(3), PLAYER, PLAYER, Vec3d.ZERO),
				"FIRST WRONG TRANSITION: a stopped player invalidates even a nearby frozen future interception");
		assertFalse(CrossedInterceptChoice.stillMovingTowardIntercept(
				PLAYER.east(3), PLAYER.west(1), PLAYER, new Vec3d(-0.25D, 0, 0)),
				"FIRST WRONG TRANSITION: reversing within the old spatial tolerance must abandon the stale intercept");
		assertTrue(CrossedInterceptChoice.stillMovingTowardIntercept(
				PLAYER.east(3), PLAYER.east(2), PLAYER, new Vec3d(0.25D, 0, 0)),
				"minor forward drift on a sustained course retains the already certified interception");
	}
}
