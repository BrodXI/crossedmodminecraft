package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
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

	@Test
	void recentSuccessfulReverseIsSoftAvoidedWhenAnotherRouteExists() {
		BlockPos launch = new BlockPos(2, 4, 0);
		BlockPos previousLaunch = new BlockPos(0, 4, 0);
		BlockPos reverseContinuation = new BlockPos(3, 4, 1);
		BlockPos alternative = new BlockPos(2, 4, 3);
		BlockPos target = new BlockPos(7, 4, 2);
		FakeView view = new FakeView(Set.of(launch, previousLaunch, reverseContinuation, alternative));

		PlayerParkourTrail.Link unfiltered = AutonomousParkourPlanner.plan(
				view, launch, target, 1200L, ignored -> false).orElseThrow();
		assertEquals(previousLaunch, unfiltered.landing(),
				"the order-independence fix alone still reproduces the live-style backward first hop");

		PlayerParkourTrail.Link first = AutonomousParkourPlanner.plan(
				view,
				launch,
				target,
				1200L,
				ignored -> false,
				link -> link.landing().equals(previousLaunch)).orElseThrow();

		assertEquals(alternative, first.landing(),
				"FIRST WRONG TRANSITION: a recent successful hop must not immediately reverse just because that backward first hop has an attractive hypothetical continuation");
	}

	@Test
	void recentSuccessfulReverseRemainsFallbackWhenItIsTheOnlyRoute() {
		BlockPos launch = new BlockPos(2, 4, 0);
		BlockPos previousLaunch = new BlockPos(0, 4, 0);
		BlockPos reverseContinuation = new BlockPos(3, 4, 1);
		BlockPos target = new BlockPos(7, 4, 2);
		FakeView view = new FakeView(Set.of(launch, previousLaunch, reverseContinuation));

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
}
