package com.branrod.crossednomad.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TerrainBreakChainStateTest {
	private static final int MAXIMUM_BREAKS = 3;
	private static final int RECOVERY_TICKS = 100;
	private static final int IDLE_ALLOWANCE_TICKS = 4200;

	@Test
	void slowRetainedBreaksStillReachConfiguredCap() {
		TerrainBreakChainState.State state = TerrainBreakChainState.State.EMPTY;
		state = TerrainBreakChainState.recordBreak(
				state, 0L, MAXIMUM_BREAKS, RECOVERY_TICKS, IDLE_ALLOWANCE_TICKS);
		state = TerrainBreakChainState.update(
				state, 180L, MAXIMUM_BREAKS, RECOVERY_TICKS, IDLE_ALLOWANCE_TICKS);
		state = TerrainBreakChainState.recordBreak(
				state, 180L, MAXIMUM_BREAKS, RECOVERY_TICKS, IDLE_ALLOWANCE_TICKS);
		state = TerrainBreakChainState.update(
				state, 360L, MAXIMUM_BREAKS, RECOVERY_TICKS, IDLE_ALLOWANCE_TICKS);
		state = TerrainBreakChainState.recordBreak(
				state, 360L, MAXIMUM_BREAKS, RECOVERY_TICKS, IDLE_ALLOWANCE_TICKS);

		assertEquals(MAXIMUM_BREAKS, state.consecutiveBreaks());
		assertEquals(460L, state.recoveryUntil());
		assertTrue(state.recoveryActive(360L, MAXIMUM_BREAKS));
	}

	@Test
	void capStartsCooldownAndCooldownCompletionClearsChain() {
		TerrainBreakChainState.State state = new TerrainBreakChainState.State(3, 250L, 250L);

		assertTrue(state.recoveryActive(249L, MAXIMUM_BREAKS));
		state = TerrainBreakChainState.update(
				state, 250L, MAXIMUM_BREAKS, RECOVERY_TICKS, IDLE_ALLOWANCE_TICKS);

		assertEquals(TerrainBreakChainState.State.EMPTY, state);
		assertFalse(state.recoveryActive(250L, MAXIMUM_BREAKS));
	}

	@Test
	void abandonedPartialChainExpiresAfterBoundedIdleAllowance() {
		TerrainBreakChainState.State state = TerrainBreakChainState.recordBreak(
				TerrainBreakChainState.State.EMPTY,
				10L,
				MAXIMUM_BREAKS,
				RECOVERY_TICKS,
				IDLE_ALLOWANCE_TICKS);

		assertEquals(4210L, state.chainExpiresAt());
		assertEquals(1, TerrainBreakChainState.update(
				state, 4209L, MAXIMUM_BREAKS, RECOVERY_TICKS, IDLE_ALLOWANCE_TICKS)
				.consecutiveBreaks());
		assertEquals(TerrainBreakChainState.State.EMPTY, TerrainBreakChainState.update(
				state, 4210L, MAXIMUM_BREAKS, RECOVERY_TICKS, IDLE_ALLOWANCE_TICKS));
	}

	@Test
	void liveConfigDecreaseCannotBypassNewLowerCap() {
		TerrainBreakChainState.State partial = new TerrainBreakChainState.State(2, -1L, 5000L);
		TerrainBreakChainState.State normalized = TerrainBreakChainState.update(
				partial, 100L, 2, RECOVERY_TICKS, IDLE_ALLOWANCE_TICKS);

		assertEquals(2, normalized.consecutiveBreaks());
		assertEquals(200L, normalized.recoveryUntil());
		assertTrue(normalized.recoveryActive(100L, 2));
	}

	@Test
	void activeRetainedTerrainWorkRefreshesPartialChainWithoutStartingCooldown() {
		TerrainBreakChainState.State partial = new TerrainBreakChainState.State(1, -1L, 4200L);
		TerrainBreakChainState.State retained = TerrainBreakChainState.retainThroughActiveTerrainWork(
				partial,
				4199L,
				MAXIMUM_BREAKS,
				IDLE_ALLOWANCE_TICKS);

		assertEquals(1, retained.consecutiveBreaks());
		assertEquals(-1L, retained.recoveryUntil());
		assertEquals(8399L, retained.chainExpiresAt());
	}
}
