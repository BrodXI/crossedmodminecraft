package com.branrod.crossednomad.gametest;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * GameTest-only observer for the actual scheduler's opt-in, globally ordered
 * request events. A READY callback alone is never a real request. A retained
 * actor ticket is actor-wide across V3, terrain, parkour and other sites.
 *
 * <p>Detect the narrow, causal reservation violation: the scheduler grants
 * the fourth slot to a younger caller although an older ticket was READY at
 * the same tick's existing snapshot, and the older actor then genuinely calls
 * and is denied because all four slots were consumed. No scheduler code,
 * readiness callback, path or planner work is invoked here.</p>
 */
final class P43RealRequestFairnessWitness {
    static final String RED = "P43_FAIRNESS_RED: older real ticket denied after younger fourth grant";

    record TraceEvent(long order, long tick, int actorId, UUID uuid, String type,
            String site, String authority, String context, long ticketSequence,
            long priorTicketSequence, int usedBefore, int usedAfter,
            String reason, String observedReadiness) { }

    private record Ready(UUID uuid, int actorId, long sequence, long tick,
            String authority, String revisionKey) { }

    private final Map<UUID, Ready> ready = new HashMap<>();
    private final boolean strictEventOrder;
    private long tick = Long.MIN_VALUE;
    private long order = Long.MIN_VALUE;
    private TraceEvent fourthAdmission;
    private int readySnapshotEntries;
    private long genuineRequests;
    private long realAdmissions;
    private long realDenials;

    P43RealRequestFairnessWitness() { this(true); }

    private P43RealRequestFairnessWitness(boolean strictEventOrder) {
        this.strictEventOrder = strictEventOrder;
    }

    long genuineRequests() { return genuineRequests; }
    long realAdmissions() { return realAdmissions; }
    long realDenials() { return realDenials; }

    static TraceEvent parse(String raw) {
        Map<String, String> pairs = new HashMap<>();
        for (String field : raw.trim().split(" +")) {
            int at = field.indexOf('=');
            if (at <= 0) throw new IllegalStateException("P43_INFRA_INVALID: malformed scheduler trace field");
            String previous = pairs.putIfAbsent(field.substring(0, at), field.substring(at + 1));
            if (previous != null) throw new IllegalStateException("P43_INFRA_INVALID: duplicate scheduler trace field");
        }
        if ("TRACE_CAP_REACHED".equals(pairs.get("event"))) {
            throw new IllegalStateException("P43_INFRA_INVALID: scheduler trace cap reached");
        }
        try {
            return new TraceEvent(
                    Long.parseLong(required(pairs, "order")),
                    Long.parseLong(required(pairs, "tick")),
                    Integer.parseInt(required(pairs, "entityId")),
                    UUID.fromString(required(pairs, "uuid")),
                    required(pairs, "event"),
                    decode(required(pairs, "site")),
                    decode(required(pairs, "authority")),
                    decode(required(pairs, "goalContext")),
                    optionalLong(pairs, "ticketSequence"),
                    optionalLong(pairs, "priorTicketSequence"),
                    (int) optionalLong(pairs, "usedBefore"),
                    (int) optionalLong(pairs, "usedAfter"),
                    pairs.getOrDefault("reason", ""),
                    pairs.getOrDefault("observedReadiness", ""));
        } catch (IllegalArgumentException error) {
            throw new IllegalStateException("P43_INFRA_INVALID: malformed scheduler trace identity", error);
        }
    }

    private static String required(Map<String, String> pairs, String key) {
        String value = pairs.get(key);
        if (value == null || value.isEmpty()) {
            throw new IllegalStateException("P43_INFRA_INVALID: missing scheduler trace field " + key);
        }
        return value;
    }

    private static long optionalLong(Map<String, String> pairs, String key) {
        return Long.parseLong(pairs.getOrDefault(key, "-1"));
    }

    private static String decode(String encoded) {
        return URLDecoder.decode(encoded, StandardCharsets.UTF_8);
    }

    /** The objective's task and target revisions, without its changing position. */
    private static String revisionKey(String context) {
        Map<String, String> attributes = new HashMap<>();
        for (String part : context.split("\\|")) {
            int at = part.indexOf('=');
            if (at > 0) attributes.put(part.substring(0, at), part.substring(at + 1));
        }
        return required(attributes, "taskKind") + "|" + required(attributes, "taskToken")
                + "|" + required(attributes, "targetRevision")
                + "|" + required(attributes, "evidenceRevision");
    }

