package com.branrod.crossednomad.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

final class CrossedTierGroupsTest {
	@Test
	void everyTierBeginsWithLeaderAndScatteredNeverGetsRangedRole() {
		for (CrossedArchetype tier : CrossedArchetype.values()) {
			assertEquals(CrewRole.LEADER, CrossedTierGroups.roleFor(tier, 0));
		}
		for (int index = 1; index < 32; index++) {
			assertNotEquals(CrewRole.RANGED, CrossedTierGroups.roleFor(CrossedArchetype.SCATTERED, index));
		}
	}

	@Test
	void packGetsDistinctScoutGuardAndLimitedRangedSpecialist() {
		assertEquals(CrewRole.GUARD, CrossedTierGroups.roleFor(CrossedArchetype.PACK, 1));
		assertEquals(CrewRole.SCOUT, CrossedTierGroups.roleFor(CrossedArchetype.PACK, 2));
		assertEquals(CrewRole.RANGED, CrossedTierGroups.roleFor(CrossedArchetype.PACK, 3));
	}
}
