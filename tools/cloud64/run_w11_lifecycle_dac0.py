#!/usr/bin/env python3
"""DAC0-only W11 lifecycle diagnostics; no runtime policy changes, no matched timing claim."""
import csv
import json
from pathlib import Path
import shutil
import subprocess
import sys
import run_w11 as w

BASE = "dac0a355e1128323507b886e3915e614bbe4b547"
SOURCE_TREES = {
    "src":"86ecce639f12fc53c3b0ddf91990b1728cf478ee",
    "build.gradle":"c41741151989ef572ff602e2d72e67a1f5c92ce4",
    "settings.gradle":"90780887c8e735098d33b1eb1481038a28c5890c",
    "gradle.properties":"fb8629ae74ea25389894c2e56c76ee399fab62d0",
    "gradle":"d3f1a91173103c4364d6f9a706279624d12926ed",
    "gradlew":"b9bb139f790567973216cd313e69ae65789c3754",
    "tools/cloud64/run_w11.py":"375a1e6a4fe9678aff8b99880a9967f53ebd480b",
}

def verify():
    receipt = w.verify_checked_out_source()
    for path, expected in SOURCE_TREES.items():
        actual = subprocess.check_output(["git","rev-parse","HEAD:"+path],cwd=w.ROOT,text=True).strip()
        w.check(actual == expected,"Diagnostic base mismatch "+path)
    w.verify_assets()
    return dict(receipt, diagnostic_base=BASE, locked_trees=SOURCE_TREES,
                diagnostic_only=True, matched_performance_eligible=False)

GOAL = r'''
    // Observer-only accessor, staged into the isolated cloud build.
    public String w11LifecycleState() {
        var path = this.mob.getNavigation().getCurrentPath();
        var w = this.frontWallStair;
        return getDebugStateKey()
            + "|planAt=" + this.pendingActionPlannedAt
            + "|request=" + (this.mob.getNavigation() instanceof CrossedNavigationRequest request
                ? request.crossedNomad$getRequestRevision() : Long.MIN_VALUE)
            + "|ownedRequest=" + this.ownedRequest
            + "|liveTarget=" + (this.mob.getTarget() == null ? "none" :
                this.mob.getTarget().getUuid() + ":" + this.mob.getTarget().getPos())
            + "|lastFresh=" + this.lastFreshProbeAt + "|deniedUntil=" + this.probeDeniedUntil
            + "|nextProbe=" + this.nextProbeAt + "|nextTerrain=" + this.nextTerrainPlanAt
            + "|cancelAt=" + this.lastTerrainCancellationAt
            + "|crowdUntil=" + this.crowdYieldUntil + "|crowdCounter=" + this.crowdStalledTicks
            + "|frontWitness=" + this.frontWallWitnessStand + ":" + this.frontWallWitnessEnd
            + "|stair=" + w
            + "|stepSource=" + this.constructionContinuationSource
            + "|stepStand=" + this.constructionContinuationStand
            + "|stepBuiltAt=" + this.constructionContinuationBuiltAt
            + "|replay=" + this.parkourReplay.isActive()
            + "|nav=" + (path == null ? "none" : System.identityHashCode(path) + ":" + path.getTarget()
                + ":" + path.getCurrentNodeIndex() + "/" + path.getLength() + ":" + path.reachesTarget())
            + "|material=" + this.mob.getBuildBlocksAvailable()
            + "|constructionExecutor=" + this.construction.w11LifecycleState()
            + "|breachExecutor=" + this.breach.w11LifecycleState();
    }
'''

EXECUTOR = r'''
    String w11LifecycleState() {
        return "mode=" + this.mode + "|terrainTick=" + this.lastTerrainTickAt
            + "|objectiveToken=" + this.planObjectiveToken + "|objectiveSource=" + this.planObjectiveSource
            + "|plan=" + (this.plan == null ? "none" : W11PerfTelemetry.planId(this.plan) + ":" + this.plan.actions())
            + "|generation=" + this.actionStateGeneration + "|index=" + this.actionIndex
            + "|initialized=" + this.initializedActionIndex + "|claimed=" + this.claimedActionIndex
            + "|ticks=" + this.actionTicks + "/" + this.requiredActionTicks
            + "|warmup=" + this.actionWarmupTicks + "|pillarPhase=" + this.pillarPhase
            + "|centerTicks=" + this.placementCenteringTicks + "|centered=" + this.placementSourceCentered
            + "|claimWait=" + this.claimWaitExpiresAt + "|clearanceWait=" + this.placementClearanceExpiresAt
            + "|dynamicWait=" + this.dynamicObstacleWaitExpiresAt + "|buildWait=" + this.buildBudgetWaitExpiresAt
            + "|actionExpiry=" + this.actionExpiresAt + "|planExpiry=" + this.planExpiresAt
            + "|invalid=" + this.lastInvalidation + ":" + this.lastInvalidationAt
            + "|expected=" + this.expectedState;
    }

    private void w11Exec(String event, String detail) {
        W11PerfTelemetry.lifecycle(this.mob,event,detail+"|actualExecutor="+this.w11LifecycleState());
    }
'''

