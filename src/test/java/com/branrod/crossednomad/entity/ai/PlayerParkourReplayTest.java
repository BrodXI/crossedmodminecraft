package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

final class PlayerParkourReplayTest {
	@Test
	void phase3CPhysicalReplayTransitionsAreExclusiveAndNeverRepeatLaunchAfterAirborne() {
		PlayerParkourTrail.Link link = link(new BlockPos(0, 4, 0), new BlockPos(3, 4, 0), 100L, 100L);
		PlayerParkourReplay replay = new PlayerParkourReplay();
		assertEquals(PlayerParkourReplay.Phase.IDLE, replay.phase());
		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				replay.start(link, 100L, -1.5D, 4.0D, 0.5D, true, true, true));
		assertEquals(PlayerParkourReplay.Phase.RUN_UP, replay.phase());
		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.tick(102L, 0.85D, 4.0D, 0.5D, true, true, true));
		assertEquals(PlayerParkourReplay.Phase.TAKEOFF, replay.phase());
		assertEquals(PlayerParkourReplay.Decision.STEER,
				replay.tick(103L, 1.2D, 4.35D, 0.5D, false, true));
		assertEquals(PlayerParkourReplay.Phase.AIRBORNE, replay.phase());
		assertEquals(PlayerParkourReplay.Decision.STEER,
				replay.tick(104L, 1.8D, 4.48D, 0.5D, false, true));
		assertEquals(PlayerParkourReplay.Decision.COMPLETE,
				replay.tick(110L, 3.5D, 4.0D, 0.5D, true, true));
		assertEquals(PlayerParkourReplay.Phase.IDLE, replay.phase(),
				"FIRST WRONG TRANSITION: completed landing must release the physical replay before any new route action");
	}

	@Test
	void phase3CChangedLandingCannotTurnAnAirborneReplayBackIntoTakeoff() {
		PlayerParkourTrail.Link link = link(new BlockPos(0, 4, 0), new BlockPos(3, 4, 0), 100L, 100L);
		PlayerParkourReplay replay = new PlayerParkourReplay();
		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.start(link, 100L, 0.5D, 4.0D, 0.5D, true, true));
		assertEquals(PlayerParkourReplay.Decision.STEER,
				replay.tick(101L, 1.4D, 4.3D, 0.5D, false, true));
		assertEquals(PlayerParkourReplay.Decision.ABORT,
				replay.tick(102L, 1.5D, 4.25D, 0.5D, false, false));
		assertEquals(PlayerParkourReplay.Phase.IDLE, replay.phase(),
				"FIRST WRONG TRANSITION: invalid midair support must retire the link without another jump impulse");
	}

	@Test
	void demonstratedLinkCommitsARealTakeoffThenCompletesOnlyAfterLanding() {
		PlayerParkourTrail.Link link = link(new BlockPos(0, 4, 0), new BlockPos(2, 4, 0), 100L, 104L);
		PlayerParkourReplay replay = new PlayerParkourReplay();

		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.start(link, 105L, 0.5D, 4.0D, 0.5D, true, true));
		assertEquals(PlayerParkourReplay.Decision.STEER,
				replay.tick(106L, 1.1D, 4.35D, 0.5D, false, true));
		assertEquals(PlayerParkourReplay.Decision.COMPLETE,
				replay.tick(113L, 2.5D, 4.0D, 0.5D, true, true));
		assertFalse(replay.isActive());
	}

	@Test
	void replayRejectsStaleFarOrOverlongEvidenceBeforeTakeoff() {
		PlayerParkourReplay replay = new PlayerParkourReplay();
		PlayerParkourTrail.Link normal = link(new BlockPos(0, 4, 0), new BlockPos(2, 4, 0), 100L, 104L);

		assertEquals(PlayerParkourReplay.Decision.NONE,
				replay.start(normal, 104L + PlayerParkourTrail.LINK_TTL_TICKS + 1L,
						0.5D, 4.0D, 0.5D, true, true));
		assertEquals(PlayerParkourReplay.Decision.NONE,
				replay.start(normal, 105L, -2.5D, 4.0D, 0.5D, true, true));

		PlayerParkourTrail.Link overlong = new PlayerParkourTrail.Link(
				new BlockPos(0, 4, 0), new BlockPos(4, 4, 0), 100L, 104L, 16.0D, 0);
		assertEquals(PlayerParkourReplay.Decision.NONE,
				replay.start(overlong, 105L, 0.5D, 4.0D, 0.5D, true, true));
	}

	@Test
	void replayAcceptsProvenFourCellLevelJumpFromTheTakeoffEdge() {
		PlayerParkourTrail.Link edgeStraddled = new PlayerParkourTrail.Link(
				new BlockPos(0, 4, 0), new BlockPos(4, 4, 0), 100L, 104L, 3.4D * 3.4D, 0);
		PlayerParkourReplay replay = new PlayerParkourReplay();

		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				replay.start(edgeStraddled, 105L, -1.5D, 4.0D, 0.5D, true, true, true, true),
				"FIRST WRONG TRANSITION: a live Survival player physically cleared this same four-cell level gap after a supported run-up");
		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.tick(109L, 0.85D, 4.0D, 0.5D, true, true, true),
				"the extended jump takes off only after reaching the forward edge");

		assertEquals(PlayerParkourReplay.Decision.NONE,
				new PlayerParkourReplay().start(edgeStraddled, 105L, 0.5D, 4.0D, 0.5D, true, true, true, false),
				"an isolated launch cell cannot borrow the four-cell envelope without proven approach room");
	}

	@Test
	void replayStillRejectsFourCellRiseAndFiveCellLevelJump() {
		PlayerParkourTrail.Link fourCellRise = link(
				new BlockPos(0, 4, 0), new BlockPos(4, 5, 0), 100L, 104L);
		PlayerParkourTrail.Link fiveCellLevel = link(
				new BlockPos(0, 4, 0), new BlockPos(5, 4, 0), 100L, 104L);

		assertEquals(PlayerParkourReplay.Decision.NONE,
				new PlayerParkourReplay().start(fourCellRise, 105L, -1.5D, 4.0D, 0.5D, true, true, true, true),
				"the live proof covers a level four-cell jump; a harder +1 rise stays at the established shorter range");
		assertEquals(PlayerParkourReplay.Decision.NONE,
				new PlayerParkourReplay().start(fiveCellLevel, 105L, -1.5D, 4.0D, 0.5D, true, true, true, true),
				"five-cell jumps remain outside the physical replay envelope");
	}

	@Test
	void sprintLinkNeedsAnExtendedRunUpAndStaysInsideFourAndAHalfBlocks() {
		PlayerParkourTrail.Link sprint = link(new BlockPos(0, 4, 0), new BlockPos(4, 4, 2), 100L, 104L);
		PlayerParkourTrail.Link overlong = link(new BlockPos(0, 4, 0), new BlockPos(4, 4, 3), 100L, 104L);

		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				new PlayerParkourReplay().start(sprint, 105L, -1.5D, 4.0D, -0.5D, true, true, true, true),
				"a supported two-cell run-up admits the 4x2 sprint jump");
		assertEquals(PlayerParkourReplay.Decision.NONE,
				new PlayerParkourReplay().start(sprint, 105L, 0.5D, 4.0D, 0.5D, true, true, true, false),
				"without proven approach room the sprint envelope is never borrowed");
		assertEquals(PlayerParkourReplay.Decision.NONE,
				new PlayerParkourReplay().start(sprint, 105L, 0.5D, 4.0D, 0.5D, true, true),
				"a demonstrated standing replay never becomes a sprint jump");
		assertEquals(PlayerParkourReplay.Decision.NONE,
				new PlayerParkourReplay().start(overlong, 105L, -1.5D, 4.0D, -1.0D, true, true, true, true),
				"a five-block 4x3 link stays outside the sprint envelope");
	}

	@Test
	void committedReplayAbortsInsteadOfPretendingSuccessWhenLandingChanges() {
		PlayerParkourTrail.Link link = link(new BlockPos(0, 4, 0), new BlockPos(2, 4, 0), 100L, 104L);
		PlayerParkourReplay replay = new PlayerParkourReplay();

		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.start(link, 105L, 0.5D, 4.0D, 0.5D, true, true));
		assertEquals(PlayerParkourReplay.Decision.STEER,
				replay.tick(106L, 1.0D, 4.3D, 0.5D, false, true));
		assertEquals(PlayerParkourReplay.Decision.ABORT,
				replay.tick(107L, 1.4D, 4.4D, 0.5D, false, false));
		assertFalse(replay.isActive());
	}

	@Test
	void replayOnlyUsesLinksThatAdvanceTowardTheLiveObjective() {
		PlayerParkourTrail.Link east = link(new BlockPos(0, 4, 0), new BlockPos(2, 4, 0), 100L, 104L);

		assertEquals(true,
				CrossedTraversalGoal.parkourLinkAdvancesTowardObjective(east, new BlockPos(6, 4, 0)));
		assertEquals(false,
				CrossedTraversalGoal.parkourLinkAdvancesTowardObjective(east, new BlockPos(-3, 4, 0)));
	}

	@Test
	void usefulPartialMayHandOffToParkourButCompleteVanillaStillWins() {
		assertEquals(true,
				CrossedTraversalGoal.shouldAttemptParkourReplay(false, true, TraversalEscalation.Probe.USABLE));
		assertEquals(true,
				CrossedTraversalGoal.shouldAttemptParkourReplay(false, false, TraversalEscalation.Probe.FAILED));
		assertEquals(false,
				CrossedTraversalGoal.shouldAttemptParkourReplay(true, true, TraversalEscalation.Probe.USABLE));
		assertEquals(false,
				CrossedTraversalGoal.shouldAttemptParkourReplay(false, false, TraversalEscalation.Probe.USABLE));
	}

	@Test
	void takeoffVelocityProvidesBoundedMomentumTowardDemonstratedLanding() {
		PlayerParkourTrail.Link east = link(new BlockPos(0, 4, 0), new BlockPos(3, 4, 0), 100L, 104L);
		Vec3d velocity = CrossedMotionModel.takeoffVelocity(east.launch(), east.landing(), 0.12D);

		assertEquals(0.12D, velocity.y, 0.000001D);
		assertEquals(0.0D, velocity.z, 0.000001D);
		assertEquals(true, velocity.x >= 0.40D);
		assertEquals(true, velocity.x <= 0.48D);
	}

	@Test
	void takeoffAimsFromTheActorsActualPositionNotTheLaunchCellCenter() {
		PlayerParkourTrail.Link east = link(new BlockPos(0, 4, 0), new BlockPos(3, 4, 0), 100L, 104L);

		// Named landed its previous hop off-center: 0.4 east and 0.3 north of the launch center.
		Vec3d velocity = CrossedMotionModel.takeoffVelocity(east.landing(), 0.9D, 0.2D, 0.12D);

		double expectedDx = 3.5D - 0.9D;
		double expectedDz = 0.5D - 0.2D;
		double expectedSpeed = Math.sqrt(expectedDx * expectedDx + expectedDz * expectedDz) * 0.155D;
		assertEquals(0.12D, velocity.y, 0.000001D);
		assertEquals(expectedDz / expectedDx, velocity.z / velocity.x, 0.000001D,
				"FIRST WRONG TRANSITION: launch-center aim sends an off-center takeoff parallel to, not onto, the landing");
		assertEquals(expectedSpeed, velocity.horizontalLength(), 0.000001D,
				"takeoff speed follows the real remaining distance");
	}

	@Test
	void autonomousHopRunsUpToItsTakeoffEdgeBeforeJumping() {
		PlayerParkourTrail.Link link = link(new BlockPos(3, 4, 0), new BlockPos(6, 4, 0), 100L, 100L);
		PlayerParkourReplay replay = new PlayerParkourReplay();

		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				replay.start(link, 100L, 0.5D, 4.0D, 0.5D, true, true, true));
		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				replay.tick(102L, 1.5D, 4.0D, 0.5D, true, true, true));
		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				replay.tick(105L, 3.0D, 4.0D, 0.5D, true, true, true),
					"FIRST WRONG TRANSITION: jumping half a block behind the takeoff edge turned a 3.2-block"
							+ " rising jump into a 4-block one that fell short");
		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				replay.tick(106L, 3.55D, 4.0D, 0.5D, true, true, true),
					"FIRST WRONG TRANSITION: crossing the launch center is still well behind the edge the run-up targets");
		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.tick(107L, 3.75D, 4.0D, 0.5D, true, true, true),
					"reaching the takeoff edge turns the run-up into a real jump");
		assertEquals(PlayerParkourReplay.Decision.STEER,
				replay.tick(108L, 4.1D, 4.4D, 0.5D, false, true, true));
		assertEquals(PlayerParkourReplay.Decision.COMPLETE,
				replay.tick(118L, 6.4D, 4.0D, 0.5D, true, true, true));
	}

	@Test
	void standingTakeoffBehindTheEdgeStepsForwardBeforeJumping() {
		PlayerParkourTrail.Link link = link(new BlockPos(3, 4, 0), new BlockPos(6, 4, 0), 100L, 100L);
		PlayerParkourReplay replay = new PlayerParkourReplay();

		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				replay.start(link, 100L, 2.9D, 4.0D, 0.5D, true, true, true),
					"standing on the takeoff cell but behind its center, Named steps to the edge first");
		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				replay.tick(102L, 3.6D, 4.0D, 0.5D, true, true, true),
					"the center of the takeoff cell is not the forward edge");
		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.tick(103L, 3.75D, 4.0D, 0.5D, true, true, true));

		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
					new PlayerParkourReplay().start(link, 100L, 3.8D, 4.0D, 0.5D, true, true, true),
					"already at the edge, it jumps at once");
		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
						new PlayerParkourReplay().start(link, 100L, 3.1D, 4.0D, 0.5D, true, true, false),
						"a demonstrated replay without run-up support keeps a standing takeoff when the real jump remains within range");
	}

	@Test
	void runUpMayCrossTheTakeoffEdgeWithinTheExistingLaunchRadius() {
		PlayerParkourTrail.Link link = link(new BlockPos(3, 4, 0), new BlockPos(6, 4, 0), 100L, 100L);
		PlayerParkourReplay replay = new PlayerParkourReplay();

		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				replay.start(link, 100L, 0.5D, 4.0D, 0.5D, true, true, true));
		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.tick(102L, 4.15D, 4.0D, 0.5D, true, true, true),
					"FIRST WRONG TRANSITION: at 20 Hz a legitimate run-up can cross the nominal edge by several tenths"
							+ " in one tick; the existing bounded launch radius admits that discrete crossing while the"
							+ " exact takeoff physics gate decides whether the live pose is still safe");
	}

	@Test
	void demonstratedReplayWithoutRunUpRejectsAnActuallyOverlongTakeoff() {
		PlayerParkourTrail.Link link = link(new BlockPos(3, 4, 0), new BlockPos(6, 4, 0), 100L, 100L);

		assertEquals(PlayerParkourReplay.Decision.NONE,
				new PlayerParkourReplay().start(link, 100L, 2.9D, 4.0D, 0.5D, true, true, false),
				"a demonstrated replay without a supported run-up keeps the established 3.5-block physical limit");
	}

	@Test
	void diagonalRunUpMustReachTheJumpLineInsteadOfTakingOffSidewaysFromIt() {
		PlayerParkourTrail.Link diagonalRise = link(
				new BlockPos(3, 4, 0), new BlockPos(6, 5, 1), 100L, 100L);

		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				new PlayerParkourReplay().start(diagonalRise, 100L, 3.61D, 4.0D, 1.28D, true, true, true),
				"FIRST WRONG TRANSITION: reaching the edge projection must not authorize takeoff while Named is far lateral to the intended jump line");
	}

	@Test
	void runUpKeepsGoingThroughABriefGroundFlickerOnTheCrownTop() {
		PlayerParkourReplay replay = runningUp();

		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				replay.tick(101L, 0.8D, 4.02D, 0.5D, false, true, true),
				"a one-tick onGround flicker at crown height is not a fall");
		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				replay.tick(103L, 3.6D, 4.05D, 0.5D, false, true, true),
					"the jump itself waits until Named is grounded at the edge");
		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.tick(104L, 3.75D, 4.0D, 0.5D, true, true, true));
	}

	@Test
	void runUpAbortsWhenItsSupportDisappears() {
		PlayerParkourReplay replay = runningUp();

		assertEquals(PlayerParkourReplay.Decision.ABORT,
				replay.tick(102L, 1.5D, 4.0D, 0.5D, true, true, false));
		assertFalse(replay.isActive());
	}

	@Test
	void runUpAbortsIfNamedDropsOffTheCrownBeforeTheTakeoffEdge() {
		PlayerParkourReplay replay = runningUp();

		assertEquals(PlayerParkourReplay.Decision.ABORT,
				replay.tick(102L, 1.5D, 3.6D, 0.5D, false, true, true),
				"falling or being knocked off mid run-up is not a parkour takeoff");
	}

	@Test
	void runUpOnPartialHeightSupportUsesTheActorsRealStartingHeight() {
		PlayerParkourTrail.Link link = link(new BlockPos(3, 8, 0), new BlockPos(6, 8, 0), 100L, 100L);
		PlayerParkourReplay replay = new PlayerParkourReplay();

		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				replay.start(link, 100L, 0.5D, 7.5D, 0.5D, true, true, true),
				"the slab-height actor starts a normal supported run-up");
		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				replay.tick(101L, 1.2D, 7.5D, 0.5D, true, true, true),
					"FIRST WRONG TRANSITION: fractional support height is not a fall below the integer feet cell");
	}

	@Test
	void thinSupportRunUpAdmissionUsesWorldBackedSurfaceClearance() {
		PlayerParkourTrail.Link link = link(new BlockPos(3, 8, 0), new BlockPos(6, 8, 0), 100L, 100L);

		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				new PlayerParkourReplay().start(
						link, 100L, 0.5D, 7.0625D, 0.5D, true, true, true, false, 7.0625D, 8.0D),
				"FIRST WRONG TRANSITION: a world-validated carpet-height run-up must not be rejected by the launch cell's integer Y");
	}

	@Test
	void groundedRunUpStepDownAcrossFractionalSupportDoesNotAbort() {
		PlayerParkourTrail.Link link = link(new BlockPos(3, 4, 0), new BlockPos(6, 4, 0), 100L, 100L);
		PlayerParkourReplay replay = new PlayerParkourReplay();

		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				replay.start(link, 100L, 0.5D, 4.0D, 0.5D, true, true, true));
		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				replay.tick(101L, 1.5D, 3.5D, 0.5D, true, true, true),
					"FIRST WRONG TRANSITION: a grounded supported half-block step is still a valid run-up, not a fall");
	}

	@Test
	void airborneHalfBlockStepDownOntoProvenRunUpSupportIsNotAFall() {
		PlayerParkourReplay replay = runningUp();

		// Real vanilla free fall off a 0.5 ledge: 4.0 -> 3.92 -> 3.77 -> 3.53 -> lands at 3.5.
		for (double[] sample : new double[][] {{101, 1.3, 3.9216}, {102, 1.45, 3.7664}, {103, 1.6, 3.5359}}) {
			assertEquals(PlayerParkourReplay.Decision.APPROACH,
					replay.tick((long) sample[0], sample[1], sample[2], 0.5D, false, true, true,
							4.0D, 4.0D, null, Double.NaN, 3.5D),
					"FIRST WRONG TRANSITION: stepping down onto the world-proven 3.5 support of the remaining run-up is"
							+ " approach, not a fall below the previous 4.0 floor (y=" + sample[2] + ")");
		}
		assertEquals(PlayerParkourReplay.Decision.APPROACH,
				replay.tick(104L, 1.8D, 3.5D, 0.5D, true, true, true, 3.5D, 4.0D, null, Double.NaN, 3.5D));
		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.tick(105L, 3.85D, 3.5D, 0.5D, true, true, true, 3.5D, 4.0D, null, Double.NaN, 3.5D));
	}

	@Test
	void fallBelowTheProvenRunUpSupportStillAborts() {
		PlayerParkourReplay replay = runningUp();

		assertEquals(PlayerParkourReplay.Decision.ABORT,
				replay.tick(102L, 1.5D, 3.2D, 0.5D, false, true, true, 4.0D, 4.0D, null, Double.NaN, 3.5D),
				"dropping more than the tolerance below the lowest proven run-up support is a real fall");
		assertFalse(replay.isActive());
	}

	@Test
	void unprovenStepDownKeepsTheGroundedFloorTolerance() {
		PlayerParkourReplay replay = runningUp();

		assertEquals(PlayerParkourReplay.Decision.ABORT,
				replay.tick(103L, 1.6D, 3.5359D, 0.5D, false, true, false, 4.0D, 4.0D, null, Double.NaN, 3.5D),
				"without a clear live run-up the support height is not proven, so the old grounded floor still applies");
		replay = runningUp();
		assertEquals(PlayerParkourReplay.Decision.ABORT,
				replay.tick(103L, 1.6D, 3.5359D, 0.5D, false, true, true),
				"callers that cannot prove the remaining support keep the strict grounded-floor contract");
	}

	@Test
	void thinSupportLandingAtRealSurfaceHeightCompletes() {
		PlayerParkourTrail.Link link = link(new BlockPos(0, 8, 0), new BlockPos(3, 8, 0), 100L, 100L);
		PlayerParkourReplay replay = new PlayerParkourReplay();

		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.start(link, 100L, 0.5D, 8.0D, 0.5D, true, true, false, false, 8.0D, 7.0625D));
		assertEquals(PlayerParkourReplay.Decision.STEER,
				replay.tick(101L, 1.4D, 8.35D, 0.5D, false, true));
		assertEquals(PlayerParkourReplay.Decision.COMPLETE,
				replay.tick(110L, 3.5D, 7.0625D, 0.5D, true, true, false, 8.0D, 7.0625D),
				"FIRST WRONG TRANSITION: a physically valid carpet-height landing belongs to the same discrete feet cell and must not abort replay");
	}

	@Test
	void liveLandingSurfaceHeightCanChangeAfterTakeoff() {
		PlayerParkourTrail.Link link = link(new BlockPos(0, 8, 0), new BlockPos(3, 8, 0), 100L, 100L);
		PlayerParkourReplay replay = new PlayerParkourReplay();

		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.start(link, 100L, 0.5D, 8.0D, 0.5D, true, true, false, false, 8.0D, 8.0D));
		assertEquals(PlayerParkourReplay.Decision.STEER,
				replay.tick(101L, 1.4D, 8.35D, 0.5D, false, true));
		assertEquals(PlayerParkourReplay.Decision.COMPLETE,
				replay.tick(110L, 3.5D, 7.0625D, 0.5D, true, true, false, 8.0D, 7.0625D),
				"FIRST WRONG TRANSITION: live geometry can remain valid while the landing support changes to a thinner safe surface; replay must use the refreshed stand height");
	}

	@Test
	void imperfectNeighborLandingUsesTheActorsActualSafeSurfaceHeight() {
		PlayerParkourTrail.Link link = link(new BlockPos(0, 10, 0), new BlockPos(3, 10, 0), 100L, 100L);
		PlayerParkourReplay replay = new PlayerParkourReplay();

		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.start(link, 100L, 0.5D, 10.0D, 0.5D, true, true, false, false, 10.0D, 10.0D));
		assertEquals(PlayerParkourReplay.Decision.STEER,
				replay.tick(101L, 1.4D, 10.35D, 0.5D, false, true));
		assertEquals(PlayerParkourReplay.Decision.COMPLETE,
				replay.tick(110L, 2.5D, 9.0625D, 0.5D, true, true, false,
						10.0D, 10.0D, new BlockPos(2, 10, 0), 9.0625D),
					"FIRST WRONG TRANSITION: a safe one-cell-short imperfect landing on thin support is within the replay/commitment horizontal contract and must not abort merely because the nominal landing cell has a different surface height");
	}

	@Test
	void imperfectNeighborLandingCompletesWhenNominalSupportDisappearsAtTouchdown() {
		PlayerParkourTrail.Link link = link(new BlockPos(0, 10, 0), new BlockPos(3, 10, 0), 100L, 100L);
		PlayerParkourReplay replay = new PlayerParkourReplay();

		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.start(link, 100L, 0.5D, 10.0D, 0.5D, true, true, false, false, 10.0D, 10.0D));
		assertEquals(PlayerParkourReplay.Decision.STEER,
				replay.tick(101L, 1.4D, 10.35D, 0.5D, false, true));
		assertEquals(PlayerParkourReplay.Decision.COMPLETE,
				replay.tick(110L, 2.5D, 9.0625D, 0.5D, true, false, false,
							10.0D, Double.NaN, new BlockPos(2, 10, 0), 9.0625D),
						"FIRST WRONG TRANSITION: after a real airborne jump, a safe neighboring touchdown inside the landing radius must complete before stale nominal landing support can force ABORT");
	}

	@Test
	void landingSeveralBlocksBelowTheNominalSupportDoesNotComplete() {
		PlayerParkourTrail.Link link = link(new BlockPos(0, 10, 0), new BlockPos(3, 10, 0), 100L, 100L);
		PlayerParkourReplay replay = new PlayerParkourReplay();

		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.start(link, 100L, 0.5D, 10.0D, 0.5D, true, true, false, false, 10.0D, 10.0D));
		assertEquals(PlayerParkourReplay.Decision.STEER,
				replay.tick(101L, 1.4D, 10.35D, 0.5D, false, true));
		assertEquals(PlayerParkourReplay.Decision.ABORT,
				replay.tick(110L, 3.5D, 4.0D, 0.5D, true, false, false,
						10.0D, Double.NaN, new BlockPos(3, 4, 0), 4.0D),
						"FIRST WRONG TRANSITION: landing far below the intended canopy inside its X/Z radius is a missed jump, not a successful neighboring touchdown");
	}

	@Test
	void logicallyAdjacentLowerThinSupportCompletesDespiteLargeSurfaceDelta() {
		PlayerParkourTrail.Link link = link(new BlockPos(0, 10, 0), new BlockPos(3, 10, 0), 100L, 100L);
		PlayerParkourReplay replay = new PlayerParkourReplay();

		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.start(link, 100L, 0.5D, 10.0D, 0.5D, true, true, false, false, 10.0D, 10.0D));
		assertEquals(PlayerParkourReplay.Decision.STEER,
				replay.tick(101L, 1.4D, 10.35D, 0.5D, false, true));
		assertEquals(PlayerParkourReplay.Decision.COMPLETE,
				replay.tick(110L, 2.5D, 8.0625D, 0.5D, true, false, false,
						10.0D, Double.NaN, new BlockPos(2, 9, 0), 8.0625D),
						"FIRST WRONG TRANSITION: a safe touchdown one logical feet cell below the nominal landing remains adjacent even when thin support makes the real surface delta almost two blocks");
	}

	@Test
	void runUpThatNeverReachesTheEdgeTimesOut() {
		PlayerParkourReplay replay = runningUp();

		assertEquals(PlayerParkourReplay.Decision.ABORT,
				replay.tick(100L + PlayerParkourReplay.MAX_RUN_UP_TICKS + 1L, 1.5D, 4.0D, 0.5D, true, true, true));
	}

	@Test
	void runUpNeedsASupportedPathAndStaysLocal() {
		PlayerParkourTrail.Link link = link(new BlockPos(3, 4, 0), new BlockPos(6, 4, 0), 100L, 100L);

		assertEquals(PlayerParkourReplay.Decision.NONE,
				new PlayerParkourReplay().start(link, 100L, 0.5D, 4.0D, 0.5D, true, true, false),
				"without a supported run-up the actor must already stand at the takeoff");
		assertEquals(PlayerParkourReplay.Decision.NONE,
				new PlayerParkourReplay().start(link, 100L, -4.5D, 4.0D, 0.5D, true, true, true),
				"a run-up is a few blocks across one crown, not general navigation");
	}

	private static PlayerParkourReplay runningUp() {
		PlayerParkourReplay replay = new PlayerParkourReplay();
		assertEquals(PlayerParkourReplay.Decision.APPROACH, replay.start(
				link(new BlockPos(3, 4, 0), new BlockPos(6, 4, 0), 100L, 100L), 100L, 0.5D, 4.0D, 0.5D, true, true, true));
		return replay;
	}

	private static PlayerParkourTrail.Link link(
			BlockPos launch,
			BlockPos landing,
			long launchTick,
			long landingTick) {
		double dx = landing.getX() - launch.getX();
		double dz = landing.getZ() - launch.getZ();
		return new PlayerParkourTrail.Link(
				launch, landing, launchTick, landingTick, dx * dx + dz * dz, landing.getY() - launch.getY());
	}
}
