package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

final class PursuitTargetPredictorTest {
	private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000002");

	@Test
	void stationaryTargetPredictsItsOwnStand() {
		PursuitTargetPredictor predictor = new PursuitTargetPredictor();
		for (long tick = 100L; tick <= 110L; tick++) {
			predictor.observe(PLAYER, new Vec3d(10.5D, 64.0D, 3.5D), true, tick);
		}

		assertEquals(new BlockPos(10, 64, 3), predictor.predict(new Vec3d(0.5D, 64.0D, 3.5D), 110L));
	}

	@Test
	void runningTargetIsLedAlongItsTravelDirection() {
		PursuitTargetPredictor predictor = run(PLAYER, 0.25D, 100L, 110L, 20.5D);

		BlockPos predicted = predictor.predict(new Vec3d(8.0D, 64.0D, 3.5D), 110L);

		// 15-tick horizon (the pursuer is far behind) at 0.25 blocks/tick leads 3.75 blocks ahead.
		assertEquals(new BlockPos((int) Math.floor(23.0D + 3.75D), 64, 3), predicted,
				"a running player should be intercepted where they are going, not chased at their current block");
	}

	@Test
	void leadIsCappedForVeryFastTargets() {
		PursuitTargetPredictor predictor = run(PLAYER, 0.5D, 100L, 110L, 20.5D);

		BlockPos predicted = predictor.predict(new Vec3d(0.0D, 64.0D, 3.5D), 110L);

		assertEquals((int) Math.floor(25.5D + PursuitTargetPredictor.MAX_LEAD), predicted.getX());
	}

	@Test
	void closePursuerUsesAShortHorizon() {
		PursuitTargetPredictor predictor = run(PLAYER, 0.25D, 100L, 110L, 20.5D);

		BlockPos predicted = predictor.predict(new Vec3d(21.0D, 64.0D, 3.5D), 110L);

		// Two blocks behind -> 8-tick horizon -> 2 blocks of lead.
		assertEquals(new BlockPos(25, 64, 3), predicted);
	}

	@Test
	void midJumpPredictionKeepsTheLastGroundedHeight() {
		PursuitTargetPredictor predictor = new PursuitTargetPredictor();
		predictor.observe(PLAYER, new Vec3d(10.5D, 85.0D, 3.5D), true, 100L);
		predictor.observe(PLAYER, new Vec3d(10.5D, 85.9D, 3.5D), false, 101L);
		predictor.observe(PLAYER, new Vec3d(10.5D, 86.2D, 3.5D), false, 102L);

		assertEquals(85, predictor.predict(new Vec3d(10.5D, 85.0D, 0.5D), 102L).getY(),
				"a player's jump apex is not a stand Named should route toward");
	}

	@Test
	void directionReversalIsFollowedWithinTheVelocityWindow() {
		PursuitTargetPredictor predictor = new PursuitTargetPredictor();
		double x = 20.5D;
		long tick = 100L;
		for (; tick <= 110L; tick++, x += 0.25D) {
			predictor.observe(PLAYER, new Vec3d(x, 64.0D, 3.5D), true, tick);
		}
		for (; tick <= 121L; tick++, x -= 0.25D) {
			predictor.observe(PLAYER, new Vec3d(x, 64.0D, 3.5D), true, tick);
		}
		double current = x + 0.25D;

		BlockPos predicted = predictor.predict(new Vec3d(0.5D, 64.0D, 3.5D), 121L);

		assertTrue(predicted.getX() < Math.floor(current),
				"after the player turns back, prediction must lead along the new heading: " + predicted + " current=" + current);
	}

	@Test
	void sustainedCutbackIsVisibleBeforeTheLongVelocityWindowCancelsOut() {
		PursuitTargetPredictor predictor = new PursuitTargetPredictor();
		double x = 10.5D;
		for (long tick = 100L; tick <= 110L; tick++, x += 0.25D) {
			predictor.observe(PLAYER, new Vec3d(x, 64.0D, 3.5D), true, tick);
		}
		for (long tick = 111L; tick <= 115L; tick++, x -= 0.25D) {
			predictor.observe(PLAYER, new Vec3d(x, 64.0D, 3.5D), true, tick);
		}

		Vec3d velocity = predictor.velocity(115L);

		assertTrue(velocity.x < -0.03D,
				"FIRST WRONG TRANSITION: five sustained westbound ticks must not disappear as zero motion merely because the ten-tick window cancels the earlier eastbound run: " + velocity);
	}

	@Test
	void sustainedRightAngleTurnUsesTheRecentCourseBeforeRunUpCommitment() {
		PursuitTargetPredictor predictor = new PursuitTargetPredictor();
		double x = 10.5D;
		double z = 3.5D;
		for (long tick = 100L; tick <= 110L; tick++, x += 0.25D) {
			predictor.observe(PLAYER, new Vec3d(x, 64.0D, z), true, tick);
		}
		x -= 0.25D;
		for (long tick = 111L; tick <= 113L; tick++) {
			z += 0.25D;
			predictor.observe(PLAYER, new Vec3d(x, 64.0D, z), true, tick);
		}

		Vec3d velocity = predictor.velocity(113L);

		assertTrue(Math.abs(velocity.x) < 0.03D && velocity.z > 0.20D,
				"FIRST WRONG TRANSITION: three sustained northbound ticks after an eastbound run must expose the recent 90-degree course while autonomous run-up is still reversible: " + velocity);
	}

