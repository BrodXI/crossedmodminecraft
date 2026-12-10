#!/usr/bin/env python3
"""Phase-tagged W11 native search audit; ephemeral patches, not qualification."""
import collections
import csv
import json
import shutil
from pathlib import Path

import run_w11 as w11

GOAL_FIELDS = r'''
    private Path w11CheckedPath;
    private long w11CheckedAt = Long.MIN_VALUE;
    private boolean w11CheckedSafe;
    public String w11ProbeSnapshot(Path path) {
        boolean unfinished = path != null && !path.isFinished();
        boolean safe = path != null && path == this.w11CheckedPath && this.w11CheckedSafe;
        long now = this.mob.getWorld().getTime();
        String safety = !safe ? "unobserved" : this.w11CheckedAt == now ? "current" : "prior";
        int maxY = unfinished ? highestRemainingPathNodeY(path) : Integer.MIN_VALUE;
        BlockPos target = this.objective == null ? null : this.objective.position();
        String shape = !unfinished ? "no_unfinished" : path.reachesTarget() ? "reaching"
                : target != null && maxY < target.getY() ? "lower_partial" : "other_partial";
        boolean owned = path != null && path == this.ownedPath;
        return (this.pendingAction == null ? "none" : this.pendingAction.type().name())
                + "\t" + (this.pendingAction != null && service().isActive())
                + "\t" + shape + "\t" + safety + "\t" + owned
                + "\t" + (path == null ? 0 : System.identityHashCode(path))
                + "\t" + (path == null ? -1 : path.getCurrentNodeIndex())
                + "\t" + (path == null ? -1 : path.getLength())
                + "\t" + maxY
                + "\t" + (path == null || path.getEnd() == null ? "none" : path.getEnd().getBlockPos().toShortString())
                + "\t" + this.lastProbe + "\t" + this.freshProbeCount
                + "\t" + this.mob.getX() + "\t" + this.mob.getY() + "\t" + this.mob.getZ()
                + "\t" + this.mob.isOnGround()
                + "\t" + (target == null ? "none" : target.toShortString());
    }
'''

