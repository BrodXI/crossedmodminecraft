#!/usr/bin/env python3
"""One combined, source-locked diagnostic on the already qualified b13 production.
Original W11 fixture and measurement unchanged; observer timing is NOT acceptance."""
import hashlib
import json
import os
import re
import sys
import ready_audit_overlay as ready
import stage_w11_route_conflict as route

w=ready.w11
lifecycle=route.lifecycle
PARENT="e8ae77a0eb3c31c79daf524dfc98b7fe7e36d541"
OLD="e1857024cf298b2d90bb4912564e2c8c388a79fe"
CLAIM_PAIRS = [
    ("\t\t\t\tdimensionState.removeClaim(claim.owner());\n\t\t\t\tcontinue;",
     "\t\t\t\tcom.branrod.crossednomad.entity.ai.W11PerfTelemetry.lifecycle(mob,\"CLAIM_PREEMPTED\",\"claim=\"+claim+\"|ownerRoute=\"+ownerRoute);\n\t\t\t\tdimensionState.removeClaim(claim.owner());\n\t\t\t\tcontinue;"),
    ("|| standCell.equals(claim.actionBlock())) {\n\t\t\t\t\treturn false;",
     "|| standCell.equals(claim.actionBlock())) {\n\t\t\t\t\tcom.branrod.crossednomad.entity.ai.W11PerfTelemetry.lifecycle(mob,\"CLAIM_CONFLICT\",\"reason=COOPERATIVE_STAND|claim=\"+claim+\"|candidateBlock=\"+actionBlock+\"|candidateStand=\"+standCell+\"|candidateToken=\"+objectiveToken);\n\t\t\t\t\treturn false;"),
    ("\t\t\tif (claimsConflict(claim, actionBlock, standCell)) {\n\t\t\t\treturn false;",
     "\t\t\tif (claimsConflict(claim, actionBlock, standCell)) {\n\t\t\t\tcom.branrod.crossednomad.entity.ai.W11PerfTelemetry.lifecycle(mob,\"CLAIM_CONFLICT\",\"reason=CELL_CONFLICT|claim=\"+claim+\"|candidateBlock=\"+actionBlock+\"|candidateStand=\"+standCell+\"|candidateToken=\"+objectiveToken);\n\t\t\t\treturn false;"),
    ("\t\tdimensionState.putClaim(new TerrainClaim(",
     "\t\tTerrainClaim installedClaim = new TerrainClaim("),
    ("\t\t\t\tdimensionState.nextClaimSequence()));\n\t\t// The claim is now committed",
     "\t\t\t\tdimensionState.nextClaimSequence());\n\t\tdimensionState.putClaim(installedClaim);\n\t\tcom.branrod.crossednomad.entity.ai.W11PerfTelemetry.lifecycle(mob,\"CLAIM_INSTALLED\",\"claim=\"+installedClaim);\n\t\t// The claim is now committed")
]

def verify():
    checked=ready.verify_base()
    w.check(ready.git("rev-parse","HEAD^").decode().strip()==PARENT,"Unexpected combined parent")
    w.check(ready.blob(ready.git("show",OLD+":tools/cloud64/run_w11_lifecycle_dac0.py"))=="2f58c020d9e3e017de47e4705af7a99140fa5666","Prior lifecycle provenance")
    w.check(ready.blob(ready.git("show",OLD+":tools/cloud64/stage_w11_route_conflict.py"))=="597d4bb63194abbb4a0284d31a76ef41db4bdc6b","Prior route provenance")
    return dict(checked,diagnostic_only=True,matched_performance_eligible=False,prior_route_observer=OLD,ready_parent=PARENT)

def patches():
    checked=verify()
    initial,lock=ready.patches("w11")
    paths,sites=lifecycle.patches((initial,lock))
    paths=route.compose(paths,sites)
    # Observe actual existing claim objects once, no extra coordinator lookup.
    paths[route.COORD]=route.patch_exact(paths[route.COORD],CLAIM_PAIRS)
    for pattern in (ready.PLAN,ready.PROBE):
        w.check([m[0] for m in re.finditer(pattern,paths[w.GOAL])]==[m[0] for m in re.finditer(pattern,initial[w.GOAL])],"Combined observer changed acquisition expressions")
    w.check(paths[w.GOAL].count("W11PerfTelemetry.plan(this.mob,")==8 and paths[w.GOAL].count("W11PerfTelemetry.probe(this.mob,")==3,"Combined wrapper count")
    telemetry=paths[w.AI/"W11PerfTelemetry.java"]
    w.check(telemetry.count("CrossedPlannerReadyAudit.beginWindow(ORIGINAL)")==1 and telemetry.count("CrossedPlannerReadyAudit.frame(f, TICK[f])")==1,"READY frame scope changed")
    lock=dict(lock,ready_staged_sha256=lock["staged_sha256"],
        staged_sha256={p.relative_to(w.ROOT).as_posix():hashlib.sha256(data.encode("utf8")).hexdigest() for p,data in paths.items()},
        diagnostic_only=True,matched_performance_eligible=False,route_source=OLD,
        claim_receipts="actual conflict/preemption/installed objects; no new coordinator queries",
        lifecycle_executor_scope="actual invoking executor and both construction/breach state")
    return paths,lock

def main():
    ready.hosted()
    if sys.argv[1:]==["--verify-only"]:
        _,lock=patches()
        print("COMBINED_W11_DIAGNOSTIC_STAGED",json.dumps(lock,sort_keys=True),flush=True)
        return
    w.check(sys.argv[1:]==["--physical"],"Expected explicit physical diagnostic")
    source=verify()["commit"]
    w.check(os.environ.get("CROSSED_W11_APPROVED")==source,"Missing exact diagnostic authorization")
    verdict=w.run(observer_patches=patches,summarizer=lifecycle.summarize,source_verifier=verify)
    w.check(verdict["fixture_qualified"] and verdict["shutdown_qualified"],"Physical fixture/shutdown invalid")
    ready.analyze(w.EVIDENCE,source)

if __name__=="__main__": main()
