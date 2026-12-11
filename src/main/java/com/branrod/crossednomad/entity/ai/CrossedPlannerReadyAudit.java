package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.CrossedNomad;

/** Separate opt-in, globally ordered capture. Never calls eligibility, planners or navigation. */
public final class CrossedPlannerReadyAudit {
    public static final boolean ENABLED = Boolean.getBoolean("crossed_nomad.ready_audit");
    private static final long MAX_EVENTS = 100_000;
    private static long order;
    private static boolean active, started, invalid;
    private static String source;
    private CrossedPlannerReadyAudit() {}

    public static synchronized void start() {
        if (!ENABLED) return;
        if (started || invalid) { invalidate("MULTIPLE_OR_PRESTART_SESSION"); return; }
        started = true;
        source = System.getProperty("crossed_nomad.ready_audit.source", "");
        if (!source.matches("[0-9a-f]{40}")) { invalidate("MISSING_EXACT_SOURCE"); return; }
        active = true;
        CrossedNomad.LOGGER.info("P43_READY_TRACE kind=START source={} schema=1", source);
    }

    static synchronized void record(String kind, String row) {
        if (!ENABLED || invalid) return;
        if (!active) { invalidate("OUTSIDE_SESSION"); return; }
        if (order >= MAX_EVENTS) { invalidate("EVENT_CAP"); return; }
        if (row.startsWith("event=TRACE_CAP_REACHED")) { invalidate("SCHEDULER_TRACE_CAP"); return; }
        CrossedNomad.LOGGER.info("P43_READY_TRACE kind={} auditOrder={} {}", kind, ++order, row);
    }

    static synchronized void budgetCleared() {
        if (active) invalidate("BUDGET_RESET");
    }

    public static synchronized void end() {
        if (!ENABLED || invalid) return;
        if (!active) { invalidate("END_WITHOUT_START"); return; }
        CrossedNomad.LOGGER.info("P43_READY_TRACE kind=END source={} events={}", source, order);
        active = false;
    }

    private static void invalidate(String reason) {
        invalid = true;
        CrossedNomad.LOGGER.info("P43_READY_TRACE kind=INVALID reason={}", reason);
    }
}
