package com.branrod.crossednomad.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class CrossedIntelligenceCapabilitiesTest {
	@Test
	void cognitiveAbilitiesProgressWithoutImplyingMaterialBreakStrength() {
		CrossedIntelligenceCapabilities scattered = policy(CrossedArchetype.SCATTERED);
		CrossedIntelligenceCapabilities pack = policy(CrossedArchetype.PACK);
		CrossedIntelligenceCapabilities hunter = policy(CrossedArchetype.HUNTER);
		CrossedIntelligenceCapabilities named = policy(CrossedArchetype.NAMED_CREW);

		assertFalse(scattered.canReuseLeaderRoutes());
		assertFalse(scattered.canSearchLastKnown());
		assertTrue(pack.canReuseLeaderRoutes());
		assertTrue(pack.canSearchLastKnown());
		assertFalse(pack.canInspectAdvancedAlternatives());
		assertTrue(hunter.canInspectAdvancedAlternatives());
		assertTrue(named.canInspectAdvancedAlternatives());
		assertFalse(hunter.canCoordinateSearchSectors());
		assertTrue(named.canCoordinateSearchSectors());
		assertFalse(pack.canTrackActivityEvidence());
		assertTrue(hunter.canTrackActivityEvidence());
		assertTrue(named.canTrackActivityEvidence());
		assertFalse(pack.canPillar());
		assertTrue(hunter.canPillar());
		assertTrue(named.canPillar());
		assertTrue(scattered.canTakeRecklessFalls());
		assertTrue(pack.canTakeRecklessFalls());
		assertFalse(hunter.canTakeRecklessFalls());
		assertFalse(named.canTakeRecklessFalls());
	}

	@Test
	void recklessTiersCanPlanDamagingFallsWhileCarefulTiersRespectSafeDrop() {
		CrossedIntelligenceCapabilities scattered = policy(CrossedArchetype.SCATTERED);
		CrossedIntelligenceCapabilities pack = policy(CrossedArchetype.PACK);
		CrossedIntelligenceCapabilities hunter = policy(CrossedArchetype.HUNTER);
		CrossedIntelligenceCapabilities named = policy(CrossedArchetype.NAMED_CREW);

		for (CrossedArchetype archetype : CrossedArchetype.values()) {
			assertEquals(0, policy(archetype).maxSafeDrop(0, 16));
			assertEquals(0, policy(archetype).maxSafeDrop(-5, 16));
		}
		assertEquals(16, scattered.maxSafeDrop(3, 16));
		assertEquals(16, pack.maxSafeDrop(3, 16));
		assertEquals(3, hunter.maxSafeDrop(3, 16));
		assertEquals(3, named.maxSafeDrop(3, 16));
		assertEquals(16, scattered.maxSafeDrop(1, 16));
		assertEquals(1, named.maxSafeDrop(1, 16));
		assertEquals(24, pack.maxSafeDrop(3, 99));
		assertEquals(0, scattered.maxSafeDrop(3, 0));
		assertTrue(scattered.maxSafeDrop(3, 16) >= 8);
		assertTrue(pack.maxSafeDrop(3, 16) >= 8);
		assertTrue(hunter.maxSafeDrop(3, 16) < 8);
		assertTrue(named.maxSafeDrop(3, 16) < 8);
	}

	@Test
	void archetypeLookupIsExhaustiveStableAndRejectsMissingIdentity() {
		for (CrossedArchetype archetype : CrossedArchetype.values()) {
			assertSame(policy(archetype), policy(archetype));
		}
		assertThrows(NullPointerException.class,
				() -> CrossedIntelligenceCapabilities.forArchetype(null));
	}

	private static CrossedIntelligenceCapabilities policy(CrossedArchetype archetype) {
		return CrossedIntelligenceCapabilities.forArchetype(archetype);
	}
}
