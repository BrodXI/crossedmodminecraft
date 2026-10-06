package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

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
	void choosesProvenFourCellLevelGap() {
		BlockPos launch = new BlockPos(0, 4, 0);
		BlockPos takeoff = new BlockPos(2, 4, 0);
		BlockPos landing = new BlockPos(6, 4, 0);
		FakeView view = new FakeView(Set.of(launch, new BlockPos(1, 4, 0), takeoff, landing));

		PlayerParkourTrail.Link link = AutonomousParkourPlanner.plan(
				view, launch, new BlockPos(9, 4, 0), 225L, ignored -> false).orElseThrow(() ->
						new AssertionError("FIRST WRONG TRANSITION: the planner must consider a physically proven four-cell level jump"));

		assertEquals(takeoff, link.launch());
		assertEquals(landing, link.landing());
	}

	@Test
	void fourCellRiseRemainsOutsideAutonomousRange() {
		BlockPos launch = new BlockPos(0, 4, 0);
		BlockPos takeoff = new BlockPos(2, 4, 0);
		BlockPos rising = new BlockPos(6, 5, 0);
		FakeView view = new FakeView(Set.of(launch, new BlockPos(1, 4, 0), takeoff, rising));

		Optional<PlayerParkourTrail.Link> result = AutonomousParkourPlanner.plan(
				view, launch, new BlockPos(9, 5, 0), 226L, ignored -> false);

		assertTrue(result.isEmpty(),
				"a +1 rise keeps the shorter established range until that harder jump is physically proven");
	}

	@Test
	void shallowDiagonalDoesNotInventGapFromDiagonalNeighbour() {
		BlockPos launch = new BlockPos(0, 4, 0);
		BlockPos realFirstCell = new BlockPos(1, 4, 0);
		BlockPos landing = new BlockPos(3, 4, 1);
		FakeView view = new FakeView(Set.of(launch, realFirstCell, landing));

		assertTrue(AutonomousParkourPlanner.hopFrom(view, launch, landing, 227L).isEmpty(),
				"FIRST WRONG TRANSITION: a shallow 3x1 diagonal first enters x+1,z; air at x+1,z+1 must not invent a gap");
	}

	@Test
	void shallowDiagonalRecognisesGapInTheRealFirstCrossedCell() {
		BlockPos launch = new BlockPos(0, 4, 0);
		BlockPos diagonalNeighbour = new BlockPos(1, 4, 1);
		BlockPos landing = new BlockPos(3, 4, 1);
		FakeView view = new FakeView(Set.of(launch, diagonalNeighbour, landing));

		assertTrue(AutonomousParkourPlanner.hopFrom(view, launch, landing, 228L).isPresent(),
				"FIRST WRONG TRANSITION: support in the later diagonal cell must not hide the actual air cell first crossed by the jump line");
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
	void threeHopCanopyRouteSurvivesLowProgressIntermediateFrontier() {
		BlockPos launch = new BlockPos(2, 4, 2);
		BlockPos staging = new BlockPos(2, 4, 5);
		BlockPos continuation = new BlockPos(5, 4, 5);
		BlockPos target = new BlockPos(6, 4, 2);
		BlockPos lowerShortcut = new BlockPos(5, 2, 2);
		FakeView view = new FakeView(Set.of(launch, staging, continuation, target, lowerShortcut));

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, target, 301L)).orElseThrow(() ->
						new AssertionError("FIRST WRONG TRANSITION: the required canopy fixture has a safe three-hop route to the target"));

		assertEquals(List.of(staging, continuation, target),
				route.hops().stream().map(PlayerParkourTrail.Link::landing).toList());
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
	void discouragedReverseCannotHideTheOnlyElevatedContinuation() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos lower = new BlockPos(3, 8, 0);
		BlockPos staging = new BlockPos(0, 10, 3);
		BlockPos continuation = new BlockPos(3, 10, 3);
		FakeView view = new FakeView(Set.of(launch, lower, staging, continuation));

		PlayerParkourTrail.Link first = AutonomousParkourPlanner.plan(
				view,
				launch,
				new BlockPos(8, 10, 0),
				701L,
				ignored -> false,
				link -> link.landing().equals(staging)).orElseThrow();

		assertEquals(staging, first.landing(),
				"FIRST WRONG TRANSITION: a soft recent-reverse preference must not erase the only bounded elevated continuation and force a drop");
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
	void thirdSiblingFromOneFirstHopCanCarryTheOnlyFourHopContinuation() {
		BlockPos launch = new BlockPos(0, 4, 0);
		BlockPos first = new BlockPos(0, 4, 3);
		BlockPos deadOne = new BlockPos(2, 4, 3);
		BlockPos deadTwo = new BlockPos(3, 3, 3);
		BlockPos staging = new BlockPos(2, 4, 5);
		BlockPos continuation = new BlockPos(4, 4, 3);
		BlockPos target = new BlockPos(5, 4, 0);
		FakeView view = new FakeView(Set.of(launch, first, deadOne, deadTwo, staging, continuation, target));
		view.block(deadOne, continuation);

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, target, 1425L)).orElseThrow(() ->
						new AssertionError("FIRST WRONG TRANSITION: two higher-immediate-value siblings from the same first hop must not prune the only branch that can complete the four-hop elevated route"));

		assertEquals(List.of(first, staging, continuation, target),
				route.hops().stream().map(PlayerParkourTrail.Link::landing).toList());
	}

	@Test
	void depthThreeElevatedContinuationSurvivesCloserLowerBeamRoutes() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos target = new BlockPos(10, 10, 0);
		BlockPos elevatedOne = new BlockPos(0, 10, 3);
		BlockPos elevatedTwo = new BlockPos(2, 10, 3);
		BlockPos elevatedThree = new BlockPos(5, 10, 3);
		Set<BlockPos> safe = new HashSet<>(Set.of(
				launch, elevatedOne, elevatedTwo, elevatedThree,
				new BlockPos(3, 8, 0), new BlockPos(6, 8, 0), new BlockPos(6, 8, 1),
				new BlockPos(0, 8, 3), new BlockPos(3, 8, 3), new BlockPos(3, 8, 4),
				new BlockPos(0, 8, -3), new BlockPos(3, 8, -3), new BlockPos(3, 8, -4)));

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				new FakeView(safe), AutonomousParkourPlanner.Request.of(launch, target, 1430L)).orElseThrow();

		assertEquals(List.of(elevatedOne, elevatedTwo, elevatedThree),
				route.hops().stream().map(PlayerParkourTrail.Link::landing).toList(),
				"FIRST WRONG TRANSITION: depth-two beam pruning must not erase the only bounded elevated continuation and authorize a closer drop");
	}

	@Test
	void redundantElevatedSiblingsCannotCrowdOutDistinctElevatedFirstHop() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos target = new BlockPos(12, 10, 0);
		BlockPos a1 = new BlockPos(3, 10, 0);
		BlockPos b1 = new BlockPos(2, 10, 2);
		BlockPos c1 = new BlockPos(2, 10, -2);
		BlockPos d1 = new BlockPos(0, 10, 3);
		BlockPos a2a = new BlockPos(4, 10, 2);
		BlockPos a2b = new BlockPos(4, 10, 3);
		BlockPos b2a = new BlockPos(5, 10, 2);
		BlockPos b2b = new BlockPos(4, 10, 4);
		BlockPos c2a = new BlockPos(5, 10, -2);
		BlockPos c2b = new BlockPos(4, 10, -4);
		BlockPos d2 = new BlockPos(2, 10, 4);
		BlockPos d3 = new BlockPos(5, 10, 5);
		BlockPos d4 = new BlockPos(8, 10, 4);
		Set<BlockPos> safe = Set.of(launch, a1, b1, c1, d1, a2a, a2b, b2a, b2b, c2a, c2b, d2, d3, d4);
		Set<JumpKey> allowed = Set.of(
				new JumpKey(launch, a1), new JumpKey(launch, b1), new JumpKey(launch, c1), new JumpKey(launch, d1),
				new JumpKey(a1, a2a), new JumpKey(a1, a2b),
				new JumpKey(b1, b2a), new JumpKey(b1, b2b),
				new JumpKey(c1, c2a), new JumpKey(c1, c2b),
				new JumpKey(d1, d2), new JumpKey(d2, d3), new JumpKey(d3, d4));
		FakeView view = new FakeView(safe) {
			@Override
			public boolean jumpClear(BlockPos source, BlockPos landing) {
				return allowed.contains(new JumpKey(source, landing));
			}
		};

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, target, 1432L)).orElseThrow();

		assertEquals(List.of(d1, d2, d3, d4),
				route.hops().stream().map(PlayerParkourTrail.Link::landing).toList(),
				"FIRST WRONG TRANSITION: an all-elevated beam saturated by redundant siblings must make room for a distinct elevated first-hop hypothesis that owns the better bounded continuation");
	}

	@Test
	void deadEndElevatedPrefixCannotPruneOnlyViableElevatedContinuation() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos target = new BlockPos(10, 10, 0);
		BlockPos elevatedOne = new BlockPos(0, 10, 3);
		BlockPos elevatedTwo = new BlockPos(2, 10, 3);
		BlockPos elevatedThree = new BlockPos(5, 10, 3);
		BlockPos decoyOne = new BlockPos(0, 10, -3);
		BlockPos decoyTwo = new BlockPos(2, 10, -3);
		Set<BlockPos> safe = new HashSet<>(Set.of(
				launch, elevatedOne, elevatedTwo, elevatedThree, decoyOne, decoyTwo,
				new BlockPos(3, 8, 0), new BlockPos(6, 8, 0), new BlockPos(6, 8, 1),
				new BlockPos(0, 8, 3), new BlockPos(3, 8, 3), new BlockPos(3, 8, 4),
				new BlockPos(0, 8, -3), new BlockPos(3, 8, -3), new BlockPos(3, 8, -4)));

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				new FakeView(safe), AutonomousParkourPlanner.Request.of(launch, target, 1435L)).orElseThrow();

		assertEquals(List.of(elevatedOne, elevatedTwo, elevatedThree),
				route.hops().stream().map(PlayerParkourTrail.Link::landing).toList(),
				"FIRST WRONG TRANSITION: a dead-end elevated prefix must not occupy the beam's only elevation-preservation slot and prune the viable sideways elevated continuation");
	}

	@Test
	void thirdElevatedHypothesisCanOwnOnlyBoundedContinuation() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos target = new BlockPos(10, 10, 0);
		BlockPos viableOne = new BlockPos(0, 10, 3);
		BlockPos viableTwo = new BlockPos(1, 10, 5);
		BlockPos viableThree = new BlockPos(4, 10, 4);
		BlockPos deadAOne = new BlockPos(1, 10, -3);
		BlockPos deadATwo = new BlockPos(3, 10, -5);
		BlockPos deadBOne = new BlockPos(-1, 10, -3);
		Set<BlockPos> safe = new HashSet<>(Set.of(
				launch, viableOne, viableTwo, viableThree, deadAOne, deadATwo, deadBOne,
				new BlockPos(3, 8, 0), new BlockPos(6, 8, 0), new BlockPos(6, 8, 1),
				new BlockPos(0, 8, 3), new BlockPos(3, 8, 3), new BlockPos(3, 8, 4),
				new BlockPos(0, 8, -3), new BlockPos(3, 8, -3), new BlockPos(3, 8, -4)));

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				new FakeView(safe), AutonomousParkourPlanner.Request.of(launch, target, 1436L)).orElseThrow();

		assertEquals(List.of(viableOne, viableTwo, viableThree),
				route.hops().stream().map(PlayerParkourTrail.Link::landing).toList(),
				"FIRST WRONG TRANSITION: bounded beam diversity must not let two higher-ranked dead-end elevated hypotheses prune the third hypothesis that owns the only safe elevated continuation");
	}

	@Test
	void denseLowerCanopyCannotStarveRootBudgetBeforeElevatedStagingIsValidated() {
		BlockPos launch = new BlockPos(-1, 10, 0);
		BlockPos target = new BlockPos(10, 10, 0);
		BlockPos staging = new BlockPos(-2, 10, 6);
		List<BlockPos> elevated = List.of(staging, new BlockPos(1, 10, 7), new BlockPos(4, 10, 7), new BlockPos(7, 10, 7));
		Set<BlockPos> safe = new HashSet<>(elevated);
		for (int x = -2; x <= 1; x++) {
			for (int z = -2; z <= 2; z++) {
				safe.add(new BlockPos(x, 10, z));
			}
		}
		// A neighbouring crown two blocks lower fills the forward half-space with tempting drops.
		for (int x = 2; x <= 5; x++) {
			for (int z = -6; z <= 6; z++) {
				if (!safe.contains(new BlockPos(x, 10, z))) {
					safe.add(new BlockPos(x, 8, z));
				}
			}
		}
		CountingView view = new CountingView(safe);

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, target, 1440L)).orElseThrow();

		assertTrue(route.hops().stream().allMatch(hop -> hop.landing().getY() >= launch.getY()),
				"FIRST WRONG TRANSITION: more than 24 closer lower landings consumed every root corridor check, so the"
						+ " only bounded elevated continuation was never validated and a drop was authorized under a level target: "
						+ route.hops());
		assertEquals(elevated, route.hops().stream().map(PlayerParkourTrail.Link::landing).toList());
		assertTrue(view.jumpChecks <= AutonomousParkourPlanner.MAX_JUMP_CHECKS,
				"root fairness must stay inside the existing corridor budget: " + view.jumpChecks);
	}

	@Test
	void blockedElevatedLandingsCannotStarveTheOnlyViableDropUnderALevelTarget() {
		BlockPos launch = new BlockPos(-1, 10, 0);
		BlockPos target = new BlockPos(10, 10, 0);
		BlockPos drop = new BlockPos(2, 8, 5);
		Set<BlockPos> safe = new HashSet<>(Set.of(drop));
		for (int x = -2; x <= 1; x++) {
			for (int z = -2; z <= 2; z++) {
				safe.add(new BlockPos(x, 10, z));
			}
		}
		List<BlockPos> blockedElevated = new java.util.ArrayList<>();
		for (int x = 3; x <= 5; x++) {
			for (int z = -6; z <= 6; z++) {
				blockedElevated.add(new BlockPos(x, 10, z));
			}
		}
		safe.addAll(blockedElevated);
		FakeView view = new FakeView(safe);
		blockedElevated.forEach(view::block);

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, target, 1441L)).orElseThrow(() ->
						new AssertionError("FIRST WRONG TRANSITION: closer blocked canopy landings consumed every root check before"
								+ " the only physically clear progressing drop was validated"));

		assertEquals(List.of(drop), route.hops().stream().map(PlayerParkourTrail.Link::landing).toList(),
				"with no bounded elevated continuation, a viable drop remains the fallback");
	}

	@Test
	void lowerTargetDoesNotReserveRootChecksForElevatedLandings() {
		BlockPos launch = new BlockPos(-1, 10, 0);
		BlockPos target = new BlockPos(10, 8, 0);
		Set<BlockPos> safe = new HashSet<>();
		for (int x = -2; x <= 1; x++) {
			for (int z = -2; z <= 2; z++) {
				safe.add(new BlockPos(x, 10, z));
			}
		}
		for (int x = 2; x <= 5; x++) {
			for (int z = -6; z <= 6; z++) {
				safe.add(new BlockPos(x, 8, z));
			}
		}
		safe.add(new BlockPos(-2, 10, 6));
		safe.add(new BlockPos(1, 10, 7));
		CountingView view = new CountingView(safe);

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, target, 1442L)).orElseThrow();

		assertEquals(new BlockPos(5, 8, 0), route.first().landing(),
				"a pursuit target below the crown keeps plain closest-first candidate order");
	}

	@Test
	void ninthRankedStagingHopStillReceivesDepthTwoLookahead() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos target = new BlockPos(0, 10, 20);
		BlockPos staging = new BlockPos(3, 10, 0);
		BlockPos continuation = new BlockPos(3, 10, 3);
		Set<BlockPos> safe = new HashSet<>(Set.of(launch, staging, continuation));
		for (int x : List.of(-3, -2)) {
			for (int y = 8; y <= 11; y++) {
				safe.add(new BlockPos(x, y, 1));
			}
		}
		FakeView view = new FakeView(safe);

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, target, 1450L)).orElseThrow(() ->
						new AssertionError("FIRST WRONG TRANSITION: the ninth-ranked staging hop is sub-threshold alone but its second jump makes real pursuit progress, so first-hop frontier truncation must not erase it"));

		assertEquals(staging, route.first().landing(),
				"eight slightly better but sub-threshold dead-end first hops must not hide the only continuing branch");
		assertEquals(continuation, route.hops().get(1).landing());
	}

	@Test
	void wideFrontierReusesUnusedDepthTwoBudgetForViableBranch() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos target = new BlockPos(0, 10, 30);
		BlockPos staging = new BlockPos(3, 10, 0);
		BlockPos clearContinuation = new BlockPos(5, 10, 2);
		Set<BlockPos> safe = new HashSet<>(Set.of(launch, staging, clearContinuation));
		for (int x : List.of(-3, -2)) {
			for (int y = 8; y <= 11; y++) {
				safe.add(new BlockPos(x, y, 1));
			}
		}
		List<BlockPos> blockedContinuations = List.of(
				new BlockPos(3, 8, 3),
				new BlockPos(3, 9, 3),
				new BlockPos(3, 10, 3),
				new BlockPos(3, 11, 3),
				new BlockPos(4, 10, 3));
		safe.addAll(blockedContinuations);
		FakeView view = new FakeView(safe);
		blockedContinuations.forEach(view::block);

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, target, 1460L)).orElseThrow(() ->
						new AssertionError("FIRST WRONG TRANSITION: unused hop-two checks from dead-end first hops must remain available to a viable branch whose clear continuation is its sixth physical candidate"));

		assertEquals(staging, route.first().landing());
		assertEquals(clearContinuation, route.hops().get(1).landing(),
				"the fixed 48-check hop-two budget must be work-conserving across the wide first-hop frontier");
	}

	@Test
	void hopTwoFrontierReusesUnusedBudgetBeyondSixChecksOnOneViableBranch() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos target = new BlockPos(0, 10, 30);
		BlockPos staging = new BlockPos(3, 10, 0);
		BlockPos clearContinuation = new BlockPos(5, 10, 2);
		Set<BlockPos> safe = new HashSet<>(Set.of(launch, staging, clearContinuation));
		for (int x : List.of(-3, -2)) {
			for (int y = 8; y <= 11; y++) {
				safe.add(new BlockPos(x, y, 1));
			}
		}
		List<BlockPos> blockedContinuations = List.of(
				new BlockPos(3, 8, 3),
				new BlockPos(3, 9, 3),
				new BlockPos(3, 10, 3),
				new BlockPos(3, 11, 3),
				new BlockPos(4, 10, 3),
				new BlockPos(4, 9, 3));
		safe.addAll(blockedContinuations);
		FakeView view = new FakeView(safe);
		blockedContinuations.forEach(view::block);

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, target, 1461L)).orElseThrow(() ->
						new AssertionError("FIRST WRONG TRANSITION: hop two still has unused layer budget after six blocked checks on its only viable branch, so the seventh physical candidate must be validated"));

		assertEquals(staging, route.first().landing());
		assertEquals(clearContinuation, route.hops().get(1).landing());
	}

	@Test
	void deeperLayerReusesUnusedBeamBudgetForSeventhElevatedCandidate() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos target = new BlockPos(30, 10, 0);
		BlockPos drop = new BlockPos(3, 8, 0);
		BlockPos e1 = new BlockPos(0, 10, 3);
		BlockPos e2 = new BlockPos(0, 10, 6);
		BlockPos e3 = new BlockPos(0, 10, 9);
		BlockPos e4 = new BlockPos(6, 10, 5);
		List<BlockPos> blockedCloser = List.of(
				new BlockPos(3, 10, 6), new BlockPos(3, 10, 7), new BlockPos(2, 10, 7),
				new BlockPos(2, 10, 8), new BlockPos(1, 10, 8), new BlockPos(1, 10, 9));
		Set<BlockPos> safe = new HashSet<>(Set.of(launch, drop, e1, e2, e3, e4));
		safe.addAll(blockedCloser);
		Set<JumpKey> allowed = Set.of(
				new JumpKey(launch, drop),
				new JumpKey(launch, e1),
				new JumpKey(e1, e2),
				new JumpKey(e2, e3),
				new JumpKey(blockedCloser.getFirst(), e4));
		AutonomousParkourPlanner.View view = new AutonomousParkourPlanner.View() {
			@Override
			public boolean safeStand(BlockPos feet) {
				return safe.contains(feet);
			}

			@Override
			public boolean jumpClear(BlockPos source, BlockPos landing) {
				return allowed.contains(new JumpKey(source, landing));
			}
		};

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, target, 1470L)).orElseThrow();

		assertEquals(List.of(e1, e2, e3, e4),
				route.hops().stream().map(PlayerParkourTrail.Link::landing).toList(),
				"FIRST WRONG TRANSITION: unused deeper-beam validation budget must not let six blocked closer hypotheses hide the only safe elevated continuation and authorize a drop");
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
		for (int[] crown : new int[][] {{0, 3}, {7, 9}, {13, 15}}) {
			for (int x = crown[0]; x <= crown[1]; x++) {
				safe.add(new BlockPos(x, 10, 0));
			}
		}
		FakeView view = new FakeView(safe);

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(new BlockPos(0, 10, 0), new BlockPos(20, 10, 0), 1700L))
				.orElseThrow(() -> new AssertionError(
						"FIRST WRONG TRANSITION: a crown wider than one block hides every continuation from a jump-only search"));

		assertEquals(List.of(new BlockPos(3, 10, 0), new BlockPos(9, 10, 0)),
				route.hops().stream().map(PlayerParkourTrail.Link::launch).toList(),
				"each hop takes off from the crown edge Named runs up to");
		assertEquals(List.of(new BlockPos(7, 10, 0), new BlockPos(13, 10, 0)),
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
		BlockPos farCrown = new BlockPos(6, 10, 2);
		Set<BlockPos> holed = new HashSet<>(crown);
		holed.remove(new BlockPos(1, 10, 1));
		holed.add(farCrown);
		Set<BlockPos> solid = new HashSet<>(crown);
		solid.add(farCrown);
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos target = new BlockPos(10, 10, 2);

		assertTrue(AutonomousParkourPlanner.plan(new FakeView(holed), launch, target, 1800L, ignored -> false).isEmpty(),
				"a straight run-up across a hole in the crown is not supported ground");
		PlayerParkourTrail.Link first = AutonomousParkourPlanner.plan(
				new FakeView(solid), launch, target, 1800L, ignored -> false).orElseThrow();
		assertEquals(farCrown, first.landing());
		assertEquals(2, first.launch().getX(), "the run-up ends on the crown's far edge");
	}

	@Test
	void diagonalRunUpIgnoresOffCorridorCornerHoleButStillRequiresEveryEnteredStand() {
		BlockPos from = new BlockPos(0, 10, 0);
		BlockPos to = new BlockPos(3, 10, 2);
		Set<BlockPos> corridor = Set.of(
				from,
				new BlockPos(1, 10, 0),
				new BlockPos(1, 10, 1),
				new BlockPos(2, 10, 1),
				new BlockPos(2, 10, 2),
				to);

		assertTrue(AutonomousParkourPlanner.runUpClear(corridor::contains, from, to),
				"FIRST WRONG TRANSITION: a 3x2 diagonal must not require off-corridor rectangle corners that the swept center path never enters");
		Set<BlockPos> holed = new HashSet<>(corridor);
		holed.remove(new BlockPos(2, 10, 1));
		assertTrue(!AutonomousParkourPlanner.runUpClear(holed::contains, from, to),
				"the swept corridor must still reject a missing stand actually entered by the run-up");
	}

	@Test
	void irregularCrownCanUseDiagonalRunUpWhoseBoundingBoxContainsAnIrrelevantHole() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos takeoff = new BlockPos(3, 10, 2);
		BlockPos landing = new BlockPos(7, 10, 2);
		Set<BlockPos> safe = new HashSet<>();
		for (int x = 0; x <= 3; x++) {
			for (int z = 0; z <= 2; z++) {
				safe.add(new BlockPos(x, 10, z));
			}
		}
		safe.remove(new BlockPos(3, 10, 0));
		safe.add(landing);

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				new FakeView(safe), AutonomousParkourPlanner.Request.of(launch, new BlockPos(12, 10, 2), 1810L))
				.orElseThrow(() -> new AssertionError(
						"FIRST WRONG TRANSITION: an off-corridor crown hole must not erase the only safe diagonal run-up"));

		assertEquals(takeoff, route.first().launch());
		assertEquals(landing, route.first().landing());
	}

	@Test
	void offCenterBlockedElevatedRunUpCannotCrowdOutClearDropAlternative() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos elevatedFirst = new BlockPos(0, 10, 7);
		BlockPos elevatedSecond = new BlockPos(3, 10, 7);
		BlockPos elevatedThird = new BlockPos(6, 10, 7);
		BlockPos clearDrop = new BlockPos(3, 8, 0);
		BlockPos target = new BlockPos(12, 10, 0);
		Set<BlockPos> safe = new HashSet<>();
		for (int z = 0; z <= 3; z++) {
			safe.add(new BlockPos(0, 10, z));
		}
		safe.addAll(List.of(elevatedFirst, elevatedSecond, elevatedThird, clearDrop));

		Box blocker = new Box(1.0D, 10.0D, 1.0D, 2.0D, 12.0D, 2.0D);
		assertTrue(!CrossedTraversalGoal.runUpSweepIntersects(
				0.5D, 0.5D, 0.5D, 3.85D, 0.29D, blocker),
				"the logical stand-center run-up used by planning must miss the blocker in this fixture");
		assertTrue(CrossedTraversalGoal.runUpSweepIntersects(
				0.75D, 0.5D, 0.5D, 3.85D, 0.29D, blocker),
				"the same run-up from Named's real off-center body position must hit the blocker");

		FakeView view = new FakeView(safe) {
			@Override
			public boolean firstHopExecutable(BlockPos stand, PlayerParkourTrail.Link planned) {
				return !planned.landing().equals(elevatedFirst);
			}
		};
		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, target, 1820L))
				.orElseThrow();

		assertEquals(clearDrop, route.first().landing(),
				"FIRST WRONG TRANSITION: an elevated route whose root run-up is impossible from Named's real off-center pose must not suppress a physically executable lower alternative");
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
	void wideFirstHopFrontierDoesNotExhaustStandProbeBudgetDuringPreparation() {
		Set<BlockPos> safe = new HashSet<>();
		BlockPos launch = new BlockPos(0, 10, 0);
		safe.add(launch);
		for (int y : List.of(8, 9, 11)) {
			for (int x = -6; x <= 6; x++) {
				for (int z = -2; z <= 2; z++) {
					safe.add(new BlockPos(x, y, z));
				}
			}
		}
		CountingView view = new CountingView(safe);

		AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, new BlockPos(0, 10, 30), 2050L));

		assertTrue(view.standChecks < AutonomousParkourPlanner.MAX_STAND_CHECKS,
				"preparing a broad but spatially bounded first-hop frontier must leave stand-probe headroom for later route layers; used=" + view.standChecks);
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

	@Test
	void demonstratedStandBonusCannotPromoteSubThresholdPursuitProgress() {
		BlockPos launch = new BlockPos(0, 4, 0);
		BlockPos landing = new BlockPos(3, 4, 0);
		BlockPos target = new BlockPos(4, 4, 10);
		FakeView view = new FakeView(Set.of(launch, landing));

		Optional<AutonomousParkourPlanner.Route> route = AutonomousParkourPlanner.planRoute(
				view,
				AutonomousParkourPlanner.Request.of(launch, target, 2100L)
						.withDemonstratedStands(Set.of(landing)));

		assertTrue(route.isEmpty(),
				"FIRST WRONG TRANSITION: player-route evidence may break a tie, but it must not turn less than one real block of pursuit gain into an eligible jump: " + route);
	}

	@Test
	void alternateClearTakeoffToSameLandingSurvivesBlockedPreferredArc() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos alternateTakeoff = new BlockPos(0, 10, 1);
		BlockPos direct = new BlockPos(3, 10, 0);
		BlockPos detour = new BlockPos(2, 10, -2);
		BlockPos detourContinuation = new BlockPos(4, 10, -3);
		BlockPos target = new BlockPos(8, 10, 0);
		FakeView view = new FakeView(Set.of(launch, alternateTakeoff, direct, detour, detourContinuation));
		view.block(launch, direct);

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, target, 2200L)).orElseThrow();

		assertEquals(alternateTakeoff, route.first().launch(),
				"FIRST WRONG TRANSITION: a blocked short-run-up arc must not erase a clear alternate takeoff to the same landing");
		assertEquals(direct, route.first().landing(),
				"the clear direct landing must beat the longer detour route");
	}

	@Test
	void irregularCrownKeepsUsefulSideTakeoffEvenWhenCloserEdgesHaveNoJump() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos usefulTakeoff = new BlockPos(1, 10, 3);
		BlockPos landing = new BlockPos(4, 10, 5);
		BlockPos target = new BlockPos(9, 10, 0);
		Set<BlockPos> safe = new HashSet<>(List.of(
				launch,
				new BlockPos(0, 10, 1), new BlockPos(0, 10, 2), new BlockPos(0, 10, 3),
				new BlockPos(1, 10, 0), new BlockPos(1, 10, 1), new BlockPos(1, 10, 2), usefulTakeoff,
				new BlockPos(2, 10, 0), new BlockPos(2, 10, 1),
				new BlockPos(3, 10, 0), new BlockPos(3, 10, 1),
				landing));
		FakeView view = new FakeView(safe);

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, target, 2300L)).orElseThrow(() ->
						new AssertionError("FIRST WRONG TRANSITION: target-nearest crown edges with no usable jump must not erase a farther side edge that exposes the continuing route"));

		assertEquals(usefulTakeoff, route.first().launch(),
				"the planner must run across the crown to the edge that actually exposes the safe route");
		assertEquals(landing, route.first().landing());
	}

	@Test
	void blockedLandingAlternatesCannotStarveUntriedClearLandingWithinBudget() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos target = new BlockPos(20, 10, 0);
		BlockPos clearLanding = new BlockPos(2, 10, 6);
		Set<BlockPos> safe = new HashSet<>();
		for (int x = -3; x <= 0; x++) {
			for (int z = -3; z <= 3; z++) {
				safe.add(new BlockPos(x, 10, z));
			}
		}
		FakeView view = new FakeView(safe);
		for (int z = -3; z <= 3; z++) {
			BlockPos blockedLanding = new BlockPos(2, 10, z);
			safe.add(blockedLanding);
			view.block(blockedLanding);
		}
		safe.add(clearLanding);

		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, target, 2400L)).orElseThrow(() ->
						new AssertionError("FIRST WRONG TRANSITION: alternate takeoffs for blocked landings must not consume the whole first-hop corridor budget before an untried clear landing is checked"));

		assertEquals(new BlockPos(0, 10, 3), route.first().launch());
		assertEquals(clearLanding, route.first().landing(),
				"the clear lower-ranked landing must still be physically validated before blocked landing retries exhaust the budget");
	}

	@Test
	void exhaustedStandBudgetCannotInventAGapOnAnActuallySupportedFirstStep() {
		BlockPos launch = new BlockPos(0, 10, 0);
		BlockPos target = new BlockPos(0, 60, 20);
		Set<BlockPos> safe = new HashSet<>();
		for (int x = -3; x <= 3; x++) {
			for (int z = -3; z <= 3; z++) {
				safe.add(new BlockPos(x, 10, z));
			}
		}
		List<BlockPos> anchors = List.of(
				new BlockPos(-6, 11, 0), new BlockPos(6, 11, 0),
				new BlockPos(0, 8, 6), new BlockPos(2, 8, 6),
				new BlockPos(-4, 8, 6), new BlockPos(4, 8, 6),
				new BlockPos(-6, 11, -2), new BlockPos(6, 11, -2),
				new BlockPos(-6, 8, 4), new BlockPos(6, 8, 4),
				new BlockPos(-6, 11, -4), new BlockPos(6, 11, -4),
				new BlockPos(-6, 8, 2), new BlockPos(6, 8, 2),
				new BlockPos(0, 11, -6), new BlockPos(-4, 11, -6),
				new BlockPos(4, 11, -6), new BlockPos(-6, 8, -2));
		for (BlockPos anchor : anchors) {
			safe.add(anchor);
			if (anchor.getX() == 6 || anchor.getX() == -6) {
				int step = Integer.signum(anchor.getX());
				for (int distance = 1; distance <= 3; distance++) {
					safe.add(anchor.add(step * distance, 0, 0));
				}
			} else if (anchor.getZ() == 6 || anchor.getZ() == -6) {
				int step = Integer.signum(anchor.getZ());
				for (int distance = 1; distance <= 3; distance++) {
					safe.add(anchor.add(0, 0, step * distance));
				}
			}
		}
		BlockPos source = new BlockPos(-6, 8, -2);
		BlockPos supportedFirstStep = new BlockPos(-7, 8, -2);
		BlockPos falseLanding = new BlockPos(-8, 9, -2);
		safe.add(supportedFirstStep);
		safe.add(falseLanding);
		RecordingView view = new RecordingView(safe);

		AutonomousParkourPlanner.planRoute(
				view, AutonomousParkourPlanner.Request.of(launch, target, 2500L));

		assertEquals(AutonomousParkourPlanner.MAX_STAND_CHECKS, view.standChecks,
				"fixture must exhaust the planner's stand-probe budget before the late branch is prepared");
		assertTrue(!view.checkedJumps.contains(new JumpKey(source, falseLanding)),
				"FIRST WRONG TRANSITION: budget exhaustion is unknown geometry, not air; an actually supported first step must never manufacture a gap candidate");
	}

	private static class FakeView implements AutonomousParkourPlanner.View {
		private final Set<BlockPos> safe;
		private final Set<BlockPos> blockedLandings = new HashSet<>();
		private final Set<JumpKey> blockedJumps = new HashSet<>();

		private FakeView(Set<BlockPos> safe) {
			this.safe = safe;
		}

		private void block(BlockPos landing) {
			this.blockedLandings.add(landing);
		}

		private void block(BlockPos source, BlockPos landing) {
			this.blockedJumps.add(new JumpKey(source, landing));
		}

		@Override
		public boolean safeStand(BlockPos feet) {
			return this.safe.contains(feet);
		}

		@Override
		public boolean jumpClear(BlockPos source, BlockPos landing) {
			JumpKey jump = new JumpKey(source, landing);
			return !this.blockedLandings.contains(landing)
					&& !this.blockedJumps.contains(jump);
		}
	}

	private record JumpKey(BlockPos source, BlockPos landing) {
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

	private static final class RecordingView implements AutonomousParkourPlanner.View {
		private final Set<BlockPos> safe;
		private final Set<JumpKey> checkedJumps = new HashSet<>();
		private int standChecks;

		private RecordingView(Set<BlockPos> safe) {
			this.safe = safe;
		}

		@Override
		public boolean safeStand(BlockPos feet) {
			this.standChecks++;
			return this.safe.contains(feet);
		}

		@Override
		public boolean jumpClear(BlockPos source, BlockPos landing) {
			this.checkedJumps.add(new JumpKey(source, landing));
			return true;
		}
	}
	}
