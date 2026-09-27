package com.branrod.crossednomad.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class BuildBlockRecoveryStateTest {
	private static final int MAXIMUM_BLOCKS = 16;
	private static final int RECOVERY_TICKS = 600;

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
