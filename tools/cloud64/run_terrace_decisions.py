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
                        "        if (f % 20 == 0) flushDiagnosticTrace(false);\n        startedNanos = 0;")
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
    for line in trace.open(encoding="utf8"):
        row=line.rstrip("\n").split("\t")
        if row[0]=="state" and len(row)==9:
            frame,slot=int(row[1]),int(row[2])
            states[slot].append((frame,int(row[3]),float(row[4]),float(row[5]),float(row[6]),row[7],row[8]))
        elif row[0]=="event" and len(row)==10:
            events[tuple(row[4:7])]+=1
    w11.check(set(states)==set(range(64)) and all([r[0] for r in rows]==list(range(480)) for rows in states.values()),"Incomplete decision trace")
    import csv
    with (runtime/"w11-actors.csv").open(encoding="utf8") as stream:
        observed={(int(r["tick"]),int(r["slot"])):(float(r["x"]),float(r["y"]),float(r["z"])) for r in csv.DictReader(stream)}
    w11.check(all(observed[(r[1],slot)]==r[2:5] for slot,rows in states.items() for r in rows),"Trace/physical position mismatch")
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
