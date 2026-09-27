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
