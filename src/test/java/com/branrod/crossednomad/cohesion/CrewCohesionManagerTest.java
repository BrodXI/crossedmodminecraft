package com.branrod.crossednomad.cohesion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import net.minecraft.world.World;

class CrewCohesionManagerTest {
	@Test
	void runtimeGroupIdentitySeparatesOneCrewAcrossDimensions() {
		UUID crewId = UUID.randomUUID();
		CrewCohesionManager.GroupKey overworld = new CrewCohesionManager.GroupKey(crewId, World.OVERWORLD);
		CrewCohesionManager.GroupKey nether = new CrewCohesionManager.GroupKey(crewId, World.NETHER);

		assertNotEquals(overworld, nether, "spatial cohesion state must not merge coordinates across dimensions");
		Map<CrewCohesionManager.GroupKey, Integer> grouped = new HashMap<>();
		grouped.merge(overworld, 1, Integer::sum);
		grouped.merge(nether, 1, Integer::sum);
		assertEquals(2, grouped.size());
		assertEquals(1, grouped.get(overworld));
		assertEquals(1, grouped.get(nether));
	}

	@Test
	void persistedBrokenStateSurvivesAfterRuntimeGroupIsCleared() {
		assertEquals(CohesionState.BROKEN, CrewCohesionManager.effectiveState(null, 0));
		assertEquals(0, CrewCohesionManager.effectiveValue(null, 0));

		CrewCohesionData live = new CrewCohesionData(UUID.randomUUID(), UUID.randomUUID(), World.OVERWORLD, 0L);
		live.restoreValue(63);
		assertEquals(CohesionState.STRAINED, CrewCohesionManager.effectiveState(live, 0));
		assertEquals(63, CrewCohesionManager.effectiveValue(live, 0));
	}

	@Test
	void currentLiveGroupWinsOverStaleSameDimensionDeathCache() {
		UUID staleGroupId = UUID.randomUUID();
		UUID currentGroupId = UUID.randomUUID();
		CrewCohesionManager.GroupKey indexed = new CrewCohesionManager.GroupKey(staleGroupId, World.OVERWORLD);

		CrewCohesionManager.GroupKey selected = CrewCohesionManager.selectGroupKey(indexed, World.OVERWORLD, currentGroupId);

		assertEquals(new CrewCohesionManager.GroupKey(currentGroupId, World.OVERWORLD), selected,
				"death accounting must charge the entity's current live group, not a stale same-dimension cache entry");
		assertNotEquals(staleGroupId, selected.groupId());
	}

	@Test
	void indexedDeathCacheSurvivesWhenLiveIdentityIsUnavailable() {
		UUID groupId = UUID.randomUUID();
		CrewCohesionManager.GroupKey indexed = new CrewCohesionManager.GroupKey(groupId, World.OVERWORLD);

		CrewCohesionManager.GroupKey selected = CrewCohesionManager.selectGroupKey(indexed, World.OVERWORLD, null);

		assertSame(indexed, selected,
				"death teardown may erase live identity, so the same-dimension cache must remain usable when no fallback exists");
	}

	@Test
	void staleIndexedDimensionFallsBackToCurrentDimensionIdentity() {
		UUID oldCrewId = UUID.randomUUID();
		UUID fallbackId = UUID.randomUUID();
		CrewCohesionManager.GroupKey stale = new CrewCohesionManager.GroupKey(oldCrewId, World.OVERWORLD);

		CrewCohesionManager.GroupKey selected = CrewCohesionManager.selectGroupKey(stale, World.NETHER, fallbackId);

		assertEquals(new CrewCohesionManager.GroupKey(fallbackId, World.NETHER), selected);
	}
}
