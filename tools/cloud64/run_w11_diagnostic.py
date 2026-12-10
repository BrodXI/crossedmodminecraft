#!/usr/bin/env python3
"""Diagnostic-only W11 run. Same locked fixture, thresholds and source; extra observer overhead."""
import collections
import json
import subprocess
from pathlib import Path

import run_w11 as w11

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
    paths, sites = w11.patches()
    goal = paths[w11.GOAL]
    paths[w11.GOAL] = w11.once(goal, "\tpublic boolean isEscalationConfirmed()",
                              GOAL_METHOD + "\n\tpublic boolean isEscalationConfirmed()")
    observer_path = w11.AI / "W11PerfTelemetry.java"
    observer = paths[observer_path]
    observer = w11.once(observer, "    private W11PerfTelemetry() {}", 
                        "    private W11PerfTelemetry() {}\n" + OBSERVER_METHODS)
    observer = w11.once(observer, "        for (Entity e : SEEN) ((NamedCrewCrossedEntity)e).setAiDisabled(false);",
                        '''        try {
            diagnosticTrace = Files.newBufferedWriter(Path.of("w11-decision-trace.tsv"), StandardOpenOption.CREATE_NEW);
        } catch (IOException ex) { throw new IllegalStateException("W11 diagnostic trace open failed", ex); }
        for (Entity e : SEEN) {
            var named = (NamedCrewCrossedEntity)e;
            named.getTraversalGoal().p43EnableGameTestEvents();
            named.setAiDisabled(false);
        }''')
    observer = w11.once(observer, "            DIST[f][i] = Math.sqrt(dx*dx + dy*dy + dz*dz);",
                        "            DIST[f][i] = Math.sqrt(dx*dx + dy*dy + dz*dz);\n            traceActor(f,i,named);")
    observer = w11.once(observer, "        startedNanos = 0;",
                        "        if (f % 20 == 0) flushDiagnosticTrace(false);\n        startedNanos = 0;")
    observer = w11.once(observer, '            Path pending = Path.of("w11-closed.ack.tmp");',
                        '            flushDiagnosticTrace(true);\n            Path pending = Path.of("w11-closed.ack.tmp");')
    paths[observer_path] = observer
    return paths, dict(sites, diagnostic_only=True, diagnostic_scope="all original actors; every measured frame; extra observer cost")

def summarize_trace(path):
    states = collections.defaultdict(list)
    calls = collections.Counter()
    nanos = collections.Counter()
    if not path.is_file():
        print("W11_DIAGNOSTIC_TRACE_MISSING")
        return
    for line in path.open(encoding="utf8"):
        p = line.rstrip("\n").split("\t")
        if p[0] == "state" and len(p) == 9:
            frame, slot = int(p[1]), int(p[2])
            states[slot].append((frame,float(p[4]),float(p[5]),float(p[6]),p[7]=="true",p[8]))
        elif p[0] == "event" and len(p) == 10:
            calls[(p[4],p[5],p[6])] += 1
            if p[4] == "RESULT":
                nanos[p[5]] += int(p[8])
    print("W11_DIAGNOSTIC_CALLS",json.dumps({"|".join(k):v for k,v in sorted(calls.items())}))
    print("W11_DIAGNOSTIC_RESULT_NANOSECONDS",json.dumps(dict(nanos)))
    ranked = sorted(states, key=lambda slot: max((r[2] for r in states[slot] if r[4] and r[1]>=16),default=0),reverse=True)
    for slot in ranked[:8]:
        rows = states[slot]
        milestone = {}
        for row in rows:
            if row[4] and row[1] >= 16 and row[2] >= 78:
                milestone.setdefault(int(row[2]),row[0])
        print("W11_DIAGNOSTIC_ACTOR",slot,"grounded_rise_frames",json.dumps(milestone))
        # First rise, next rise and end, with a small window on either side.
        focus = set()
        for f in milestone.values():
            focus.update((max(0,f-1),f,min(479,f+1),min(479,f+10),min(479,f+20)))
        focus.update((0,479))
        for row in rows:
            if row[0] in focus: print("W11_DIAGNOSTIC_STATE",slot,*row)

def summarize_jfr(path):
    if not path.is_file():
        print("W11_DIAGNOSTIC_JFR_MISSING")
        return
    raw = subprocess.check_output(["jfr","print","--json","--events","jdk.ExecutionSample","--stack-depth","64",str(path)],text=True)
    events = json.loads(raw)["recording"]["events"]
    inclusive, leaf = collections.Counter(), collections.Counter()
    samples = 0
    for event in events:
        v = event["values"]
        if (v.get("sampledThread") or {}).get("javaName") != "Server thread":
            continue
        frames = (v.get("stackTrace") or {}).get("frames") or []
        methods = [f["method"]["type"]["name"]+"."+f["method"]["name"] for f in frames if f.get("method") and f["method"].get("type")]
        if not methods: continue
        samples += 1
        inclusive.update(set(methods))
        leaf[methods[0]] += 1
    print("W11_DIAGNOSTIC_JFR",json.dumps({"server_samples":samples,"inclusive":inclusive.most_common(30),"leaf":leaf.most_common(25)}))

if __name__ == "__main__":
    try:
        metrics = w11.run(observer_patches=patches,source_verifier=w11.verify_checked_out_source)
        gate = w11.pursuit_gate(metrics,1,1)
        (w11.EVIDENCE/"w11-pursuit-acceptance.json").write_text(json.dumps(gate,indent=2)+"\n",encoding="utf8")
        print("W11_DIAGNOSTIC_GATE",json.dumps(gate),flush=True)
        w11.check(gate["pursuit_gate_passed"],"W11 diagnostic pursuit gate failed")
    finally:
        summarize_trace(w11.ROOT/"run"/"w11-decision-trace.tsv")
        summarize_jfr(w11.EVIDENCE/"server.jfr")
