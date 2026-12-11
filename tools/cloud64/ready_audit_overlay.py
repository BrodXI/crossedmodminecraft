#!/usr/bin/env python3
"""Diagnostic-only overlay; at-rest source remains exact a688. Never run on a local machine."""
import argparse
import csv
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import uuid

import run_w11 as w11
import run_terrace64_bounded as terrace

ROOT = w11.ROOT
BASE = "a688d27f496a9bb71baccf5054e6602198b49167"
HISTORICAL_BASE = "b13a0de9ad53c8890dbb8ffe09b70a1e8c8ceeab"
FOREIGN_QUALIFIED = "1c1ece48a757bd6bfec38f84e99114d362deb728"
QUALIFIED = "2d2df42be0f4b5fafd481fe98e9309480fc53908"
BASE_TREES = {
    "src": "7738f95d43dcba3d5f512bd588ee8e10b8091d6d",
    "build.gradle": "c41741151989ef572ff602e2d72e67a1f5c92ce4",
    "settings.gradle": "90780887c8e735098d33b1eb1481038a28c5890c",
    "gradle.properties": "fb8629ae74ea25389894c2e56c76ee399fab62d0",
    "gradle": "d3f1a91173103c4364d6f9a706279624d12926ed",
    "gradlew": "b9bb139f790567973216cd313e69ae65789c3754",
}
AI = "src/main/java/com/branrod/crossednomad/entity/ai/"
TEST = "src/test/java/com/branrod/crossednomad/entity/ai/"
MOD = "src/main/java/com/branrod/crossednomad/CrossedNomad.java"
GOAL = AI+"CrossedTraversalGoal.java"
FAIR = AI+"CrossedFairPlannerBudget.java"
AUDIT = AI+"CrossedPlannerReadyAudit.java"
REPLAY = TEST+"PlannerReadyTraceAudit.java"
SCOPE_ASSET = "tools/cloud64/ready_audit/CrossedPlannerReadyAudit.java"
BASE_BLOBS = {GOAL:"8d5668ddd3cc20d62931d57a15a7cc4b0b120596",
              FAIR:"4819bac1676c8bbde0967363c65c3c09cb1920ee",
              AI+"TraversalProbeBudget.java":"7af875d820bef5169b338f6a756aa07f80fba60b",
              MOD:"f867c49a4d865be2a81e309ab24dd61d48f71677"}
QUALIFIED_BLOBS = {GOAL:"e9fea2d93ec29f9a272a8dc14a4d6cb20df4d989",
                   FAIR:"ff5da7eb78835a32c522a0f1307f96807870a836",
                   MOD:"3e24892de794b53d7aab95a5f687876509e5f1b9",
                   AUDIT:"67636cd23c8ee854d2a5f53a08fe321f4c2c4049",
                   REPLAY:"9c3fecb9173df5d9e2909a94cd7cb47056e1eb9e",
                   TEST+"PlannerReadyTraceAuditTest.java":"833737533cac5e87b080dfdfe503e4743798b51f"}
SCOPE_BLOB = "33321f43b8dd236aff75dc4bbe5b83a028246899"
PLAN = r"tryAcquirePlannerSlot\(world(?:,\s*PlannerSite\.[A-Z0-9_]+)?\)"
PROBE = r"acquireProbe\(world,\s*now,\s*([A-Za-z0-9_]+|\d+),\s*(?:invalidated|false)\)"
check, once = w11.check, w11.once

def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT)

def blob(data):
    return hashlib.sha1(b"blob "+str(len(data)).encode()+b"\0"+data).hexdigest()

def locked(ref,path,digest):
    data=git("show",ref+":"+path)
    check(blob(data)==digest, "Pinned blob mismatch: "+path)
    return data.decode("utf8")

