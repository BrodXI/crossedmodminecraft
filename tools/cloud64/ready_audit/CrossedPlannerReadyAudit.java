package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import net.minecraft.entity.Entity;
import java.util.*;

/** Staged campaign only. All observations come from existing callers/census/tick frames. */
public final class CrossedPlannerReadyAudit {
    public static final boolean ENABLED = Boolean.getBoolean("crossed_nomad.ready_audit");
    private static final long MAX_EVENTS = 100_000;
    private static final int N = 64, FRAMES = 480;
    private static final UUID[] original = new UUID[N];
    private static final Map<UUID,Integer> slots = new HashMap<>();
    private static final Map<UUID,Integer> entityIds = new HashMap<>();
    private static long order;
    private static boolean active, started, invalid, window, sealed;
    private static int frames;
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

    static synchronized boolean capturing() { return ENABLED && active && !invalid; }

    // The original telemetry already reads these same tags from actual Goal callers.
    // Do not search the world, invoke readiness, or make a path/probe request.
    static synchronized void acceptCaller(Entity actor) {
        if (!ENABLED || sealed || invalid) return;
        if (!active) { invalidate("CALL_BEFORE_START"); return; }
        if (!(actor instanceof NamedCrewCrossedEntity)) { invalidate("FOREIGN_ACTUAL_CALL"); return; }
        int slot = -1;
        for (String tag : actor.getCommandTags()) {
            if (!tag.matches("V7M(?:[0-9]|[1-5][0-9]|6[0-3])")) continue;
            if (slot >= 0) { invalidate("MULTIPLE_ORIGINAL_SLOTS"); return; }
            slot = Integer.parseInt(tag.substring(3));
        }
        if (slot < 0) { invalidate("FOREIGN_ACTUAL_CALL"); return; }
        UUID uuid = actor.getUuid();
        if (!bind(slot, uuid)) return;
        Integer previous = entityIds.putIfAbsent(uuid, actor.getId());
        if (previous != null && previous != actor.getId()) invalidate("ENTITY_ID_CHANGED");
    }

    private static boolean bind(int slot, UUID uuid) {
        if (uuid == null || original[slot] != null && !original[slot].equals(uuid)) {
            invalidate("ORIGINAL_SLOT_CHANGED"); return false;
        }
        Integer prior = slots.putIfAbsent(uuid, slot);
        if (prior != null && prior != slot) { invalidate("DUPLICATE_ORIGINAL_UUID"); return false; }
        original[slot] = uuid;
        return true;
    }

    // Called immediately after the existing W11/terrace original actor census.
    public static synchronized void beginWindow(UUID[] census) {
        if (!ENABLED || invalid) return;
        if (!active || window || census.length != N) { invalidate("WINDOW_START"); return; }
        for (int i=0; i<N; i++) if (!bind(i,census[i])) return;
        if (slots.size()!=N) { invalidate("INCOMPLETE_CENSUS"); return; }
        window=true;
        StringJoiner joined = new StringJoiner(",");
        for (UUID uuid : original) joined.add(uuid.toString());
        CrossedNomad.LOGGER.info("P43_READY_SCOPE kind=WINDOW afterOrder={} uuids={}", order, joined);
    }

    // Exactly the first 480 completed original observer frames, no new clock read.
    public static synchronized void frame(int index, long tick) {
        if (!ENABLED || invalid || sealed) return;
        if (!active || !window || index!=frames || frames>=FRAMES) { invalidate("FRAME_ORDER"); return; }
        CrossedNomad.LOGGER.info("P43_READY_SCOPE kind=FRAME index={} tick={} afterOrder={}", index,tick,order);
        if (++frames==FRAMES) {
            CrossedNomad.LOGGER.info("P43_READY_TRACE kind=END source={} events={}", source,order);
            active=false;
            sealed=true;
        }
    }

    static synchronized void record(String kind, String row) {
        if (!capturing()) return;
        if (order >= MAX_EVENTS) { invalidate("EVENT_CAP"); return; }
        if (row.startsWith("event=TRACE_CAP_REACHED")) { invalidate("SCHEDULER_TRACE_CAP"); return; }
        try {
            UUID uuid=null;
            Integer id=null;
            for (String field:row.split(" ")) {
                if (field.startsWith("uuid=")) uuid=UUID.fromString(field.substring(5));
                else if (field.startsWith("entityId=")) id=Integer.valueOf(field.substring(9));
            }
            if (uuid==null || id==null || !slots.containsKey(uuid) || !id.equals(entityIds.get(uuid))) {
                invalidate("UNBOUND_TRACE_IDENTITY"); return;
            }
        } catch (IllegalArgumentException error) { invalidate("MALFORMED_TRACE_IDENTITY"); return; }
        CrossedNomad.LOGGER.info("P43_READY_TRACE kind={} auditOrder={} {}", kind, ++order, row);
    }

    static synchronized void budgetCleared() {
        if (active) invalidate("BUDGET_RESET");
    }

    public static synchronized void end() {
        if (!ENABLED || invalid) return;
        if (!sealed) invalidate("UNSEALED_WINDOW_AT_SHUTDOWN");
    }

    private static void invalidate(String reason) {
        if (invalid) return;
        invalid=true;
        active=false;
        CrossedNomad.LOGGER.info("P43_READY_TRACE kind=INVALID reason={}", reason);
    }
}