OBSERVER = r'''
    private static BufferedWriter phaseTrace;
    private static final StackWalker WALKER = StackWalker.getInstance();
    private static long sequence;
    private static final ThreadLocal<RequestSpan> REQUEST = new ThreadLocal<>();

    private static boolean measured(Entity mob) {
        if (!active || frames >= MATCHED_TICKS || !Thread.currentThread().getName().equals("Server thread")) return false;
        int i = slot(mob);
        return i >= 0 && mob.getUuid().equals(ORIGINAL[i]);
    }

    private static void phaseLine(String line) {
        try { phaseTrace.write(line); phaseTrace.newLine(); }
        catch (IOException e) { throw new IllegalStateException("W11 phase trace write failed", e); }
    }
    private static String site() {
        return WALKER.walk(s -> s.filter(f -> f.getClassName().startsWith("com.branrod.crossednomad.")
            && !f.getClassName().endsWith("W11PerfTelemetry")
            && !f.getClassName().endsWith("CrossedNaturalPathProbe")
            && !f.getClassName().contains("W11PhaseNativeMixin"))
            .findFirst().map(f -> f.getClassName() + "." + f.getMethodName()).orElse("vanilla_other"));
    }
    private static String snapshot(Entity mob, net.minecraft.entity.ai.pathing.Path path) {
        return ((NamedCrewCrossedEntity)mob).getTraversalGoal().w11ProbeSnapshot(path);
    }
    public static final class RequestSpan {
        final long id;
        final int frame, actor;
        final long tick, start;
        final String site, snapshot;
        int nativeCalls, astarCalls;
        RequestSpan(Entity mob, net.minecraft.entity.ai.pathing.Path live) {
            id=++sequence; frame=frames; actor=slot(mob); tick=mob.getWorld().getTime();
            site=site(); snapshot=snapshot(mob,live); start=System.nanoTime();
        }
    }
    public static RequestSpan beginRequest(Entity mob, net.minecraft.entity.ai.pathing.Path live) {
        if (!measured(mob)) return null;
        if (REQUEST.get()!=null) throw new IllegalStateException("Unexpected nested fresh navigation request");
        RequestSpan span=new RequestSpan(mob, live);
        REQUEST.set(span);
        return span;
    }
    private static String outcome(net.minecraft.entity.ai.pathing.Path result, boolean returned) {
        return !returned ? "exception" : result==null ? "null" : result.reachesTarget() ? "reaching" : "partial";
    }
    public static void endRequest(RequestSpan span, net.minecraft.entity.ai.pathing.Path result, boolean returned) {
        if (span==null) return;
        REQUEST.remove();
        phaseLine("request\t"+span.id+"\t"+span.frame+"\t"+span.actor+"\t"+span.tick+"\t"+span.site
            +"\t"+(System.nanoTime()-span.start)+"\t"+outcome(result,returned)
            +"\t"+span.nativeCalls+"\t"+span.astarCalls+"\t"+span.snapshot);
    }

    public static final class NativeSpan {
        final long id, request, tick, start;
        final int frame, actor;
        final String site, snapshot;
        int astar;
        NativeSpan(Entity mob) {
            id=++sequence; frame=frames; actor=slot(mob); tick=mob.getWorld().getTime();
            RequestSpan r=REQUEST.get();
            if (r!=null && r.actor!=actor) throw new IllegalStateException("Native actor differs from request actor");
            request=r==null ? 0 : r.id;
            site=r==null ? site() : r.site;
            snapshot=r==null ? snapshot(mob,((NamedCrewCrossedEntity)mob).getNavigation().getCurrentPath()) : r.snapshot;
            if(r!=null) r.nativeCalls++;
            start=System.nanoTime();
        }
    }
    public static NativeSpan beginNative(Entity mob) {
        return measured(mob) ? new NativeSpan(mob) : null;
    }
    public static void astar(NativeSpan span) {
        if(span==null) return;
        span.astar++;
        RequestSpan r=REQUEST.get();
        if(r!=null) r.astarCalls++;
    }
    public static void endNative(NativeSpan span, net.minecraft.entity.ai.pathing.Path result) {
        if(span==null) return;
        phaseLine("native\t"+span.id+"\t"+span.frame+"\t"+span.actor+"\t"+span.tick+"\t"+span.site
            +"\t"+(System.nanoTime()-span.start)+"\t"+outcome(result,true)+"\t"+span.request+"\t"+span.astar
            +"\t"+span.snapshot);
    }
    public static void phase(Entity mob, String phase, int ticks, int required) {
        if(measured(mob)) phaseLine("phase\t"+(++sequence)+"\t"+frames+"\t"+slot(mob)+"\t"+mob.getWorld().getTime()
            +"\t"+phase+"\t"+ticks+"\t"+required);
    }
    public static void reset(Entity mob, String reason, long oldDeadline) {
        if(measured(mob)) phaseLine("reset\t"+(++sequence)+"\t"+frames+"\t"+slot(mob)+"\t"+mob.getWorld().getTime()
            +"\t"+reason+"\t"+oldDeadline+"\t"+snapshot(mob,((NamedCrewCrossedEntity)mob).getNavigation().getCurrentPath()));
    }
    private static void openPhaseTrace() {
        try { phaseTrace=Files.newBufferedWriter(Path.of("w11-probe-phases.tsv"),StandardOpenOption.CREATE_NEW); }
        catch(IOException e) { throw new IllegalStateException("W11 phase trace open failed",e); }
    }
    private static void flushPhaseTrace(boolean close) {
        try { phaseTrace.flush(); if(close) phaseTrace.close(); }
        catch(IOException e) { throw new IllegalStateException("W11 phase trace flush failed",e); }
    }
'''

