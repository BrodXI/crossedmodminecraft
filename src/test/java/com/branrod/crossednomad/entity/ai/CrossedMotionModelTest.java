package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Pins the physical inputs shared by live parkour execution and jump prediction. Both sides read
 * these from the model, so a drifted constant moves the simulator-vs-real fixtures together and
 * would not fail them; these assertions are the guard.
 */
final class CrossedMotionModelTest {
	@Test
	void commandedSpeedNeverDropsBelowTheReplayFloor() {
		assertEquals(1.25D, CrossedMotionModel.parkourCommandedSpeed(0.0D), 0.0D);
		assertEquals(1.25D, CrossedMotionModel.parkourCommandedSpeed(1.0D), 0.0D);
		assertEquals(1.25D, CrossedMotionModel.parkourCommandedSpeed(1.25D), 0.0D);
		assertEquals(1.6D, CrossedMotionModel.parkourCommandedSpeed(1.6D), 0.0D);
	}

	@Test
	void takeoffSeedScalesWithDistanceBetweenItsClamps() {
		BlockPos landing = new BlockPos(4, 4, 0);

		Vec3d far = CrossedMotionModel.takeoffVelocity(landing, 0.5D, 0.5D, 0.42D);
		assertEquals(0.48D, far.x, 1.0E-9D);
		assertEquals(0.0D, far.z, 1.0E-9D);
		assertEquals(0.42D, far.y, 0.0D);

		Vec3d interior = CrossedMotionModel.takeoffVelocity(landing, 2.5D, 0.5D, 0.42D);
		assertEquals(2.0D * 0.155D, interior.x, 1.0E-9D);

		Vec3d close = CrossedMotionModel.takeoffVelocity(landing, 4.2D, 0.5D, 0.42D);
		assertEquals(0.20D, close.x, 1.0E-9D);

		Vec3d onLanding = CrossedMotionModel.takeoffVelocity(landing, 4.5D, 0.5D, 0.42D);
		assertEquals(new Vec3d(0.0D, 0.42D, 0.0D), onLanding);
	}

	@Test
	void launchCellTakeoffSeedAimsFromTheLaunchCenter() {
		BlockPos launch = new BlockPos(0, 4, 0);
		BlockPos landing = new BlockPos(2, 4, 3);

		assertEquals(CrossedMotionModel.takeoffVelocity(landing, 0.5D, 0.5D, 0.42D),
				CrossedMotionModel.takeoffVelocity(launch, landing, 0.42D));
		assertEquals(new Vec3d(0.0D, 0.42D, 0.0D), CrossedMotionModel.takeoffVelocity(null, landing, 0.42D));
		assertEquals(new Vec3d(0.0D, 0.42D, 0.0D), CrossedMotionModel.takeoffVelocity(null, 0.5D, 0.5D, 0.42D));
	}

	@Test
	void replayReachEnvelopeIsTheModelEnvelope() {
		int[] verticalDeltas = {-2, -1, 0, 1};
		for (int verticalDelta : verticalDeltas) {
			for (boolean extendedRunUp : new boolean[] {false, true}) {
				double expected = extendedRunUp && verticalDelta <= 0 ? 4.0D * 4.0D : 3.5D * 3.5D;
				assertEquals(expected,
						CrossedMotionModel.maxHorizontalDistanceSquared(verticalDelta, extendedRunUp), 0.0D,
						"dy=" + verticalDelta + " extended=" + extendedRunUp);
				assertEquals(expected,
						PlayerParkourReplay.maxHorizontalDistanceSquared(verticalDelta, extendedRunUp), 0.0D,
						"replay must delegate dy=" + verticalDelta + " extended=" + extendedRunUp);
			}
		}
	}

