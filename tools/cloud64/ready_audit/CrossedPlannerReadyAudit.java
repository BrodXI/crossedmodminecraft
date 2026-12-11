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

    private static final Map<UUID,Integer> callerSlots = new HashMap<>();
    private static final Map<Integer,UUID> idOwners = new HashMap<>();
    private static long callOrder;
    private static boolean firstForeign;

    // Actual caller entry only; never called by eligibility or snapshot observers.
    // Keep all actors in the shared scheduler trace, including untagged callers.
    static synchronized void acceptCaller(Entity actor, long tick, String site) {
        if (!ENABLED || sealed || invalid) return;
        if (!active) { invalidate("CALL_BEFORE_START"); return; }
        UUID uuid=actor.getUuid();
        int id=actor.getId(), slot=-1, count=0;
        List<String> tags=new ArrayList<>(actor.getCommandTags());
        Collections.sort(tags);
        for (String tag:tags) {
            if (!tag.matches("V7M(?:[0-9]|[1-5][0-9]|6[0-3])")) continue;
            count++; slot=Integer.parseInt(tag.substring(3));
        }
        boolean named=actor instanceof NamedCrewCrossedEntity;
        String provenance=site.equals("SHARED_PROBE_BUDGET")?"ACTUAL_PROBE_ENTRY":"ACTUAL_PLANNER_ENTRY";
        String encodedTags=encode(String.join("\u001f",tags));
        boolean truncated=encodedTags.length()>2048;
        if (truncated) encodedTags=encodedTags.substring(0,2048);
        String identity=" tick="+tick+" entityId="+id+" uuid="+uuid+" site="+site
                +" provenance="+provenance+" type="+encode(actor.getType().toString())
                +" javaClass="+encode(actor.getClass().getName())+" named="+named
                +" slot="+slot+" slotCount="+count+" tagCount="+tags.size()
                +" tagsTruncated="+truncated+" tags="+(encodedTags.isEmpty()?"-":encodedTags);
        if (callOrder>=MAX_EVENTS) { invalidate("CALLER_EVENT_CAP"); return; }
        CrossedNomad.LOGGER.info("P43_READY_CALL kind=ACTUAL callOrder={} afterOrder={}{}", ++callOrder,order,identity);
        if (count>1 || count==1 && !named) {
            CrossedNomad.LOGGER.info("P43_READY_SCOPE kind=INVALID_CALLER{}",identity);
            invalidate("AMBIGUOUS_ORIGINAL_CALLER"); return;
        }
        if (slot<0 && !firstForeign) {
            firstForeign=true;
            CrossedNomad.LOGGER.info("P43_READY_SCOPE kind=FIRST_FOREIGN callOrder={} afterOrder={}{}",callOrder,order,identity);
        }
        Integer priorSlot=callerSlots.putIfAbsent(uuid,slot);
        Integer priorId=entityIds.putIfAbsent(uuid,id);
        UUID priorOwner=idOwners.putIfAbsent(id,uuid);
        if (priorSlot!=null && priorSlot!=slot || priorId!=null && priorId!=id
                || priorOwner!=null && !priorOwner.equals(uuid)) {
            CrossedNomad.LOGGER.info("P43_READY_SCOPE kind=INVALID_CALLER{}",identity);
            invalidate("CALLER_IDENTITY_CHANGED"); return;
        }
        if (slot>=0) bind(slot,uuid);
    }

    private static String encode(String value) {
        return java.net.URLEncoder.encode(value,java.nio.charset.StandardCharsets.UTF_8);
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
        for (int i=0; i<N; i++) {
            Integer seen=callerSlots.get(census[i]);
            if (seen!=null && seen!=i) { invalidate("CENSUS_CALLER_SLOT_MISMATCH"); return; }
            if (!bind(i,census[i])) return;
        }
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
            if (uuid==null || id==null || !callerSlots.containsKey(uuid) || !id.equals(entityIds.get(uuid))) {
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
