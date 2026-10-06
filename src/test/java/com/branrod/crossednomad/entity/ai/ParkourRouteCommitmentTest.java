package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

final class ParkourRouteCommitmentTest {
	private static final BlockPos A = new BlockPos(0, 10, 0);
	private static final BlockPos B = new BlockPos(3, 10, 0);
	private static final BlockPos C = new BlockPos(6, 10, 1);
	private static final BlockPos D = new BlockPos(9, 10, 1);
	private static final BlockPos TARGET = new BlockPos(14, 10, 1);
	private static final UUID PLAYER_A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
	private static final UUID PLAYER_B = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
	private static final Vec3d EAST = new Vec3d(0.2D, 0.0D, 0.0D);
	private static final Vec3d NORTH = new Vec3d(0.0D, 0.0D, 0.2D);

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
	void shorterPredictionLeadAlongTheSamePursuitLineDoesNotLookLikeATargetTurn() {
		ParkourRouteCommitment commitment = committed(100L);
		commitment.onHopCompleted(B, 112L);

		ParkourRouteCommitment.Retention retention = commitment.retain(B, new BlockPos(10, 10, 1), 112L);

		assertEquals(ParkourRouteCommitment.Kind.RETAIN, retention.kind(),
				"the predictor can shorten its lead as Named closes distance without the player reversing course: " + retention.reason());
	}

	@Test
	void playerTurningDuringRunUpInvalidatesTheActiveHopBeforeTakeoff() {
		ParkourRouteCommitment commitment = committedFor(PLAYER_A, 100L);
		PlayerParkourTrail.Link active = new PlayerParkourTrail.Link(A, B, 100L, 100L, 9.0D, 0);

		assertReplan(commitment.reconsiderActiveRunUp(
				A.east(), new BlockPos(1, 10, 14), PLAYER_A, active, 104L), "target-turned");
	}

	@Test
	void playerCourseTurnDuringRunUpInvalidatesBeforeThePositionRaySwings() {
		ParkourRouteCommitment commitment = committedFor(PLAYER_A, EAST, 100L);
		PlayerParkourTrail.Link active = new PlayerParkourTrail.Link(A, B, 100L, 100L, 9.0D, 0);

		assertReplan(commitment.reconsiderActiveRunUp(
				A.east(), new BlockPos(14, 10, 7), PLAYER_A, NORTH, active, 104L), "target-turned");
	}

	@Test
	void playerClosingInsideTheCommittedLandingDuringRunUpReplansBeforeTakeoff() {
		ParkourRouteCommitment commitment = committedFor(PLAYER_A, EAST, 100L);
		PlayerParkourTrail.Link active = new PlayerParkourTrail.Link(A, B, 100L, 100L, 9.0D, 0);

		assertReplan(commitment.reconsiderActiveRunUp(
				A.east(), new BlockPos(2, 10, 0), PLAYER_A, EAST, active, 104L), "no-progress");
	}

	@Test
	void targetRisingAboveADescendingActiveRunUpReplansBeforeTakeoff() {
		BlockPos lowerB = new BlockPos(3, 8, 0);
		BlockPos lowerC = new BlockPos(6, 8, 0);
		ParkourRouteCommitment commitment = new ParkourRouteCommitment();
		commitment.commit(routeTo(new BlockPos(14, 8, 0), A, lowerB, lowerC), PLAYER_A, EAST, 100L);
		PlayerParkourTrail.Link active = new PlayerParkourTrail.Link(A, lowerB, 100L, 100L, 9.0D, -2);

		assertReplan(commitment.reconsiderActiveRunUp(
				A.east(), new BlockPos(14, 10, 0), PLAYER_A, EAST, active, 104L), "elevation");
	}

