package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class TraversalProbeBudgetTest {
	@Test void justBuiltStepUpperRouteChecksMustShareOneAtomicAdmission() {
		TraversalProbeBudget budget = new TraversalProbeBudget(4);
		assertTrue(budget.acquire(31, 100L, 3, false),
				"one player probe and two possible local upper probes require one combined admission");
		assertFalse(budget.acquire(31, 100L, 1, false),
				"a second acquire by the same Named in this tick would silently prevent height recovery");
		assertTrue(budget.acquire(32, 100L, 1, false),
				"another actor still receives the remaining shared capacity");
		assertFalse(budget.acquire(33, 100L, 1, false),
				"the three reserved probes count toward the hard server tick budget");
	}

	@Test void invalidatedSameTickReacquisitionConsumesCapacityAndRespectsWaiters() {
		TraversalProbeBudget budget = new TraversalProbeBudget(3);
		assertTrue(budget.acquire(1, 0, 1));
		assertFalse(budget.acquire(1, 0, 1));
		assertTrue(budget.acquire(1, 0, 1, true));
		assertTrue(budget.acquire(2, 0, 1));
		assertFalse(budget.acquire(1, 0, 1, true, 1));
		assertTrue(budget.acquire(1, 1, 1, true, 2), "the denied waiter owns its reserved retry slot");
		assertTrue(budget.acquire(2, 1, 1, true, 2));
	}

	@Test void saturatedFixedOrderActorsAllProgressDespiteBackoffAndConstruction() {
		TraversalProbeBudget budget = new TraversalProbeBudget(32);
		int[] grants = new int[97];
		long[] retry = new long[97];
		for (long tick = 0; tick < 300; tick++) {
			int probes = 0;
			for (int actor = 0; actor < grants.length; actor++) {
				if (tick < retry[actor]) { continue; }
				int cost = actor % 2 + 1;
				long nextRetry = tick + 1L + actor % 3;
				if (budget.acquire(actor, tick, cost, false, nextRetry)) {
					grants[actor]++;
					probes += cost;
					assertFalse(budget.acquire(actor, tick, cost), "one admission per actor/tick");
					} else { retry[actor] = nextRetry; }
			}
			assertEquals(32, probes, "backoff-aware reservations should use the full shared capacity");
		}
		for (int actor = 0; actor < grants.length; actor++) {
			assertTrue(grants[actor] >= 40, "fair scheduling regressed for actor " + actor);
		}
	}

	@Test void abandonedWaiterCanReserveOnlyItsRetryTick() {
		TraversalProbeBudget budget = new TraversalProbeBudget(3);
		assertTrue(budget.acquire(0, 0, 3));
		assertFalse(budget.acquire(1, 0, 2, false, 1), "actor 1 waits after capacity is exhausted");

		assertTrue(budget.acquire(2, 1, 1), "an expected retry reserves only its own capacity");
		assertFalse(budget.acquire(3, 1, 1), "the missing waiter keeps its reservation for this tick only");
		assertTrue(budget.acquire(3, 2, 2), "a missed retry window is discarded on the next tick");
		assertTrue(budget.acquire(4, 2, 1), "abandoned waiters cannot strand later capacity");
	}

	@Test void backedOffWaiterDoesNotReserveUntilItsRetryTickThenKeepsPriority() {
		TraversalProbeBudget budget = new TraversalProbeBudget(2);
		assertTrue(budget.acquire(0, 0, 2));
		assertFalse(budget.acquire(1, 0, 1, false, 3));

		assertTrue(budget.acquire(2, 1, 2), "future waiter cannot block tick 1");
		assertTrue(budget.acquire(3, 2, 2), "future waiter cannot block tick 2");
		assertTrue(budget.acquire(4, 3, 1), "unreserved capacity remains available on the retry tick");
		assertFalse(budget.acquire(5, 3, 1), "the older retry reservation cannot be consumed by a later actor");
		assertTrue(budget.acquire(1, 3, 1, false, 4), "backed-off waiter keeps its FIFO reservation when it returns");
	}

	@Test void alternatingDimensionLocalClocksShareOneServerProbeBudget() {
		TraversalProbeBudget budget = new TraversalProbeBudget(2);
		long sharedServerTick = 50L;

		assertTrue(CrossedTraversalGoal.acquireProbe(budget, 0, 1_000L, sharedServerTick, 1, false));
		assertTrue(CrossedTraversalGoal.acquireProbe(budget, 1, 5L, sharedServerTick, 1, false));
		assertFalse(CrossedTraversalGoal.acquireProbe(budget, 3, 1_001L, sharedServerTick, 1, false),
				"a different dimension-local clock cannot reset the shared server-tick capacity");

		sharedServerTick++;
		assertFalse(CrossedTraversalGoal.acquireProbe(budget, 6, 6L, sharedServerTick, 2, false),
				"the older denied actor must retain its reserved slot on the shared retry tick");
		assertTrue(CrossedTraversalGoal.acquireProbe(budget, 3, 1_002L, sharedServerTick, 1, false),
				"the denied actor retries fairly even though its local clock is unrelated to the shared clock");
		assertTrue(CrossedTraversalGoal.acquireProbe(budget, 7, 7L, sharedServerTick, 1, false),
				"remaining shared capacity stays usable after the reserved waiter is admitted");
		assertFalse(CrossedTraversalGoal.acquireProbe(budget, 8, 2_000L, sharedServerTick, 1, false),
				"alternating local clocks still cannot exceed the shared server-tick cap");
	}
}