	@Test
	void sprintKindIsOnlyTheLevelOrDropBandBeyondTheOrdinaryEnvelope() {
		BlockPos launch = new BlockPos(0, 4, 0);
		assertEquals(CrossedMotionModel.JumpKind.NORMAL, CrossedMotionModel.jumpKind(launch, new BlockPos(4, 4, 0)));
		assertEquals(CrossedMotionModel.JumpKind.NORMAL, CrossedMotionModel.jumpKind(launch, new BlockPos(3, 4, 2)));
		assertEquals(CrossedMotionModel.JumpKind.SPRINT, CrossedMotionModel.jumpKind(launch, new BlockPos(4, 4, 1)));
		assertEquals(CrossedMotionModel.JumpKind.SPRINT, CrossedMotionModel.jumpKind(launch, new BlockPos(4, 4, -2)));
		assertEquals(CrossedMotionModel.JumpKind.SPRINT, CrossedMotionModel.jumpKind(launch, new BlockPos(3, 2, 3)));
		assertEquals(CrossedMotionModel.JumpKind.NORMAL, CrossedMotionModel.jumpKind(launch, new BlockPos(4, 5, 1)),
				"a rising jump is never a sprint jump");
		assertEquals(CrossedMotionModel.JumpKind.NORMAL, CrossedMotionModel.jumpKind(null, new BlockPos(4, 4, 2)));
	}

	@Test
	void sprintEnvelopeExtendsOnlyExtendedLevelOrDropRunUpsToFourAndAHalfBlocks() {
		for (int verticalDelta = -2; verticalDelta <= 1; verticalDelta++) {
			for (boolean extendedRunUp : new boolean[] {false, true}) {
				double ordinary = CrossedMotionModel.maxHorizontalDistanceSquared(verticalDelta, extendedRunUp);
				assertEquals(ordinary,
						CrossedMotionModel.maxHorizontalDistanceSquared(verticalDelta, extendedRunUp, false), 0.0D,
						"the ordinary envelope is unchanged dy=" + verticalDelta + " extended=" + extendedRunUp);
				double expected = extendedRunUp && verticalDelta <= 0 ? 4.5D * 4.5D : ordinary;
				assertEquals(expected,
						CrossedMotionModel.maxHorizontalDistanceSquared(verticalDelta, extendedRunUp, true), 0.0D,
						"sprint dy=" + verticalDelta + " extended=" + extendedRunUp);
				assertEquals(expected,
						PlayerParkourReplay.maxHorizontalDistanceSquared(verticalDelta, extendedRunUp, true), 0.0D,
						"replay must delegate the sprint envelope dy=" + verticalDelta + " extended=" + extendedRunUp);
			}
		}
	}

	@Test
	void ordinaryTakeoffIsTheUnchangedSeedWithoutSprintOrHeadingWrite() {
		BlockPos landing = new BlockPos(4, 4, 2);
		CrossedMotionModel.Takeoff takeoff = CrossedMotionModel.takeoff(
				CrossedMotionModel.JumpKind.NORMAL, landing, 0.81D, 0.66D, 0.42D);

		assertFalse(takeoff.sprinting());
		assertEquals(CrossedMotionModel.takeoffVelocity(landing, 0.81D, 0.66D, 0.42D), takeoff.preJumpVelocity());
		assertEquals(takeoff.preJumpVelocity(), takeoff.launchVelocity(0.42D));
	}

	@Test
	void sprintTakeoffSplitsTheSeedInsteadOfStackingTheVanillaImpulse() {
		BlockPos landing = new BlockPos(4, 4, 2);
		double actorX = 0.81D;
		double actorZ = 0.66D;
		Vec3d seed = CrossedMotionModel.takeoffVelocity(landing, actorX, actorZ, 0.42D);
		double seedSpeed = Math.hypot(seed.x, seed.z);
		CrossedMotionModel.Takeoff takeoff = CrossedMotionModel.takeoff(
				CrossedMotionModel.JumpKind.SPRINT, landing, actorX, actorZ, 0.42D);

		assertTrue(takeoff.sprinting());
		assertEquals(0.48D, seedSpeed, 1.0E-9D, "fixture must sit at the existing maximum seed");
		Vec3d pre = takeoff.preJumpVelocity();
		assertEquals(seedSpeed - 0.2D, Math.hypot(pre.x, pre.z), 1.0E-9D,
				"the pre-jump momentum is the seed minus vanilla's sprint impulse");
		assertEquals(0.0D, pre.x * seed.z - pre.z * seed.x, 1.0E-12D, "pre-jump momentum keeps the seed direction");

		float radians = takeoff.yaw() * (float) (Math.PI / 180.0);
		Vec3d impulse = CrossedMotionModel.sprintJumpImpulse(takeoff.yaw());
		assertEquals(new Vec3d(-MathHelper.sin(radians) * 0.2, 0.0D, MathHelper.cos(radians) * 0.2), impulse,
				"the impulse is vanilla LivingEntity.jump's sprint term on the explicit yaw");
		Vec3d launched = takeoff.launchVelocity(0.42D);
		assertEquals(pre.x + impulse.x, launched.x, 0.0D);
		assertEquals(pre.z + impulse.z, launched.z, 0.0D);
		assertEquals(0.42D, launched.y, 0.0D);
		double launchedSpeed = Math.hypot(launched.x, launched.z);
		assertEquals(seedSpeed, launchedSpeed, 1.0E-3D,
				"pre-jump momentum plus the impulse reproduces the ordinary maximum, never 0.48 + 0.2");
		assertTrue(launchedSpeed < 0.481D, "launched=" + launchedSpeed);
	}

