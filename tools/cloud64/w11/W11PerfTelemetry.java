package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.sun.management.ThreadMXBean;
import java.io.BufferedWriter;
import java.io.IOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.entity.Entity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.GameMode;

/** Campaign-only, identical observer for both arms. Never ship in a mod. */
public final class W11PerfTelemetry {
    private static final int N = 64, MAX = 2048, MATCHED_TICKS = 480;
    private static final String TAG = "crossed_w11_perf_active";
    private static final Map<String, Integer> SLOTS = new HashMap<>();
    static { for (int i = 0; i < N; i++) SLOTS.put("V7M" + i, i); }
    private static final boolean ENABLED = Boolean.getBoolean("crossed_nomad.w11_perf");
    private static final ThreadMXBean ALLOC = ManagementFactory.getThreadMXBean() instanceof ThreadMXBean bean ? bean : null;
    private static final java.util.List<GarbageCollectorMXBean> GC = ManagementFactory.getGarbageCollectorMXBeans();
    private static final UUID[] ORIGINAL = new UUID[N];
    private static final Map<UUID, Integer> UUID_SLOTS = new HashMap<>();
    private static final Entity[] SEEN = new Entity[N];
    private static final double[] INITIAL_X = new double[N], INITIAL_Y = new double[N], INITIAL_Z = new double[N];
    private static final long[] DENIED_SINCE = new long[N];
    private static final int[] REQUESTS = new int[N], ADMITTED = new int[N], DENIED = new int[N], PROBES = new int[N], PROBE_UNITS = new int[N];
    private static final int[] MAX_WAIT = new int[N], LAST_WAIT = new int[N];
    private static final int[] REAL_TICKET_MAX = new int[N], REAL_TICKET_ADMIT_MAX = new int[N];
    private static final long[] TICK = new long[MAX], NS = new long[MAX], WALL = new long[MAX], EPOCH_MS = new long[MAX], HEAP = new long[MAX], ALLOC_BYTES = new long[MAX], GC_COUNT = new long[MAX], GC_MS = new long[MAX];
    private static final int[] COUNT = new int[MAX], BAD = new int[MAX], PLANS = new int[MAX], PROBE_TOTAL = new int[MAX], PLAN_CALLS = new int[MAX], PROBE_CALLS = new int[MAX], TICKET_COUNT = new int[MAX], TICKET_MAX_AGE = new int[MAX], TICKET_ADMIT_MAX_AGE = new int[MAX];
    private static final double[][] DIST = new double[MAX][N], X = new double[MAX][N], Y = new double[MAX][N], Z = new double[MAX][N];
    private static final boolean[][] GROUND = new boolean[MAX][N];
    private static final double[] PX = new double[MAX], PY = new double[MAX], PZ = new double[MAX];
    private static final boolean[] PG = new boolean[MAX], SURVIVAL = new boolean[MAX];
    private static final int[] REVERSALS = new int[MAX];
    // One admitted main-probe context per original actor per measured frame.
    // All buffers are bounded and diagnostics are never used for gameplay.
    private static final int[][] WAIT_DECISION = new int[MAX][N], WAIT_REASON = new int[MAX][N],
            WAIT_ARM = new int[MAX][N], WAIT_GATE = new int[MAX][N];
    private static final boolean[][] MAIN_PRESENT = new boolean[MAX][N];
    private static final long[][] MAIN_NOW = new long[MAX][N], MAIN_PREVIOUS = new long[MAX][N], MAIN_DEADLINE = new long[MAX][N];
    private static final int[][] MAIN_FLAGS = new int[MAX][N], MAIN_REMAIN = new int[MAX][N], MAIN_ACTION = new int[MAX][N], MAIN_LAST = new int[MAX][N];
    private static int frames, planCalls, planAdmits, probeCalls, probeUnits, ticketCount, ticketMaxAge, ticketAdmitMaxAge;
    private static long startedNanos, allocatedStart, firstNanos;
    private static boolean active, finished, forward = true;
    private static int reversals;
    private static UUID runnerUuid;
    private W11PerfTelemetry() {}