# Exact six anchored diagnostic-only edits, independently reconstructing the
# qualified 2d2 Goal byte-for-byte before applying to the materially improved Goal.
GOAL_TRACE_EDITS = [
    [
        "private void p43RecordSchedulerTrace(String event) {\n",
        "private void p43RecordSchedulerTrace(String event) {\n\t\tif (CrossedPlannerReadyAudit.ENABLED) CrossedPlannerReadyAudit.record(\"PLANNER\", event);\n\t\tif (!this.p43SchedulerTraceEnabled) return;\n"
    ],
    [
        "\t\treturn acquireProbe(\n\t\t\t\tPROBE_BUDGETS.computeIfAbsent(world.getServer(), ignored -> new TraversalProbeBudget(MAX_PROBES_PER_SERVER_TICK)),\n\t\t\t\tthis.mob.getId(), now, sharedServerTick, cost, invalidated);\n",
        "\t\tboolean admitted = acquireProbe(\n\t\t\t\tPROBE_BUDGETS.computeIfAbsent(world.getServer(), ignored -> new TraversalProbeBudget(MAX_PROBES_PER_SERVER_TICK)),\n\t\t\t\tthis.mob.getId(), now, sharedServerTick, cost, invalidated);\n\t\tif (CrossedPlannerReadyAudit.ENABLED) {\n\t\t\tCrossedPlannerReadyAudit.record(\"PROBE\", \"tick=\" + sharedServerTick\n\t\t\t\t\t+ \" entityId=\" + this.mob.getId() + \" uuid=\" + this.mob.getUuid()\n\t\t\t\t\t+ \" site=SHARED_PROBE_BUDGET cost=\" + cost + \" invalidated=\" + invalidated\n\t\t\t\t\t+ \" admitted=\" + admitted);\n\t\t}\n\t\treturn admitted;\n"
    ],
    [
        "String traceContext = this.p43SchedulerTraceEnabled\n",
        "String traceContext = (this.p43SchedulerTraceEnabled || CrossedPlannerReadyAudit.ENABLED)\n"
    ],
    [
        "CrossedFairPlannerBudget.TraceSink traceSink = this.p43SchedulerTraceEnabled\n",
        "CrossedFairPlannerBudget.TraceSink traceSink = (this.p43SchedulerTraceEnabled || CrossedPlannerReadyAudit.ENABLED)\n"
    ],
    [
        "if (this.p43SchedulerTraceEnabled) {\n\t\t\t\t\tbudget.revoke",
        "if (this.p43SchedulerTraceEnabled || CrossedPlannerReadyAudit.ENABLED) {\n\t\t\t\t\tbudget.revoke"
    ],
    [
        "public static synchronized void clearPlannerBudget() {\n",
        "public static synchronized void clearPlannerBudget() {\n\t\tif (CrossedPlannerReadyAudit.ENABLED) CrossedPlannerReadyAudit.budgetCleared();\n"
    ]
]
def trace_goal(source):
    for before,after in GOAL_TRACE_EDITS:
        source=once(source,before,after)
    return source

def verify_base():
    checked=w11.verify_checked_out_source()
    check(all(checked["git_trees"][p]==v for p,v in BASE_TREES.items()),"Overlay at-rest tree differs from a688")
    for p, h in BASE_BLOBS.items():
        check(blob((ROOT/p).read_bytes())==h,"Base working source changed: "+p)
        locked(BASE,p,h)
        if p!=GOAL:
            locked(HISTORICAL_BASE,p,h)
    check(git("merge-base",BASE,checked["commit"]).decode().strip()==BASE,"Missing a688 ancestry")
    check(git("merge-base",QUALIFIED,checked["commit"]).decode().strip()==QUALIFIED,"Missing exact qualified audit ancestry")
    for p,h in QUALIFIED_BLOBS.items(): locked(QUALIFIED,p,h)
    check(git("merge-base",FOREIGN_QUALIFIED,checked["commit"]).decode().strip()==FOREIGN_QUALIFIED,"Missing foreign-qualified ancestry")
    old_goal=locked(HISTORICAL_BASE,GOAL,"49608eabc054dcf9bb07e17878f1da91446c663c")
    check(trace_goal(old_goal)==locked(QUALIFIED,GOAL,QUALIFIED_BLOBS[GOAL]),"Qualified Goal trace delta reconstruction mismatch")
    check(blob((ROOT/SCOPE_ASSET).read_bytes())==SCOPE_BLOB,"Scoped audit asset changed")
    return checked

