package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TraversalEscalationTest {
	@Test
	void oneFailureAndElapsedTimeCannotImpersonateASecondProbe() {
		TraversalEscalation state = new TraversalEscalation();
		state.recordFreshProbe(0, TraversalEscalation.Probe.FAILED);
		state.observeProgress(100, false, false);
		assertFalse(state.isConfirmed());
		state.recordFreshProbe(100, TraversalEscalation.Probe.UNKNOWN);
		assertTrue(state.hasFreshFailureEvidence(),
				"UNKNOWN preserves the earlier real failure without confirming it");
		assertFalse(state.isConfirmed());
	}

	@Test
	void twoActualFailuresNeedTenTicksOfSeparation() {
		TraversalEscalation state = new TraversalEscalation();
		state.recordFreshProbe(0, TraversalEscalation.Probe.FAILED);
		state.recordFreshProbe(9, TraversalEscalation.Probe.FAILED);
		assertFalse(state.isConfirmed());
		state.recordFreshProbe(10, TraversalEscalation.Probe.FAILED);
		assertTrue(state.isConfirmed());
	}

	@Test
	void naturalRouteImmediatelyRetiresConfirmedNeed() {
		TraversalEscalation state = new TraversalEscalation();
		state.recordFreshProbe(0, TraversalEscalation.Probe.FAILED);
		state.recordFreshProbe(10, TraversalEscalation.Probe.FAILED);
		assertTrue(state.isConfirmed());
		state.recordFreshProbe(11, TraversalEscalation.Probe.USABLE);
		assertFalse(state.hasFreshFailureEvidence(), "a genuinely usable route clears prior failure evidence");
		assertFalse(state.isConfirmed());
		state.recordFreshProbe(12, TraversalEscalation.Probe.FAILED);
		assertFalse(state.isConfirmed());
	}

	@Test
	void measuredObstructionNeedsThirtyTwoTicksAndAFreshFailedProbe() {
		TraversalEscalation state = new TraversalEscalation();
		state.observeProgress(0, true, false);
		state.observeProgress(31, true, false);
		state.recordFreshProbe(31, TraversalEscalation.Probe.FAILED);
		assertFalse(state.isConfirmed());
		state.observeProgress(32, true, false);
		assertFalse(state.isConfirmed());
		state.recordFreshProbe(32, TraversalEscalation.Probe.FAILED);
		assertTrue(state.isConfirmed());
	}

	@Test
	void physicalProgressClearsFailuresAndObstruction() {
		TraversalEscalation state = new TraversalEscalation();
		state.observeProgress(0, true, false);
		state.recordFreshProbe(0, TraversalEscalation.Probe.FAILED);
		state.observeProgress(31, true, true);
		state.recordFreshProbe(32, TraversalEscalation.Probe.FAILED);
		assertFalse(state.isConfirmed());
	}

	@Test
	void lossOfObstructionAndUnknownProbeCannotAuthoriseWork() {
		TraversalEscalation state = new TraversalEscalation();
		state.observeProgress(0, true, false);
		state.observeProgress(31, false, false);
		state.recordFreshProbe(32, TraversalEscalation.Probe.FAILED);
		assertFalse(state.isConfirmed());
		state.recordFreshProbe(42, TraversalEscalation.Probe.FAILED);
		assertTrue(state.isConfirmed());
		state.recordFreshProbe(43, TraversalEscalation.Probe.UNKNOWN);
		assertFalse(state.isConfirmed());
		state.reset();
		state.recordFreshProbe(100, TraversalEscalation.Probe.FAILED);
		assertFalse(state.isConfirmed());
	}
}
