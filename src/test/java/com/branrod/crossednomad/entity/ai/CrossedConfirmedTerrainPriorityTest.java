package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

final class CrossedConfirmedTerrainPriorityTest {
    @Test
    void genuinelyConfirmedSevenHighPursuitGetsItsDueTerrainChanceBeforeOptionalV3() {
        assertTrue(CrossedTraversalGoal.prioritizeDueConfirmedElevationTerrain(
                false, true, 7, true, true),
                "strict20-style grounded lower pursuit should not spend the same four-slot budget on speculative V3 first");
        assertTrue(CrossedTraversalGoal.prioritizeDueConfirmedElevationTerrain(
                false, true, 3, true, true),
                "the same rule includes a real three-high confirmed obstruction");
        assertFalse(CrossedTraversalGoal.prioritizeDueConfirmedElevationTerrain(
                true, true, 7, true, true),
                "a certified complete natural walk retains its ability to compete with V3");
        assertFalse(CrossedTraversalGoal.prioritizeDueConfirmedElevationTerrain(
                false, false, 7, true, true),
                "a merely high player without independent fresh failed probes cannot suppress safe route discovery");
        assertFalse(CrossedTraversalGoal.prioritizeDueConfirmedElevationTerrain(
                false, true, 2, true, true),
                "ordinary short parkour and tree traversal may still use V3");
        assertFalse(CrossedTraversalGoal.prioritizeDueConfirmedElevationTerrain(
                false, true, 7, false, true),
                "on all non-due ticks the optional V3 route still has its existing opportunity");
        assertFalse(CrossedTraversalGoal.prioritizeDueConfirmedElevationTerrain(
                false, true, 7, true, false),
                "an unauthorized construction action cannot be prioritized ahead of normal navigation");
    }

    @Test
    void replacingSpeculativeDemandWithFourActualTerrainCallsNeverAddsAFifthPlannerSlot() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        int realTerrainAdmitted = 0;
        int skippedOptionalV3 = 0;
        for (int id = 0; id < 20; id++) {
            var actor = new CrossedFairPlannerBudget.ActorKey(id, new UUID(0L, id + 1L));
            if (CrossedTraversalGoal.prioritizeDueConfirmedElevationTerrain(false, true, 7, true, true)) {
                skippedOptionalV3++;
            } else {
                budget.acquire(actor, 100L, "player-pursuit", tick ->
                        CrossedFairPlannerBudget.Readiness.READY);
            }
            if (budget.acquire(actor, 100L, "player-pursuit", tick ->
                    CrossedFairPlannerBudget.Readiness.READY)) {
                realTerrainAdmitted++;
            }
        }
        assertEquals(20, skippedOptionalV3, "no optional V3 compute was started for due failed-cliff witnesses");
        assertEquals(4, realTerrainAdmitted, "the four real construction requests may fill but never exceed the hard cap");
        assertEquals(4, budget.used());
        assertTrue(budget.waiting() > 0, "all rejected real terrain requests still keep their fair deferred tickets");
    }
}