def patches(scenario):
    checked=verify_base()
    original, sites=(w11.patches() if scenario=="w11" else terrace.patches())
    if scenario=="terrace64-bounded":
        fixture=terrace.original()
        compile(terrace.stage_fixture(fixture),"terrace64_bounded_fixture.py","exec")
        check('Tags:["V7M{number}"],PersistenceRequired:1b' in fixture and "NoAI:1b" not in fixture,
              "Expected live original terrace summon source")
    check(sites["planner_callsites"]==8 and sites["probe_callsites"]==3,"Expected 8/3 original callsites")
    paths=dict(original)
    goal=trace_goal(locked(BASE,GOAL,BASE_BLOBS[GOAL]))
    # Scope only existing actual acquisition entry points. Keep exact old call
    # expressions for the original harness's independent 8/3 accounting.
    goal=once(goal, "String traceContext = (this.p43SchedulerTraceEnabled || CrossedPlannerReadyAudit.ENABLED)",
              "if (CrossedPlannerReadyAudit.ENABLED) CrossedPlannerReadyAudit.acceptCaller(this.mob, serverTick, site.name());\n\t\tString traceContext = (this.p43SchedulerTraceEnabled || CrossedPlannerReadyAudit.ENABLED && CrossedPlannerReadyAudit.capturing())")
    goal=once(goal, "TraceSink traceSink = (this.p43SchedulerTraceEnabled || CrossedPlannerReadyAudit.ENABLED)",
              "TraceSink traceSink = (this.p43SchedulerTraceEnabled || CrossedPlannerReadyAudit.ENABLED && CrossedPlannerReadyAudit.capturing())")
    goal=once(goal, "if (this.p43SchedulerTraceEnabled || CrossedPlannerReadyAudit.ENABLED) {\n\t\t\t\t\tbudget.revoke",
              "if (this.p43SchedulerTraceEnabled || CrossedPlannerReadyAudit.ENABLED && CrossedPlannerReadyAudit.capturing()) {\n\t\t\t\t\tbudget.revoke")
    goal=once(goal, "boolean admitted = acquireProbe(\n",
              "if (CrossedPlannerReadyAudit.ENABLED) CrossedPlannerReadyAudit.acceptCaller(this.mob, sharedServerTick, \"SHARED_PROBE_BUDGET\");\n\t\tboolean admitted = acquireProbe(\n")
    goal=once(goal, 'if (CrossedPlannerReadyAudit.ENABLED) {\n\t\t\tCrossedPlannerReadyAudit.record("PROBE",',
              'if (CrossedPlannerReadyAudit.ENABLED && CrossedPlannerReadyAudit.capturing()) {\n\t\t\tCrossedPlannerReadyAudit.record("PROBE",')
    goal,np=re.subn(PLAN,lambda m:"W11PerfTelemetry.plan(this.mob, world.getServer().getOverworld().getTime(), "+m[0]+")",goal)
    goal,nq=re.subn(PROBE,lambda m:"W11PerfTelemetry.probe(this.mob, "+m[1]+", "+m[0]+")",goal)
    check((np,nq)==(8,3) and len(re.findall(r"tryAcquirePlannerSlot\(world\b",goal))==8
          and len(re.findall(r"acquireProbe\(world\b",goal))==3,"Overlay changed callsite count")
    # Verify exact original wrapped call expression multiset and order.
    for pattern in (PLAN,PROBE):
        check([m[0] for m in re.finditer(pattern,goal)]==[m[0] for m in re.finditer(pattern,original[ROOT/GOAL])],
              "Original acquisition expression changed")
    fair=locked(QUALIFIED,FAIR,QUALIFIED_BLOBS[FAIR])
    fair=once(fair,"                Ticket ticket = entry.getValue();",
              "                Ticket ticket = entry.getValue();\n                W11PerfTelemetry.ticket(entry.getKey().uuid(), now - ticket.firstDeniedTick, false);")
    fair=once(fair,"        this.used++;\n        pending.remove(caller);",
              "        this.used++;\n        if (existing != null) W11PerfTelemetry.ticket(caller.uuid(), now - existing.firstDeniedTick, true);\n        pending.remove(caller);")
    paths[ROOT/GOAL]=goal
    paths[ROOT/FAIR]=fair
    for p in (MOD,REPLAY,TEST+"PlannerReadyTraceAuditTest.java"):
        paths[ROOT/p]=locked(QUALIFIED,p,QUALIFIED_BLOBS[p])
    paths[ROOT/AUDIT]=(ROOT/SCOPE_ASSET).read_text(encoding="utf8")
    telemetry=w11.AI/"W11PerfTelemetry.java"
    paths[telemetry]=once(paths[telemetry],"            runnerUuid = p.getUuid();",
                         "            CrossedPlannerReadyAudit.beginWindow(ORIGINAL);\n            runnerUuid = p.getUuid();")
    paths[telemetry]=once(paths[telemetry],"        startedNanos = 0;",
                         "        CrossedPlannerReadyAudit.frame(f, TICK[f]);\n        startedNanos = 0;")
    gradle=ROOT/"build.gradle"
    paths[gradle]+='\nloom { runs { server {\n    vmArg "-Dcrossed_nomad.ready_audit=true"\n    vmArg "-Dcrossed_nomad.ready_audit.source='+checked["commit"]+'"\n} } }\n'
    lock={"base":BASE,"qualified_trace":QUALIFIED,"foreign_qualified":FOREIGN_QUALIFIED,"overlay_commit":checked["commit"],
          "scenario":scenario,"scope":"diagnostic_only_original64_first480_not_matched_or_playable",
          "base_trees":BASE_TREES,"base_blobs":BASE_BLOBS,"qualified_blobs":QUALIFIED_BLOBS,
          "scope_asset":SCOPE_BLOB,
          "staged_sha256":{p.relative_to(ROOT).as_posix():hashlib.sha256(s.encode("utf8")).hexdigest() for p,s in paths.items()},
          "original_staged_sha256":{p.relative_to(ROOT).as_posix():hashlib.sha256(s.encode("utf8")).hexdigest() for p,s in original.items()},
          **sites}
    return paths, lock

