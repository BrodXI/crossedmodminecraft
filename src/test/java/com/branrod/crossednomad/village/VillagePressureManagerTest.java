package com.branrod.crossednomad.village;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

final class VillagePressureManagerTest {
	@Test
	void sharedPathProbeBudgetCapsOneServerTickAndResetsOnTheNext() {
		var budget = new VillagePressureManager.SharedTickBudget(3);

		assertTrue(budget.tryAcquire(100L));
		assertTrue(budget.tryAcquire(100L));
		assertTrue(budget.tryAcquire(100L));
		assertFalse(budget.tryAcquire(100L));
		assertEquals(3, budget.used());

		assertTrue(budget.tryAcquire(101L));
		assertEquals(1, budget.used());
	}

	@Test
	void clearRestoresFreshBudgetState() {
		var budget = new VillagePressureManager.SharedTickBudget(1);
		assertTrue(budget.tryAcquire(20L));
		assertFalse(budget.tryAcquire(20L));

		budget.clear();

		assertTrue(budget.tryAcquire(20L));
		assertEquals(1, budget.used());
	}

	@Test
	void aggregateFearWorkAdmissionsAreCappedBeforeExpensiveSelectionAndResetNextTick() {
		int cap = VillagePressureManager.MAX_VILLAGER_FEAR_WORK_ADMISSIONS_PER_SERVER_TICK;
		var budget = new VillagePressureManager.SharedTickBudget(cap);
		int admitted = 0;

		for (int villager = 0; villager < cap * 5; villager++) {
			if (budget.tryAcquire(500L)) {
				admitted++;
			}
		}

		assertEquals(cap, admitted);
		assertEquals(cap, budget.used());
		assertFalse(budget.tryAcquire(500L));
		assertTrue(budget.tryAcquire(501L));
		assertEquals(1, budget.used());
	}

	@Test
	void exhaustedBellProbeUsesShortPhasedRetryInsteadOfFullWarningCooldown() {
		UUID first = new UUID(0L, 0L);
		UUID fourth = new UUID(0L, 3L);

		assertEquals(1, VillagePressureManager.warningSearchDelayTicks(first, true, 39));
		assertEquals(4, VillagePressureManager.warningSearchDelayTicks(fourth, true, 0));
		assertEquals(80, VillagePressureManager.warningSearchDelayTicks(first, false, 0));
		assertEquals(119, VillagePressureManager.warningSearchDelayTicks(first, false, 39));
	}
}