	@Test
	void recentCourseKeepsTheCommittedHeadingAsTheTurnBaseline() {
		PursuitTargetPredictor predictor = new PursuitTargetPredictor();
		double x = 20.5D;
		double z = 0.5D;
		for (long tick = 90L; tick <= 100L; tick++, x += 0.25D) {
			predictor.observe(PLAYER, new Vec3d(x, 64.0D, z), true, tick);
		}
		x -= 0.25D;
		for (long tick = 101L; tick <= 107L; tick++) {
			x += Math.cos(Math.toRadians(60.0D)) * 0.25D;
			z += Math.sin(Math.toRadians(60.0D)) * 0.25D;
			predictor.observe(PLAYER, new Vec3d(x, 64.0D, z), true, tick);
		}
		for (long tick = 108L; tick <= 110L; tick++) {
			x += Math.cos(Math.toRadians(100.0D)) * 0.25D;
			z += Math.sin(Math.toRadians(100.0D)) * 0.25D;
			predictor.observe(PLAYER, new Vec3d(x, 64.0D, z), true, tick);
		}

		Vec3d recent = predictor.recentVelocity(110L);
		double cosineFromEast = recent.x / recent.horizontalLength();

		assertTrue(cosineFromEast < 0.25881904510252074D,
				"FIRST WRONG TRANSITION: reversible run-up commitment must see the reliable recent course against its frozen EAST heading even after a gradual turn moved the long-window baseline: " + recent);
	}

	@Test
	void oneTickLateralNoiseCannotAgeIntoAFakeRecentTurn() {
		PursuitTargetPredictor predictor = new PursuitTargetPredictor();
		double x = 20.5D;
		double z = 0.5D;
		for (long tick = 90L; tick <= 100L; tick++, x += 0.25D) {
			predictor.observe(PLAYER, new Vec3d(x, 64.0D, z), true, tick);
		}
		x -= 0.25D;
		z += 0.40D;
		predictor.observe(PLAYER, new Vec3d(x, 64.0D, z), true, 101L);
		x += 0.05D;
		predictor.observe(PLAYER, new Vec3d(x, 64.0D, z), true, 102L);
		x += 0.05D;
		predictor.observe(PLAYER, new Vec3d(x, 64.0D, z), true, 103L);

		Vec3d recent = predictor.recentVelocity(103L);
		double cosineFromEast = recent.x / recent.horizontalLength();

		assertTrue(cosineFromEast > 0.25881904510252074D,
				"FIRST WRONG TRANSITION: after two consecutive EAST recovery ticks, an older one-tick lateral spike must not age into a false >75-degree course turn: " + recent);
	}

	@Test
	void normalizedFractionalSupportHeightDrivesGroundedPrediction() {
		PursuitTargetPredictor predictor = new PursuitTargetPredictor();
		predictor.observe(PLAYER, new Vec3d(10.5D, 7.0625D, 3.5D), true, 100L, 8);

		BlockPos predicted = predictor.predict(new Vec3d(0.5D, 8.0D, 3.5D), 100L);

		assertEquals(8, predicted.getY(),
				"FIRST WRONG TRANSITION: carpet/snow support must use the normalized logical feet Y, not floor(actorY), for elevated pursuit decisions");
	}

	@Test
	void unknownOrStaleTargetHasNoPrediction() {
		PursuitTargetPredictor predictor = new PursuitTargetPredictor();
		assertNull(predictor.predict(new Vec3d(0.5D, 64.0D, 0.5D), 100L));

		predictor.observe(PLAYER, new Vec3d(10.5D, 64.0D, 3.5D), true, 100L);
		assertNull(predictor.predict(new Vec3d(0.5D, 64.0D, 0.5D), 100L + PursuitTargetPredictor.MAX_SAMPLE_AGE_TICKS + 1L),
				"a target that has not been observed recently must not be extrapolated");
	}

	@Test
	void newTargetIdentityDiscardsThePreviousTargetsMotion() {
		PursuitTargetPredictor predictor = run(PLAYER, 0.25D, 100L, 110L, 20.5D);
		predictor.observe(OTHER, new Vec3d(-4.5D, 70.0D, 9.5D), true, 111L);

		assertEquals(new BlockPos(-5, 70, 9), predictor.predict(new Vec3d(0.5D, 70.0D, 0.5D), 111L));
	}

	@Test
	void implausibleDisplacementIsTreatedAsTeleportNotVelocity() {
		PursuitTargetPredictor predictor = run(PLAYER, 0.25D, 100L, 110L, 20.5D);
		predictor.observe(PLAYER, new Vec3d(60.5D, 64.0D, 3.5D), true, 111L);

		assertEquals(new BlockPos(60, 64, 3), predictor.predict(new Vec3d(0.5D, 64.0D, 3.5D), 111L),
				"a teleport or respawn must reset motion history instead of producing a huge lead");
	}

	private static PursuitTargetPredictor run(UUID id, double speed, long from, long to, double startX) {
		PursuitTargetPredictor predictor = new PursuitTargetPredictor();
		double x = startX;
		for (long tick = from; tick <= to; tick++, x += speed) {
			predictor.observe(id, new Vec3d(x, 64.0D, 3.5D), true, tick);
		}
		return predictor;
	}
}