TRACE="P43_READY_TRACE "
SCOPE="P43_READY_SCOPE "
CALL="P43_READY_CALL "
def fields(raw):
    result={}
    for part in raw.strip().split():
        key,sep,value=part.partition("=")
        check(sep and key and value and key not in result,"Malformed/duplicate trace field")
        result[key]=value
    return result

def audit_scope(lines,ticks,identities,source):
    check(re.fullmatch(r"[0-9a-f]{40}",source) is not None,"Bad source")
    check(len(identities)==64 and [int(r["slot"]) for r in identities]==list(range(64)),"Missing original64 slots")
    census=[str(uuid.UUID(r["uuid"])) for r in identities]
    check(len(set(census))==64,"Duplicate original64 UUID")
    original_slots={u:i for i,u in enumerate(census)}
    counts={u:[0,0,0,0] for u in census}
    caller_slots={}; entity_ids={}; entity_uuids={}
    foreign_counts={}; first_foreign=None; first_foreign_seen=False
    pending_call=None; call_order=0
    global_totals=[0,0,0,0]; prewindow_totals=[0,0,0,0]
    check(len(ticks)>=480,"Missing measured frame")
    expected=ticks[:480]
    tick_ids=[int(t["tick"]) for t in expected]
    check(tick_ids==list(range(tick_ids[0],tick_ids[0]+480)),"Nonconsecutive physical ticks")
    order=0; frames=0; started=False; window=False; ended=False
    frame_rows=[]; prewindow=None
    def accumulate(totals,values):
        for i,v in enumerate(values): totals[i]+=v
    for line in lines:
        marker=TRACE if TRACE in line else SCOPE if SCOPE in line else CALL if CALL in line else None
        if marker is None: continue
        row=fields(line.split(marker,1)[1]); kind=row["kind"]
        check(not ended,"Event after sealed window")
        if marker==TRACE and kind=="START":
            check(not started and row["source"]==source and row["schema"]=="1","Invalid START")
            started=True; continue
        check(started,"Missing START")
        if marker==TRACE and kind=="INVALID": raise RuntimeError("Capture invalid: "+row.get("reason","unknown"))
        if marker==CALL and kind=="ACTUAL":
            check(pending_call is None and frames<480,"Overlapping actual entry")
            call_order+=1
            check(int(row["callOrder"])==call_order and int(row["afterOrder"])==order,"Caller order mismatch")
            u=str(uuid.UUID(row["uuid"])); eid=int(row["entityId"]); slot=int(row["slot"])
            check(u==row["uuid"] and slot==original_slots.get(u,-1),"Actual entry/census slot mismatch")
            check(row["named"] in ("true","false") and int(row["slotCount"])==(1 if slot>=0 else 0)
                  and (slot<0 or row["named"]=="true"),"Invalid caller classification")
            check(row["tagsTruncated"] in ("true","false") and int(row["tagCount"])>=0
                  and row["type"] and row["javaClass"] and row["tags"],"Missing caller metadata")
            check(row["provenance"]==("ACTUAL_PROBE_ENTRY" if row["site"]=="SHARED_PROBE_BUDGET" else "ACTUAL_PLANNER_ENTRY"),
                  "Unexpected caller provenance")
            check(caller_slots.setdefault(u,slot)==slot and entity_ids.setdefault(u,eid)==eid
                  and entity_uuids.setdefault(eid,u)==u,"Actor ID/slot changed/reused")
            if slot<0 and first_foreign is None: first_foreign=dict(row,phase="MEASURED" if window else "PREWINDOW")
            pending_call=row; continue
        if marker==SCOPE and kind=="FIRST_FOREIGN":
            check(first_foreign is not None and not first_foreign_seen and pending_call is not None
                  and {k:v for k,v in row.items() if k!="kind"}=={k:v for k,v in pending_call.items() if k!="kind"}
                  and int(row["slot"])<0,"Foreign first caller receipt mismatch")
            first_foreign_seen=True; continue
        if marker==SCOPE and kind=="WINDOW":
            check(not window and pending_call is None and int(row["afterOrder"])==order and row["uuids"].split(",")==census,"Original census mismatch")
            window=True; prewindow=order; continue
        if marker==SCOPE and kind=="FRAME":
            check(window and pending_call is None and frames<480 and int(row["index"])==frames and int(row["afterOrder"])==order,
                  "Frame boundary mismatch")
            t=expected[frames]; tick=int(t["tick"])
            check(int(row["tick"])==tick and int(t["named_count"])==64 and int(t["bad_identity"])==0
                  and t["survival"]=="true","Physical frame identity/time failed")
            totals=[0,0,0,0]
            for event,values in frame_rows:
                check(int(event["tick"])==tick,"Trace row outside original tick")
                accumulate(totals,values)
                if event["uuid"] in counts: accumulate(counts[event["uuid"]],values)
                elif any(values): accumulate(foreign_counts.setdefault(event["uuid"],[0,0,0,0]),values)
            check(totals==[int(t[k]) for k in ("planner_calls","planner_admits","probe_calls","probe_units")],
                  "Global 8/3 acquisition accounting mismatch at frame "+str(frames))
            check(totals[1]<=4 and totals[3]<=32,"4/32 cap exceeded")
            accumulate(global_totals,totals)
            frames+=1; frame_rows=[]; continue
        if marker==TRACE and kind=="END":
            check(window and pending_call is None and frames==480 and not frame_rows and row["source"]==source
                  and int(row["events"])==order,"Invalid END")
            ended=True; continue
        check(marker==TRACE and kind in ("PLANNER","PROBE") and frames<480,"Unexpected trace event")
        order+=1
        check(int(row["auditOrder"])==order,"Trace gap/reorder")
        u=str(uuid.UUID(row["uuid"])); eid=int(row["entityId"])
        check(u==row["uuid"] and entity_ids.get(u)==eid and entity_uuids.get(eid)==u,"Unbound trace actor")
        values=[0,0,0,0]
        if kind=="PROBE":
            check(row["admitted"] in ("true","false"),"Invalid probe outcome")
            cost=int(row["cost"])
            check(1<=cost<=32,"Invalid probe cost")
            values=[0,0,1,cost if row["admitted"]=="true" else 0]
        elif row["event"] in ("REAL_REQUEST_ADMITTED","REAL_REQUEST_DENIED"):
            values=[1,int(row["event"]=="REAL_REQUEST_ADMITTED"),0,0]
        if any(values):
            check(pending_call is not None and all(row[k]==pending_call[k] for k in ("uuid","entityId","tick","site")),
                  "Real outcome missing/mismatched actual entry")
            pending_call=None
        if window: frame_rows.append((row,values))
        else: accumulate(prewindow_totals,values)
    check(started and window and ended and frames==480 and order>0,"Incomplete capture")
    check((first_foreign is not None)==first_foreign_seen,"Missing first foreign caller receipt")
    for r in identities:
        actual=counts[r["uuid"]]
        expect=[int(r[k]) for k in ("requests","admitted","probe_calls","probe_units")]
        check(actual==expect and int(r["denied"])==actual[0]-actual[1],"Original actor accounting mismatch slot "+r["slot"])
    keys=("planner_requests","planner_admissions","probe_requests","probe_units")
    original_totals=[sum(v[i] for v in counts.values()) for i in range(4)]
    foreign_totals=[sum(v[i] for v in foreign_counts.values()) for i in range(4)]
    check(global_totals==[a+b for a,b in zip(original_totals,foreign_totals)],"Global/original/foreign reconciliation failed")
    return {"scope_verified":True,"source":source,"events":order,"actual_entries":call_order,
            "prewindow_events":prewindow,"frames":frames,"original64_uuids":census,
            "first_foreign":first_foreign,"foreign_measured_by_uuid":foreign_counts,
            "prewindow_totals":dict(zip(keys,prewindow_totals)),
            "global_measured_totals":dict(zip(keys,global_totals)),
            "foreign_measured_totals":dict(zip(keys,foreign_totals)),
            **dict(zip(keys,original_totals))}