    /** Returns a proven fairness RED only when a later real call closes the proof. */
    String observe(TraceEvent event) {
        if (event.order() <= order || event.tick() < tick
                || strictEventOrder && order != Long.MIN_VALUE && event.order() != order + 1) {
            throw new IllegalStateException("P43_INFRA_INVALID: scheduler trace reordered");
        }
        order = event.order();
        if (event.tick() != tick) {
            tick = event.tick();
            ready.clear();
            fourthAdmission = null;
            readySnapshotEntries = 0;
        }
        switch (event.type()) {
            case "TICKET_SNAPSHOT", "PRIOR_TICKET_RECHECK" -> {
                if (event.ticketSequence() < 0) {
                    throw new IllegalStateException("P43_INFRA_INVALID: snapshot without real ticket sequence");
                }
                if (event.observedReadiness().equals("READY")) {
                    // The scheduler retains at most the first SIXTEEN READY
                    // snapshots in its priority list. Later forecasted tickets
                    // do not prove entitlement to the reserved fourth slot.
                    if (event.type().equals("TICKET_SNAPSHOT")) {
                        readySnapshotEntries++;
                        if (readySnapshotEntries <= 16) {
                            ready.put(event.uuid(), new Ready(event.uuid(), event.actorId(),
                                    event.ticketSequence(), event.tick(), event.authority(),
                                    revisionKey(event.context())));
                        }
                    } else {
                        Ready previous = ready.get(event.uuid());
                        if (previous != null && previous.sequence() == event.ticketSequence()) {
                            ready.put(event.uuid(), new Ready(event.uuid(), event.actorId(),
                                    event.ticketSequence(), event.tick(), event.authority(),
                                    revisionKey(event.context())));
                        }
                    }
                } else if (event.observedReadiness().equals("DORMANT")
                        || event.observedReadiness().equals("REVOKED")) {
                    ready.remove(event.uuid());
                } else {
                    throw new IllegalStateException("P43_INFRA_INVALID: unknown readiness snapshot");
                }
            }
            case "TICKET_REMOVED" -> {
                Ready old = ready.get(event.uuid());
                if (old != null && old.sequence() == event.ticketSequence()) {
                    ready.remove(event.uuid());
                }
            }
            case "REAL_REQUEST_ADMITTED" -> {
                genuineRequests++;
                realAdmissions++;
                ready.remove(event.uuid());
                if (event.usedBefore() == 3 && event.usedAfter() == 4) {
                    fourthAdmission = event;
                }
            }
            case "REAL_REQUEST_DENIED" -> {
                genuineRequests++;
                realDenials++;
                Ready old = ready.get(event.uuid());
                if (old != null && fourthAdmission != null
                        && event.reason().equals("HARD_CAP")
                        && event.usedBefore() == 4 && event.usedAfter() == 4
                        && old.actorId() == event.actorId()
                        && old.tick() == event.tick()
                        && old.sequence() == event.priorTicketSequence()
                        && old.authority().equals(event.authority())
                        && old.revisionKey().equals(revisionKey(event.context()))
                        && !fourthAdmission.uuid().equals(event.uuid())
                        && fourthAdmission.order() < event.order()
                        && (fourthAdmission.priorTicketSequence() < 0
                            || old.sequence() < fourthAdmission.priorTicketSequence())) {
                    return RED + " actor=" + event.actorId()
                            + " uuid=" + event.uuid() + " priorTicket=" + old.sequence()
                            + " site=" + event.site() + " serverTick=" + event.tick()
                            + " youngerActor=" + fourthAdmission.actorId()
                            + " youngerTicket=" + fourthAdmission.priorTicketSequence()
                            + " fourthGrantOrder=" + fourthAdmission.order()
                            + " olderDeniedOrder=" + event.order();
                }
            }
            default -> throw new IllegalStateException("P43_INFRA_INVALID: unknown scheduler trace event "
                    + event.type());
        }
        return null;
    }

