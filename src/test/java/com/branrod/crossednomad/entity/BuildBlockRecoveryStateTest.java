package com.branrod.crossednomad.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class BuildBlockRecoveryStateTest {
	private static final int MAXIMUM_BLOCKS = 16;
	private static final int RECOVERY_TICKS = 600;

	@Test
	void delayedLastPlacementStartsFullExhaustedRecoveryInterval() {
		// Actual 16-Hunter bridge receipt: recovered 7890, spent 7918,
		// old next 8490. Next placement must not be accelerated by that delay.
		long next = BuildBlockRecoveryState.afterCommittedPlacement(0, 8490L, 7918L, RECOVERY_TICKS);
		assertEquals(8518L, next);
		assertEquals(new BuildBlockRecoveryState.State(0, 8518L),
				BuildBlockRecoveryState.update(new BuildBlockRecoveryState.State(0, next),
						8494L, MAXIMUM_BLOCKS, RECOVERY_TICKS, true));
		assertEquals(new BuildBlockRecoveryState.State(1, 9118L),
				BuildBlockRecoveryState.update(new BuildBlockRecoveryState.State(0, next),
						8518L, MAXIMUM_BLOCKS, RECOVERY_TICKS, true));
	}

	@Test
	void committedPlacementPreservesNonemptyAndLaterRecoverySchedules() {
		assertEquals(8490L,
				BuildBlockRecoveryState.afterCommittedPlacement(1, 8490L, 7918L, RECOVERY_TICKS));
		assertEquals(8600L,
				BuildBlockRecoveryState.afterCommittedPlacement(0, 8600L, 7918L, RECOVERY_TICKS));
	}

	@Test
	void missedDueTickRemainsDueUntilStableDryGround() {
		BuildBlockRecoveryState.State due = new BuildBlockRecoveryState.State(1, 600L);

		BuildBlockRecoveryState.State jumping = BuildBlockRecoveryState.update(
				due, 600L, MAXIMUM_BLOCKS, RECOVERY_TICKS, false);
		BuildBlockRecoveryState.State stillJumping = BuildBlockRecoveryState.update(
				jumping, 900L, MAXIMUM_BLOCKS, RECOVERY_TICKS, false);
		BuildBlockRecoveryState.State grounded = BuildBlockRecoveryState.update(
				stillJumping, 901L, MAXIMUM_BLOCKS, RECOVERY_TICKS, true);

		assertEquals(new BuildBlockRecoveryState.State(1, 600L), jumping);
		assertEquals(new BuildBlockRecoveryState.State(1, 600L), stillJumping);
		assertEquals(new BuildBlockRecoveryState.State(2, 1501L), grounded);
	}

	@Test
	void missingScheduleStartsOneBoundedIntervalFromNow() {
		assertEquals(
				new BuildBlockRecoveryState.State(0, 700L),
				BuildBlockRecoveryState.update(
						new BuildBlockRecoveryState.State(0, -1L),
						100L,
						MAXIMUM_BLOCKS,
						RECOVERY_TICKS,
						true));
	}

	@Test
	void reachingMaximumClearsRecoverySchedule() {
		assertEquals(
				new BuildBlockRecoveryState.State(MAXIMUM_BLOCKS, -1L),
				BuildBlockRecoveryState.update(
						new BuildBlockRecoveryState.State(MAXIMUM_BLOCKS - 1, 600L),
						600L,
						MAXIMUM_BLOCKS,
						RECOVERY_TICKS,
						true));
	}
}