NATIVE_MIXIN = r'''
package com.branrod.crossednomad.mixin;

import com.branrod.crossednomad.entity.ai.W11PerfTelemetry;
import java.util.Map;
import java.util.Set;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.ai.pathing.PathNodeNavigator;
import net.minecraft.entity.ai.pathing.TargetPathNode;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.profiler.Profiler;
import net.minecraft.world.chunk.ChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PathNodeNavigator.class)
public class W11PhaseNativeMixin {
    @Unique private W11PerfTelemetry.NativeSpan w11PhaseSpan;
    @Inject(method="findPathToAny(Lnet/minecraft/world/chunk/ChunkCache;Lnet/minecraft/entity/mob/MobEntity;Ljava/util/Set;FIF)Lnet/minecraft/entity/ai/pathing/Path;",at=@At("HEAD"),require=1)
    private void w11NativeHead(ChunkCache world,MobEntity mob,Set<BlockPos> positions,float followRange,int distance,float rangeMultiplier,CallbackInfoReturnable<Path> ci) {
        this.w11PhaseSpan=W11PerfTelemetry.beginNative(mob);
    }
    @Inject(method="findPathToAny(Lnet/minecraft/util/profiler/Profiler;Lnet/minecraft/entity/ai/pathing/PathNode;Ljava/util/Map;FIF)Lnet/minecraft/entity/ai/pathing/Path;",at=@At("HEAD"),require=1)
    private void w11AstarHead(Profiler profiler,PathNode start,Map<TargetPathNode,BlockPos> positions,float followRange,int distance,float rangeMultiplier,CallbackInfoReturnable<Path> ci) {
        W11PerfTelemetry.astar(this.w11PhaseSpan);
    }
    @Inject(method="findPathToAny(Lnet/minecraft/world/chunk/ChunkCache;Lnet/minecraft/entity/mob/MobEntity;Ljava/util/Set;FIF)Lnet/minecraft/entity/ai/pathing/Path;",at=@At("RETURN"),require=1)
    private void w11NativeTail(ChunkCache world,MobEntity mob,Set<BlockPos> positions,float followRange,int distance,float rangeMultiplier,CallbackInfoReturnable<Path> ci) {
        W11PerfTelemetry.endNative(this.w11PhaseSpan,ci.getReturnValue());
        this.w11PhaseSpan=null;
    }
}
'''

