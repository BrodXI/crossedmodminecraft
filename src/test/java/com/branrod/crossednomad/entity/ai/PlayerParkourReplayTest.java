package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

final class PlayerParkourReplayTest {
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
		Vec3d velocity = PlayerParkourReplay.takeoffVelocity(east, 0.12D);

		assertEquals(0.12D, velocity.y, 0.000001D);
		assertEquals(0.0D, velocity.z, 0.000001D);
		assertEquals(true, velocity.x >= 0.40D);
		assertEquals(true, velocity.x <= 0.48D);
	}

	@Test
	void takeoffAimsFromTheActorsActualPositionNotTheLaunchCellCenter() {
		PlayerParkourTrail.Link east = link(new BlockPos(0, 4, 0), new BlockPos(3, 4, 0), 100L, 104L);

		// Named landed its previous hop off-center: 0.4 east and 0.3 north of the launch center.
		Vec3d velocity = PlayerParkourReplay.takeoffVelocity(east, 0.9D, 0.2D, 0.12D);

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
		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.tick(106L, 3.55D, 4.0D, 0.5D, true, true, true),
				"reaching the takeoff edge turns the run-up into a real jump");
		assertEquals(PlayerParkourReplay.Decision.STEER,
				replay.tick(107L, 3.9D, 4.4D, 0.5D, false, true, true));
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
		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				replay.tick(103L, 3.6D, 4.0D, 0.5D, true, true, true));

		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				new PlayerParkourReplay().start(link, 100L, 3.7D, 4.0D, 0.5D, true, true, true),
				"already at the edge, it jumps at once");
		assertEquals(PlayerParkourReplay.Decision.TAKEOFF,
				new PlayerParkourReplay().start(link, 100L, 2.9D, 4.0D, 0.5D, true, true, false),
				"a demonstrated replay without run-up support keeps its original standing takeoff");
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
				replay.tick(104L, 3.6D, 4.0D, 0.5D, true, true, true));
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
