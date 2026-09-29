package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;

final class AutonomousParkourPlannerTest {
	@Test
	void choosesSafeForwardGapWithoutAnyRecordedPlayerJump() {
		BlockPos launch = new BlockPos(0, 4, 0);
		BlockPos landing = new BlockPos(3, 4, 0);
		FakeView view = new FakeView(Set.of(launch, landing));

		PlayerParkourTrail.Link link = AutonomousParkourPlanner.plan(
				view, launch, new BlockPos(8, 4, 0), 200L, ignored -> false).orElseThrow();

		assertEquals(launch, link.launch());
		assertEquals(landing, link.landing());
		assertEquals(200L, link.landingTick());
	}

	@Test
	void continuousWalkableGroundIsNotInventedIntoParkour() {
		BlockPos launch = new BlockPos(0, 4, 0);
		FakeView view = new FakeView(Set.of(
				launch,
				new BlockPos(1, 4, 0),
				new BlockPos(2, 4, 0),
				new BlockPos(3, 4, 0)));

		Optional<PlayerParkourTrail.Link> result = AutonomousParkourPlanner.plan(
				view, launch, new BlockPos(8, 4, 0), 200L, ignored -> false);

		assertTrue(result.isEmpty());
	}

	@Test
	void twoJumpLookaheadMayTakeAStagingJumpAroundAWindingCanopy() {
		BlockPos launch = new BlockPos(0, 4, 0);
		BlockPos staging = new BlockPos(0, 4, 3);
		BlockPos continuation = new BlockPos(3, 4, 3);
		FakeView view = new FakeView(Set.of(launch, staging, continuation));

		PlayerParkourTrail.Link first = AutonomousParkourPlanner.plan(
				view, launch, new BlockPos(6, 4, 0), 300L, ignored -> false).orElseThrow();

		assertEquals(staging, first.landing(),
				"FIRST WRONG TRANSITION: a safe staging jump may briefly move sideways if its next jump makes real pursuit progress");
	}

	@Test
	void rejectedRecentJumpIsNotImmediatelyRetried() {
		BlockPos launch = new BlockPos(0, 4, 0);
		BlockPos landing = new BlockPos(3, 4, 0);
		FakeView view = new FakeView(Set.of(launch, landing));

		Optional<PlayerParkourTrail.Link> result = AutonomousParkourPlanner.plan(
				view, launch, new BlockPos(8, 4, 0), 400L,
				link -> link.launch().equals(launch) && link.landing().equals(landing));

		assertTrue(result.isEmpty());
	}

	@Test
	void physicallyBlockedLandingIsRejected() {
		BlockPos launch = new BlockPos(0, 4, 0);
		BlockPos landing = new BlockPos(3, 4, 0);
		FakeView view = new FakeView(Set.of(launch, landing));
		view.block(landing);

		Optional<PlayerParkourTrail.Link> result = AutonomousParkourPlanner.plan(
				view, launch, new BlockPos(8, 4, 0), 500L, ignored -> false);

		assertTrue(result.isEmpty());
	}

	@Test
	void sidewaysJumpWithoutUsefulContinuationIsRejected() {
		BlockPos launch = new BlockPos(0, 4, 0);
		BlockPos sideways = new BlockPos(0, 4, 3);
		FakeView view = new FakeView(Set.of(launch, sideways));

		Optional<PlayerParkourTrail.Link> result = AutonomousParkourPlanner.plan(
				view, launch, new BlockPos(8, 4, 0), 600L, ignored -> false);

		assertTrue(result.isEmpty());
	}

	@Test
	void elevatedTargetPrefersSameHeightCanopyContinuationOverCloserDrop() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos lower = new BlockPos(3, 8, 0);
		BlockPos staging = new BlockPos(0, 10, 3);
		BlockPos continuation = new BlockPos(3, 10, 3);
		FakeView view = new FakeView(Set.of(launch, lower, staging, continuation));

		PlayerParkourTrail.Link first = AutonomousParkourPlanner.plan(
				view, launch, new BlockPos(8, 10, 0), 700L, ignored -> false).orElseThrow();

