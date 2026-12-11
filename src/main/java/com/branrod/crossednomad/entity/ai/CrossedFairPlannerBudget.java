package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * A bounded-work admission gate for synchronous planner calls.
 *
 * <p>Only an actual caller can consume a slot. Denied callers keep a FIFO
 * ticket whose age survives temporary dormancy between real vanilla probes.
 * Tickets reserve priority on later ticks only while their owner is currently
 * eligible. An inactive ticket never consumes a slot. No planner work is
 * queued or invoked by this scheduler.</p>
 *
 * <p>A once-per-tick snapshot inspects at most 256 observed tickets and
 * retains only the 16 oldest ready ones. Individual admissions inspect at
 * most 16 candidates. This is separate from the 32-unit vanilla probe
 * budget and does not change the hard four-admissions-per-tick limit.
 * At most one slot is held for an earlier ticket whose owner is only
 * PREDICTED ready: this protects one old real caller without making all four
 * slots unavailable when older predicted callers never arrive.</p>
 */
final class CrossedFairPlannerBudget {
    // Opt-in physical evidence only. Overflow is explicit; missing rows never
    // silently become evidence of continuous readiness or no further requests.
    static final int MAX_OBSERVATIONAL_TRACE_EVENTS = 50000;
    static final int MAX_TICKETS_INSPECTED_PER_TICK = 256;
    static final int MAX_READY_TICKETS_PER_REQUEST = 16;
    // This is NOT a fifth capacity slot or an additional planning operation.
    // It bounds speculative FIFO priority among the existing four slots.
    static final int MAX_SPECULATIVE_PRIORITY_HOLDS = 1;
    // Original failed vanilla probes are normally ten ticks apart. Aging only
    // forgets a ticket after several such opportunities with no actual request.
    static final long IDLE_TICKET_RETENTION_TICKS = 40L;

    enum Readiness {
        READY,
        DORMANT,
        REVOKED
    }

    @FunctionalInterface
    interface Eligibility {
        Readiness at(long tick);
    }

    @FunctionalInterface
    interface TraceSink {
        void record(String event);
    }

    record ActorKey(int entityId, UUID uuid) {
        ActorKey {
            Objects.requireNonNull(uuid, "uuid");
        }
    }

    private final int capacity;
    private final LinkedHashMap<ActorKey, Ticket> pending = new LinkedHashMap<>();
    private final List<Priority> readyThisTick = new ArrayList<>();
    private long tick = Long.MIN_VALUE;
    private long nextSequence;
    private int used;
    private long traceSequence;
    private boolean traceOverflowReported;

    CrossedFairPlannerBudget(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("capacity");
        this.capacity = capacity;
    }

    /**
     * Called only when a real planner site has reached all of its existing
     * preconditions. The eligibility callback is a side-effect-free readiness
     * snapshot for a previously denied actor, never a request to do its work.
     */
    boolean acquire(ActorKey caller, long now, Object authority, Eligibility eligibility) {
        return acquire(caller, now, authority, eligibility, null, null, null);
    }

