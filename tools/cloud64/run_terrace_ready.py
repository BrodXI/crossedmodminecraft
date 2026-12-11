#!/usr/bin/env python3
"""Compose the existing terrace decision observer and qualified READY overlay.
All gameplay sources at rest remain exact b13; never use timing for acceptance."""
import hashlib
import json
import os
import re
import sys
import ready_audit_overlay as ready
import run_terrace64_decision as decision

w=ready.w11
bounded=ready.terrace
PARENT="e8ae77a0eb3c31c79daf524dfc98b7fe7e36d541"
OLD="6a953c42fede2e311194e68770ca1f4c0ff08755"
BLOB="dbf6de887e7b0d2e4600818a99136cf19bdc693c"

def verify():
    result=ready.verify_base()
    w.check(ready.git("rev-parse","HEAD^").decode().strip()==PARENT,"Unexpected diagnostic parent")
    w.check(ready.blob(ready.git("show",OLD+":tools/cloud64/run_terrace64_decision.py"))==BLOB,"Prior decision observer provenance")
    w.check(ready.blob((w.ROOT/"tools/cloud64/run_terrace64_decision.py").read_bytes())==BLOB,"Decision observer source changed")
    w.check(result["git_trees"]["src"]=="3a54da7dadcccf550494cddc53b1e556b96f21ab","Unexpected b13 source")
    return dict(result,diagnostic_only=True,matched_performance_eligible=False,decision_source=OLD)

def patches():
    verify()
    initial,lock=ready.patches("terrace64-bounded")
    paths=dict(initial)
    paths[w.GOAL]=decision.instrument_goal(paths[w.GOAL])
    paths[decision.COORDINATOR]=decision.instrument_coordinator(decision.COORDINATOR.read_text(encoding="utf8"))
    paths[decision.EXECUTOR]=decision.instrument_executor(decision.EXECUTOR.read_text(encoding="utf8"))
    t=decision.TELEMETRY
    paths[t]=w.once(paths[t],"    private W11PerfTelemetry() {}","    private W11PerfTelemetry() {}\n"+decision.HELPERS)
    paths[t]=w.once(paths[t],"            DIST[f][i] = Math.sqrt(dx*dx + dy*dy + dz*dz);",
        "            DIST[f][i] = Math.sqrt(dx*dx + dy*dy + dz*dz);\n            terraceContact(f, world, e);")
    # Actual pending task cancellation: observe old state and live target before
    # original cancellation. A prior reservation flag is not a live lease proof.
    anchor="private void cancelTerrainTask(String reason) {"
    paths[w.GOAL]=w.once(paths[w.GOAL],anchor,anchor+'''
        if (this.pendingAction != null && W11PerfTelemetry.terraceEnabled(this.mob.getUuid())) {
            LivingEntity diagnosticTarget = this.objective == null ? null : this.objective.target();
            W11PerfTelemetry.terraceTrace(this.mob.getUuid(), "TASK_CANCEL",
                "tick=" + this.mob.getWorld().getTime() + " reason=" + reason
                + " actor=" + this.mob.getPos() + " pending=" + this.pendingAction
                + " plannedConstruction=" + this.pendingConstructionObjective
                + " plannedBreach=" + this.pendingBreachObjective
                + " liveTarget=" + (diagnosticTarget == null ? null : diagnosticTarget.getBlockPos())
                + " freshAt=" + this.lastFreshProbeAt + " probe=" + this.lastProbe
                + " reservedFlag=" + this.plannedRouteReserved + " ownedRequest=" + this.ownedRequest
                + " liveRequest=" + groundPursuitDebugRequestRevision()
                + " path=" + W11PerfTelemetry.terracePath(this.mob.getNavigation().getCurrentPath()));
        }''')
    for pattern in (ready.PLAN,ready.PROBE):
        w.check([m[0] for m in re.finditer(pattern,paths[w.GOAL])]==[m[0] for m in re.finditer(pattern,initial[w.GOAL])],"Acquisition expression changed")
    w.check(paths[w.GOAL].count("W11PerfTelemetry.plan(this.mob,")==8 and paths[w.GOAL].count("W11PerfTelemetry.probe(this.mob,")==3,"8/3 wrapper count")
    w.check(paths[t].count("CrossedPlannerReadyAudit.beginWindow(ORIGINAL)")==1 and paths[t].count("CrossedPlannerReadyAudit.frame(f, TICK[f])")==1,"READY scope changed")
    return paths,dict(lock,ready_staged_sha256=lock["staged_sha256"],
        staged_sha256={p.relative_to(w.ROOT).as_posix():hashlib.sha256(s.encode("utf8")).hexdigest() for p,s in paths.items()},
        diagnostic_only=True,matched_performance_eligible=False,decision_source=OLD)

def summarize(runtime,fixture):
    return dict(bounded.summarize(runtime,fixture),diagnostic_only=True,matched_performance_eligible=False)

def main():
    ready.hosted()
    if sys.argv[1:]==["--verify-only"]:
        _,lock=patches()
        compile(bounded.stage_fixture(bounded.original()),"locked_terrace_fixture.py","exec")
        print("TERRACE_READY_COMPOSED_LOCK",json.dumps(lock,sort_keys=True),flush=True)
        return
    w.check(sys.argv[1:]==["--physical"],"Explicit diagnostic mode required")
    source=verify()["commit"]
    w.check(os.environ.get("CROSSED_TERRACE_APPROVED")==source,"Missing exact diagnostic approval")
    result=w.run(fixture_source=bounded.original(),fixture_stage=bounded.stage_fixture,
        observer_patches=patches,summarizer=summarize,fixture_lock=bounded.LOCK,source_verifier=verify)
    w.check(result["fixture_qualified"] and result["shutdown_qualified"],"Original fixture or shutdown failed")
    ready.analyze(w.EVIDENCE,source)
    scope=json.loads((w.EVIDENCE/"ready-audit-scope.json").read_text())
    print("TERRACE_READY_SCOPE",json.dumps(scope,sort_keys=True),flush=True)
    from collections import Counter
    events=Counter()
    for line in (w.EVIDENCE/"server-console.log").read_text().splitlines():
        m=re.search(r"TERRACE_DECISION frame=(\d+) uuid=([0-9a-f-]+) event=([A-Z_]+) ",line)
        if m:
            w.check(0<=int(m[1])<480,"Decision frame outside measurement")
            events[m[3]]+=1
    print("TERRACE_DECISION_COUNTS",json.dumps(events,sort_keys=True),flush=True)
    w.check(events["NATIVE_PROBE"]>0 and events["FRONT_WALL_RESULT"]>0,"Missing actual decision receipts")

if __name__=="__main__":main()
