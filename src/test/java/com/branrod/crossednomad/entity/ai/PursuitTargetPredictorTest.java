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
