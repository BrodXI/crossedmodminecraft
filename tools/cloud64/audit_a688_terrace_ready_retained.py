#!/usr/bin/env python3
"""Retained-only bounded terrace physical and sealed trace analysis, never launch Minecraft."""
import collections
import hashlib
import json
import re
import subprocess
import sys
from pathlib import Path
import run_w11 as w
import run_terrace64_bounded as bounded
import ready_audit_overlay as ready

SOURCE="b8588ca0544ece8a534a1a4a05374ac77db6a610"
BASE="a688d27f496a9bb71baccf5054e6602198b49167"
EXPECTED={
    "w11-ticks.csv":"bfafa81de3f2b93f5dcc8c591a5c9780a95cb8b75a99ff4b1a5d61827a12c2b1",
    "w11-actors.csv":"ab979f80738ba9282c53e4f0ddfff620a1144691564ece35c5e3bb598b089b67",
    "w11-identity.csv":"f2430f81ea201de5184982a170f095bf357419ae879051606b1fc2cef97cb2dd",
    "w11-closed.ack":"b8b1e44efe0f623ba24552e670af2b6b1f17d92235e8511915ba26a0a55a9e97",
    "server.jfr":"2c765d3f0dc1eb1eb7061f658669393015aa3d81e3797d05195ec836c2d9cfd8",
}
def check(value,message):
    if not value: raise RuntimeError(message)
