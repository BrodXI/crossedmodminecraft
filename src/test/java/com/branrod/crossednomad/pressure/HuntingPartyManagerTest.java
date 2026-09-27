package com.branrod.crossednomad.pressure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

final class HuntingPartyManagerTest {
	@Test
	void cleanupCountsLoadedWatchdogActivePartiesPastNaturalExpiry() {
		UUID valid = UUID.randomUUID();
		UUID expired = UUID.randomUUID();
		UUID unloaded = UUID.randomUUID();
		Map<UUID, Long> active = new HashMap<>();
		active.put(valid, 500L);
		active.put(expired, 100L);
		active.put(unloaded, 500L);
		Set<UUID> loaded = new HashSet<>(Set.of(valid, expired));

		HuntingPartyManager.pruneActiveParties(active, loaded, 100L);

		assertEquals(2, active.size());
		assertTrue(active.containsKey(valid));
		assertTrue(active.containsKey(expired), "loaded authoritative watchdog activity counts toward the cap");
		assertFalse(active.containsKey(unloaded));
	}

	@Test
	void cleanupHandlesMultipleIndependentPartiesWithoutCrossRemoval() {
		Map<UUID, Long> active = new HashMap<>();
		Set<UUID> loaded = new HashSet<>();
		for (int i = 0; i < 8; i++) {
			UUID partyId = UUID.randomUUID();
			active.put(partyId, 1000L + i);
			loaded.add(partyId);
		}

		HuntingPartyManager.pruneActiveParties(active, loaded, 999L);

		assertEquals(8, active.size());
		assertTrue(active.keySet().containsAll(loaded));
	}
}
