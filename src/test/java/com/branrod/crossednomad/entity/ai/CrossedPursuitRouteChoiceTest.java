package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.entity.ai.CrossedPursuitRouteChoice.Candidate;
import com.branrod.crossednomad.entity.ai.CrossedPursuitRouteChoice.Mode;

class CrossedPursuitRouteChoiceTest {
	@Test
	void certifiedShortcutBeatsLongCompleteWalkingDetour() {
		assertEquals(Mode.PARKOUR, CrossedPursuitRouteChoice.choose(
				new Candidate(Mode.WALK, 110.0D, true),
				new Candidate(Mode.PARKOUR, 38.0D, true)));
	}

	@Test
	void shortSafeWalkBeatsAnUnnecessaryJumpOrATie() {
		assertEquals(Mode.WALK, CrossedPursuitRouteChoice.choose(
				new Candidate(Mode.WALK, 25.0D, true),
				new Candidate(Mode.PARKOUR, 35.0D, true)));
		assertEquals(Mode.WALK, CrossedPursuitRouteChoice.choose(
				new Candidate(Mode.WALK, 25.0D, true),
				new Candidate(Mode.PARKOUR, 25.0D, true)));
	}

	@Test
	void incompleteFrontierAndInvalidTimeCannotOverrideCompleteWalk() {
		Candidate walk = new Candidate(Mode.WALK, 110.0D, true);
		for (Candidate shortcut : new Candidate[] {
				new Candidate(Mode.PARKOUR, 5.0D, false),
				new Candidate(Mode.PARKOUR, Double.NaN, true),
				new Candidate(Mode.PARKOUR, Double.POSITIVE_INFINITY, true),
				new Candidate(Mode.PARKOUR, -1.0D, true) }) {
			assertEquals(Mode.WALK, CrossedPursuitRouteChoice.choose(walk, shortcut));
		}
	}

	@Test
	void deniedOrUnknownCandidatesAreNotProofOfUnreachability() {
		assertEquals(Mode.UNKNOWN, CrossedPursuitRouteChoice.choose(null, null));
		assertEquals(Mode.UNKNOWN, CrossedPursuitRouteChoice.choose(
				new Candidate(Mode.WALK, 40.0D, false),
				new Candidate(Mode.PARKOUR, 30.0D, false)));
		assertEquals(Mode.PARKOUR, CrossedPursuitRouteChoice.choose(null,
				new Candidate(Mode.PARKOUR, 20.0D, true)));
	}

	@Test
	void parkourMustSaveAtLeastFifteenPercentToReplaceSafeWalk() {
		Candidate walk = new Candidate(Mode.WALK, 100.0D, true);
		assertEquals(Mode.WALK, CrossedPursuitRouteChoice.choose(walk,
				new Candidate(Mode.PARKOUR, 86.0D, true)));
		assertEquals(Mode.PARKOUR, CrossedPursuitRouteChoice.choose(walk,
				new Candidate(Mode.PARKOUR, 84.0D, true)));
	}
}