def sha(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def emit(name,row): print(name,json.dumps(row,sort_keys=True),flush=True)

archive,out=map(Path,sys.argv[1:])
out.mkdir(parents=True,exist_ok=True)
roots=list(archive.rglob("w11-verdict.json"))
check(len(roots)==1,"Unique final verdict required")
p=roots[0].parent
v=json.loads(roots[0].read_text())
m=json.loads((p/"w11-measured-verdict.json").read_text())
check(v==dict(m,shutdown_qualified=True) and not m["shutdown_qualified"],"Shutdown receipt mismatch")
check({k:sha(p/k) for k in EXPECTED}==EXPECTED,"Raw evidence hash mismatch")
lock=json.loads((p/"source-lock.json").read_text())
check(v["source_lock"]==lock and lock["unmodified_source"]["commit"]==SOURCE,"Exact runtime source mismatch")
check(lock["base"]==BASE and lock["overlay_commit"]==SOURCE and lock["diagnostic_only"] and not lock["matched_performance_eligible"],"Overlay provenance mismatch")
check(lock["checked_out_source"]["commit"]==SOURCE and lock["checked_out_source"]["git_trees"]==ready.BASE_TREES,"Unexpected at-rest production receipt")
check(all(ready.git("rev-parse",SOURCE+":"+k).decode().strip()==value for k,value in ready.BASE_TREES.items()),"Pinned commit tree mismatch")
check(lock["planner_callsites"]==8 and lock["probe_callsites"]==3,"Callsite census")
check(lock["bounded_route_lock"]==bounded.LOCK and lock["asset_locks"]==w.LOCKS,"Original route/asset locks")
check(v["raw_sha256"]=={k:EXPECTED[k] for k in w.NAMES} and v["jfr_sha256"]==EXPECTED["server.jfr"],"Verdict hashes mismatch")
w.verify_assets()
check((p/"fixture"/"fixture.py").read_text()==bounded.stage_fixture(bounded.original()),"Original archived fixture changed")
check(sha(p/"fixture"/"fixture.py")==lock["actual_fixture_sha256"],"Fixture digest mismatch")
actual=bounded.summarize(p,p/"fixture")
# Match the original verdict JSON encoding, including tuple-valued runner positions.
# Exact numeric and structural equality is still required; never discard a field.
actual=json.loads(json.dumps(actual))
differences=[k for k,value in actual.items() if k not in v or v[k]!=value]
check(not differences,"Recomputed physical verdict differs: "+repr(differences))
ticks,actors,ids=w.closed(p)
check(len(ids)==64 and len(ticks)==480 and len(actors)==30720,"Original identity/measurement denominator")
requesters=[r for r in ids if int(r["requests"])>0]
admitted=[r for r in requesters if int(r["admitted"])>0]
missing=[r for r in requesters if int(r["admitted"])==0]

check(v["fixture_qualified"] and all(v["physical_checks"].values()),"Physical qualification failed")
check(lock["scope_asset"]==ready.SCOPE_BLOB and lock["foreign_qualified"]==ready.FOREIGN_QUALIFIED
      and lock["previous_combined"]=="f94ab319ee680a51ff1ba682620c6d8b88a4ded8"
      and lock["production_tree"]=="d8e90c19bc43e658cc3da84b1439c9c0223f7e4f","Combined provenance mismatch")
for path,digest in lock["source_pins"].items():
    check(ready.git("rev-parse",SOURCE+":"+path).decode().strip()==digest,"Source pin mismatch "+path)
check(lock["base_blobs"]==ready.BASE_BLOBS and lock["qualified_blobs"]==ready.QUALIFIED_BLOBS,"Observer source pins mismatch")
check(ready.blob((w.ROOT/"tools/cloud64/ready_audit_overlay.py").read_bytes())=="9ad44e47028bf47a3bf0bc9b678fe04d6a415f36","Wrong scope parser")
check(ready.blob((w.ROOT/"tools/cloud64/ready_audit/CrossedPlannerReadyAudit.java").read_bytes())==ready.SCOPE_BLOB,"Wrong scope sink")
check(ready.blob((w.ROOT/"tools/cloud64/run_terrace_ready.py").read_bytes())=="ddd34ac101d13face84034d2b94f5c25ddd3f831","Wrong combined driver")
check(ready.blob((w.ROOT/"tools/cloud64/run_terrace64_decision.py").read_bytes())=="dbf6de887e7b0d2e4600818a99136cf19bdc693c","Wrong decision observer")
log=p/"server-console.log"
lines=log.read_text(encoding="utf8").splitlines()
scope=ready.audit_scope(lines,ticks,ids,SOURCE)
scope["java_replay_exit"]=0
retained_scope=json.loads((p/"ready-audit-scope.json").read_text())
check(scope==retained_scope,"Recomputed scope differs from retained scope")
check(scope["scope_verified"] and scope["events"]==10009 and scope["actual_entries"]==9192 and scope["frames"]==480,"Unexpected scope totals")
check(scope["first_foreign"] is None and not scope["foreign_measured_by_uuid"] and scope["prewindow_events"]==0,"Unexpected foreign/prewindow provenance")
expected_counts={"planner_requests":502,"planner_admissions":312,"probe_requests":8690,"probe_units":6611}
check(scope["global_measured_totals"]==expected_counts and all(scope[k]==v for k,v in expected_counts.items()),"Unexpected scope accounting")
check(all(v==0 for v in scope["prewindow_totals"].values()) and all(v==0 for v in scope["foreign_measured_totals"].values()),"Foreign/prewindow counts")
java_src=out/"PlannerReadyTraceAudit.java"
java_src.write_text(ready.locked(ready.QUALIFIED,ready.REPLAY,ready.QUALIFIED_BLOBS[ready.REPLAY]),encoding="utf8")
java=subprocess.run(["java",str(java_src),str(log),SOURCE],capture_output=True,text=True)
java_src.unlink()
report=java.stdout.strip()
retained_report=(p/"ready-audit-java.txt").read_text().strip()
(out/"ready-java-replay.txt").write_text(java.stdout+java.stderr)
(out/"ready-java-original.txt").write_text(retained_report+"\n")
check(java.returncode==0 and not java.stderr and report.startswith("Report[") and report.endswith("violations=[]]"),"Replay failure or actual RED")
check(retained_report.startswith("Report[") and retained_report.endswith("violations=[]]"),"Retained Java report not GREEN")
def report_counts(s):
    return {k:int(v) for k,v in re.findall(r"\b(events|requests|admissions|denials|probeRequests|probeAdmissions|probeUnits)=(\d+)",s.split(", actorSites=")[0])}
rc=report_counts(report)
check(rc==report_counts(retained_report),"Java counters differ")
check(rc["events"]==scope["events"] and rc["requests"]==502 and rc["admissions"]==312 and rc["denials"]==190 and rc["probeRequests"]==8690 and rc["probeUnits"]==6611,"Java versus scope mismatch")
# Map iteration order is not stable across JVMs. Preserve both full reports and
# independently compare counts, violation array and every per-actor site count.
def actor_sites(s):
    field=s.split("actorSites=",1)[1].split(", consecutiveReadySnapshotTicks=",1)[0]
    entries=re.findall(r"Actor\[id=(\d+), uuid=([0-9a-f-]+)\]=\{([^}]*)\}",field)
    result={}
    for eid,u,values in entries:
        check(u not in result,"Duplicate actor in replay")
        result[u]={"id":int(eid),"sites":{k:int(v) for k,v in re.findall(r"([A-Z_]+:[A-Z]+)=(\d+)",values)}}
    return result
def ready_streaks(s):
    field=s.split("consecutiveReadySnapshotTicks=",1)[1].split(", violations=",1)[0]
    return {(u,int(eid),int(seq)):int(n) for eid,u,seq,n in re.findall(r"TicketKey\[actor=Actor\[id=(\d+), uuid=([0-9a-f-]+)\], sequence=(\d+)\]=(\d+)",field)}
sites=actor_sites(report)
check(sites==actor_sites(retained_report) and sites,"Java actorSites mismatch")
streaks=ready_streaks(report)
check(streaks==ready_streaks(retained_report),"Java ticket streak mismatch")
check(set(sites)<=set(scope["original64_uuids"]),"Unexpected Java actor")
for r in ids:
    actor=sites.get(r["uuid"],{}).get("sites",{})
    check(sum(v for k,v in actor.items() if not k.startswith("PROBE:") and k.endswith(":ADMITTED"))==int(r["admitted"]),"Actor Java admission mismatch")
    check(sum(v for k,v in actor.items() if not k.startswith("PROBE:"))==int(r["requests"]),"Actor Java request mismatch")
    check(sum(v for k,v in actor.items() if k.startswith("PROBE:"))==int(r["probe_calls"]),"Actor Java probe mismatch")
(out/"scope.json").write_text(json.dumps(scope,indent=2))
(out/"actor-census.json").write_text(json.dumps(ids,indent=2))
raw_hashes=dict(EXPECTED)
for name in ("source-lock.json","server-console.log","ready-audit-scope.json","ready-audit-java.txt","w11-verdict.json","w11-measured-verdict.json","fixture/fixture.py"):
    raw_hashes[name]=sha(p/name)
emit("TERRACE_AUDIT_HASHES",raw_hashes)
emit("TERRACE_AUDIT_PHYSICAL",dict(source=SOURCE,base=BASE,frames=len(ticks),actors=len(ids),actor_ticks=len(actors),requesters=len(requesters),admitted=len(admitted),missing=missing,never_requested=[int(r["slot"]) for r in ids if int(r["requests"])==0],planner_peak=v["planner_peak"],probe_peak=v["probe_peak"],near6=v["near6_pairs"],near10=v["near10_pairs"],upper=v["upper_ground_pairs"],phases=v["actor_phase_pairs"],runner_phases=v["runner_phase_ticks"],tps=v["tps"],diagnostic_only=True))
emit("TERRACE_AUDIT_READY",dict(source=SOURCE,scope_verified=True,java_exit=java.returncode,violations=[],counts=rc,actual_entries=scope["actual_entries"],prewindow_events=scope["prewindow_events"],first_foreign=scope["first_foreign"],foreign_measured_totals=scope["foreign_measured_totals"],global_measured_totals=scope["global_measured_totals"],ticket_count=len(streaks),max_observed_ready_streak=max(streaks.values(),default=0),actor_sites_count=len(sites)))
slots={r["uuid"]:int(r["slot"]) for r in ids}
counts=collections.Counter()
per=collections.defaultdict(collections.Counter)
receipts=[]
foreign=[]
for j,l in enumerate(lines):
    hit=re.search(r"TERRACE_DECISION frame=(\d+) uuid=([0-9a-f-]+) event=([A-Z_]+) (.*)",l)
    if not hit: continue
    f,u,event,detail=hit.groups(); f=int(f)
    check(0<=f<480,"Decision frame outside exact window")
    row=dict(line=j+1,frame=f,uuid=u,event=event,detail=detail)
    if u not in slots: foreign.append(row); continue
    row["slot"]=slots[u]
    counts[event]+=1; per[slots[u]][event]+=1; receipts.append(row)
(out/"terrace-decisions.json").write_text(json.dumps(receipts,indent=2))
(out/"foreign-decision-events.json").write_text(json.dumps(foreign,indent=2))
emit("TERRACE_AUDIT_DECISIONS",dict(counts=counts,original_actor_coverage=len(per),foreign_events=len(foreign),missing_admission_slots=[dict(slot=int(r["slot"]),counts=per[int(r["slot"])]) for r in missing]))
for event in ("FRONT_WALL_ADMITTED","FRONT_WALL_RESULT","FAILED_PROBE_SHARED_ROUTE_YIELD","EXACT_ROUTE_CONFLICT","TASK_CANCEL","PAID_COMMIT","GROUNDED_PAID_CONTACT","COMPLETED_STAIR_SELECTED_EQUIPPED","COMPLETED_STAIR_SELECTED_UNEQUIPPED","COMPLETED_STEP_SELECTED"):
    selected=[r for r in receipts if r["event"]==event]
    emit("TERRACE_AUDIT_TIMELINE",dict(event=event,count=len(selected),first=selected[0] if selected else None,examples=selected[:2] if event=="TASK_CANCEL" else []))
for cancel in (r for r in receipts if r["event"]=="TASK_CANCEL"):
    history=[r for r in receipts if r["slot"]==cancel["slot"] and r["line"]<cancel["line"]]
    emit("TERRACE_AUDIT_CANCEL_CONTEXT",dict(cancel=cancel,prior=history[-5:]))
emit("TERRACE_AUDIT_OK",dict(physical_valid=True,ready_capture_valid=True,java_replay_accepted=True,violations=[],decision_rows=len(receipts),scope="Retained evidence only; no simulation or inferred causal viability"))