OBSERVER = r'''
    private static BufferedWriter lifecycleWriter;
    private static final com.google.gson.Gson LIFECYCLE_JSON = new com.google.gson.Gson();
    private static long lifecycleOrder;
    // A diagnostic ID is unique for the actual object, not a hash collision.
    private static final java.util.IdentityHashMap<Object,Long> PLAN_IDS=new java.util.IdentityHashMap<>();
    private static long nextPlanId;
    static long planId(Object plan) {
        return plan==null ? 0L : PLAN_IDS.computeIfAbsent(plan,key->++nextPlanId);
    }

    private static final net.minecraft.util.math.BlockPos[] PAID_STAND = new net.minecraft.util.math.BlockPos[N];
    private static final long[] PAID_ORDER = new long[N];

    private static void writeLifecycle(Map<String,Object> row) {
        try { lifecycleWriter.write(LIFECYCLE_JSON.toJson(row)); lifecycleWriter.newLine(); }
        catch (IOException ex) { throw new IllegalStateException("W11 lifecycle write failed",ex); }
    }

    private static void lifecycleAt(int f, NamedCrewCrossedEntity named, String kind, Object detail) {
        if (f >= MATCHED_TICKS || lifecycleWriter == null) return;
        Integer i = UUID_SLOTS.get(named.getUuid());
        if (i == null) return;
        Map<String,Object> row = new HashMap<>();
        row.put("order",++lifecycleOrder); row.put("frame",f); row.put("slot",i);
        row.put("actorUuid",named.getUuid().toString()); row.put("actorId",named.getId());
        row.put("worldTick",named.getWorld().getTime()); row.put("kind",kind);
        row.put("position",java.util.List.of(named.getX(),named.getY(),named.getZ()));
        row.put("grounded",named.isOnGround()); row.put("detail",detail);
        writeLifecycle(row);
    }

    public static void lifecycle(Entity actor,String kind,String detail) {
        if (!active || frames >= MATCHED_TICKS || !(actor instanceof NamedCrewCrossedEntity named)
                || !UUID_SLOTS.containsKey(named.getUuid())) return;
        lifecycleAt(frames,named,kind,detail+"|"+named.getTraversalGoal().w11LifecycleState());
    }

    public static void paid(Entity actor, Entity payer, int payerAfter,
            CrossedTerrainPlanner.TerrainAction action) {
        if (!active || frames >= MATCHED_TICKS || !(actor instanceof NamedCrewCrossedEntity named)) return;
        Integer i = UUID_SLOTS.get(named.getUuid());
        if (i == null) return;
        lifecycle(actor,"PAID_COMMIT","action="+action+"|payer="+payer.getUuid().toString()
                +"|payerAfter="+payerAfter+"|committedDebit=1");
        if (action.standPos().getY() > action.sourcePos().getY()) {
            if (PAID_STAND[i]!=null)
                lifecycle(actor,"PAID_CONTACT_SUPERSEDED","previous="+PAID_ORDER[i]+"|stand="+PAID_STAND[i]);
            PAID_STAND[i]=action.standPos().toImmutable();
            PAID_ORDER[i]=lifecycleOrder;
        }
    }

    private static void traceActor(int f,int i,NamedCrewCrossedEntity named) {
        var goal=named.getTraversalGoal();
        for (var event:goal.p43DrainGameTestEvents())
            lifecycleAt(f,named,"P43",event);
        if (f>=MATCHED_TICKS) return;
        lifecycleAt(f,named,"STATE",goal.w11LifecycleState());
        var stand=PAID_STAND[i];
        if (stand!=null && named.isOnGround() && Math.abs(named.getY()-stand.getY())<0.05D
                && named.getBoundingBox().maxX>stand.getX() && named.getBoundingBox().minX<stand.getX()+1
                && named.getBoundingBox().maxZ>stand.getZ() && named.getBoundingBox().minZ<stand.getZ()+1
                && named.getWorld() instanceof ServerWorld world
                && world.isChunkLoaded(new net.minecraft.util.math.ChunkPos(stand).toLong())
                && world.getBlockState(stand.down()).isOf(net.minecraft.block.Blocks.COBBLESTONE)) {
            lifecycleAt(f,named,"PAID_GROUNDED_CONTACT","paidOrder="+PAID_ORDER[i]+"|stand="+stand
                    +"|floored="+named.getBlockPos()+"|"+goal.w11LifecycleState());
            PAID_STAND[i]=null;
        }
    }

    private static void flushLifecycle(boolean close) {
        try { lifecycleWriter.flush(); if(close) lifecycleWriter.close(); }
        catch(IOException ex) { throw new IllegalStateException("W11 lifecycle close failed",ex); }
    }
'''

