#!/usr/bin/env python3
"""Decision trace of the locked bounded terrace; diagnostic only."""
import collections
import json
import shutil
import sys
import run_w11 as w11
import run_terrace64_bounded as bounded

GOAL_METHOD = r'''
    // Ephemeral diagnostic hook, injected only by the cloud diagnostic runner.
    private String terraceLastFreshRoute = "none";
    public String w11DiagnosticState() {
        var w = this.frontWallStair;
        var path = this.mob.getNavigation().getCurrentPath();
        return getDebugStateKey()
                + "|cancelAt=" + this.lastTerrainCancellationAt
                + "|nextProbe=" + this.nextProbeAt
                + "|nextTerrain=" + this.nextTerrainPlanAt
                + "|lastFresh=" + this.lastFreshProbeAt
                + "|probeDeniedUntil=" + this.probeDeniedUntil
                + "|frontWitness=" + this.frontWallWitnessStand
                + "|stair=" + (w == null ? "none" : w.action().standPos()
                    + ":" + w.face() + ":" + w.side() + ":completed=" + w.completed()
                    + ":expires=" + w.expiresAt() + ":target=" + w.objective().position()
                    + ":detour=" + w.detourEnd() + ":sourceRecert=" + w.needsSourceRecertification())
                + "|stepSource=" + this.constructionContinuationSource
                + "|stepStand=" + this.constructionContinuationStand
                + "|stepBuiltAt=" + this.constructionContinuationBuiltAt
                + "|gainedStand=" + this.recentlyGainedStand
                + "|crowdYieldUntil=" + this.crowdYieldUntil
                + "|crowdStalled=" + this.crowdStalledTicks
                + "|replay=" + this.parkourReplay.isActive()
                + "|movementKit=" + this.movementKit.isActive()
                + "|ownedPath=" + (this.ownedPath != null)
                + "|nav=" + (path == null ? "none" : path.getTarget()
                    + ":" + path.getCurrentNodeIndex() + "/" + path.getLength()
                    + ":reaches=" + path.reachesTarget())
                + "|actualLive=" + groundPursuitPathReceipt(path)
                + "|freshRoute=" + terraceLastFreshRoute
                + "|material=" + this.mob.getBuildBlocksAvailable();
    }
'''

OBSERVER_METHODS = r'''
    private static BufferedWriter diagnosticTrace;

    private static void traceLine(String line) {
        try { diagnosticTrace.write(line); diagnosticTrace.newLine(); }
        catch (IOException ex) { throw new IllegalStateException("W11 diagnostic trace write failed", ex); }
    }

    private static void traceActor(int f, int slot, NamedCrewCrossedEntity named) {
        var goal = named.getTraversalGoal();
        for (var event : goal.p43DrainGameTestEvents()) {
            if (f >= MATCHED_TICKS) continue;
            traceLine("event\t" + f + "\t" + slot + "\t" + event.get("serverTick")
                + "\t" + event.get("type") + "\t" + event.get("site")
                + "\t" + event.get("outcome") + "\t" + event.get("expandedNodes")
                + "\t" + event.get("elapsedNanos") + "\t" + event.get("snapshot"));
        }
        if (f >= MATCHED_TICKS) return;
        traceLine("state\t" + f + "\t" + slot + "\t" + named.getWorld().getTime()
            + "\t" + named.getX() + "\t" + named.getY() + "\t" + named.getZ()
            + "\t" + named.isOnGround() + "\t" + goal.w11DiagnosticState());
    }

    // Read only loaded blocks; do not request chunks or issue navigation commands.
    private static void traceWallGeometry(ServerWorld world,int frame) {
        var pos = new net.minecraft.util.math.BlockPos.Mutable();
        for (int z=-30; z<=-10; z++) for (int x=18; x<=64; x++) {
            StringBuilder cells=new StringBuilder();
            if (!world.isChunkLoaded(net.minecraft.util.math.ChunkPos.toLong(x>>4,z>>4))) {
                traceLine("geometry\t"+frame+"\t"+x+"\t"+z+"\tunloaded");
                continue;
            }
            for (int y=75; y<=90; y++) {
                pos.set(x,y,z);
                var state=world.getBlockState(pos);
                if (y>75) cells.append(',');
                cells.append(y).append(':').append(net.minecraft.registry.Registries.BLOCK.getId(state.getBlock()))
                     .append(':').append(state.getCollisionShape(world,pos).isEmpty()?'0':'1');
            }
            traceLine("geometry\t"+frame+"\t"+x+"\t"+z+"\t"+cells);
        }
    }

    private static void flushDiagnosticTrace(boolean close) {
        try {
            diagnosticTrace.flush();
            if (close) diagnosticTrace.close();
        } catch (IOException ex) {
            throw new IllegalStateException("W11 diagnostic trace close/flush failed", ex);
        }
    }
'''


