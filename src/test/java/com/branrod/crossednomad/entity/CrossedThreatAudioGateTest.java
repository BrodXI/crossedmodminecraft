package com.branrod.crossednomad.entity;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class CrossedThreatAudioGateTest {
	@Test
	void anEntireGroupSharesOneNearbyPlayersAudioBudget() {
		CrossedThreatAudioGate<Object> gate = new CrossedThreatAudioGate<>(110);
		Object player = new Object();
		assertTrue(gate.admit(player, 20));
		assertFalse(gate.admit(player, 21), "another pursuer cannot immediately drown out the first call");
		assertFalse(gate.admit(player, 129));
		assertTrue(gate.admit(player, 130));
	}

	@Test
	void differentPlayersHaveIndependentLocalHorrorCues() {
		CrossedThreatAudioGate<Object> gate = new CrossedThreatAudioGate<>(110);
		assertTrue(gate.admit(new Object(), 200));
		assertTrue(gate.admit(new Object(), 200), "other players must still hear their nearby threat");
		assertFalse(gate.admit(null, 201));
	}

	@Test
	void timeDiscontinuityCannotSilenceNewWorldSessions() {
		CrossedThreatAudioGate<Object> gate = new CrossedThreatAudioGate<>(110);
		Object player = new Object();
		assertTrue(gate.admit(player, 2000));
		assertTrue(gate.admit(player, 10), "a restarted world or dimension clock needs a fresh cue");
		assertFalse(gate.admit(player, 11));
	}
}