def patches(initial=None):
    paths,sites=w.patches() if initial is None else initial
    paths=dict(paths)
    once=w.once
    g=paths[w.GOAL]
    g=once(g,"\tpublic boolean isEscalationConfirmed()",GOAL+"\n\tpublic boolean isEscalationConfirmed()")
    g=once(g,'\t\t// Diagnostic-only receipt of the actual selected mutation, not another planner call.',
        '''        if (result != null) W11PerfTelemetry.lifecycle(this.mob,"CERTIFICATE",
                "site="+site+"|plan="+W11PerfTelemetry.planId(result)+"|start="+result.start()
                +"|objective="+result.objective()+"|actions="+result.actions()+"|nodes="+result.expandedNodes());
\t\t// Diagnostic-only receipt of the actual selected mutation, not another planner call.''')
    g=once(g,'\t\t\t\t\tthis.taskTerrain.clear();\n\t\t\t\t\tdeferTerrainContentionRetry(now);',
        '''                    W11PerfTelemetry.lifecycle(this.mob,"RESERVATION_DENIED","plan="+W11PerfTelemetry.planId(plan)+"|action="+action);
\t\t\t\t\tthis.taskTerrain.clear();
\t\t\t\t\tdeferTerrainContentionRetry(now);''')
    g=once(g,"\t\t\t\tthis.pendingActionPlannedAt = now;",
        '''\t\t\t\tthis.pendingActionPlannedAt = now;
                W11PerfTelemetry.lifecycle(this.mob,"RESERVED","plan="+W11PerfTelemetry.planId(plan)+"|action="+action);''')
    g=once(g,"\t\t\t\tthis.probeDeniedUntil = probeRetryAt(now, this.mob.getId());",
        '''\t\t\t\tthis.probeDeniedUntil = probeRetryAt(now, this.mob.getId());
                    W11PerfTelemetry.lifecycle(this.mob,"PROBE_UNAVAILABLE","retryAt="+this.probeDeniedUntil);''')
    g=once(g,"\t\t\tthis.lastFreshProbeAt = now;",
        '''\t\t\tthis.lastFreshProbeAt = now;
            W11PerfTelemetry.lifecycle(this.mob,"FRESH_PROBE","path="+(fresh==null?"none":
                System.identityHashCode(fresh)+":"+fresh.getTarget()+":"+fresh.getLength()+":"+fresh.reachesTarget()));''')
    g=once(g,'? TraversalEscalation.Probe.USABLE : TraversalEscalation.Probe.FAILED;\n\t\t\t\t\trememberBlockedProbeCadence',
        '''? TraversalEscalation.Probe.USABLE : TraversalEscalation.Probe.FAILED;
                    W11PerfTelemetry.lifecycle(this.mob,"PROBE_CLASSIFIED","result="+this.lastProbe);
\t\t\t\t\trememberBlockedProbeCadence''')
    g=once(g,'\t\t\tthis.lastTerrainCancellationAt = now;',
        '''\t\t\tthis.lastTerrainCancellationAt = now;
            W11PerfTelemetry.lifecycle(this.mob,"CANCEL","reason="+reason+"|action="+this.pendingAction);''')
    g=once(g,"\t\t\t\t\tthis.postStepSpurProbeReservedAt = potentialSpurProbe ? now : Long.MIN_VALUE;",
        '''                W11PerfTelemetry.lifecycle(this.mob,"PARTIAL_ASSESSED",
                    "complete="+complete+"|liveComplete="+liveComplete+"|usefulPartial="+usefulPartial
                    +"|exhaustedFrontier="+exhaustedFrontier+"|arrived="+this.arrived
                    +"|freshEnd="+(fresh==null||fresh.getEnd()==null?"none":fresh.getEnd().getBlockPos())
                    +"|remainingNodes="+(fresh==null?-1:fresh.getLength()-fresh.getCurrentNodeIndex()));
\t\t\t\t\tthis.postStepSpurProbeReservedAt = potentialSpurProbe ? now : Long.MIN_VALUE;''')
    g=once(g,"\t\t\t\tif (v3Selection == V3Selection.STARTED) { return; }",
        '''                W11PerfTelemetry.lifecycle(this.mob,"V3_SELECTION","selection="+v3Selection+"|deferForTerrain="+deferV3ForTerrain);
\t\t\t\tif (v3Selection == V3Selection.STARTED) { return; }''')
    g=once(g,'W11PerfTelemetry.lifecycle(this.mob,"PROBE_CLASSIFIED","result="+this.lastProbe);',
        '''W11PerfTelemetry.lifecycle(this.mob,"PROBE_CLASSIFIED","result="+this.lastProbe
                        +"|complete="+complete+"|liveComplete="+liveComplete+"|usefulPartial="+usefulPartial
                        +"|exhaustedFrontier="+exhaustedFrontier+"|continuationPartial="+continuationPartial
                        +"|sharedRouteConflict="+sharedRouteConflict+"|detourEnd="+detourEnd
                        +"|frontPlan="+W11PerfTelemetry.planId(frontWallPlan));''')
    g=once(g,'\t\t\t\t\tBlockPos observedLowerEnd = fresh.getEnd().getBlockPos();',
        '''\t\t\t\t\tBlockPos observedLowerEnd = fresh.getEnd().getBlockPos();
                    W11PerfTelemetry.lifecycle(this.mob,"EXHAUSTED_CROWD_CANDIDATE","lowerEnd="+observedLowerEnd);''')
    g=once(g,'\t\t\t\tcancelTerrainTask("shared-route-failed-probe-yield");',
        '''                W11PerfTelemetry.lifecycle(this.mob,"SHARED_ROUTE_YIELD","frontPlan="+W11PerfTelemetry.planId(frontWallPlan));
\t\t\t\tcancelTerrainTask("shared-route-failed-probe-yield");''')
    g=once(g,'\t\t\t\t\tif (!complete && (this.pendingAction != null || this.escalation.isConfirmed())) {',
        '''                    W11PerfTelemetry.lifecycle(this.mob,"TERRAIN_ENTRY_GATE","complete="+complete
                        +"|confirmed="+this.escalation.isConfirmed()+"|pending="+this.pendingAction
                        +"|frontPlan="+W11PerfTelemetry.planId(frontWallPlan));
\t\t\t\t\tif (!complete && (this.pendingAction != null || this.escalation.isConfirmed())) {''')
    # Trace actual outcomes of the original cheap front-wall gates, without
    # re-evaluating any geometry/crowd/policy/search predicate.
    begin=g.index("\tprivate TerrainPlan certifyFrontWallPreference(ServerWorld world, TraversalObjective next, BlockPos detourEnd,\n")
    end=g.index("\tprivate record FrontWallCertification",begin)
    front=g[begin:end]
    front=once(front,"\t\t\treturn null;\n\t\t}\n\t\tBlockPos start",
        '''            W11PerfTelemetry.lifecycle(this.mob,"FRONT_GATE_REJECT","stage=prerequisite|detour="+detourEnd
                +"|requiredFace="+requiredFace+"|requiredSide="+requiredSide);
\t\t\treturn null;
\t\t}
\t\tBlockPos start''')
    front=once(front,"|| rise > this.mob.getBuildBlocksAvailable()) { return null; }",
        '''|| rise > this.mob.getBuildBlocksAvailable()) {
            W11PerfTelemetry.lifecycle(this.mob,"FRONT_GATE_REJECT","stage=rise|rise="+rise+"|detour="+detourEnd);
            return null;
        }''')
    front=once(front,"if (!face) { return null; }",
        '''if (!face) {
            W11PerfTelemetry.lifecycle(this.mob,"FRONT_GATE_REJECT","stage=face|rise="+rise+"|detour="+detourEnd);
            return null;
        }
        W11PerfTelemetry.lifecycle(this.mob,"FRONT_GATE_PASSED","rise="+rise+"|detour="+detourEnd
            +"|requiredFace="+requiredFace+"|requiredSide="+requiredSide);''')
    g=g[:begin]+front+g[end:]
    paths[w.GOAL]=g
    service=w.AI/"CrossedConstructionService.java"
    paths[service]=once(service.read_text(encoding="utf8"),
            "\tpublic String debug() { return this.executor.debug(); }",
        "\tString w11LifecycleState() { return this.executor.w11LifecycleState(); }\n\tpublic String debug() { return this.executor.debug(); }")
    breach=w.AI/"CrossedBreachService.java"
    paths[breach]=once(breach.read_text(encoding="utf8"),
        "\tpublic String debug() { return this.executor.debug(); }",
        "\tString w11LifecycleState() { return this.executor.w11LifecycleState(); }\n\tpublic String debug() { return this.executor.debug(); }")
    executor=w.AI/"CrossedTerrainActionExecutor.java"
    e=executor.read_text(encoding="utf8")
    e=once(e,"\tprivate void ensureActionInitialized(",EXECUTOR+"\n\tprivate void ensureActionInitialized(")
    e=once(e,"\t\tthis.lastMoveDistanceSquared = squaredDistanceToStand(action.standPos());\n\t}\n\n\tprivate void prepareWorldAction",
        '''\t\tthis.lastMoveDistanceSquared = squaredDistanceToStand(action.standPos());
        w11Exec("INITIALIZED","action="+action+"|timeout="+timeoutTicks);
\t}

\tprivate void prepareWorldAction''')
    e=once(e,"\t\treturn this.permit == null || !this.permit.getAsBoolean();",
        '''        boolean denied=this.permit == null || !this.permit.getAsBoolean();
        w11Exec("MUTATION_PERMIT","denied="+denied);
        return denied;''')
    e=once(e,"\t\t\t\t// A completed/converging corridor can revoke a lease between scheduled",
        '''                w11Exec("CLAIM_LOST","action="+action);
\t\t\t\t// A completed/converging corridor can revoke a lease between scheduled''')
    e=once(e,"\t\t\tthis.claimWaitExpiresAt = 0L;\n\t\t\treturn true;",
        '''\t\t\tthis.claimWaitExpiresAt = 0L;
            w11Exec("CLAIM_ACQUIRED","action="+action+"|stand="+reservationStand);
\t\t\treturn true;''')
    e=once(e,"\t\t// Contention never authorizes this exact service to choose another route or",
        '''        w11Exec("CLAIM_DENIED","action="+action+"|stand="+reservationStand);
\t\t// Contention never authorizes this exact service to choose another route or''')
    e=once(e,"\t\tholdPositionForTerrainWait();\n\t\treturn true;\n\t}\n\n\t/**\n\t * True only when some body intersects the cell",
        '''        w11Exec("OCCUPIED_SUPPORT_WAIT","action="+action);
\t\tholdPositionForTerrainWait();
\t\treturn true;
\t}

\t/**
\t * True only when some body intersects the cell''')
    w.check(e.count("materialOwner.commitConstructionMaterial();")==2,"Unexpected paid placement anchors")
    e=e.replace("materialOwner.commitConstructionMaterial();",
        "materialOwner.commitConstructionMaterial();\n                W11PerfTelemetry.paid(this.mob,materialOwner,materialOwner.getBuildBlocksAvailable(),action);")
    e=once(e,"\t\tthis.lastInvalidationAt = now;",
        '''\t\tthis.lastInvalidationAt = now;
        w11Exec("INVALIDATED","reason="+invalidation);''')
    e=once(e,"\tprivate void completeAction(boolean terrainAccessChanged) {",
        '''\tprivate void completeAction(boolean terrainAccessChanged) {
        w11Exec("EXECUTOR_COMPLETE","terrainAccessChanged="+terrainAccessChanged);''')
    paths[executor]=e
    observer=w.AI/"W11PerfTelemetry.java"
    o=paths[observer]
    o=once(o,"    private W11PerfTelemetry() {}","    private W11PerfTelemetry() {}\n"+OBSERVER)
    o=once(o,"        for (Entity e : SEEN) ((NamedCrewCrossedEntity)e).setAiDisabled(false);",
        '''        try { lifecycleWriter=Files.newBufferedWriter(Path.of("w11-lifecycle.jsonl"),StandardOpenOption.CREATE_NEW); }
        catch(IOException ex) { throw new IllegalStateException("W11 lifecycle open failed",ex); }
        for(Entity e:SEEN) {
            var named=(NamedCrewCrossedEntity)e;
            named.getTraversalGoal().p43EnableGameTestEvents();
            named.setAiDisabled(false);
        }''')
    o=once(o,"        if (i >= 0 && frames < MATCHED_TICKS) { PROBES[i]++; if (admitted) PROBE_UNITS[i] += cost; }",
        '''        if (i >= 0 && frames < MATCHED_TICKS) { PROBES[i]++; if (admitted) PROBE_UNITS[i] += cost; }
        lifecycle(actor,"PROBE_BUDGET","cost="+cost+"|admitted="+admitted);''')
    o=once(o,"            DIST[f][i] = Math.sqrt(dx*dx + dy*dy + dz*dz);",
        "            DIST[f][i] = Math.sqrt(dx*dx + dy*dy + dz*dz);\n            traceActor(f,i,named);")
    o=once(o,"        startedNanos = 0;","        if(f%20==0) flushLifecycle(false);\n        startedNanos = 0;")
    o=once(o,'            Path pending = Path.of("w11-closed.ack.tmp");',
        '            flushLifecycle(true);\n            Path pending = Path.of("w11-closed.ack.tmp");')
    paths[observer]=o
    return paths,dict(sites,diagnostic_only=True,diagnostic_base=BASE,
                      matched_performance_eligible=False,
                      diagnostic_scope="64 original UUIDs, 480 frames, actual lifecycle events and tail states")

