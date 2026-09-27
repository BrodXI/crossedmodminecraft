package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import org.junit.jupiter.api.Test;

final class VillageBehaviorRepairTest {
	@Test
	void shelterVerticalOrderAlternatesAcrossTheFullConfiguredRange() {
		int[] expected = {0, 1, -1, 2, -2, 3, -3, 4, -4};
		for (int step = 0; step < expected.length; step++) {
			assertEquals(expected[step], VillagerFleeCrossedGoal.shelterVerticalOffset(step));
		}
	}

	@Test
	void pathBudgetRetryIsShortStableAndPhasedAcrossVillagers() {
		UUID[] villagers = {
				new UUID(0L, 0L),
				new UUID(0L, 1L),
				new UUID(0L, 2L),
				new UUID(0L, 3L)
		};
		Set<Integer> delays = new HashSet<>();

		for (UUID villager : villagers) {
			int delay = VillagerFleeCrossedGoal.budgetRetryDelayTicks(villager);
			assertEquals(delay, VillagerFleeCrossedGoal.budgetRetryDelayTicks(villager));
			delays.add(delay);
		}

		assertEquals(Set.of(1, 2, 3, 4), delays);
	}

	@Test
	void firstScanIsStableAndSplitAcrossFourInitialTicks() {
		UUID first = new UUID(0L, 0L);
		UUID second = new UUID(0L, 1L);
		UUID third = new UUID(0L, 2L);
		UUID fourth = new UUID(0L, 3L);

		assertEquals(0, VillagerFleeCrossedGoal.initialScanDelayTicks(first));
		assertEquals(1, VillagerFleeCrossedGoal.initialScanDelayTicks(second));
		assertEquals(2, VillagerFleeCrossedGoal.initialScanDelayTicks(third));
		assertEquals(3, VillagerFleeCrossedGoal.initialScanDelayTicks(fourth));
		assertEquals(1, VillagerFleeCrossedGoal.initialScanDelayTicks(second));
	}

	@Test
	void weakVillageSemanticsNeverOverrideAnUnbreakableClassification() {
		assertEquals(BreakTier.NONE,
				CrossedVillageDisruptionService.resolveVillageBreakTier(BreakTier.NONE, BreakTier.NONE, true));
		assertEquals(BreakTier.NONE,
				CrossedVillageDisruptionService.resolveVillageBreakTier(BreakTier.STRONG, BreakTier.NONE, true));
		assertEquals(BreakTier.NONE,
				CrossedVillageDisruptionService.resolveVillageBreakTier(BreakTier.STRONG, BreakTier.NONE, false));
		assertEquals(BreakTier.WEAK,
				CrossedVillageDisruptionService.resolveVillageBreakTier(BreakTier.MEDIUM, BreakTier.MEDIUM, true));
	}
}