def patches():
    paths, sites=w11.patches()
    goal=paths[w11.GOAL]
    goal=w11.once(goal,"\tpublic boolean isEscalationConfirmed()",GOAL_FIELDS+"\n\tpublic boolean isEscalationConfirmed()")
    goal=w11.once(goal,"boolean safeLive = isSafe(live);","boolean safeLive = isSafe(live);\n            this.w11CheckedPath=live; this.w11CheckedAt=now; this.w11CheckedSafe=safeLive;")
    goal=w11.once(goal,"if (invalidated) {","if (invalidated) {\n                    W11PerfTelemetry.reset(this.mob, keepBlockedProbeDeadline ? \"drift_retained\" : targetDrift ? (retainPursuitFailureEvidence ? \"same_target_drift\" : \"target_drift_other_authority\") : \"objective_change\", this.nextProbeAt);")
    goal=w11.once(goal,"if (blockedCadenceGeometryChanged(world)) {","if (blockedCadenceGeometryChanged(world)) {\n            W11PerfTelemetry.reset(this.mob, \"cadence_geometry\", this.nextProbeAt);")
    goal=w11.once(goal,"|| position.squaredDistanceTo(this.cadenceProbeTargetPosition) > 16.0D) {","|| position.squaredDistanceTo(this.cadenceProbeTargetPosition) > 16.0D) {\n            W11PerfTelemetry.reset(this.mob, \"cadence_course_or_authority\", this.nextProbeAt);")
    goal=w11.once(goal,"} else if (service().isActive() || atPendingActionSource()) {","} else if (service().isActive() || atPendingActionSource()) {\n                    W11PerfTelemetry.reset(this.mob, \"exact_active_or_source\", this.nextProbeAt);")
    paths[w11.GOAL]=goal

    probe=w11.ROOT/"src/main/java/com/branrod/crossednomad/util/CrossedNaturalPathProbe.java"
    src=probe.read_text(encoding="utf8")
    src=w11.once(src,"import com.branrod.crossednomad.mixin.EntityNavigationAccessor;","import com.branrod.crossednomad.mixin.EntityNavigationAccessor;\nimport com.branrod.crossednomad.entity.ai.W11PerfTelemetry;")
    src=w11.once(src,"\t\ttry {\n\t\t\t// Hiding the active route", "\t\tvar w11Span=W11PerfTelemetry.beginRequest(mob,livePath);\n\t\tPath w11Result=null;\n\t\tboolean w11Returned=false;\n\t\ttry {\n\t\t\t// Hiding the active route")
    src=w11.once(src,"return request.find(navigation);","w11Result=request.find(navigation);\n            w11Returned=true;\n            return w11Result;")
    src=w11.once(src,"accessor.crossedNomad$setNearPathStartPos(liveNearPathStart);","accessor.crossedNomad$setNearPathStartPos(liveNearPathStart);\n            W11PerfTelemetry.endRequest(w11Span,w11Result,w11Returned);")
    paths[probe]=src

    executor=w11.AI/"CrossedTerrainActionExecutor.java"
    src=executor.read_text(encoding="utf8")
    for anchor, tag in [
        ("private void waitForBuildBudget(long now) {","material_wait"),
        ("private void waitForBreakRecovery(long now) {","break_recovery"),
        ("private void steerToActionSourceCenter(TerrainAction action) {","placement_centering"),
        ("case CENTERING -> {","pillar_centering"),
        ("if (!isCenteredForOpenDrop(action)) {","open_drop_centering"),
        ("// Contention never authorizes this exact service to choose another route or","claim_wait"),
        ("holdPositionForTerrainWait();\n\t\tif (this.dynamicObstacleWaitExpiresAt <= 0L) {","obstacle_wait"),
    ]:
        hook='W11PerfTelemetry.phase(this.mob, "'+tag+'", this.actionTicks, this.requiredActionTicks);'
        expected={"open_drop_centering":2,"obstacle_wait":3}.get(tag,1)
        w11.check(src.count(anchor)==expected,"Unexpected phase instrumentation anchor: "+tag)
        if tag in ("claim_wait","obstacle_wait"):
            src=src.replace(anchor,hook+"\n        "+anchor)
        else:
            src=src.replace(anchor,anchor+"\n        "+hook)
    src=w11.once(src,"this.lastTerrainTickAt = now;","this.lastTerrainTickAt = now;\n        W11PerfTelemetry.phase(this.mob, \"service_tick_\"+this.mode.name(), this.actionTicks, this.requiredActionTicks);")
    w11.check(src.count("this.actionTicks++;")==5,"Unexpected exact windup increment sites")
    src=src.replace("this.actionTicks++;","W11PerfTelemetry.phase(this.mob, \"windup_advance\", this.actionTicks, this.requiredActionTicks);\n        this.actionTicks++;")
    src=w11.once(src,"return this.permit == null || !this.permit.getAsBoolean();","boolean denied=this.permit == null || !this.permit.getAsBoolean();\n        W11PerfTelemetry.phase(this.mob, denied ? \"permit_denied\" : \"permit_granted\", this.actionTicks, this.requiredActionTicks);\n        return denied;")
    paths[executor]=src

    obs_path=w11.AI/"W11PerfTelemetry.java"
    obs=paths[obs_path]
    obs=w11.once(obs,"    private W11PerfTelemetry() {}","    private W11PerfTelemetry() {}\n"+OBSERVER)
    obs=w11.once(obs,"        for (Entity e : SEEN) ((NamedCrewCrossedEntity)e).setAiDisabled(false);","        openPhaseTrace();\n        for (Entity e : SEEN) ((NamedCrewCrossedEntity)e).setAiDisabled(false);")
    obs=w11.once(obs,"        startedNanos = 0;","        if(f%20==0) flushPhaseTrace(false);\n        startedNanos = 0;")
    obs=w11.once(obs,'            Path pending = Path.of("w11-closed.ack.tmp");','            flushPhaseTrace(true);\n            Path pending = Path.of("w11-closed.ack.tmp");')
    paths[obs_path]=obs
    mixins=json.loads(paths[w11.MIXINS])
    mixins["mixins"].append("W11PhaseNativeMixin")
    paths[w11.MIXINS]=json.dumps(mixins,indent=2)+"\n"
    paths[w11.ROOT/"src/main/java/com/branrod/crossednomad/mixin/W11PhaseNativeMixin.java"]=NATIVE_MIXIN
    return paths,dict(sites,diagnostic_only=True,probe_scope="actual request.find and PathNodeNavigator entries, private A* entries, exact observed phase and deadline reset; observer TPS not qualification")