	@Test
	void sprintTakeoffYawIsTheMoveControlHeadingTowardTheLanding() {
		double actorX = 2.3D;
		double actorZ = -1.7D;
		for (BlockPos landing : new BlockPos[] {
				new BlockPos(6, 4, 0), new BlockPos(-3, 4, -4), new BlockPos(2, 4, 3), new BlockPos(-1, 4, 1)}) {
			double dx = landing.getX() + 0.5D - actorX;
			double dz = landing.getZ() + 0.5D - actorZ;
			float moveControlYaw = (float) (MathHelper.atan2(dz, dx) * 180.0F / (float) Math.PI) - 90.0F;
			// MoveControl.wrapDegrees normalizes the yaw it writes into [0, 360].
			if (moveControlYaw < 0.0F) {
				moveControlYaw += 360.0F;
			} else if (moveControlYaw > 360.0F) {
				moveControlYaw -= 360.0F;
			}
			CrossedMotionModel.Takeoff takeoff = CrossedMotionModel.takeoff(
					CrossedMotionModel.JumpKind.SPRINT, landing, actorX, actorZ, 0.42D);
			assertEquals(moveControlYaw, takeoff.yaw(), 0.0F, "landing=" + landing);
			Vec3d impulse = CrossedMotionModel.sprintJumpImpulse(takeoff.yaw());
			double alignment = (impulse.x * dx + impulse.z * dz) / (0.2D * Math.hypot(dx, dz));
			assertTrue(alignment > 0.9999D, "the impulse must point at the landing: " + landing + " " + alignment);
		}
	}

	@Test
	void vanillaMomentumTakeoffPreservesIncomingHorizontalVelocity() {
		BlockPos landing = new BlockPos(6, 4, 2);
		double actorX = 2.3D;
		double actorZ = -1.7D;
		double jumpVelocity = 0.42D;
		double[] samples = {-0.35D, -0.12D, 0.0D, 0.19D, 0.42D};

		for (double vx : samples) {
			for (double vz : samples) {
				Vec3d incoming = new Vec3d(vx, -0.08D, vz);
				CrossedMotionModel.Takeoff normal = CrossedMotionModel.momentumTakeoff(
						CrossedMotionModel.JumpKind.NORMAL, landing, actorX, actorZ, incoming);
				Vec3d normalLaunch = normal.launchVelocity(jumpVelocity);
				assertEquals(vx, normal.preJumpVelocity().x, 0.0D);
				assertEquals(vz, normal.preJumpVelocity().z, 0.0D);
				assertEquals(vx, normalLaunch.x, 0.0D,
						"mapped LivingEntity.jump preserves incoming X for a normal jump");
				assertEquals(vz, normalLaunch.z, 0.0D,
						"mapped LivingEntity.jump preserves incoming Z for a normal jump");
				assertEquals(jumpVelocity, normalLaunch.y, 0.0D,
						"mapped LivingEntity.jump replaces only vertical velocity");

				CrossedMotionModel.Takeoff sprint = CrossedMotionModel.momentumTakeoff(
						CrossedMotionModel.JumpKind.SPRINT, landing, actorX, actorZ, incoming);
				Vec3d impulse = CrossedMotionModel.sprintJumpImpulse(sprint.yaw());
				Vec3d sprintLaunch = sprint.launchVelocity(jumpVelocity);
				assertEquals(vx + impulse.x, sprintLaunch.x, 1.0E-12D);
				assertEquals(vz + impulse.z, sprintLaunch.z, 1.0E-12D);
				assertEquals(jumpVelocity, sprintLaunch.y, 0.0D);
			}
		}
	}

