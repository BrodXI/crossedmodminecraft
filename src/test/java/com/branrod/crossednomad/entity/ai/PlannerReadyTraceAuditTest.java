package com.branrod.crossednomad.entity.ai;

import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static com.branrod.crossednomad.entity.ai.CrossedFairPlannerBudget.Readiness.*;

final class PlannerReadyTraceAuditTest {
    private static final String SOURCE="1e36c26131c765c26db819bb1b6b635fd57fb735";
    private static final String CONTEXT="taskKind=PURSUIT|taskToken=runner|targetRevision=1|evidenceRevision=0";
    private static CrossedFairPlannerBudget.ActorKey actor(int id) {
        return new CrossedFairPlannerBudget.ActorKey(id,new UUID(0,id));
    }
    private static PlannerReadyTraceAudit.TicketKey victim(long sequence) {
        return new PlannerReadyTraceAudit.TicketKey(new PlannerReadyTraceAudit.Actor(50,new UUID(0,50)),sequence);
    }
    private static final class Fixture {
        final CrossedFairPlannerBudget budget=new CrossedFairPlannerBudget(4);
        final List<String> rows=new ArrayList<>();
        final AtomicReference<CrossedFairPlannerBudget.Readiness> readiness=new AtomicReference<>(READY);
        boolean call(int actor,long tick,String site) {
            return budget.acquire(actor(actor),tick,"same-authority",
                    ignored->actor==50?readiness.get():READY,site,CONTEXT,
                    raw->rows.add("kind=PLANNER "+raw));
        }
        void oldTicket() {
            for(int i=1;i<=4;i++) assertTrue(call(i,10,"V3"));
            assertFalse(call(50,10,"TERRAIN"));
        }
        void probe(int actor,long tick,int cost,boolean admitted) {
            rows.add("kind=PROBE tick="+tick+" entityId="+actor+" uuid="+actor(actor).uuid()
                    +" site=SHARED_PROBE_BUDGET cost="+cost+" invalidated=false admitted="+admitted);
        }
        void revoke(long tick) {
            budget.revoke(actor(50),tick,"GOAL_STOP",CONTEXT,raw->rows.add("kind=PLANNER "+raw));
        }
        List<String> seal() {
            List<String> result=new ArrayList<>();
            result.add(PlannerReadyTraceAudit.MARK+"kind=START source="+SOURCE+" schema=1");
            for(int i=0;i<rows.size();i++) result.add(PlannerReadyTraceAudit.MARK+"auditOrder="+(i+1)+" "+rows.get(i));
            result.add(PlannerReadyTraceAudit.MARK+"kind=END source="+SOURCE+" events="+rows.size());
            return result;
        }
        PlannerReadyTraceAudit.Report report() { return PlannerReadyTraceAudit.analyze(seal(),SOURCE); }
        void fourAfterDormancy() {
            oldTicket();
            probe(50,11,2,true);
            for(int i=11;i<=13;i++) assertTrue(call(i,11,"V3"));
            readiness.set(DORMANT);
            assertTrue(call(14,11,"V3"));
        }
        void simulateBrokenFourthGrantTrace() {
            // Keep all actual event identities, tickets and grants. Change only
            // the last existing readiness observation, creating the deliberately
            // impossible-on-correct-scheduler protected-READY counterexample.
            int replaced=0;
            for(int i=0;i<rows.size();i++) {
                String row=rows.get(i);
                if(row.contains("event=PRIOR_TICKET_RECHECK") && row.contains(" used=3 ")
                        && row.contains("observedReadiness=DORMANT")) {
                    rows.set(i,row.replace("observedReadiness=DORMANT","observedReadiness=READY"));
                    replaced++;
                }
            }
            assertEquals(1,replaced);
        }
    }
    @Test void actualSchedulerRowsRecordProbeOutcomeAndDormancyWithoutFalseRed() {
        Fixture f=new Fixture();
        f.fourAfterDormancy();
        f.probe(50,11,1,false);
        assertFalse(f.call(50,11,"TERRAIN"));
        var report=f.report();
        assertEquals(10,report.requests());
        assertEquals(8,report.admissions());
        assertEquals(2,report.denials());
        assertEquals(2,report.probeRequests());
        assertEquals(1,report.probeAdmissions());
        assertEquals(2,report.probeUnits());
        assertEquals(2L,report.actorSites().get(victim(0).actor()).get("TERRAIN:DENIED"));
        assertEquals(0L,report.consecutiveReadySnapshotTicks().get(victim(0)));
        assertTrue(report.violations().isEmpty());
    }
    @Test void actualOlderCallAfterSyntheticBrokenFourthGrantClosesRed() {
        Fixture f=new Fixture();
        f.fourAfterDormancy();
        f.simulateBrokenFourthGrantTrace();
        assertTrue(f.report().violations().isEmpty(),"forecast alone is not a real denial");
        assertFalse(f.call(50,11,"TERRAIN"));
        var report=f.report();
        assertEquals(1,report.violations().size());
        var witness=report.violations().getFirst();
        assertEquals(victim(0),witness.ticket());
        assertEquals(11,witness.tick());
        assertEquals("V3",witness.fourthSite());
        assertEquals("TERRAIN",witness.deniedSite());
        assertTrue(witness.fourthOrder()<witness.denialOrder());
    }
    @Test void revocationBeforeLaterCallDestroysEvenSyntheticProtectedWitness() {
        Fixture f=new Fixture();
        f.fourAfterDormancy();
        f.simulateBrokenFourthGrantTrace();
        f.revoke(11);
        assertFalse(f.call(50,11,"TERRAIN"));
        var report=f.report();
        assertTrue(report.violations().isEmpty());
        assertTrue(report.consecutiveReadySnapshotTicks().containsKey(victim(1)));
    }
    @Test void consecutiveSnapshotsDoNotBridgeMissingTickOrDormancy() {
        Fixture f=new Fixture();
        f.oldTicket();
        assertTrue(f.call(11,11,"V3"));
        assertTrue(f.call(12,12,"V3"));
        assertTrue(f.call(13,14,"V3"));
        f.readiness.set(DORMANT);
        assertTrue(f.call(14,15,"V3"));
        f.readiness.set(READY);
        assertTrue(f.call(15,16,"V3"));
        assertTrue(f.call(16,17,"V3"));
        assertTrue(f.call(17,18,"V3"));
        var report=f.report();
        assertEquals(3L,report.consecutiveReadySnapshotTicks().get(victim(0)));
        assertTrue(report.violations().isEmpty());
        Fixture sparse=new Fixture();
        sparse.oldTicket();
        assertTrue(sparse.call(11,11,"V3"));
        assertTrue(sparse.call(12,13,"V3"));
        assertEquals(1L,sparse.report().consecutiveReadySnapshotTicks().get(victim(0)));
    }
    @Test void realProtectedGrantClearsTicketAndDoesNotFlagNewDenial() {
        Fixture f=new Fixture();
        f.oldTicket();
        for(int i=11;i<=13;i++) assertTrue(f.call(i,11,"V3"));
        assertFalse(f.call(14,11,"V3"));
        assertTrue(f.call(50,11,"TERRAIN"));
        assertFalse(f.call(50,11,"TERRAIN"));
        var report=f.report();
        assertTrue(report.violations().isEmpty());
        assertTrue(report.consecutiveReadySnapshotTicks().containsKey(victim(2)));
    }
    @Test void failClosedOnMissingRowsSourceEndOrProbeCap() {
        Fixture f=new Fixture(); f.oldTicket();
        List<String> missing=f.seal(); missing.remove(2);
        assertThrows(IllegalStateException.class,()->PlannerReadyTraceAudit.analyze(missing,SOURCE));
        List<String> noEnd=f.seal(); noEnd.removeLast();
        assertThrows(IllegalStateException.class,()->PlannerReadyTraceAudit.analyze(noEnd,SOURCE));
        assertThrows(IllegalStateException.class,()->PlannerReadyTraceAudit.analyze(f.seal(),"0".repeat(40)));
        List<String> invalid=f.seal();
        invalid.add(PlannerReadyTraceAudit.MARK+"kind=INVALID reason=EVENT_CAP");
        assertThrows(IllegalStateException.class,()->PlannerReadyTraceAudit.analyze(invalid,SOURCE));
        f.probe(20,10,32,true); f.probe(21,10,1,true);
        assertThrows(IllegalStateException.class,f::report);
    }
}
