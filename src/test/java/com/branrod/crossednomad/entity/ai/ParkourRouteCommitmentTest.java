package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;

final class ParkourRouteCommitmentTest {
	private static final BlockPos A = new BlockPos(0, 10, 0);
	private static final BlockPos B = new BlockPos(3, 10, 0);
	private static final BlockPos C = new BlockPos(6, 10, 1);
	private static final BlockPos D = new BlockPos(9, 10, 1);
	private static final BlockPos TARGET = new BlockPos(14, 10, 1);

	@Test
	void completedHopHandsOverTheNextPlannedHopWithoutReplanning() {
		ParkourRouteCommitment commitment = committed(100L);
		commitment.onHopCompleted(B, 112L);

		ParkourRouteCommitment.Retention retention = commitment.retain(B, TARGET, 112L);

		assertEquals(ParkourRouteCommitment.Kind.RETAIN, retention.kind(), retention.reason());
		assertEquals(C, retention.nextLanding());
		assertEquals(2, commitment.remainingHops());
	}

	@Test
	void landingOneBlockShortOfTheNominalCellStillContinuesTheRoute() {
		ParkourRouteCommitment commitment = committed(100L);
		commitment.onHopCompleted(B, 112L);

		ParkourRouteCommitment.Retention retention = commitment.retain(B.west(), TARGET, 112L);

		assertEquals(ParkourRouteCommitment.Kind.RETAIN, retention.kind(),
				"replay COMPLETE fires within the landing radius, so the next launch may be a neighbour cell");
	}

	@Test
	void retainedHopKeepsItsPlannedRunUpToTheTakeoffEdge() {
		ParkourRouteCommitment commitment = new ParkourRouteCommitment();
		BlockPos takeoffEdge = new BlockPos(5, 10, 0);
		BlockPos farCrown = new BlockPos(8, 10, 0);
		List<PlayerParkourTrail.Link> hops = List.of(
				new PlayerParkourTrail.Link(A, B, 100L, 100L, 9.0D, 0),
				new PlayerParkourTrail.Link(takeoffEdge, farCrown, 100L, 100L, 9.0D, 0));
		commitment.commit(new AutonomousParkourPlanner.Route(hops, 5.0D, TARGET, 0, 0), 100L);
		commitment.onHopCompleted(B, 112L);

		ParkourRouteCommitment.Retention retention = commitment.retain(B, TARGET, 112L);

		assertEquals(ParkourRouteCommitment.Kind.RETAIN, retention.kind(), retention.reason());
		assertEquals(takeoffEdge, retention.nextHop().launch(),
				"Named lands on the crown's near side; the retained hop still runs up to the far edge");
		assertEquals(farCrown, retention.nextLanding());
	}

	@Test
	void standFarFromTheExpectedLaunchReplans() {
		ParkourRouteCommitment commitment = committed(100L);
		commitment.onHopCompleted(B, 112L);

		assertReplan(commitment.retain(new BlockPos(3, 10, 3), TARGET, 112L), "off-route");
	}

	@Test
	void exhaustedRouteReplans() {
		ParkourRouteCommitment commitment = committed(100L);
		commitment.onHopCompleted(B, 112L);
		commitment.onHopStarted(112L);
		commitment.onHopCompleted(C, 124L);
		assertEquals(ParkourRouteCommitment.Kind.RETAIN, commitment.retain(C, TARGET, 124L).kind());
		commitment.onHopStarted(124L);
		commitment.onHopCompleted(D, 136L);

		assertReplan(commitment.retain(D, TARGET, 136L), "exhausted");
	}

	@Test
	void routeLeftIdleAfterALandingReplans() {
		ParkourRouteCommitment commitment = committed(100L);
		commitment.onHopCompleted(B, 112L);

		assertReplan(commitment.retain(B, TARGET, 112L + ParkourRouteCommitment.ROUTE_IDLE_TICKS + 1L), "idle");
	}

	@Test
	void playerRunningAheadAlongTheRouteKeepsIt() {
		ParkourRouteCommitment commitment = committed(100L);
		commitment.onHopCompleted(B, 112L);

		ParkourRouteCommitment.Retention retention = commitment.retain(B, new BlockPos(18, 10, 2), 112L);

		assertEquals(ParkourRouteCommitment.Kind.RETAIN, retention.kind(),
				"forward target motion is not a reason to forget route intent: " + retention.reason());
	}

	@Test
	void playerTurningAwayFromTheRouteReplans() {
		ParkourRouteCommitment commitment = committed(100L);
		commitment.onHopCompleted(B, 112L);

		assertReplan(commitment.retain(B, new BlockPos(2, 10, 12), 112L), "target-turned");
	}

	@Test
	void remainingRouteThatNoLongerClosesOnThePlayerReplans() {
		ParkourRouteCommitment commitment = committed(100L);
		commitment.onHopCompleted(B, 112L);

		// Still roughly ahead, but now off to the side where the route's end is farther than here.
		assertReplan(commitment.retain(B, new BlockPos(6, 10, -5), 112L), "no-progress");
	}

	@Test
	void descendingNextHopUnderAnElevatedTargetIsReconsidered() {
		ParkourRouteCommitment commitment = new ParkourRouteCommitment();
		BlockPos lowerC = new BlockPos(6, 9, 1);
		commitment.commit(route(A, B, lowerC, new BlockPos(9, 9, 1)), 100L);
		commitment.onHopCompleted(B, 112L);

		assertReplan(commitment.retain(B, TARGET, 112L), "elevation");
	}

	@Test
	void unexpectedCompletionOrAbortClearsTheRoute() {
		ParkourRouteCommitment commitment = committed(100L);
		commitment.onHopCompleted(new BlockPos(3, 10, 3), 112L);
		assertFalse(commitment.isActive(), "a landing that is not the planned hop invalidates the route");

		commitment = committed(100L);
		commitment.clear();
		assertEquals(ParkourRouteCommitment.Kind.NONE, commitment.retain(A, TARGET, 101L).kind());
	}

	private static ParkourRouteCommitment committed(long now) {
		ParkourRouteCommitment commitment = new ParkourRouteCommitment();
		commitment.commit(route(A, B, C, D), now);
		assertTrue(commitment.isActive());
		return commitment;
	}

	private static AutonomousParkourPlanner.Route route(BlockPos... stands) {
		List<PlayerParkourTrail.Link> hops = new java.util.ArrayList<>();
		for (int i = 1; i < stands.length; i++) {
			BlockPos from = stands[i - 1];
			BlockPos to = stands[i];
			int dx = to.getX() - from.getX();
			int dz = to.getZ() - from.getZ();
			hops.add(new PlayerParkourTrail.Link(from, to, 100L, 100L, dx * dx + dz * dz, to.getY() - from.getY()));
		}
		return new AutonomousParkourPlanner.Route(hops, 5.0D, TARGET, 0, 0);
	}

	private static void assertReplan(ParkourRouteCommitment.Retention retention, String reason) {
		assertEquals(ParkourRouteCommitment.Kind.REPLAN, retention.kind(), "expected replan " + reason);
		assertEquals(reason, retention.reason());
	}
}