def hosted():
    check(os.environ.get("GITHUB_ACTIONS")=="true" and os.environ.get("RUNNER_ENVIRONMENT")=="github-hosted"
          and sys.platform=="linux" and Path(os.environ.get("GITHUB_WORKSPACE","")).resolve()==ROOT.resolve(),
          "Hosted-only source staging")

def read_csv(path):
    with path.open(encoding="utf8",newline="") as f: return list(csv.DictReader(f))

def analyze(evidence,source):
    log=evidence/"server-console.log"
    lines=log.read_text(encoding="utf8").splitlines()
    verdict=audit_scope(lines,read_csv(evidence/"w11-ticks.csv"),read_csv(evidence/"w11-identity.csv"),source)
    # Independently replay the full exact, qualified Java parser, not just measured counts.
    receipt=subprocess.run(["java",str(ROOT/REPLAY),str(log),source],cwd=ROOT,text=True,capture_output=True)
    (evidence/"ready-audit-java.txt").write_text(receipt.stdout+receipt.stderr,encoding="utf8")
    verdict["java_replay_exit"]=receipt.returncode
    (evidence/"ready-audit-scope.json").write_text(json.dumps(verdict,indent=2)+"\n",encoding="utf8")
    check(receipt.returncode==0,"Qualified Java replay rejected capture or proved RED; retain raw evidence")

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--scenario",choices=("w11","terrace64-bounded"),required=True)
    modes=p.add_mutually_exclusive_group(required=True)
    modes.add_argument("--verify-only",action="store_true")
    modes.add_argument("--stage-compile-only",action="store_true")
    modes.add_argument("--physical",action="store_true")
    args=p.parse_args()
    hosted()
    paths,lock=patches(args.scenario)
    print("READY_OVERLAY_SOURCE_LOCK",json.dumps(lock,sort_keys=True),flush=True)
    if args.verify_only: return
    if args.stage_compile_only:
        for path,data in paths.items(): path.write_text(data,encoding="utf8")
        out=ROOT/"build/ready-audit-overlay"
        out.mkdir(parents=True,exist_ok=True)
        (out/"source-lock.json").write_text(json.dumps(lock,indent=2)+"\n",encoding="utf8")
        return
    # No workflow dispatches this mode. Prime must explicitly authorize and
    # provide the exact overlay SHA for a prospective, workload-relevant run.
    check(os.environ.get("CROSSED_READY_APPROVED_OVERLAY")==lock["overlay_commit"],"Missing exact approved overlay SHA")
    if args.scenario=="w11":
        result=w11.run(observer_patches=lambda:(paths,lock),source_verifier=verify_base)
    else:
        result=w11.run(fixture_source=terrace.original(),fixture_stage=terrace.stage_fixture,
                      observer_patches=lambda:(paths,lock),summarizer=terrace.summarize,
                      fixture_lock=terrace.LOCK,source_verifier=verify_base)
    check(result["fixture_qualified"] and result["shutdown_qualified"],"Original physical/shutdown checks failed")
    analyze(w11.EVIDENCE,lock["overlay_commit"])

if __name__=="__main__": main()
