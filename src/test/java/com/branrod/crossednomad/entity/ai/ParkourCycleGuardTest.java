package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;

/** Reproduces the actual 2026-10-12 Prism Named Crew multi-hop return loop. */
final class ParkourCycleGuardTest {
	private static final UUID PLAYER = UUID.fromString("11111111-2222-4333-8444-555555555555");
	private static final BlockPos TARGET = new BlockPos(-530, 75, 187);
	private static final BlockPos A = new BlockPos(-519, 73, 193);
	private static final BlockPos B = new BlockPos(-518, 73, 196);
	private static final BlockPos C = new BlockPos(-515, 74, 193);
	private static final BlockPos RETURN_NEAR_A = new BlockPos(-518, 72, 194);

	private static PlayerParkourTrail.Link hop(BlockPos launch, BlockPos landing) {
		double dx = landing.getX() - launch.getX();
		double dz = landing.getZ() - launch.getZ();
		return new PlayerParkourTrail.Link(launch, landing, 0L, 0L,
				dx * dx + dz * dz, landing.getY() - launch.getY());
	}

	@Test
	void liveThreeHopLoopCannotRevisitAnEarlierStandWithoutRealProgress() {
		ParkourCycleGuard guard = new ParkourCycleGuard();
		guard.completed(hop(A, B), B, PLAYER, TARGET, 100L);
		guard.completed(hop(B, C), C, PLAYER, TARGET, 118L);
		assertTrue(guard.rejects(hop(C, RETURN_NEAR_A), PLAYER, TARGET, 119L),
				"FIRST WRONG TRANSITION: an A -> B -> C -> near A oscillation was accepted");
	}

	@Test
	void ordinaryForwardContinuationAndMeaningfulCloserRevisitArePermitted() {
		ParkourCycleGuard guard = new ParkourCycleGuard();
		guard.completed(hop(A, B), B, PLAYER, TARGET, 100L);
		guard.completed(hop(B, C), C, PLAYER, TARGET, 118L);
		assertFalse(guard.rejects(hop(C, new BlockPos(-519, 74, 190)), PLAYER, TARGET, 119L),
				"a new physically reachable stand toward the player must remain eligible");
		assertFalse(guard.rejects(hop(C, new BlockPos(-520, 73, 193)), PLAYER, TARGET, 119L),
				"a nearby stand that makes measurable new best progress must remain eligible");
	}

	@Test
	void newTargetOrChangedPursuitAreaDoesNotPermanentlyBlacklistParkour() {
		ParkourCycleGuard guard = new ParkourCycleGuard();
		guard.completed(hop(A, B), B, PLAYER, TARGET, 100L);
		guard.completed(hop(B, C), C, PLAYER, TARGET, 118L);
		PlayerParkourTrail.Link returnHop = hop(C, RETURN_NEAR_A);
		assertFalse(guard.rejects(returnHop,
						UUID.fromString("aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"), TARGET, 119L),
				"target replacement must retire old visitation history");
		guard.completed(hop(A, B), B, PLAYER, TARGET, 120L);
		assertFalse(guard.rejects(returnHop, PLAYER, new BlockPos(-512, 75, 187), 121L),
				"a meaningful target relocation changes the pursuit problem");
		guard.completed(hop(A, B), B, PLAYER, TARGET, 122L);
		assertFalse(guard.rejects(returnHop, PLAYER, TARGET, 220L),
				"short-term anti-loop memory must expire");
	}

	@Test
	void nextRouteDoesNotMistakeIncompleteOrUncommittedJumpForCompletedGround() {
		ParkourCycleGuard guard = new ParkourCycleGuard();
		assertFalse(guard.rejects(hop(C, RETURN_NEAR_A), PLAYER, TARGET, 20L));
		guard.completed(hop(A, B), B, PLAYER, TARGET, 100L);
		assertFalse(guard.rejects(hop(C, new BlockPos(-522, 73, 191)), PLAYER, TARGET, 105L));
	}
}
