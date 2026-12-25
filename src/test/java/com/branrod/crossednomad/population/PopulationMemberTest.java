package com.branrod.crossednomad.population;

import com.branrod.crossednomad.entity.CrossedArchetype;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PopulationMemberTest {
	@Test
	void nobodyTurnsUpFartherAwayThanTheyCouldHaveWalked() {
		PopulationMember member = new PopulationMember(UUID.randomUUID(), CrossedArchetype.HUNTER);
		assertTrue(member.couldHaveReached(500.0D, 0.0D, 10L), "somebody nobody has met yet can be anywhere");
		member.setPosition(0.0D, 95.0D, 0.0D);
		member.fold(null, 1000L);
		assertTrue(member.couldHaveReached(8.0D, 0.0D, 1000L), "just round the corner");
		assertFalse(member.couldHaveReached(55.0D, 0.0D, 1020L), "not 55 blocks within a second");
		assertTrue(member.couldHaveReached(55.0D, 0.0D, 1400L), "twenty seconds later they have walked it");
	}
}