    /**
     * Source-only-replayable real actor221 chronology, and a deliberately
     * failing protected-slot counterexample. Both run inside the existing
     * required 56-Named GameTest, so the total stays exactly 485 GameTests.
     */
    static void assertDeterministicTranscripts() {
        UUID victim = UUID.fromString("f7a93504-0073-41f2-b09d-b9041056bc25");
        UUID peer = UUID.fromString("3ce50d6f-f123-4f52-a4b8-f8bdd912d2a9");
        UUID older = UUID.fromString("e612fbdf-3a67-4bfa-b4e5-49dc2c1d5d32");
        String authority = "PlannerAuthority[kind=PURSUIT, token=15a93548-a03b-4615-8119-b382cf8c8c22,"
                + " dimension=ResourceKey[minecraft:dimension / minecraft:overworld],"
                + " targetId=15a93548-a03b-4615-8119-b382cf8c8c22, destructive=true, advisory=null]";
        // Sparse but exact event-order IDs from the original full physical log.
        P43RealRequestFairnessWitness falseWitness = new P43RealRequestFairnessWitness(false);
        List<TraceEvent> actor221 = List.of(
                fixture(2825,13418,221,victim,"TICKET_SNAPSHOT","V3",authority,76,-1,-1,-1,"EXISTING_CALLBACK_NO_REAL_REQUEST","READY"),
                fixture(2846,13418,221,victim,"REAL_REQUEST_DENIED","TERRAIN",authority,-1,76,3,3,"PRIORITY_HOLD",""),
                fixture(2852,13418,230,older,"REAL_REQUEST_ADMITTED","V3",authority,-1,65,3,4,"ACTUAL_CALLER_CAP_AVAILABLE",""),
                fixture(3066,13427,210,peer,"REAL_REQUEST_ADMITTED","TERRAIN",authority,-1,-1,2,3,"ACTUAL_CALLER_CAP_AVAILABLE",""),
                fixture(3576,13441,221,victim,"TICKET_SNAPSHOT","V3",authority,76,-1,-1,-1,"EXISTING_CALLBACK_NO_REAL_REQUEST","READY"),
                fixture(3605,13441,221,victim,"TICKET_REMOVED","V3",authority,76,-1,-1,-1,"ADMITTED_BY_REAL_CALL",""),
                fixture(3606,13441,221,victim,"REAL_REQUEST_ADMITTED","V3",authority,-1,76,3,4,"ACTUAL_CALLER_CAP_AVAILABLE",""),
                fixture(3846,13451,221,victim,"REAL_REQUEST_DENIED","V3",authority,-1,-1,3,3,"PRIORITY_HOLD",""),
                fixture(4090,13461,221,victim,"TICKET_SNAPSHOT","V3",authority,104,-1,-1,-1,"EXISTING_CALLBACK_NO_REAL_REQUEST","READY"),
                fixture(4498,13472,210,peer,"REAL_REQUEST_ADMITTED","TERRAIN",authority,-1,-1,1,2,"ACTUAL_CALLER_CAP_AVAILABLE",""),
                fixture(4725,13476,221,victim,"TICKET_SNAPSHOT","V3",authority,104,-1,-1,-1,"EXISTING_CALLBACK_NO_REAL_REQUEST","READY"),
                fixture(4752,13476,221,victim,"REAL_REQUEST_DENIED","TERRAIN",authority,-1,104,3,3,"PRIORITY_HOLD",""),
                fixture(4762,13476,230,older,"REAL_REQUEST_ADMITTED","V3",authority,-1,96,3,4,"ACTUAL_CALLER_CAP_AVAILABLE",""));
        for (TraceEvent event : actor221) {
            if (falseWitness.observe(parse(fixtureRaw(event))) != null) {
                throw new IllegalStateException("P43_INFRA_INVALID: actor221 replay falsely reports starvation");
            }
        }
        if (falseWitness.realAdmissions() != 5 || falseWitness.realDenials() != 3) {
            throw new IllegalStateException("P43_INFRA_INVALID: actor221 transcript omitted real calls");
        }

        // The older ticket truly remains READY and makes a real request on
        // tick 200, after a younger actor incorrectly consumed the fourth slot.
        // This MUST produce the positive RED; a phantom READY with no real call
        // must NOT produce any RED.
        List<TraceEvent> trueViolation = List.of(
                fixture(1,199,205,UUID.fromString("20520520-1205-4205-8205-205205205205"),"REAL_REQUEST_ADMITTED","V3",authority,-1,-1,0,1,"ACTUAL_CALLER_CAP_AVAILABLE",""),
                fixture(2,199,206,UUID.fromString("20620620-1206-4206-8206-206206206206"),"REAL_REQUEST_ADMITTED","V3",authority,-1,-1,1,2,"ACTUAL_CALLER_CAP_AVAILABLE",""),
                fixture(3,199,207,UUID.fromString("20720720-1207-4207-8207-207207207207"),"REAL_REQUEST_ADMITTED","V3",authority,-1,-1,2,3,"ACTUAL_CALLER_CAP_AVAILABLE",""),
                fixture(4,199,208,UUID.fromString("20820820-1208-4208-8208-208208208208"),"REAL_REQUEST_ADMITTED","V3",authority,-1,-1,3,4,"ACTUAL_CALLER_CAP_AVAILABLE",""),
                fixture(5,199,221,victim,"REAL_REQUEST_DENIED","TERRAIN",authority,-1,-1,4,4,"HARD_CAP",""),
                fixture(6,200,221,victim,"TICKET_SNAPSHOT","TERRAIN",authority,10,-1,-1,-1,"EXISTING_CALLBACK_NO_REAL_REQUEST","READY"),
                fixture(7,200,210,peer,"REAL_REQUEST_ADMITTED","V3",authority,-1,-1,0,1,"ACTUAL_CALLER_CAP_AVAILABLE",""),
                fixture(8,200,211,UUID.fromString("21121121-1211-4211-8211-211211211211"),"REAL_REQUEST_ADMITTED","V3",authority,-1,-1,1,2,"ACTUAL_CALLER_CAP_AVAILABLE",""),
                fixture(9,200,212,UUID.fromString("21221221-1212-4212-8212-212212212212"),"REAL_REQUEST_ADMITTED","V3",authority,-1,-1,2,3,"ACTUAL_CALLER_CAP_AVAILABLE",""),
                fixture(10,200,213,UUID.fromString("21321321-1213-4213-8213-213213213213"),"REAL_REQUEST_ADMITTED","V3",authority,-1,-1,3,4,"ACTUAL_CALLER_CAP_AVAILABLE",""),
                fixture(11,200,221,victim,"REAL_REQUEST_DENIED","TERRAIN",authority,-1,10,4,4,"HARD_CAP",""));
        P43RealRequestFairnessWitness positive = new P43RealRequestFairnessWitness();
        String actualRed = null;
        for (TraceEvent event : trueViolation) {
            String red = positive.observe(parse(fixtureRaw(event)));
            if (red != null) actualRed = red;
        }
        if (actualRed == null || !actualRed.startsWith(RED) || !actualRed.contains("priorTicket=10")) {
            throw new IllegalStateException("P43_INFRA_INVALID: true older-ticket violation was not RED");
        }
        if (positive.realAdmissions() != 8 || positive.realDenials() != 2) {
            throw new IllegalStateException("P43_INFRA_INVALID: positive replay was not real request chronology");
        }
        P43RealRequestFairnessWitness phantom = new P43RealRequestFairnessWitness();
        for (TraceEvent event : trueViolation.subList(0, trueViolation.size() - 1)) {
            if (phantom.observe(parse(fixtureRaw(event))) != null) {
                throw new IllegalStateException("P43_INFRA_INVALID: phantom READY was counted as a real request");
            }
        }
        // The exact original ticket was served: carrying an old READY across
        // ADMITTED_BY_REAL_CALL must never re-create a false-positive RED.
        P43RealRequestFairnessWitness cleared = new P43RealRequestFairnessWitness();
        for (TraceEvent event : List.of(
                fixture(1,200,221,victim,"TICKET_SNAPSHOT","TERRAIN",authority,10,-1,-1,-1,"EXISTING_CALLBACK_NO_REAL_REQUEST","READY"),
                fixture(2,200,221,victim,"TICKET_REMOVED","TERRAIN",authority,10,-1,-1,-1,"ADMITTED_BY_REAL_CALL",""),
                fixture(3,200,221,victim,"REAL_REQUEST_ADMITTED","V3",authority,-1,10,0,1,"ACTUAL_CALLER_CAP_AVAILABLE",""),
                fixture(4,200,213,peer,"REAL_REQUEST_ADMITTED","V3",authority,-1,-1,3,4,"ACTUAL_CALLER_CAP_AVAILABLE",""),
                fixture(5,200,221,victim,"REAL_REQUEST_DENIED","TERRAIN",authority,-1,-1,4,4,"HARD_CAP",""))) {
            if (cleared.observe(parse(fixtureRaw(event))) != null) {
                throw new IllegalStateException("P43_INFRA_INVALID: admitted ticket retained phantom priority");
            }
        }
    }