    /** The optional observer sees only actual acquire calls and existing ticket checks. */
    boolean acquire(ActorKey caller, long now, Object authority, Eligibility eligibility,
            String site, String context, TraceSink observer) {
        Objects.requireNonNull(caller, "caller");
        Objects.requireNonNull(eligibility, "eligibility");
        beginTick(now, observer);
        Ticket existing = pending.get(caller);
        long priorFirstDenial = existing == null ? -1L : existing.firstDeniedTick;
        long priorLastRequest = existing == null ? -1L : existing.lastRequestTick;
        long priorSequence = existing == null ? -1L : existing.sequence;
        String priorSnapshot = existing == null ? "NONE" : existing.lastSnapshotReadiness;
        long priorSnapshotTick = existing == null ? -1L : existing.lastSnapshotTick;
        if (existing != null && !Objects.equals(existing.authority, authority)) {
            // A changed task/player/dimension/permission starts a new demand.
            if (observer != null) {
                trace(observer, "TICKET_REMOVED", now, caller, existing.site,
                        existing.authority, existing.context,
                        ticketDetail(existing, now) + " reason=AUTHORITY_CHANGED");
            }
            pending.remove(caller);
            existing = null;
            priorFirstDenial = -1L;
            priorLastRequest = -1L;
            priorSequence = -1L;
            priorSnapshot = "NONE";
            priorSnapshotTick = -1L;
        }
        if (existing != null) {
            existing.eligibility = eligibility;
            existing.lastRequestTick = now;
            existing.site = site;
            existing.context = context;
        }

        // Captured before decision; the prior ticket may have been revoked for
        // an authority change above. The event still records its real history.
        String prior = observer == null ? null : " priorFirstDenial=" + priorFirstDenial
                + " priorLastRequest=" + priorLastRequest
                + " priorTicketSequence=" + priorSequence
                + " priorFirstDenialAge=" + age(now, priorFirstDenial)
                + " priorRequestAge=" + age(now, priorLastRequest)
                + " priorSnapshot=" + priorSnapshot
                + " priorSnapshotTick=" + priorSnapshotTick;

        if (this.used >= this.capacity) {
            int usedBefore = this.used;
            Ticket denied = addDenied(caller, authority, eligibility, now, site, context);
            if (observer != null) {
                trace(observer, "REAL_REQUEST_DENIED", now, caller, site, authority, context,
                        "reason=HARD_CAP usedBefore=" + usedBefore + " usedAfter=" + used
                                + " priorityHolds=0 readySnapshot="
                                + readyThisTick.size() + " tickets=" + pending.size() + prior
                                + " postTicketSequence=" + denied.sequence
                                + " postFirstDenied=" + denied.firstDeniedTick);
            }
            return false;
        }

        int usedBefore = this.used;
        int remaining = this.capacity - this.used;
        int earlierReady = 0;
        long callerSequence = existing == null ? Long.MAX_VALUE : existing.sequence;
        // The READY snapshot is in original ticket order. A dormant ticket
        // keeps its place. However READY is a forecast, not proof that the
        // older actor reaches its real planner site later THIS tick. With
        // four capacity slots, preserve no more than ONE for forecasted
        // older demand; do not deny a second or third real caller just because
        // several old predicted-ready actors have not actually arrived.
        for (Priority priority : readyThisTick) {
            if (priority.sequence >= callerSequence
                    || earlierReady >= Math.min(remaining, MAX_SPECULATIVE_PRIORITY_HOLDS)) break;
            Ticket ticket = pending.get(priority.actor);
            if (ticket == null || ticket.sequence != priority.sequence) continue;
            Readiness state = ticket.eligibility.at(now);
            if (observer != null) {
                trace(observer, "PRIOR_TICKET_RECHECK", now, priority.actor, ticket.site,
                        ticket.authority, ticket.context,
                        ticketDetail(ticket, now) + " observedReadiness=" + state
                                + " reason=EXISTING_CALLBACK_NO_REAL_REQUEST");
            }
            if (state == Readiness.REVOKED) {
                if (observer != null) {
                    trace(observer, "TICKET_REMOVED", now, priority.actor, ticket.site,
                            ticket.authority, ticket.context,
                            ticketDetail(ticket, now) + " reason=REVOKED_ON_RECHECK");
                }
                pending.remove(priority.actor);
            } else if (state == Readiness.READY) {
                earlierReady++;
            }
        }

        if (earlierReady >= remaining) {
            Ticket denied = addDenied(caller, authority, eligibility, now, site, context);
            if (observer != null) {
                trace(observer, "REAL_REQUEST_DENIED", now, caller, site, authority, context,
                        "reason=PRIORITY_HOLD usedBefore=" + usedBefore + " usedAfter=" + used
                                + " priorityHolds=" + earlierReady
                                + " readySnapshot=" + readyThisTick.size() + " tickets="
                                + pending.size() + prior + " postTicketSequence=" + denied.sequence
                                + " postFirstDenied=" + denied.firstDeniedTick);
            }
            return false;
        }
        if (existing != null && observer != null) {
            trace(observer, "TICKET_REMOVED", now, caller, existing.site,
                    existing.authority, existing.context,
                    ticketDetail(existing, now) + " reason=ADMITTED_BY_REAL_CALL");
        }
        this.used++;
        pending.remove(caller);
        if (observer != null) {
            trace(observer, "REAL_REQUEST_ADMITTED", now, caller, site, authority, context,
                    "reason=ACTUAL_CALLER_CAP_AVAILABLE usedBefore=" + usedBefore
                            + " usedAfter=" + used + " priorityHolds=" + earlierReady
                            + " readySnapshot="
                            + readyThisTick.size() + " tickets=" + pending.size() + prior);
        }
        return true;
    }

    /** An actor no longer owning its goal or objective cannot retain priority. */
    void revoke(ActorKey actor) {
        if (actor != null) pending.remove(actor);
    }

    void revoke(ActorKey actor, long now, String site, String context, TraceSink observer) {
        if (actor == null) return;
        Ticket ticket = pending.get(actor);
        if (ticket != null && observer != null) {
            trace(observer, "TICKET_REMOVED", now, actor, ticket.site,
                    ticket.authority, ticket.context,
                    ticketDetail(ticket, now) + " reason=GOAL_REVOKE initiator="
                            + encode(context) + " initiatorSite=" + encode(site));
        }
        pending.remove(actor);
    }

    void clear() {
        pending.clear();
        readyThisTick.clear();
        tick = Long.MIN_VALUE;
        nextSequence = 0L;
        used = 0;
    }

    int used() { return used; }
    int waiting() { return pending.size(); }

    private Ticket addDenied(ActorKey actor, Object authority, Eligibility eligibility,
            long now, String site, String context) {
        Ticket ticket = pending.get(actor);
        if (ticket == null) {
            ticket = new Ticket(authority, eligibility, now, nextSequence++, site, context);
            pending.put(actor, ticket);
        } else {
            ticket.authority = authority;
            ticket.eligibility = eligibility;
            ticket.lastRequestTick = now;
            ticket.site = site;
            ticket.context = context;
        }
        return ticket;
    }