	@Test
	void moveControlYawStepUsesVanillaNinetyDegreeLimitAndWrap() {
		assertEquals(270.0F, CrossedMotionModel.moveControlYawStep(0.0F, 180.0F), 0.0F,
				"vanilla MathHelper.wrapDegrees chooses the negative half-turn at exactly 180 degrees");
		assertEquals(270.0F, CrossedMotionModel.moveControlYawStep(0.0F, -180.0F), 0.0F);
		assertEquals(10.0F, CrossedMotionModel.moveControlYawStep(350.0F, 10.0F), 0.0F);
		assertEquals(45.0F, CrossedMotionModel.moveControlYawStep(15.0F, 45.0F), 0.0F);
	}

	@Test
	void takeoffHeadingGateMatchesOneVanillaMoveControlTurn() {
		double actorX = 0.5D;
		double actorZ = 0.5D;
		double targetX = 4.5D;
		double targetZ = 0.5D;
		float desired = CrossedMotionModel.targetYaw(targetX, targetZ, actorX, actorZ);

		assertTrue(CrossedMotionModel.canMoveControlFaceTargetThisTick(
				desired, targetX, targetZ, actorX, actorZ));
		assertTrue(CrossedMotionModel.canMoveControlFaceTargetThisTick(
				MathHelper.wrapDegrees(desired + 90.0F), targetX, targetZ, actorX, actorZ));
		assertFalse(CrossedMotionModel.canMoveControlFaceTargetThisTick(
				MathHelper.wrapDegrees(desired + 90.01F), targetX, targetZ, actorX, actorZ));
		assertFalse(CrossedMotionModel.canMoveControlFaceTargetThisTick(
				MathHelper.wrapDegrees(desired + 180.0F), targetX, targetZ, actorX, actorZ));
	}

	@Test
	void linkAndLandingTouchdownTestsAgree() {
		BlockPos launch = new BlockPos(0, 4, 0);
		BlockPos landing = new BlockPos(3, 4, 0);
		PlayerParkourTrail.Link link = new PlayerParkourTrail.Link(launch, landing, 100L, 104L, 9.0D, 0);
		BlockPos adjacentRaised = new BlockPos(3, 5, 0);
		BlockPos distantRaised = new BlockPos(6, 5, 0);
		double[][] actors = {{3.5D, 4.0D, 0.5D}, {3.5D, 5.0D, 0.5D}, {0.5D, 4.0D, 0.5D}, {4.6D, 4.0D, 0.5D}};

		for (double[] actor : actors) {
			for (BlockPos stand : new BlockPos[] {null, adjacentRaised, distantRaised}) {
				double standY = stand == null ? Double.NaN : 5.0D;
				assertEquals(
						PlayerParkourReplay.touchdownCompletes(link, 4.0D, stand, standY, actor[0], actor[1], actor[2]),
						PlayerParkourReplay.touchdownCompletes(landing, 4.0D, stand, standY, actor[0], actor[1], actor[2]));
			}
		}
		assertTrue(PlayerParkourReplay.touchdownCompletes(landing, 4.0D, null, Double.NaN, 3.5D, 4.0D, 0.5D));
		assertTrue(PlayerParkourReplay.touchdownCompletes(landing, 4.0D, adjacentRaised, 5.0D, 3.5D, 5.0D, 0.5D));
		assertFalse(PlayerParkourReplay.touchdownCompletes(landing, 4.0D, distantRaised, 5.0D, 3.5D, 5.0D, 0.5D));
		assertFalse(PlayerParkourReplay.touchdownCompletes(landing, 4.0D, null, Double.NaN, 0.5D, 4.0D, 0.5D));
		assertFalse(PlayerParkourReplay.touchdownCompletes((PlayerParkourTrail.Link) null,
				4.0D, null, Double.NaN, 3.5D, 4.0D, 0.5D));
	}
}