FIELDS=("pending","active","shape","safety","owned","path_id","index","length","max_y","end","last_probe","fresh_count","x","y","z","grounded","target")

def analyze(raw, actors):
    calls=[]
    requests={}
    phases=collections.defaultdict(list)
    resets=collections.defaultdict(list)
    for row in csv.reader(raw.open(encoding="utf8"),delimiter="\t"):
        kind=row[0]
        frame,slot,tick=map(int,row[2:5])
        if not (0<=frame<w11.TICKS and 0<=slot<64):
            raise RuntimeError("Out-of-window phase row "+repr(row[:5]))
        key=(frame,slot)
        if kind in ("request","native"):
            w11.check(len(row)==10+len(FIELDS),"Bad search record")
            record=dict(zip(FIELDS,row[10:]),kind=kind,id=int(row[1]),frame=frame,slot=slot,tick=tick,
                site=row[5],ns=int(row[6]),result=row[7],related=int(row[8]),astar=int(row[9]))
            if kind=="request": requests[record["id"]]=record
            else: calls.append(record)
        elif kind=="phase":
            w11.check(len(row)==8,"Bad phase row")
            phases[key].append((row[5],int(row[6]),int(row[7])))
        elif kind=="reset":
            w11.check(len(row)==7+len(FIELDS),"Bad reset row")
            resets[key].append((row[5],int(row[6]),dict(zip(FIELDS,row[7:]))))
        else: raise RuntimeError("Unknown phase record "+kind)
    w11.check(calls and requests,"No actual observed search calls")
    linked=collections.Counter(r["related"] for r in calls if r["related"])
    linked_astar=collections.Counter()
    for r in calls:
        if r["related"]:
            w11.check(r["related"] in requests,"Native call lacks request record")
            linked_astar[r["related"]]+=r["astar"]
    w11.check(all(r["related"]==linked[id] and r["astar"]==linked_astar[id] for id,r in requests.items()),
              "Actual native/A* totals disagree with request links")
    positions={}
    actor_frames=collections.defaultdict(list)
    with actors.open(encoding="utf8") as stream:
        for row in csv.DictReader(stream):
            slot=int(row["slot"])
            actor_frames[slot].append(tuple(float(row[k]) for k in ("x","y","z")))
    w11.check(len(actor_frames)==64 and all(len(v)>=w11.TICKS for v in actor_frames.values()),"Incomplete original actor positions")
    for slot,frames in actor_frames.items():
        for i,xyz in enumerate(frames[:w11.TICKS]):
            positions[i,slot]=xyz

    def category(r):
        key=r["frame"],r["slot"]
        # Same-frame observed executor branches, not inferred material availability.
        events=phases[key]
        labels={e[0] for e in events}
        if r["pending"]!="none":
            for phase in ("material_wait","break_recovery","claim_wait","obstacle_wait","placement_centering","pillar_centering","open_drop_centering"):
                if phase in labels: return phase
            if "windup_advance" in labels:
                return "windup_commit_ready" if any(a>=b-1 and b>0 for label,a,b in events if label=="windup_advance") else "windup"
            if "permit_granted" in labels: return "permit_granted_no_windup"
            if "permit_denied" in labels: return "permit_denied"
            if any(label.startswith("service_tick_") for label in labels): return "exact_service_other"
            return "exact_active_not_ticked" if r["active"]=="true" else "pending_approach_or_source"
        if r["shape"]=="lower_partial" and r["safety"]=="current":
            return "unfinished_safe_lower_partial"
        if any(snap["shape"]=="lower_partial" and snap["safety"] in ("current","prior") for _,_,snap in resets[key]):
            return "lower_partial_before_reset_prior_or_current_safety"
        if r["shape"]=="lower_partial": return "unfinished_lower_partial_unverified"
        if r["shape"]=="no_unfinished" and r["grounded"]=="true" and r["last_probe"]=="FAILED" and r["frame"]>=1:
            previous=positions[r["frame"]-1,r["slot"]]
            actual=tuple(float(r[k]) for k in ("x","y","z"))
            if sum((a-b)**2 for a,b in zip(actual,previous))<=0.01: return "stationary_blocked_previous_failed"
        return r["shape"]

    groups=collections.defaultdict(lambda: {"calls":0,"astar":0,"nanos":0,"short_gap":0})
    last={}
    for r in sorted(calls,key=lambda r:r["id"]):
        cat=category(r)
        site=r["site"].split(".")[-1]
        for name in (cat,"site:"+site):
            g=groups[name];g["calls"]+=1;g["astar"]+=r["astar"];g["nanos"]+=r["ns"]
            previous=last.get(r["slot"])
            if previous is not None and 0<r["tick"]-previous<10:g["short_gap"]+=1
        last[r["slot"]]=r["tick"]
    reset_counts=collections.Counter(reason for (frame,slot),rows in resets.items() for reason,deadline,snap in rows)
    # Use only calls in the same frame for reset correlation; the raw reset rows also retain exact tick/deadline.
    same_frame_reset_calls=collections.Counter()
    for r in calls:
        for reason,deadline,_ in resets[r["frame"],r["slot"]]:
            if deadline>r["tick"] and reason!="drift_retained":same_frame_reset_calls[reason]+=1
    return {"diagnostic_only":True,"frames":w11.TICKS,"native_calls":len(calls),"astar_entries":sum(r["astar"] for r in calls),
        "fresh_requests":len(requests),"fresh_requests_without_native":sum(r["related"]==0 for r in requests.values()),
        "native_without_fresh_request":sum(r["related"]==0 for r in calls),
        "phase_and_site":dict(groups),"reset_events":dict(reset_counts),"native_calls_same_frame_future_deadline_reset":dict(same_frame_reset_calls),
        "classification":"pending at call plus actual same-frame executor events; prior safety after reset explicitly separate; stationary means previous FAILED and <=0.1 block displacement since prior tail, not a fresh failure certificate"}

def summarize(runtime,fixture_dir):
    metrics=w11.summarize(runtime,fixture_dir)
    raw=runtime/"w11-probe-phases.tsv"
    shutil.copy2(raw,w11.EVIDENCE/raw.name)
    result=analyze(raw,runtime/"w11-actors.csv")
    result["raw_sha256"]=w11.cloud.sha(raw.read_bytes())
    (w11.EVIDENCE/"w11-probe-phase-summary.json").write_text(json.dumps(result,indent=2)+"\n",encoding="utf8")
    print("W11_PROBE_PHASE_SUMMARY",json.dumps(result,sort_keys=True),flush=True)
    metrics["diagnostic_only"]=True
    metrics["phase_summary"]=result
    return metrics

if __name__=="__main__":
    import sys
    if "--verify-only" in sys.argv:
        _,sites=patches()
        print("W11_PROBE_PHASE_ANCHORS",json.dumps(sites),flush=True)
    else:
        w11.run(observer_patches=patches,summarizer=summarize,source_verifier=w11.verify_checked_out_source)