    private void beginTick(long now, TraceSink observer) {
        if (now != tick) {
            // The same budget instance is reusable after time reset / test
            // restart. Old-world tickets have no authority in a new timeline.
            if (now < tick) {
                if (observer != null) {
                    for (Map.Entry<ActorKey, Ticket> entry : pending.entrySet()) {
                        Ticket old = entry.getValue();
                        trace(observer, "TICKET_REMOVED", now, entry.getKey(), old.site,
                                old.authority, old.context,
                                ticketDetail(old, now) + " reason=TIME_RESET");
                    }
                }
                pending.clear();
                nextSequence = 0L;
            }
            tick = now;
            used = 0;
            readyThisTick.clear();
            Iterator<Map.Entry<ActorKey, Ticket>> iterator = pending.entrySet().iterator();
            int inspected = 0;
            while (iterator.hasNext() && inspected++ < MAX_TICKETS_INSPECTED_PER_TICK) {
                Map.Entry<ActorKey, Ticket> entry = iterator.next();
                Ticket ticket = entry.getValue();
                if (now - ticket.lastRequestTick > IDLE_TICKET_RETENTION_TICKS) {
                    if (observer != null) {
                        trace(observer, "TICKET_REMOVED", now, entry.getKey(), ticket.site,
                                ticket.authority, ticket.context,
                                ticketDetail(ticket, now) + " reason=IDLE_EXPIRED");
                    }
                    iterator.remove();
                    continue;
                }
                Readiness state = ticket.eligibility.at(now);
                if (observer != null) {
                    ticket.lastSnapshotReadiness = state.name();
                    ticket.lastSnapshotTick = now;
                    trace(observer, "TICKET_SNAPSHOT", now, entry.getKey(), ticket.site,
                            ticket.authority, ticket.context,
                            ticketDetail(ticket, now) + " observedReadiness=" + state
                                    + " protectedCandidate=" + (state == Readiness.READY
                                        && readyThisTick.size() < MAX_READY_TICKETS_PER_REQUEST)
                                    + " reason=EXISTING_CALLBACK_NO_REAL_REQUEST");
                }
                if (state == Readiness.REVOKED) {
                    if (observer != null) {
                        trace(observer, "TICKET_REMOVED", now, entry.getKey(), ticket.site,
                                ticket.authority, ticket.context,
                                ticketDetail(ticket, now) + " reason=REVOKED_ON_SNAPSHOT");
                    }
                    iterator.remove();
                } else if (state == Readiness.READY
                        && readyThisTick.size() < MAX_READY_TICKETS_PER_REQUEST) {
                    readyThisTick.add(new Priority(entry.getKey(), ticket.sequence));
                }
            }
        }
    }

    private static long age(long now, long previousTick) {
        return previousTick < 0L ? -1L : now - previousTick;
    }

    private static String ticketDetail(Ticket ticket, long now) {
        return "ticketSequence=" + ticket.sequence + " firstDenied=" + ticket.firstDeniedTick
                + " lastRealRequest=" + ticket.lastRequestTick
                + " ticketAge=" + age(now, ticket.firstDeniedTick)
                + " lastRealRequestAge=" + age(now, ticket.lastRequestTick)
                + " lastSnapshot=" + ticket.lastSnapshotReadiness
                + " lastSnapshotTick=" + ticket.lastSnapshotTick;
    }

    private static String encode(Object value) {
        return URLEncoder.encode(String.valueOf(value), StandardCharsets.UTF_8);
    }

    private void trace(TraceSink sink, String event, long now, ActorKey actor,
            String site, Object authority, String context, String details) {
        if (sink == null) return;
        if (traceSequence >= MAX_OBSERVATIONAL_TRACE_EVENTS) {
            if (!traceOverflowReported) {
                traceOverflowReported = true;
                sink.record("event=TRACE_CAP_REACHED tick=" + now + " cap="
                        + MAX_OBSERVATIONAL_TRACE_EVENTS + " evidenceComplete=false");
            }
            return;
        }
        sink.record("order=" + (++traceSequence) + " event=" + event
                + " tick=" + now + " entityId=" + actor.entityId()
                + " uuid=" + actor.uuid() + " site=" + encode(site)
                + " authority=" + encode(authority) + " goalContext=" + encode(context)
                + " used=" + used + " capacity=" + capacity + " pending=" + pending.size()
                + " " + details);
    }

    private record Priority(ActorKey actor, long sequence) { }

    private static final class Ticket {
        private Object authority;
        private Eligibility eligibility;
        private long lastRequestTick;
        private final long sequence;
        private final long firstDeniedTick;
        private String site;
        private String context;
        private String lastSnapshotReadiness = "NOT_SCANNED";
        private long lastSnapshotTick = -1L;

        private Ticket(Object authority, Eligibility eligibility, long lastRequestTick,
                long sequence, String site, String context) {
            this.authority = authority;
            this.eligibility = eligibility;
            this.lastRequestTick = lastRequestTick;
            this.sequence = sequence;
            this.firstDeniedTick = lastRequestTick;
            this.site = site;
            this.context = context;
        }
    }
}