def patches():
    paths, sites = bounded.patches()
    paths[w11.GOAL] = w11.once(paths[w11.GOAL], "\tpublic boolean isEscalationConfirmed()",
                              GOAL_METHOD + "\n\tpublic boolean isEscalationConfirmed()")
    anchor = '\t\t\t\tdebugGroundPursuitProbe(now, next, changed, targetDrift, live, fresh, complete, usefulPartial);'
    paths[w11.GOAL] = w11.once(paths[w11.GOAL], anchor, anchor + '\n\t\t\t\tthis.terraceLastFreshRoute = groundPursuitPathReceipt(fresh) + ",usable=" + usefulPartial + ",complete=" + complete;')
    p = w11.AI / "W11PerfTelemetry.java"
    observer = paths[p]
    observer = w11.once(observer, "    private W11PerfTelemetry() {}",
                        "    private W11PerfTelemetry() {}\n" + OBSERVER_METHODS)
    observer = w11.once(observer, "            censusOriginalActors(server,p);", """            censusOriginalActors(server,p);
            try {
                diagnosticTrace = Files.newBufferedWriter(Path.of("w11-decision-trace.tsv"), StandardOpenOption.CREATE_NEW);
            } catch (IOException ex) { throw new IllegalStateException("Terrace trace open failed", ex); }
            for (Entity e : SEEN) ((NamedCrewCrossedEntity)e).getTraversalGoal().p43EnableGameTestEvents();""")
    observer = w11.once(observer, "            DIST[f][i] = Math.sqrt(dx*dx + dy*dy + dz*dz);",
                        "            DIST[f][i] = Math.sqrt(dx*dx + dy*dy + dz*dz);\n            traceActor(f,i,named);")
    observer = w11.once(observer, "        startedNanos = 0;",
                        "        if (f == 0 || f == 167 || f == 300) traceWallGeometry(world,f);\n        if (f % 20 == 0) flushDiagnosticTrace(false);\n        startedNanos = 0;")
    observer = w11.once(observer, '            Path pending = Path.of("w11-closed.ack.tmp");',
                        '            flushDiagnosticTrace(true);\n            Path pending = Path.of("w11-closed.ack.tmp");')
    paths[p] = observer
    return paths, dict(sites, diagnostic_only=True)

def summarize(runtime, fixture_dir):
    result = bounded.summarize(runtime, fixture_dir)
    trace = runtime / "w11-decision-trace.tsv"
    shutil.copy2(trace,w11.EVIDENCE / trace.name)
    states = collections.defaultdict(list)
    events = collections.Counter()
    geometry = {}
    for line in trace.open(encoding="utf8"):
        row=line.rstrip("\n").split("\t")
        if row[0]=="state" and len(row)==9:
            frame,slot=int(row[1]),int(row[2])
            states[slot].append((frame,int(row[3]),float(row[4]),float(row[5]),float(row[6]),row[7],row[8]))
        elif row[0]=="event" and len(row)==10:
            events[tuple(row[4:7])]+=1
        elif row[0]=="geometry" and len(row)==5:
            geometry[tuple(map(int,row[1:4]))]=row[4]
    w11.check(set(states)==set(range(64)) and all([r[0] for r in rows]==list(range(480)) for rows in states.values()),"Incomplete decision trace")
    import csv
    with (runtime/"w11-actors.csv").open(encoding="utf8") as stream:
        observed={(int(r["tick"]),int(r["slot"])):(float(r["x"]),float(r["y"]),float(r["z"])) for r in csv.DictReader(stream)}
    w11.check(all(observed[(r[1],slot)]==r[2:5] for slot,rows in states.items() for r in rows),"Trace/physical position mismatch")
    w11.check(len(geometry)==3*47*21,"Incomplete loaded geometry observation")
    for frame in (0,167,300):
        print("TERRACE_GEOMETRY_MAP",frame,flush=True)
        for z in range(-30,-9):
            cols=[]
            for x in range(18,65):
                col=geometry[frame,x,z]
                if col=="unloaded": cols.append("?"); continue
                solid=[int(c.split(":",1)[0]) for c in col.split(",") if c.endswith(":1")]
                cols.append(str(max(solid)-76) if solid else "-")
            print("TERRACE_GEOMETRY_ROW",z," ".join(cols),flush=True)
    for x,z in ((33,-16),(34,-16),(33,-15),(34,-15),(34,-17),(42,-16),(43,-16),(43,-15),(56,-16),(57,-16)):
        print("TERRACE_GEOMETRY_COLUMN",x,z,geometry[167,x,z],flush=True)
    summary={"trace_sha256":w11.cloud.sha(trace.read_bytes()),"events":{"|".join(k):v for k,v in events.items()},"slots":64,"frames":480}
    print("TERRACE_DECISION_SUMMARY",json.dumps(summary),flush=True)
    for slot,rows in sorted(states.items()):
        touch=next((r[0] for r in rows if 33.0<=r[2]<34 and r[4]<-15),None)
        if touch is None: continue
        focus={0,479,touch,max(0,touch-1),min(479,touch+1),min(479,touch+10),min(479,touch+30),min(479,touch+60)}
        print("TERRACE_WALL_ACTOR",slot,json.dumps({"first_wall":touch,"samples":[r for r in rows if r[0] in focus]}),flush=True)
    result["diagnostic_only"]=True
    result["decision_summary"]=summary
    (w11.EVIDENCE/"terrace-decision-summary.json").write_text(json.dumps(summary,indent=2)+"\n",encoding="utf8")
    return result

if __name__=="__main__":
    if "--verify-only" in sys.argv:
        w11.verify_checked_out_source()
        compile(bounded.stage_fixture(bounded.original()),"locked_terrace","exec")
        _, sites=patches()
        print("TERRACE_DECISION_ANCHORS",json.dumps(sites),flush=True)
    else:
        w11.run(fixture_source=bounded.original(),fixture_stage=bounded.stage_fixture,
                observer_patches=patches,summarizer=summarize,fixture_lock=bounded.LOCK,
                source_verifier=w11.verify_checked_out_source)