		assertEquals(staging, first.landing(),
				"FIRST WRONG TRANSITION: an elevated chase should preserve canopy height when a safe bounded continuation exists instead of taking a closer downward jump");
	}

	@Test
	void isolatedSameHeightHopDoesNotAutomaticallyBeatBetterProgressingDrop() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos lower = new BlockPos(3, 8, 0);
		BlockPos isolated = new BlockPos(2, 10, 2);
		FakeView view = new FakeView(Set.of(launch, lower, isolated));

		PlayerParkourTrail.Link first = AutonomousParkourPlanner.plan(
				view, launch, new BlockPos(8, 10, 0), 800L, ignored -> false).orElseThrow();

		assertEquals(lower, first.landing(),
				"elevation preference must represent route continuity, not strand Named on an isolated high stand");
	}

	@Test
	void elevatedContinuationBeatsDropEvenWhenTheDropIsScoredAfterItsOwnSameHeightHop() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos canopy = new BlockPos(3, 10, 0);
		BlockPos sidewaysContinuation = new BlockPos(3, 10, 3);
		BlockPos drop = new BlockPos(3, 8, -1);
		BlockPos dropContinuation = new BlockPos(5, 8, -3);
		FakeView view = new FakeView(Set.of(launch, canopy, sidewaysContinuation, drop, dropContinuation));

		PlayerParkourTrail.Link first = AutonomousParkourPlanner.plan(
				view, launch, new BlockPos(9, 10, 0), 900L, ignored -> false).orElseThrow();

		assertEquals(canopy, first.landing(),
				"FIRST WRONG TRANSITION: the canopy hop's own one-hop route outscored its elevated continuation,"
						+ " hiding that continuation from the later drop comparison");
	}

	@Test
	void elevatedContinuationBeatsDropWhenTheDropIsScoredFirst() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos canopy = new BlockPos(3, 10, 1);
		BlockPos sidewaysContinuation = new BlockPos(3, 10, 4);
		BlockPos drop = new BlockPos(3, 8, 0);
		BlockPos dropContinuation = new BlockPos(5, 8, -2);
		FakeView view = new FakeView(Set.of(launch, canopy, sidewaysContinuation, drop, dropContinuation));

		PlayerParkourTrail.Link first = AutonomousParkourPlanner.plan(
				view, launch, new BlockPos(9, 10, 0), 1000L, ignored -> false).orElseThrow();

		assertEquals(canopy, first.landing(),
				"the elevation choice must not depend on which candidate happens to be scored first");
	}

	@Test
	void closerSameHeightLandingStillBeatsFartherElevatedStaging() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos direct = new BlockPos(3, 10, 0);
		BlockPos staging = new BlockPos(0, 10, 3);
		BlockPos continuation = new BlockPos(3, 10, 3);
		FakeView view = new FakeView(Set.of(launch, direct, staging, continuation));

		PlayerParkourTrail.Link first = AutonomousParkourPlanner.plan(
				view, launch, new BlockPos(4, 10, 0), 1100L, ignored -> false).orElseThrow();

		assertEquals(direct, first.landing(),
				"an elevated continuation only outranks descent; it must not override a closer non-descending hop");
	}

	// The original ping-pong topology (reverse continuation landing diagonally beside the launch) is now
	// rejected outright as a loop; see liveCanopyFakeProgressLoopIsNotChosenAsParkour. These two cases keep
	// the soft anti-reverse contract on a reverse whose continuation is genuine pursuit progress.
	@Test
	void recentSuccessfulReverseIsSoftAvoidedWhenAnotherRouteExists() {
		BlockPos launch = new BlockPos(3, 4, 0);
		BlockPos previousLaunch = new BlockPos(0, 4, 0);
		BlockPos target = new BlockPos(3, 4, 11);
		Set<BlockPos> safe = new HashSet<>(Set.of(launch, previousLaunch,
				new BlockPos(0, 4, 3), new BlockPos(0, 4, 6), new BlockPos(1, 4, 9)));
		BlockPos alternative = new BlockPos(5, 4, 2);
		safe.add(alternative);
		safe.add(new BlockPos(5, 4, 5));
		FakeView view = new FakeView(safe);

		PlayerParkourTrail.Link unfiltered = AutonomousParkourPlanner.plan(
				view, launch, target, 1200L, ignored -> false).orElseThrow();
		assertEquals(previousLaunch, unfiltered.landing(),
				"precondition: the reverse hop really is the best unfiltered route in this topology");

		PlayerParkourTrail.Link first = AutonomousParkourPlanner.plan(
				view,
				launch,
				target,
				1200L,
				ignored -> false,
				link -> link.landing().equals(previousLaunch)).orElseThrow();

		assertEquals(alternative, first.landing(),
				"FIRST WRONG TRANSITION: a recent successful hop must not immediately reverse while another viable route exists");
	}

	@Test
	void recentSuccessfulReverseRemainsFallbackWhenItIsTheOnlyRoute() {
		BlockPos launch = new BlockPos(3, 4, 0);
		BlockPos previousLaunch = new BlockPos(0, 4, 0);
		BlockPos target = new BlockPos(3, 4, 11);
		FakeView view = new FakeView(Set.of(launch, previousLaunch,
				new BlockPos(0, 4, 3), new BlockPos(0, 4, 6), new BlockPos(1, 4, 9)));

		PlayerParkourTrail.Link first = AutonomousParkourPlanner.plan(
				view,
				launch,
				target,
				1300L,
				ignored -> false,
				link -> link.landing().equals(previousLaunch)).orElseThrow();

		assertEquals(previousLaunch, first.landing(),
				"anti-ping-pong preference must not turn a necessary reversal into a dead end");
	}

	// Live latest.log 2026-09-28 20:18 (deployed ED67DA56 JAR), Named id 17, tick 2389: standing at 347,87,24
	// with the player at 349,87,14 beyond a 5-block gap, it jumped BACK to 347,86,26 because the follow-up hop
	// to 347,87,23 lands beside the launch. Squared distance 104 -> 85 looked like progress; it is a loop.
	@Test
	void liveCanopyFakeProgressLoopIsNotChosenAsParkour() {
		BlockPos launch = new BlockPos(347, 87, 24);
		BlockPos back = new BlockPos(347, 86, 26);
		BlockPos besideLaunch = new BlockPos(347, 87, 23);
		BlockPos edge = new BlockPos(347, 87, 22);
		FakeView view = new FakeView(Set.of(launch, back, besideLaunch, edge));

		Optional<PlayerParkourTrail.Link> result = AutonomousParkourPlanner.plan(
				view, launch, new BlockPos(349, 87, 14), 2389L, ignored -> false);

		assertTrue(result.isEmpty(),
				"FIRST WRONG TRANSITION: a jump away and back to a cell beside the launch is not pursuit progress: " + result);
	}

	// Same log, tick 2205: from 350,88,44 it hopped east to 352,88,43 (away from the player at 345,89,40)
	// because the return hop lands at 349,88,43, diagonally beside the launch.
	@Test
	void liveDiagonalPingPongLoopIsNotChosenAsParkour() {
		BlockPos launch = new BlockPos(350, 88, 44);
		BlockPos east = new BlockPos(352, 88, 43);
		BlockPos diagonalBeside = new BlockPos(349, 88, 43);
		FakeView view = new FakeView(Set.of(launch, east, diagonalBeside));

		Optional<PlayerParkourTrail.Link> result = AutonomousParkourPlanner.plan(
				view, launch, new BlockPos(345, 89, 40), 2205L, ignored -> false);

		assertTrue(result.isEmpty(),
				"FIRST WRONG TRANSITION: a two-hop loop back beside the launch must not be selected: " + result);
	}

	// Same log, ticks 1561 and 1598: from 357,81,19 it dropped to 359,80,17 under a player at 361,84,18.
	// Squared distance 26 -> 21 passed the squared threshold; the real (linear) gain is ~0.5 block, and
	// vanilla then walked it back up so the identical hop repeated.
	@Test
	void progressThresholdIsMeasuredInBlocksNotSquaredDistance() {
		BlockPos launch = new BlockPos(357, 81, 19);
		BlockPos lower = new BlockPos(359, 80, 17);
		FakeView view = new FakeView(Set.of(launch, lower));

		Optional<PlayerParkourTrail.Link> result = AutonomousParkourPlanner.plan(
				view, launch, new BlockPos(361, 84, 18), 1561L, ignored -> false);

		assertTrue(result.isEmpty(),
				"FIRST WRONG TRANSITION: half a block of real progress must not commit a parkour jump: " + result);
	}

	@Test
	void boundedMultiHopSearchAvoidsTwoHopDeadEndBranch() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos deadEndFirst = new BlockPos(3, 10, 0);
		BlockPos deadEnd = new BlockPos(6, 10, 0);
		List<BlockPos> continuing = List.of(
				new BlockPos(0, 10, 3), new BlockPos(3, 10, 4), new BlockPos(6, 10, 4), new BlockPos(9, 10, 4));
		Set<BlockPos> safe = new HashSet<>(continuing);
		safe.addAll(List.of(launch, deadEndFirst, deadEnd));
		FakeView view = new FakeView(safe);

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, new BlockPos(14, 10, 0), 1400L)).orElseThrow();

		assertEquals(continuing.get(0), route.first().landing(),
				"FIRST WRONG TRANSITION: two-hop lookahead ranks the dead-end branch first; a bounded deeper search"
						+ " must see that only the staggered branch keeps going");
		assertEquals(continuing, route.hops().stream().map(PlayerParkourTrail.Link::landing).toList(),
				"the committed route must retain the whole multi-hop intent");
		for (int i = 1; i < route.hops().size(); i++) {
			assertEquals(route.hops().get(i - 1).landing(), route.hops().get(i).launch(),
					"each retained hop launches from the previous hop's landing");
		}
	}

	@Test
	void denseCanopySearchStaysWithinJumpValidationBudget() {
		Set<BlockPos> safe = new HashSet<>();
		for (int x = -16; x <= 16; x += 2) {
			for (int z = -16; z <= 16; z += 2) {
				for (int y = 8; y <= 11; y++) {
					safe.add(new BlockPos(x, y, z));
				}
			}
		}
		CountingView view = new CountingView(safe);

		Optional<PlayerParkourTrail.Link> first = AutonomousParkourPlanner.plan(
				view, new BlockPos(0, 10, 0), new BlockPos(14, 10, 6), 1500L, ignored -> false);

		assertTrue(first.isPresent(), "a dense canopy still yields a pursuit hop");
		assertTrue(view.jumpChecks <= AutonomousParkourPlanner.MAX_JUMP_CHECKS,
				"expensive corridor validation must stay bounded: " + view.jumpChecks);
		assertTrue(view.standChecks <= AutonomousParkourPlanner.MAX_STAND_CHECKS,
				"safe-stand probing must stay bounded: " + view.standChecks);
	}

	@Test
	void wideCrownRouteRunsUpToTheFarEdgeBeforeEachJump() {
		Set<BlockPos> safe = new HashSet<>();
		for (int[] crown : new int[][] {{0, 3}, {6, 8}, {11, 13}}) {
			for (int x = crown[0]; x <= crown[1]; x++) {
				safe.add(new BlockPos(x, 10, 0));
			}
		}
		FakeView view = new FakeView(safe);

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(new BlockPos(0, 10, 0), new BlockPos(18, 10, 0), 1700L))
				.orElseThrow(() -> new AssertionError(
						"FIRST WRONG TRANSITION: a crown wider than one block hides every continuation from a jump-only search"));

		assertEquals(List.of(new BlockPos(3, 10, 0), new BlockPos(8, 10, 0)),
				route.hops().stream().map(PlayerParkourTrail.Link::launch).toList(),
				"each hop takes off from the crown edge Named runs up to");
		assertEquals(List.of(new BlockPos(6, 10, 0), new BlockPos(11, 10, 0)),
				route.hops().stream().map(PlayerParkourTrail.Link::landing).toList());
	}

	@Test
	void runUpMustStayOnAContinuouslySupportedCrownTop() {
		Set<BlockPos> crown = new HashSet<>();
		for (int x = 0; x <= 2; x++) {
			for (int z = 0; z <= 2; z++) {
				crown.add(new BlockPos(x, 10, z));
			}
		}
		BlockPos farCrown = new BlockPos(5, 10, 2);
		Set<BlockPos> holed = new HashSet<>(crown);
		holed.remove(new BlockPos(1, 10, 1));
		holed.add(farCrown);
		Set<BlockPos> solid = new HashSet<>(crown);
		solid.add(farCrown);
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos target = new BlockPos(9, 10, 2);

		assertTrue(AutonomousParkourPlanner.plan(new FakeView(holed), launch, target, 1800L, ignored -> false).isEmpty(),
				"a straight run-up across a hole in the crown is not supported ground");
		PlayerParkourTrail.Link first = AutonomousParkourPlanner.plan(
				new FakeView(solid), launch, target, 1800L, ignored -> false).orElseThrow();
		assertEquals(farCrown, first.landing());
		assertEquals(2, first.launch().getX(), "the run-up ends on the crown's far edge");
	}

	@Test
	void jumpingBackOntoACrownAlreadyOnTheRouteIsALoop() {
		// A is an L-shaped crown: its far arm is walkable from the launch without any jump.
		Set<BlockPos> safe = new HashSet<>(Set.of(
				new BlockPos(0, 10, 0), new BlockPos(1, 10, 0), new BlockPos(2, 10, 0), new BlockPos(3, 10, 0),
				new BlockPos(3, 10, 1), new BlockPos(3, 10, 2)));
		BlockPos detour = new BlockPos(0, 10, 3);
		safe.add(detour);
		FakeView view = new FakeView(safe);

		Optional<PlayerParkourTrail.Link> result = AutonomousParkourPlanner.plan(
				view, new BlockPos(0, 10, 0), new BlockPos(9, 10, 3), 1900L, ignored -> false);

		assertTrue(result.isEmpty(),
				"a jump out to " + detour + " and back onto the launch crown is walking with extra risk: " + result);
	}

	@Test
	void denseWideCrownCanopyStaysWithinValidationBudgets() {
		Set<BlockPos> safe = new HashSet<>();
		for (int x = -20; x <= 20; x++) {
			for (int z = -20; z <= 20; z++) {
				if (Math.floorMod(x, 5) != 4 && Math.floorMod(z, 5) != 4) {
					safe.add(new BlockPos(x, 10, z));
				}
			}
		}
		CountingView view = new CountingView(safe);

		Optional<AutonomousParkourPlanner.Route> route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(new BlockPos(0, 10, 0), new BlockPos(18, 10, 12), 2000L));

		assertTrue(route.isPresent(), "a canopy of wide crowns still yields a pursuit route");
		assertTrue(view.jumpChecks <= AutonomousParkourPlanner.MAX_JUMP_CHECKS,
				"expensive corridor validation must stay bounded: " + view.jumpChecks);
		assertTrue(view.standChecks <= AutonomousParkourPlanner.MAX_STAND_CHECKS,
				"safe-stand probing must stay bounded: " + view.standChecks);
	}

	@Test
	void demonstratedPlayerStandBreaksRouteTieTowardPlayersPath() {
		BlockPos launch = new BlockPos(0, 4, 0);
		BlockPos north = new BlockPos(3, 4, -1);
		BlockPos south = new BlockPos(3, 4, 1);
		FakeView view = new FakeView(Set.of(launch, north, south));

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view,
				AutonomousParkourPlanner.Request.of(launch, new BlockPos(6, 4, 0), 1600L)
						.withDemonstratedStands(Set.of(south))).orElseThrow();

		assertEquals(south, route.first().landing(),
				"when routes are otherwise equivalent Named should follow the platform the player actually used");
	}

	private static final class FakeView implements AutonomousParkourPlanner.View {
		private final Set<BlockPos> safe;
		private final Set<BlockPos> blockedLandings = new HashSet<>();

		private FakeView(Set<BlockPos> safe) {
			this.safe = safe;
		}

		private void block(BlockPos landing) {
			this.blockedLandings.add(landing);
		}

		@Override
		public boolean safeStand(BlockPos feet) {
			return this.safe.contains(feet);
		}

		@Override
		public boolean jumpClear(BlockPos source, BlockPos landing) {
			return !this.blockedLandings.contains(landing);
		}
	}

	private static final class CountingView implements AutonomousParkourPlanner.View {
		private final Set<BlockPos> safe;
		private int standChecks;
		private int jumpChecks;

		private CountingView(Set<BlockPos> safe) {
			this.safe = safe;
		}

		@Override
		public boolean safeStand(BlockPos feet) {
			this.standChecks++;
			return this.safe.contains(feet);
		}

		@Override
		public boolean jumpClear(BlockPos source, BlockPos landing) {
			this.jumpChecks++;
			return true;
		}
	}
}