    private static TraceEvent fixture(long order, long tick, int actorId, UUID uuid,
            String type, String site, String authority, long ticket, long priorTicket,
            int before, int after, String reason, String readiness) {
        String context = "site=" + site + "|taskKind=PURSUIT|taskToken=15a93548-a03b-4615-8119-b382cf8c8c22"
                + "|targetRevision=1|evidenceRevision=0|navigationRevision=0|ownedRequest=-1"
                + "|plannedRouteReserved=false|sourceProbeReserved=false";
        return new TraceEvent(order,tick,actorId,uuid,type,site,authority,context,
                ticket,priorTicket,before,after,reason,readiness);
    }

    private static String fixtureRaw(TraceEvent event) {
        return "order=" + event.order() + " event=" + event.type() + " tick=" + event.tick()
                + " entityId=" + event.actorId() + " uuid=" + event.uuid()
                + " site=" + URLEncoder.encode(event.site(), StandardCharsets.UTF_8)
                + " authority=" + URLEncoder.encode(event.authority(), StandardCharsets.UTF_8)
                + " goalContext=" + URLEncoder.encode(event.context(), StandardCharsets.UTF_8)
                + " ticketSequence=" + event.ticketSequence()
                + " priorTicketSequence=" + event.priorTicketSequence()
                + " usedBefore=" + event.usedBefore() + " usedAfter=" + event.usedAfter()
                + " reason=" + event.reason() + " observedReadiness=" + event.observedReadiness();
    }
}
