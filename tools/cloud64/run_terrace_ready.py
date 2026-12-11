#!/usr/bin/env python3
"""Compose the existing terrace decision observer and qualified READY overlay.
All gameplay sources at rest remain exact a688; never use timing for acceptance."""
import hashlib
import json
import os
import re
import sys
import ready_audit_overlay as ready
import run_terrace64_decision as decision

w=ready.w11
bounded=ready.terrace
PARENT="a688d27f496a9bb71baccf5054e6602198b49167"
PREVIOUS_COMBINED="f94ab319ee680a51ff1ba682620c6d8b88a4ded8"
PREVIOUS_COMBINED_BLOB="99126a897f7413887cc7e19aa0dd113bb6f1feba"
SOURCE_PINS={
    "src/main/java/com/branrod/crossednomad/entity/ai/CrossedTerrainActionExecutor.java":"d85da9ee21e94f209cde8434f8ececbcd8932be2",
    "src/main/java/com/branrod/crossednomad/util/CrossedTerrainCoordinator.java":"675f1028f164f270ddd65ed42580ecc2a9c1df58",
    "tools/cloud64/run_w11.py":"375a1e6a4fe9678aff8b99880a9967f53ebd480b",
    "tools/cloud64/run_cloud64.py":"f7d563cb94694d671ae0e90966f0b001ad043853",
    "tools/cloud64/run_terrace64.py":"1d389f02f9bf7adabe89684677bc4c9827de320b",
    "tools/cloud64/run_terrace64_bounded.py":"77aacba3d43ef4769f9139b4d784e44c694e6b7b",
    "tools/cloud64/terrace64_bounded/route-head.java.txt":"2f0e3bd6de6dcd41250cd12b0c2c70ec1802895c",
    "tools/cloud64/w11/W11PerfTelemetry.java":"3340c5290318b7ffb397d2b044072b464c1b7614",
    "tools/cloud64/w11/W11PerfTickMixin.java":"02af7c728b0c25165b2147144300c70e0c1d8d41",
    "tools/cloud64/w11/fixture.py":"c3f47b7a3684bef1dbc9d332db63b4dba6cb6f7a",
    "tools/cloud64/rcon_client.py":"485b49778caa7b2dda167053379bb9d5ba525580",
    "research/nested-experimental-sources/p43-p43-terrace-retention-fixturev3-worker6-20261109-98a794fecf7f.tar.gz":"a840811927a86f6da791050499841f30d997ba76",
}
OLD="6a953c42fede2e311194e68770ca1f4c0ff08755"
BLOB="dbf6de887e7b0d2e4600818a99136cf19bdc693c"

def verify():
    result=ready.verify_base()
    w.check(ready.git("rev-parse","HEAD^").decode().strip()==PARENT,"Unexpected diagnostic parent")
    w.check(ready.blob(ready.git("show",OLD+":tools/cloud64/run_terrace64_decision.py"))==BLOB,"Prior decision observer provenance")
    w.check(ready.blob((w.ROOT/"tools/cloud64/run_terrace64_decision.py").read_bytes())==BLOB,"Decision observer source changed")
    w.check(result["git_trees"]["src"]=="7738f95d43dcba3d5f512bd588ee8e10b8091d6d","Unexpected a688 source")
    w.check(ready.git("rev-parse","HEAD:src/main").decode().strip()=="d8e90c19bc43e658cc3da84b1439c9c0223f7e4f","Unexpected production tree")
    w.check(ready.git("merge-base",PREVIOUS_COMBINED,result["commit"]).decode().strip()==PREVIOUS_COMBINED,"Missing previous decision ancestry")
    w.check(ready.blob(ready.git("show",PREVIOUS_COMBINED+":tools/cloud64/run_terrace_ready.py"))==PREVIOUS_COMBINED_BLOB,"Previous cancel observer provenance")
    for path,digest in SOURCE_PINS.items():
        w.check(ready.git("rev-parse",PARENT+":"+path).decode().strip()==digest
                and ready.git("rev-parse",PREVIOUS_COMBINED+":"+path).decode().strip()==digest
                and ready.blob((w.ROOT/path).read_bytes())==digest,"Source/fixture pin mismatch: "+path)
    w.check(bounded.LOCK["fixture_sha256"]=="4f0b5d611c414bf00ac642ebfbeac24f62c6e4218c7ece9ce82a7b36e7efa5a2"
            and bounded.LOCK["route_sha256"]=="c8522fcba5d4bc7c4bbaabd702d774a4297da967211753d03f56ef04f3e7a26a"
            and bounded.LOCK["archived_geometry"]["sha256"]=="9857a6be6548d501b8fdf14b54de857b496d399d6e114230cc2bd226550dc0bb","Original fixture/route lock mismatch")
    return dict(result,diagnostic_only=True,matched_performance_eligible=False,decision_source=OLD,
                previous_combined=PREVIOUS_COMBINED,production_tree="d8e90c19bc43e658cc3da84b1439c9c0223f7e4f",source_pins=SOURCE_PINS)

def patches():
    verified=verify()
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
        diagnostic_only=True,matched_performance_eligible=False,decision_source=OLD,
        previous_combined=PREVIOUS_COMBINED,source_pins=SOURCE_PINS,production_tree=verified["production_tree"])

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
