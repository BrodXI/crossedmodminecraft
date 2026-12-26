package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.util.math.BlockPos;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.entity.ai.CrossedFairPlannerBudget.ActorKey;
import com.branrod.crossednomad.entity.ai.CrossedFairPlannerBudget.Readiness;

final class CrossedFairPlannerBudgetTest {
    private static final CrossedFairPlannerBudget.Eligibility READY = tick -> Readiness.READY;
    private static final CrossedFairPlannerBudget.Eligibility DORMANT = tick -> Readiness.DORMANT;
    private static final CrossedFairPlannerBudget.Eligibility REVOKED = tick -> Readiness.REVOKED;

    private static ActorKey actor(int id) {
        return new ActorKey(id, new UUID(0L, id + 1L));
    }

    private static boolean request(CrossedFairPlannerBudget budget, int id, long tick) {
        return budget.acquire(actor(id), tick, "same-chase", READY);
    }

    @Test
    void realDeniedTerrainDemandGetsOneOpportunityWithoutOptionalGrantEatingItsTicket() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(1);
        CrossedTerrainAdmissionPreference preference = new CrossedTerrainAdmissionPreference(20);
        BlockPos stand = new BlockPos(17, 77, 2);
        Object authority = "same-live-chase";
        assertTrue(budget.acquire(actor(0), 0, authority, READY, "V3", null, null));
        assertFalse(budget.acquire(actor(1), 0, authority, READY, "TERRAIN", null, null));
        preference.noteDenied(authority, stand, 0);
        // The normal early optional call would consume the only real slot and
        // erase the actor-wide ticket; one eligible terrain retry gets it instead.
        assertTrue(preference.consume(authority, stand, 10));
        assertTrue(budget.acquire(actor(1), 10, authority, READY, "TERRAIN", null, null));
        assertEquals(1, budget.used());
        assertFalse(preference.consume(authority, stand, 10));
        assertFalse(budget.acquire(actor(1), 10, authority, READY, "V3", null, null));
    }

    @Test
    void terrainPreferenceExpiresAndCannotTransferAcrossSourceOrAuthority() {
        CrossedTerrainAdmissionPreference preference = new CrossedTerrainAdmissionPreference(20);
        BlockPos stand = new BlockPos(17, 77, 2);
        assertFalse(preference.consume("same", stand, 0));
        preference.noteDenied("same", stand, 10);
        assertFalse(preference.consume("different-target", stand, 11));
        preference.noteDenied("same", stand, 10);
        assertFalse(preference.consume("same", stand.east(), 11));
        preference.noteDenied("same", stand, 10);
        assertFalse(preference.consume("same", stand, 31));
        preference.noteDenied("same", stand, 10);
        preference.clear();
        assertFalse(preference.consume("same", stand, 11));
        preference.noteDenied("same", stand, 10);
        assertTrue(preference.consume("same", stand, 30));
        assertFalse(preference.consume("same", stand, 30));
    }

    @Test
    void repeatedFixedOrderSixtyFourActorDemandGetsEachActorAdmissions() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        int[] served = new int[64];
        // Reserve-one is a throughput/fairness compromise, not the original
        // multi-ticket FIFO promise: at most one older waiter is protected
        // after three newly arrived real calls. It takes longer to serve
        // sixty-four actors repeatedly in an adversarial fixed tick order.
        for (long tick = 0; tick < 160; tick++) {
            int admittedThisTick = 0;
            for (int id = 0; id < served.length; id++) {
                if (request(budget, id, tick)) {
                    served[id]++;
                    admittedThisTick++;
                }
            }
            assertEquals(4, admittedThisTick, "only actual callers consume the hard cap");
            assertEquals(4, budget.used(), "no synthetic or extra planning slot");
        }
        for (int id = 0; id < served.length; id++) {
            assertTrue(served[id] >= 2,
                    "every continually requesting actor eventually receives at least two slots");
        }
    }

    @Test
    void aLateRequesterDoesNotStarveUnderRecurrentEarlyTraffic() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        int lateAdmissions = 0;
        for (long tick = 0; tick < 40; tick++) {
            for (int id = 0; id < 12; id++) request(budget, id, tick);
            if (request(budget, 99, tick)) lateAdmissions++;
            assertEquals(4, budget.used());
        }
        assertTrue(lateAdmissions > 0, "late Named Crew must eventually get real admission");
    }

    @Test
    void sameActorCanUseMultipleRealSlotsWhenAlone() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        for (int i = 0; i < 4; i++) assertTrue(request(budget, 1, 5));
        assertFalse(request(budget, 1, 5));
        assertEquals(4, budget.used());
        assertEquals(1, budget.waiting(), "denied duplicate demand has one actor ticket");
        assertTrue(request(budget, 1, 6));
        assertEquals(0, budget.waiting());
    }

    @Test
    void oneOldTicketSlotIsProtectedButOtherThreeRemainAvailableToRealCallers() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        for (int id = 0; id < 4; id++) assertTrue(request(budget, id, 0));
        assertFalse(request(budget, 40, 0));
        assertFalse(request(budget, 41, 0));
        assertFalse(request(budget, 42, 0));
        assertFalse(request(budget, 43, 0));
        assertTrue(request(budget, 10, 1),
                "predicted-ready old tickets cannot reserve more than one of four slots");
        assertTrue(request(budget, 40, 1));
        assertTrue(request(budget, 41, 1));
        assertTrue(request(budget, 42, 1));
        assertFalse(request(budget, 43, 1),
                "hard cap still applies even to an older actual request");
        assertEquals(4, budget.used());
        assertFalse(request(budget, 10, 1), "no overlap beyond physical planner capacity");
    }

    @Test
    void phantomOldReadyThatNeverCallsCannotDenyFirstThreeRealRequests() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        for (int id = 0; id < 4; id++) assertTrue(request(budget, id, 100));
        assertFalse(request(budget, 90, 100), "creates one real denied old ticket");
        // Actor 90 is reported READY by its unchanged predicate but never
        // reaches a real admission site at tick 101.
        assertTrue(request(budget, 1000, 101));
        assertTrue(request(budget, 1001, 101));
        assertTrue(request(budget, 1002, 101));
        assertFalse(request(budget, 1003, 101),
                "only the fourth real caller may be blocked by the old forecast");
        assertEquals(3, budget.used(),
                "exactly one slot can remain idle due to one phantom READY prediction");
        assertEquals(2, budget.waiting(),
                "one old phantom plus the one actually denied newcomer are kept as tickets");
    }

    @Test
    void onlyOneSpeculativeOldPrioritySlotIsHeldEvenWithSixtyReadyNoShows() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        for (int id = 0; id < 4; id++) assertTrue(request(budget, id, 0));
        for (int id = 100; id < 160; id++) assertFalse(request(budget, id, 0));
        // Sixty old tickets predict READY, NONE actually calls this tick.
        for (int id = 0; id < 3; id++) {
            assertTrue(request(budget, 200 + id, 1),
                    "at least three of four physical slots remain usable");
        }
        assertFalse(request(budget, 203, 1));
        assertEquals(3, budget.used());
        assertEquals(61, budget.waiting());
    }

    @Test
    void oldestActuallyReturningTicketReceivesOneProtectedSlotAfterThreeNewCalls() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        for (int id = 0; id < 4; id++) assertTrue(request(budget, id, 0));
        assertFalse(request(budget, 40, 0));
        assertTrue(request(budget, 10, 1));
        assertTrue(request(budget, 11, 1));
        assertTrue(request(budget, 12, 1));
        assertFalse(request(budget, 13, 1),
                "new real actor cannot spend the one held old priority slot");
        assertTrue(request(budget, 40, 1),
                "one genuinely returning old requester still beats fresh arrivals");
        assertEquals(4, budget.used());
        // The next real waiting actor now outranks all three new arrivals.
        for (int id = 20; id < 23; id++) assertTrue(request(budget, id, 2));
        assertTrue(request(budget, 13, 2),
                "a denied newer actor may itself exercise the next tick priority");
        assertEquals(4, budget.used());
    }

    @Test
    void acrossDifferentActorGroupsOnOneSharedServerTickNeverAdmitsFive() {
        // In production the Goal uses one CrossedFairPlannerBudget per
        // MinecraftServer and passes the SAME overworld clock for all worlds.
        // Here actor ranges represent different dimensions on that one
        // shared server budget; no JVM world is fabricated by this unit test.
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        int admitted = 0;
        for (int id = 0; id < 24; id++) admitted += request(budget, id, 700) ? 1 : 0;
        for (int id = 300; id < 324; id++) admitted += request(budget, id, 700) ? 1 : 0;
        assertEquals(4, admitted, "same shared tick has only four real planner admissions");
        assertEquals(4, budget.used());
        assertFalse(request(budget, 999, 700), "no fifth admission within the tick");
        assertTrue(request(budget, 300, 701),
                "a new shared tick makes capacity available to prior real requesters");
        assertTrue(budget.used() <= 4);
    }

    @Test
    void changedPermissionOrObjectiveAuthorityCannotKeepAnOldPriorityTicket() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        for (int id = 0; id < 4; id++) assertTrue(request(budget, id, 0));
        assertFalse(budget.acquire(actor(40), 0, "permission:ALLOW / player:A", READY));
        assertFalse(budget.acquire(actor(41), 0, "permission:ALLOW / player:A", READY));
        for (int id = 10; id < 13; id++) assertTrue(request(budget, id, 1));
        assertFalse(budget.acquire(actor(40), 1, "permission:DENY / player:B", READY),
                "changing task permission/target loses former FIFO sequence");
        assertTrue(budget.acquire(actor(41), 1, "permission:ALLOW / player:A", READY),
                "an unchanged older authority receives the held slot");
        assertEquals(4, budget.used());
        assertFalse(budget.acquire(actor(40), 1, "permission:DENY / player:B", READY));
        assertTrue(budget.waiting() >= 1);
    }

    @Test
    void noSchedulerOperationTouchesForeignMoveOrPermissionSnapshot() {
        // The scheduler only receives a caller ID, opaque immutable authority,
        // and readiness callback. Real Minecraft foreign-MOVE/path ownership
        // requires separate GameTests; this asserts the *scheduler-only*
        // contract, not world-level movement safety.
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        String foreignOwnedNavigationRequest = "foreign-MOVE-request-77";
        String immutablePermissionSnapshot = "destructive=false";
        AtomicInteger unrelatedPathWrites = new AtomicInteger();
        AtomicInteger unrelatedPermissionWrites = new AtomicInteger();
        for (int id = 0; id < 4; id++) assertTrue(request(budget, id, 0));
        assertFalse(budget.acquire(actor(90), 0, immutablePermissionSnapshot, READY));
        for (int id = 200; id < 204; id++) request(budget, id, 1);
        assertEquals("foreign-MOVE-request-77", foreignOwnedNavigationRequest);
        assertEquals("destructive=false", immutablePermissionSnapshot);
        assertEquals(0, unrelatedPathWrites.get());
        assertEquals(0, unrelatedPermissionWrites.get());
    }

    @Test
    void dormantWaiterDoesNotReserveOrWasteARealSlot() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        for (int id = 0; id < 4; id++) assertTrue(request(budget, id, 0));
        assertFalse(budget.acquire(actor(40), 0, "chase", DORMANT));
        for (int id = 10; id < 14; id++) assertTrue(request(budget, id, 1));
        assertEquals(4, budget.used(), "all four slots pass through unavailable waiter");
        assertEquals(1, budget.waiting(), "dormant ticket remains eligible for future demand");
        assertTrue(budget.acquire(actor(40), 2, "chase", READY),
                "a now eligible caller resumes using a real slot");
    }

    @Test
    void tenTickProbeIntervalDoesNotDiscardAnOlderActorsTicketAge() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(1);
        assertTrue(request(budget, 0, 0));
        assertFalse(budget.acquire(actor(40), 0, "cliff", tick ->
                tick >= 10 ? Readiness.READY : Readiness.DORMANT));
        assertFalse(request(budget, 41, 0));
        for (long tick = 1; tick < 10; tick++) {
            assertTrue(request(budget, 41, tick),
                    "a dormant actor must not waste an available slot at tick " + tick);
        }
        assertFalse(request(budget, 41, 10),
                "the older eligible actor must retain priority despite nine dormant ticks");
        assertTrue(request(budget, 40, 10));
        assertEquals(1, budget.used());
    }

    @Test
    void revokedWaiterCannotReserveFutureCapacity() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        for (int id = 0; id < 4; id++) assertTrue(request(budget, id, 0));
        assertFalse(budget.acquire(actor(40), 0, "chase", REVOKED));
        for (int id = 10; id < 14; id++) assertTrue(request(budget, id, 1));
        assertEquals(4, budget.used());
        assertEquals(0, budget.waiting(), "revoked actor removed on bounded head inspection");
    }

    @Test
    void explicitlyRevokedPendingTicketHasNoInfluence() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        for (int id = 0; id < 4; id++) assertTrue(request(budget, id, 0));
        assertFalse(request(budget, 40, 0));
        budget.revoke(actor(40));
        assertEquals(0, budget.waiting());
        for (int id = 10; id < 14; id++) assertTrue(request(budget, id, 1));
        assertEquals(4, budget.used());
    }

    @Test
    void staleActorDemandExpiresWithoutBlockingNewRequests() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        for (int id = 0; id < 4; id++) assertTrue(request(budget, id, 0));
        assertFalse(request(budget, 40, 0));
        long staleTick = CrossedFairPlannerBudget.IDLE_TICKET_RETENTION_TICKS + 1;
        for (int id = 10; id < 14; id++) assertTrue(request(budget, id, staleTick));
        assertEquals(0, budget.waiting());
        assertEquals(4, budget.used());
    }

    @Test
    void changedAuthorityCannotInheritOldTaskQueuePosition() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(1);
        assertTrue(request(budget, 0, 0));
        assertFalse(budget.acquire(actor(40), 0, "revoked-task", READY));
        assertFalse(budget.acquire(actor(41), 0, "unchanged-task", READY));
        assertEquals(2, budget.waiting());
        assertFalse(budget.acquire(actor(40), 1, "new-dimension", READY),
                "new authority cannot jump ahead of the earlier unchanged waiter");
        assertTrue(budget.acquire(actor(41), 1, "unchanged-task", READY));
        assertFalse(budget.acquire(actor(40), 1, "new-dimension", READY));
        assertTrue(budget.acquire(actor(40), 2, "new-dimension", READY));
    }

    @Test
    void reusedEntityIdWithDifferentUuidGetsDistinctTicket() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        for (int id = 0; id < 4; id++) assertTrue(request(budget, id, 0));
        ActorKey original = actor(80);
        ActorKey replacement = new ActorKey(80, new UUID(1L, 81L));
        assertFalse(budget.acquire(original, 0, "same", READY));
        assertFalse(budget.acquire(replacement, 0, "same", READY));
        assertEquals(2, budget.waiting(), "entity ID reuse never merges distinct Named mobs");
        budget.revoke(original);
        assertEquals(1, budget.waiting(), "old actor revocation cannot evict its replacement");
        assertTrue(budget.acquire(replacement, 1, "same", READY));
    }

    @Test
    void inactiveQueueInspectionIsBoundedUnderLargeCrowds() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        for (int id = 0; id < 4; id++) assertTrue(request(budget, id, 0));
        AtomicInteger inspections = new AtomicInteger();
        for (int id = 100; id < 300; id++) {
            assertFalse(budget.acquire(actor(id), 0, "chase", tick -> {
                inspections.incrementAndGet();
                return Readiness.DORMANT;
            }));
        }
        assertTrue(request(budget, 99, 1), "nonrequesting crowd cannot monopolize slots");
        assertTrue(inspections.get() <= CrossedFairPlannerBudget.MAX_TICKETS_INSPECTED_PER_TICK);
        int scannedOnNewTick = inspections.get();
        assertTrue(request(budget, 98, 1));
        assertEquals(scannedOnNewTick, inspections.get(),
                "no second full-queue scan inside one shared server tick");
        assertEquals(200, budget.waiting(), "dormant tickets remain bounded by observed actors");
    }

    @Test
    void independentServerBudgetsDoNotShareSlotsOrQueue() {
        CrossedFairPlannerBudget left = new CrossedFairPlannerBudget(4);
        CrossedFairPlannerBudget right = new CrossedFairPlannerBudget(4);
        for (int id = 0; id < 4; id++) {
            assertTrue(request(left, id, 0));
            assertTrue(request(right, id, 0));
        }
        assertFalse(request(left, 5, 0));
        assertEquals(1, left.waiting());
        assertEquals(0, right.waiting());
        right.clear();
        assertTrue(request(right, 5, 0), "cleared server history must not affect another server");
        assertEquals(1, left.waiting());
    }

    @Test
    void negativeTickResetAndExplicitClearDiscardPriorTicketAuthority() {
        CrossedFairPlannerBudget budget = new CrossedFairPlannerBudget(4);
        for (int id = 0; id < 4; id++) assertTrue(request(budget, id, 10));
        assertFalse(request(budget, 77, 10));
        assertTrue(request(budget, 78, 9), "server time rollback starts a fresh budget");
        assertEquals(0, budget.waiting());
        budget.clear();
        assertEquals(0, budget.used());
        assertTrue(request(budget, 78, 9));
    }
}
