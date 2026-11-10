package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

final class CrossedPursuitWalkCommitmentTest {
	private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
	private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-0000000000c2");
	private static final BlockPos ORIGIN = new BlockPos(2, 8, 7);
	private static final BlockPos TARGET = new BlockPos(20, 8, 7);

	@Test
	void minorLateralZigzagsPreserveTheOriginalTargetAndRoute() {
		CrossedPursuitWalkCommitment commitment = committed();
		for (int tick = 101; tick < 123; tick++) {
			BlockPos target = TARGET.add(0, 0, tick % 2 == 0 ? 1 : -1);
			assertTrue(commitment.retain(PLAYER, target, Vec3d.ZERO, tick),
					"FIRST WRONG TRANSITION: one-block player zigzag must not restart a usable safe walking route");
		}
	}

	@Test
	void targetIdentityAndMeaningfulDeviationForceReconsideration() {
		CrossedPursuitWalkCommitment commitment = committed();
		assertFalse(commitment.retain(OTHER, TARGET, Vec3d.ZERO, 101));
		assertFalse(commitment.retain(PLAYER, TARGET.add(0, 0, 4), Vec3d.ZERO, 101));
		assertFalse(commitment.retain(PLAYER, TARGET.down(2), Vec3d.ZERO, 101));
		assertFalse(commitment.retain(PLAYER, TARGET, Vec3d.ZERO, 141));
	}

	@Test
	void sharpCourseReversalReplansEvenBeforeTheTargetMovesFar() {
		CrossedPursuitWalkCommitment commitment = new CrossedPursuitWalkCommitment();
		commitment.commit(PLAYER, ORIGIN, TARGET, new Vec3d(0.25D, 0.0D, 0.0D), 100);
		assertTrue(commitment.retain(PLAYER, TARGET.north(), new Vec3d(0.20D, 0.0D, 0.07D), 102));
		assertFalse(commitment.retain(PLAYER, TARGET.west(), new Vec3d(-0.25D, 0.0D, 0.0D), 103));
	}

	@Test
	void routeCannotBeRetainedAfterItIsCleared() {
		CrossedPursuitWalkCommitment commitment = committed();
		commitment.clear();
		assertFalse(commitment.retain(PLAYER, TARGET, Vec3d.ZERO, 101));
	}

	@Test
	void unfinishedForwardChaseCanReachItsExistingProbeDeadlineWithoutEarlyRepath() {
		BlockPos oldTarget = TARGET.east(2);
		BlockPos movingForward = TARGET.east(3);
		assertTrue(CrossedPursuitWalkCommitment.holdForwardUntilProbe(
				ORIGIN, TARGET, oldTarget, movingForward, 109L, 110L, 10),
				"straight advancing player must not force another vanilla search before the already-scheduled probe");
		assertFalse(CrossedPursuitWalkCommitment.holdForwardUntilProbe(
				ORIGIN, TARGET, oldTarget, movingForward, 110L, 110L, 10),
				"the existing 10-tick path refresh must never be postponed");
		assertFalse(CrossedPursuitWalkCommitment.holdForwardUntilProbe(
				ORIGIN, TARGET, oldTarget, movingForward, 109L, 0L, 10));
	}

	@Test
	void forwardHoldImmediatelyRejectsTurnsExcessiveDriftAndNearEndPaths() {
		BlockPos oldTarget = TARGET.east(2);
		assertFalse(CrossedPursuitWalkCommitment.holdForwardUntilProbe(
				ORIGIN, TARGET, oldTarget, oldTarget.west(), 105L, 110L, 10),
				"reversal must immediately reacquire the target");
		assertFalse(CrossedPursuitWalkCommitment.holdForwardUntilProbe(
				ORIGIN, TARGET, oldTarget, oldTarget.north(), 105L, 110L, 10),
				"a lateral turn is not forward progress");
		assertFalse(CrossedPursuitWalkCommitment.holdForwardUntilProbe(
				ORIGIN, TARGET, oldTarget, oldTarget.up(), 105L, 110L, 10));
		assertFalse(CrossedPursuitWalkCommitment.holdForwardUntilProbe(
				ORIGIN, TARGET, oldTarget, TARGET.east(5), 105L, 110L, 10));
		assertFalse(CrossedPursuitWalkCommitment.holdForwardUntilProbe(
				TARGET.west(2), TARGET, oldTarget, oldTarget.east(), 105L, 110L, 10),
				"near the endpoint the actor needs an immediate live-target path");
		assertFalse(CrossedPursuitWalkCommitment.holdForwardUntilProbe(
				ORIGIN, TARGET, oldTarget, oldTarget.east(), 105L, 110L, 1),
				"one remaining path node is not an active forward chase");
	}


	private static CrossedPursuitWalkCommitment committed() {
		CrossedPursuitWalkCommitment commitment = new CrossedPursuitWalkCommitment();
		commitment.commit(PLAYER, ORIGIN, TARGET, Vec3d.ZERO, 100);
		return commitment;
	}
}