	@Test
	void plannedDescentUnderALevelTargetIsNotReinvalidatedDuringItsOwnRunUp() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos lower = new BlockPos(3, 8, 0);
		BlockPos isolated = new BlockPos(2, 10, 2);
		BlockPos levelTarget = new BlockPos(8, 10, 0);
		java.util.Set<BlockPos> safe = java.util.Set.of(launch, lower, isolated);
		AutonomousParkourPlanner.View view = new AutonomousParkourPlanner.View() {
			@Override
			public boolean safeStand(BlockPos feet) {
				return safe.contains(feet);
			}

			@Override
			public boolean jumpClear(BlockPos source, BlockPos landing) {
				return true;
			}
		};
		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, levelTarget, 100L)).orElseThrow();
		assertEquals(lower, route.first().landing(),
				"precondition: with no bounded elevated continuation the planner deliberately descends under a level target");
		ParkourRouteCommitment commitment = new ParkourRouteCommitment();
		commitment.commit(route, PLAYER_A, EAST, 100L);

		// Named starts at its stand-cell center and must first step to the takeoff edge (APPROACH).
		ParkourRouteCommitment.Retention retention = commitment.reconsiderActiveRunUp(
				launch, levelTarget, PLAYER_A, EAST, route.first(), 101L);

		assertEquals(ParkourRouteCommitment.Kind.RETAIN, retention.kind(),
				"FIRST WRONG TRANSITION: the target was already level when the planner chose this descent; replanning on"
						+ " unchanged elevation evidence re-selects the same hop every tick, so the run-up never reaches takeoff: "
						+ retention.reason());
	}

	@Test
	void targetRisingAfterARetainedDescentWasAcceptedReplansItsRunUp() {
		BlockPos lowerC = new BlockPos(6, 8, 0);
		BlockPos levelTarget = new BlockPos(14, 10, 0);
		BlockPos lowTarget = new BlockPos(14, 8, 0);
		ParkourRouteCommitment commitment = new ParkourRouteCommitment();
		commitment.commit(routeTo(levelTarget, A, B, lowerC), PLAYER_A, EAST, 100L);
		commitment.onHopCompleted(B, 112L);

		ParkourRouteCommitment.Retention retention = commitment.retain(B, lowTarget, PLAYER_A, EAST, 112L);
		assertEquals(ParkourRouteCommitment.Kind.RETAIN, retention.kind(),
				"precondition: with the player now below the crown the retained descent is legitimate: " + retention.reason());
		commitment.onHopStarted(112L, lowTarget);

		assertReplan(commitment.reconsiderActiveRunUp(B, levelTarget, PLAYER_A, EAST, retention.nextHop(), 114L),
				"elevation");
	}

	@Test
	void firstReliableVelocitySeedsCourseInsteadOfInventingATurn() {
		BlockPos northTarget = new BlockPos(0, 10, 14);
		BlockPos northOne = new BlockPos(0, 10, 3);
		BlockPos northTwo = new BlockPos(0, 10, 6);
		BlockPos northThree = new BlockPos(0, 10, 9);
		ParkourRouteCommitment commitment = new ParkourRouteCommitment();
		commitment.commit(routeTo(northTarget, A, northOne, northTwo, northThree), PLAYER_A, Vec3d.ZERO, 100L);
		PlayerParkourTrail.Link active = new PlayerParkourTrail.Link(A, northOne, 100L, 100L, 9.0D, 0);

		ParkourRouteCommitment.Retention seeded = commitment.reconsiderActiveRunUp(
				A.east(), northTarget, PLAYER_A, EAST, active, 104L);
		assertEquals(ParkourRouteCommitment.Kind.RETAIN, seeded.kind(),
				"FIRST WRONG TRANSITION: the predictor learning its first reliable velocity is not a player turn");

		assertReplan(commitment.reconsiderActiveRunUp(
				A.east(), northTarget, PLAYER_A, NORTH, active, 105L), "target-turned");
	}

	@Test
	void adaptedRunUpLaunchKeepsTheCommittedLandingIntent() {
		ParkourRouteCommitment commitment = committedFor(PLAYER_A, 100L);
		PlayerParkourTrail.Link adapted = new PlayerParkourTrail.Link(A.east(), B, 100L, 100L, 4.0D, 0);

		ParkourRouteCommitment.Retention retention = commitment.reconsiderActiveRunUp(
				A.east(), TARGET, PLAYER_A, adapted, 104L);

		assertEquals(ParkourRouteCommitment.Kind.RETAIN, retention.kind(),
				"commitAutonomousHop may rebuild the launch from Named's actual stand while preserving the planned landing");
	}

	@Test
	void differentPlayerCannotInheritACommittedRouteEvenWhenStandingInTheSameDirection() {
		ParkourRouteCommitment commitment = committedFor(PLAYER_A, 100L);
		commitment.onHopCompleted(B, 112L);

		assertReplan(commitment.retain(B, TARGET, PLAYER_B, 112L), "target-changed");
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

	private static ParkourRouteCommitment committedFor(UUID targetId, long now) {
		ParkourRouteCommitment commitment = new ParkourRouteCommitment();
		commitment.commit(route(A, B, C, D), targetId, now);
		assertTrue(commitment.isActive());
		return commitment;
	}

	private static ParkourRouteCommitment committedFor(UUID targetId, Vec3d targetVelocity, long now) {
		ParkourRouteCommitment commitment = new ParkourRouteCommitment();
		commitment.commit(route(A, B, C, D), targetId, targetVelocity, now);
		assertTrue(commitment.isActive());
		return commitment;
	}

	private static AutonomousParkourPlanner.Route route(BlockPos... stands) {
		return routeTo(TARGET, stands);
	}

	private static AutonomousParkourPlanner.Route routeTo(BlockPos target, BlockPos... stands) {
		List<PlayerParkourTrail.Link> hops = new java.util.ArrayList<>();
		for (int i = 1; i < stands.length; i++) {
			BlockPos from = stands[i - 1];
			BlockPos to = stands[i];
			int dx = to.getX() - from.getX();
			int dz = to.getZ() - from.getZ();
			hops.add(new PlayerParkourTrail.Link(from, to, 100L, 100L, dx * dx + dz * dz, to.getY() - from.getY()));
		}
		return new AutonomousParkourPlanner.Route(hops, 5.0D, target, 0, 0);
	}

	private static void assertReplan(ParkourRouteCommitment.Retention retention, String reason) {
		assertEquals(ParkourRouteCommitment.Kind.REPLAN, retention.kind(), "expected replan " + reason);
		assertEquals(reason, retention.reason());
	}
}