    private static long allocated() {
        if (ALLOC == null || !ALLOC.isThreadAllocatedMemorySupported() || !ALLOC.isThreadAllocatedMemoryEnabled()) return -1;
        return ALLOC.getThreadAllocatedBytes(Thread.currentThread().threadId());
    }
    private static int slot(Entity actor) {
        if (!(actor instanceof NamedCrewCrossedEntity)) return -1;
        for (String tag : actor.getCommandTags()) {
            Integer index = SLOTS.get(tag);
            if (index != null) return index;
        }
        return -1;
    }
    private static void carpet(MinecraftServer server, String command) {
        server.getCommandManager().executeWithPrefix(server.getCommandSource().withSilent(), command);
    }
    private static void releaseOriginalActors(MinecraftServer server, ServerPlayerEntity p) {
        // The setup fixture summons with NoAI only while taking the original UUID
        // census. Release the original 64 simultaneously before the first chase tick.
        if (Math.abs(p.getX()-30.5)>0.3 || Math.abs(p.getY()-84)>0.2 || Math.abs(p.getZ()-0.5)>0.3
                || p.interactionManager.getGameMode()!=GameMode.SURVIVAL)
            throw new IllegalStateException("W11 runner setup pose or Survival mode differs: "
                    + p.getPos() + " mode=" + p.interactionManager.getGameMode());
        for (Entity e : server.getOverworld().iterateEntities()) {
            int i = slot(e);
            if (i < 0) continue;
            if (SEEN[i] != null) throw new IllegalStateException("Duplicate initial W11 slot " + i);
            SEEN[i] = e;
        }
        for (int i=0; i<N; i++) {
            if (!(SEEN[i] instanceof NamedCrewCrossedEntity e) || !e.isAlive() || !e.isAiDisabled())
                throw new IllegalStateException("Missing original frozen W11 actor " + i);
            INITIAL_X[i]=e.getX(); INITIAL_Y[i]=e.getY(); INITIAL_Z[i]=e.getZ();
            if (Math.abs(INITIAL_X[i]-(0.5+(i%8)*1.1))>0.25 || Math.abs(INITIAL_Y[i]-77)>0.2
                    || Math.abs(INITIAL_Z[i]-(-4.5+(i/8)*1.1))>0.25)
                throw new IllegalStateException("W11 initial spawn displaced " + i);
            ORIGINAL[i]=e.getUuid();
            if (UUID_SLOTS.put(ORIGINAL[i],i)!=null) throw new IllegalStateException("Duplicate initial UUID");
        }
        for (Entity e : SEEN) ((NamedCrewCrossedEntity)e).setAiDisabled(false);
    }
    public static void head(MinecraftServer server) {
        if (!ENABLED || finished) return;
        ServerPlayerEntity p = server.getPlayerManager().getPlayer("V7P0");
        if (p == null || !p.getCommandTags().contains(TAG)) {
            if (active) { dump(); active = false; finished = true; }
            return;
        }
        if (!active) {
            java.util.Arrays.fill(DENIED_SINCE, -1);
            java.util.Arrays.fill(REAL_TICKET_MAX, -1);
            java.util.Arrays.fill(REAL_TICKET_ADMIT_MAX, -1);
            if (ALLOC != null && ALLOC.isThreadAllocatedMemorySupported() && !ALLOC.isThreadAllocatedMemoryEnabled()) ALLOC.setThreadAllocatedMemoryEnabled(true);
            releaseOriginalActors(server,p);
            runnerUuid = p.getUuid();
            firstNanos = System.nanoTime();
            active = true;
        }
        planCalls = planAdmits = probeCalls = probeUnits = ticketCount = 0;
        ticketMaxAge = ticketAdmitMaxAge = -1;
        allocatedStart = allocated();
        startedNanos = System.nanoTime();
        // Same real Carpet player movement in both arms. Run at the exact server
        // tick boundary, not a RCON sample whose timing varies with TPS.
        if (frames == 0) { carpet(server,"player V7P0 sprint"); carpet(server,"player V7P0 move forward"); }
        if (forward && p.getX() >= 95.0) { carpet(server,"player V7P0 move backward"); forward=false; reversals++; }
        else if (!forward && p.getX() <= 48.0) { carpet(server,"player V7P0 move forward"); forward=true; reversals++; }
    }
    // Return value is deliberately untouched. These hooks observe actual Goal calls.
    public static boolean plan(Entity actor, long tick, boolean admitted) {
        if (!active) return admitted;
        int i = slot(actor);
        planCalls++;
        if (admitted) planAdmits++;
        if (i < 0 || frames >= MATCHED_TICKS) return admitted;
        REQUESTS[i]++;
        if (admitted) {
            ADMITTED[i]++;
            if (DENIED_SINCE[i] >= 0) {
                LAST_WAIT[i] = (int)(tick - DENIED_SINCE[i]);
                MAX_WAIT[i] = Math.max(MAX_WAIT[i], LAST_WAIT[i]);
            }
            DENIED_SINCE[i] = -1;
        } else {
            DENIED[i]++;
            if (DENIED_SINCE[i] < 0) DENIED_SINCE[i] = tick;
        }
        return admitted;
    }
    public static boolean probe(Entity actor, int cost, boolean admitted) {
        if (!active) return admitted;
        int i = slot(actor);
        probeCalls++;
        if (admitted) probeUnits += cost;
        if (i >= 0 && frames < MATCHED_TICKS) { PROBES[i]++; if (admitted) PROBE_UNITS[i] += cost; }
        return admitted;
    }
    public static void waitDecision(Entity actor, int decision, int reason) {
        if (!active || frames >= MATCHED_TICKS) return;
        int i = slot(actor); if (i < 0) return;
        WAIT_DECISION[frames][i] = decision; WAIT_REASON[frames][i] = reason;
    }
    public static void waitArm(Entity actor, int result) {
        if (!active || frames >= MATCHED_TICKS) return;
        int i = slot(actor); if (i < 0) return;
        WAIT_ARM[frames][i] = result;
    }
    public static void waitGate(Entity actor, boolean baselineReset, boolean deadlineBlocked,
                                boolean denied, boolean priorFuture) {
        if (!active || frames >= MATCHED_TICKS) return;
        int i = slot(actor); if (i < 0) return;
        WAIT_GATE[frames][i] = 1 | (baselineReset ? 2 : 0) | (deadlineBlocked ? 4 : 0)
                | (denied ? 8 : 0) | (priorFuture ? 16 : 0);
    }
    public static void mainProbe(Entity actor, long now, long previous, long deadline, int flags,
                                 int remaining, int action, int last) {
        if (!active || frames >= MATCHED_TICKS) return;
        int i = slot(actor);
        if (i < 0) return;
        if (MAIN_PRESENT[frames][i]) throw new IllegalStateException("Duplicate main probe context " + frames + ":" + i);
        MAIN_PRESENT[frames][i] = true;
        MAIN_NOW[frames][i] = now;
        MAIN_PREVIOUS[frames][i] = previous;
        MAIN_DEADLINE[frames][i] = deadline;
        MAIN_FLAGS[frames][i] = flags;
        MAIN_REMAIN[frames][i] = remaining;
        MAIN_ACTION[frames][i] = action;
        MAIN_LAST[frames][i] = last;
    }
    // Actual fair scheduler ticket creation age, separate from denial episodes.
    public static void ticket(UUID uuid, long age, boolean admitted) {
        if (!active) return;
        if (admitted) ticketAdmitMaxAge = Math.max(ticketAdmitMaxAge, (int)age);
        else { ticketCount++; ticketMaxAge = Math.max(ticketMaxAge, (int)age); }
        Integer i=UUID_SLOTS.get(uuid);
        if (i!=null && frames<MATCHED_TICKS) {
            if (admitted) REAL_TICKET_ADMIT_MAX[i]=Math.max(REAL_TICKET_ADMIT_MAX[i],(int)age);
            else REAL_TICKET_MAX[i]=Math.max(REAL_TICKET_MAX[i],(int)age);
        }
    }
    public static void tail(MinecraftServer server) {
        if (!active || finished || startedNanos == 0) return;
        long ended = System.nanoTime(), allocEnd = allocated();
        if (frames == MAX) throw new IllegalStateException("W11 telemetry capacity exceeded");
        int f = frames++;
        ServerWorld world = server.getOverworld();
        TICK[f] = world.getTime(); NS[f] = ended - startedNanos; WALL[f] = ended - firstNanos; EPOCH_MS[f] = System.currentTimeMillis();
        ALLOC_BYTES[f] = allocatedStart < 0 || allocEnd < 0 ? -1 : allocEnd - allocatedStart;
        HEAP[f] = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
        long count = 0, millis = 0;
        for (GarbageCollectorMXBean g : GC) { if (g.getCollectionCount() >= 0) count += g.getCollectionCount(); if (g.getCollectionTime() >= 0) millis += g.getCollectionTime(); }
        GC_COUNT[f] = count; GC_MS[f] = millis;
        PLANS[f] = planAdmits; PROBE_TOTAL[f] = probeUnits; PLAN_CALLS[f] = planCalls; PROBE_CALLS[f] = probeCalls;
        TICKET_COUNT[f] = ticketCount; TICKET_MAX_AGE[f] = ticketMaxAge; TICKET_ADMIT_MAX_AGE[f] = ticketAdmitMaxAge;
        ServerPlayerEntity p = server.getPlayerManager().getPlayer("V7P0");
        if (p == null || !p.getUuid().equals(runnerUuid)) { BAD[f]++; return; }
        PX[f] = p.getX(); PY[f] = p.getY(); PZ[f] = p.getZ(); PG[f] = p.isOnGround();
        SURVIVAL[f] = p.interactionManager.getGameMode() == GameMode.SURVIVAL;
        REVERSALS[f] = reversals;
        java.util.Arrays.fill(SEEN, null);
        for (Entity e : world.iterateEntities()) {
            int i = slot(e);
            if (i < 0) continue;
            if (SEEN[i] != null) { BAD[f]++; continue; }
            SEEN[i] = e;
        }
        for (int i = 0; i < N; i++) {
            Entity e = SEEN[i];
            if (!(e instanceof NamedCrewCrossedEntity named) || !e.isAlive() || e.isRemoved() || named.isAiDisabled()) { BAD[f]++; continue; }
            if (!e.getUuid().equals(ORIGINAL[i])) { BAD[f]++; continue; }
            COUNT[f]++;
            X[f][i] = e.getX(); Y[f][i] = e.getY(); Z[f][i] = e.getZ(); GROUND[f][i] = e.isOnGround();
            double dx = X[f][i] - PX[f], dy = Y[f][i] - PY[f], dz = Z[f][i] - PZ[f];
            DIST[f][i] = Math.sqrt(dx*dx + dy*dy + dz*dz);
        }
        startedNanos = 0;
    }
    public static void dump() {
        if (!active || frames == 0) return;
        // Fresh result only. The runner moves these files out before another trial.
        try (BufferedWriter out = Files.newBufferedWriter(Path.of("w11-ticks.csv"), StandardOpenOption.CREATE_NEW);
             BufferedWriter actors = Files.newBufferedWriter(Path.of("w11-actors.csv"), StandardOpenOption.CREATE_NEW);
             BufferedWriter identities = Files.newBufferedWriter(Path.of("w11-identity.csv"), StandardOpenOption.CREATE_NEW)) {
            out.write("tick,work_ns,elapsed_ns,epoch_ms,heap_used,server_thread_alloc_bytes,gc_count,gc_ms,player_x,player_y,player_z,player_ground,survival,runner_reversals,named_count,bad_identity,planner_calls,planner_admits,probe_calls,probe_units,ticket_count,ticket_max_age,ticket_admit_max_age\n");
            actors.write("tick,slot,x,y,z,ground,dist\n");
            identities.write("slot,uuid,initial_x,initial_y,initial_z,requests,admitted,denied,probe_calls,probe_units,max_denial_to_admission_ticks,last_denial_to_admission_ticks,unresolved_denied_since,max_actual_ticket_inspected_age,max_actual_ticket_admitted_age\n");
            for (int i = 0; i < N; i++) identities.write(i+","+ORIGINAL[i]+","+INITIAL_X[i]+","+INITIAL_Y[i]+","+INITIAL_Z[i]+","+REQUESTS[i]+","+ADMITTED[i]+","+DENIED[i]+","+PROBES[i]+","+PROBE_UNITS[i]+","+MAX_WAIT[i]+","+LAST_WAIT[i]+","+DENIED_SINCE[i]+","+REAL_TICKET_MAX[i]+","+REAL_TICKET_ADMIT_MAX[i]+"\n");
            for (int f = 0; f < frames; f++) {
                out.write(TICK[f]+","+NS[f]+","+WALL[f]+","+EPOCH_MS[f]+","+HEAP[f]+","+ALLOC_BYTES[f]+","+GC_COUNT[f]+","+GC_MS[f]+","+PX[f]+","+PY[f]+","+PZ[f]+","+PG[f]+","+SURVIVAL[f]+","+REVERSALS[f]+","+COUNT[f]+","+BAD[f]+","+PLAN_CALLS[f]+","+PLANS[f]+","+PROBE_CALLS[f]+","+PROBE_TOTAL[f]+","+TICKET_COUNT[f]+","+TICKET_MAX_AGE[f]+","+TICKET_ADMIT_MAX_AGE[f]+"\n");
                for (int i = 0; i < N; i++) actors.write(TICK[f]+","+i+","+X[f][i]+","+Y[f][i]+","+Z[f][i]+","+GROUND[f][i]+","+DIST[f][i]+"\n");
            }
        } catch (IOException ex) { throw new IllegalStateException("W11 telemetry write failed", ex); }
        try (BufferedWriter out = Files.newBufferedWriter(Path.of("w11-main-probes.csv"), StandardOpenOption.CREATE_NEW)) {
            out.write("frame,slot,now,prior_fresh,prior_deadline,flags,remaining,action,last_probe\n");
            for (int f=0; f<Math.min(frames,MATCHED_TICKS); f++) {
                for (int i=0; i<N; i++) if (MAIN_PRESENT[f][i]) {
                    out.write(f+","+i+","+MAIN_NOW[f][i]+","+MAIN_PREVIOUS[f][i]+","+MAIN_DEADLINE[f][i]+","+MAIN_FLAGS[f][i]+","+MAIN_REMAIN[f][i]+","+MAIN_ACTION[f][i]+","+MAIN_LAST[f][i]+"\n");
                }
            }
        } catch (IOException ex) { throw new IllegalStateException("W11 main-probe diagnostic write failed", ex); }
        try (BufferedWriter out = Files.newBufferedWriter(Path.of("w11-shared-wait.csv"), StandardOpenOption.CREATE_NEW)) {
            out.write("frame,slot,decision,reason,arm,gate\n");
            for (int f=0; f<Math.min(frames,MATCHED_TICKS); f++) {
                for (int i=0; i<N; i++) if (WAIT_DECISION[f][i] != 0 || WAIT_ARM[f][i] != 0 || WAIT_GATE[f][i] != 0) {
                    out.write(f+","+i+","+WAIT_DECISION[f][i]+","+WAIT_REASON[f][i]+","+WAIT_ARM[f][i]+","+WAIT_GATE[f][i]+"\n");
                }
            }
        } catch (IOException ex) { throw new IllegalStateException("W11 shared-wait diagnostic write failed", ex); }
        // Publish only AFTER all three try-with-resources writers have closed.
        // The fixture must observe this exact completion record before stop.
        try {
            Path pending = Path.of("w11-closed.ack.tmp");
            Path ack = Path.of("w11-closed.ack");
            if (Files.exists(ack)) throw new IOException("Existing W11 close acknowledgment");
            String record = frames + "," + Files.size(Path.of("w11-ticks.csv"))
                    + "," + Files.size(Path.of("w11-actors.csv"))
                    + "," + Files.size(Path.of("w11-identity.csv")) + "\n";
            Files.writeString(pending, record, StandardOpenOption.CREATE_NEW);
            Files.move(pending, ack, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            System.out.println("W11_OBSERVER_CLOSED " + record.strip());
        } catch (IOException ex) { throw new IllegalStateException("W11 close acknowledgment failed", ex); }
    }
}