def summarize(runtime,fixture_dir):
    metrics=w.summarize(runtime,fixture_dir)
    trace=runtime/"w11-lifecycle.jsonl"
    w.check(trace.is_file() and trace.stat().st_size>0,"Missing lifecycle trace")
    destination=w.EVIDENCE/"w11-lifecycle.jsonl"
    shutil.copy2(trace,destination)
    counts={}
    states=set()
    identities={}
    previous=0
    with destination.open(encoding="utf8") as f:
        for line in f:
            row=json.loads(line)
            w.check(row["order"]==previous+1,"Lifecycle sequence gap")
            previous=row["order"]
            kind=row["kind"];counts[kind]=counts.get(kind,0)+1
            w.check(0<=row["frame"]<480 and 0<=row["slot"]<64,"Trace window/slot mismatch")
            slot=row["slot"]
            w.check(identities.setdefault(slot,row["actorUuid"])==row["actorUuid"],"Actor identity changed")
            if kind=="STATE":
                pair=(row["frame"],slot)
                w.check(pair not in states,"Duplicate tail state")
                states.add(pair)
    w.check(len(states)==480*64 and len(identities)==64 and len(set(identities.values()))==64,"Incomplete lifecycle state census")
    w.check(identities == {int(r["slot"]):r["uuid"] for r in metrics["identity_census"]},"Lifecycle identity differs from original census")
    with destination.open(encoding="utf8") as f:
        for line in f:
            row=json.loads(line)
            if row["kind"]=="STATE":
                w.check(row["worldTick"]==metrics["per_tick"][row["frame"]]["tick"],"Lifecycle tail world tick mismatch")
    metrics["diagnostic_only"]=True
    metrics["matched_performance_eligible"]=False
    metrics["lifecycle_sha256"]=w.cloud.sha(destination.read_bytes())
    metrics["lifecycle_counts"]=counts
    metrics["lifecycle_state_count"]=len(states)
    print("W11_LIFECYCLE_COMPLETE",json.dumps(dict(counts=counts,states=len(states),sha256=metrics["lifecycle_sha256"],
        diagnostic_only=True,matched_performance_eligible=False)),flush=True)
    return metrics

if __name__=="__main__":
    if sys.argv[1:]==["--verify-only"]:
        print("W11_LIFECYCLE_PREFLIGHT",json.dumps(verify()),flush=True)
        paths,sites=patches()
        print("W11_LIFECYCLE_STAGED",json.dumps({str(p.relative_to(w.ROOT)):w.cloud.sha(s.encode("utf8")) for p,s in paths.items()}),flush=True)
    elif not sys.argv[1:]:
        w.run(observer_patches=patches,summarizer=summarize,source_verifier=verify)
    else:
        raise SystemExit("Only --verify-only or no arguments accepted")
