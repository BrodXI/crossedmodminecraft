package com.branrod.crossednomad.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

final class NamedCrewNamesTest {
	@Test
	void crewIdentityIsStableForExistingPersistedCrewIds() {
		UUID crew = UUID.fromString("f76269d4-0ff5-4ac0-991a-561a50a13281");
		UUID leader = UUID.fromString("8c8a2d1d-d709-474c-afc8-76e230cfd116");
		String groupName = NamedCrewNames.crew(crew);
		String leaderName = NamedCrewNames.leader(crew, leader);
		assertTrue(groupName.startsWith("The "));
		assertTrue(leaderName.endsWith(" | " + groupName));
		assertEquals(groupName, NamedCrewNames.crew(crew));
		assertEquals(leaderName, NamedCrewNames.leader(crew, leader));
		assertFalse(leaderName.isBlank());
	}

	@Test
	void differentCrewIdentitiesProduceDifferentGroupNames() {
		UUID first = new UUID(3, 4);
		UUID second = new UUID(7, 8);
		assertNotEquals(NamedCrewNames.crew(first), NamedCrewNames.crew(second));
		assertEquals("", NamedCrewNames.crew(null));
	}
}
