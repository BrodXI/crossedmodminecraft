#!/usr/bin/env python3
"""Retained-only bounded terrace physical and trace-failure analysis, never launch Minecraft."""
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

SOURCE="f94ab319ee680a51ff1ba682620c6d8b88a4ded8"
BASE="b13a0de9ad53c8890dbb8ffe09b70a1e8c8ceeab"
EXPECTED={
    "w11-ticks.csv":"12262e299716fda8e0cf321ddd8518d16567de9a6493b24d45a61c66ecc2ddcf",
    "w11-actors.csv":"8cfffdbd0200f1ba075fd8b5a4a27a72dbb0aaea3c1de9dc4d81992540e101bb",
    "w11-identity.csv":"c37687b6ffddc9d98fb9f136cd5b7d331ca61a3e34faa049352caf68edfff930",
    "w11-closed.ack":"2c3ea795c874c802d99be51227f15fe6e2e427829f12f57e7d11175baf0259d5",
    "server.jfr":"4b42e6557368cd225afaa5e186371309eb504a505c742fa62436cccf17bc3e68",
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
# Source-defined scopes differ: W11PerfTelemetry increments global counters
# before slot(actor) rejection; per-identity counts include tagged originals only.
# Preserve both exact totals and discrepancies. This is NOT a passing READY census.
accounting={}
for k,col in (("requests","planner_calls"),("admitted","planner_admits"),("probe_calls","probe_calls"),("probe_units","probe_units")):
    original=sum(int(r[k]) for r in ids)
    global_total=sum(int(t[col]) for t in ticks)
    accounting[k]=dict(original=original,global_total=global_total,difference=global_total-original,equal=original==global_total)
emit("TERRACE_ACCOUNTING_SCOPE",accounting)
check(all(v["difference"]>=0 for v in accounting.values()),"Original counts exceed global counts")
check(not all(v["equal"] for v in accounting.values()),"Expected observed scope mismatch absent")
(out/"accounting-scope.json").write_text(json.dumps(accounting,indent=2))

emit("TERRACE_RETAINED_PHYSICAL",dict(source=SOURCE,base=BASE,hashes=EXPECTED,fixture=lock["actual_fixture_sha256"],checks=v["physical_checks"],frames=len(ticks),actors=len(ids),actor_ticks=len(actors),requesters=len(requesters),admitted=len(admitted),missing=missing,never_requested=[int(r["slot"]) for r in ids if int(r["requests"])==0],planner_peak=v["planner_peak"],probe_peak=v["probe_peak"],near6=v["near6_pairs"],near10=v["near10_pairs"],upper=v["upper_ground_pairs"],phases=v["actor_phase_pairs"],runner_phases=v["runner_phase_ticks"],tps=v["tps"],diagnostic_only=True))
# The original parser deliberately fails closed. Do not filter out the invalid row
# or assert a scheduler replay success on this capture.
log=p/"server-console.log"
lines=log.read_text(encoding="utf8").splitlines()
trace=[(i,l) for i,l in enumerate(lines) if "P43_READY_TRACE " in l or "P43_READY_SCOPE " in l]
bad=[(i,l) for i,l in trace if "kind=INVALID" in l]
check(len(bad)==1 and "reason=FOREIGN_ACTUAL_CALL" in bad[0][1],"Unexpected invalid marker")
try:
    ready.audit_scope(lines,ticks,ids,SOURCE)
except RuntimeError as exc:
    check(str(exc)=="Capture invalid: FOREIGN_ACTUAL_CALL","Different Python scope failure")
else:
    raise RuntimeError("Invalid capture unexpectedly accepted")
i,line=bad[0]
# Replay exact qualified Java source independently from retained archive.
java_src=out/"PlannerReadyTraceAudit.java"
java_src.write_text(ready.locked(ready.QUALIFIED,ready.REPLAY,ready.QUALIFIED_BLOBS[ready.REPLAY]),encoding="utf8")
java=subprocess.run(["java",str(java_src),str(log),SOURCE],capture_output=True,text=True)
java_src.unlink()
(out/"ready-java-rejection.txt").write_text(java.stdout+java.stderr)
check(java.returncode!=0 and "READY_AUDIT_INVALID" in java.stdout+java.stderr and "PROTECTED_READY_VIOLATION" not in java.stdout+java.stderr,"Unexpected replay disposition")
emit("TERRACE_READY_INVALID",dict(invalid_line=i+1,marker=line,prior_trace_rows=sum(j<i for j,_ in trace),window_seen=any("kind=WINDOW " in l for _,l in trace),sealed=any("kind=END " in l for _,l in trace),java_exit=java.returncode,java_output=(java.stdout+java.stderr)[:2000],context=lines[max(0,i-12):i+13]))
fixture=(p/"fixture"/"fixture.py").read_text()
emit("TERRACE_ARCHIVE_ACTOR_COMMANDS",[dict(line=j+1,source=l) for j,l in enumerate(fixture.splitlines()) if re.search(r"\b(summon|NoAI|V7M|kill @e|tag @e)\b",l)][:60])
# The independent decision observer runs only on its existing UUID census
# even though the separate READY audit stopped. A receipt is evidence of the
# actual event, not proof of an unobserved viable alternative or live lease.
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
    if u not in slots:
        foreign.append(dict(line=j+1,frame=f,uuid=u,event=event,detail=detail))
        continue
    counts[event]+=1; per[slots[u]][event]+=1
    receipts.append(dict(line=j+1,frame=f,slot=slots[u],uuid=u,event=event,detail=detail))
(out/"terrace-decisions.json").write_text(json.dumps(receipts,indent=2))
(out/"foreign-decision-events.json").write_text(json.dumps(foreign,indent=2))
(out/"actor-census.json").write_text(json.dumps(ids,indent=2))
emit("TERRACE_DECISIONS",dict(counts=counts,original_actor_coverage=len(per),foreign_events=len(foreign),missing_admission_slots=[dict(slot=int(r["slot"]),counts=per[int(r["slot"])]) for r in missing]))
for event in ("FRONT_WALL_ADMITTED","FRONT_WALL_RESULT","FAILED_PROBE_SHARED_ROUTE_YIELD","EXACT_ROUTE_CONFLICT","TASK_CANCEL","PAID_COMMIT","GROUNDED_PAID_CONTACT","COMPLETED_STAIR_SELECTED_EQUIPPED","COMPLETED_STAIR_SELECTED_UNEQUIPPED","COMPLETED_STEP_SELECTED"):
    selected=[r for r in receipts if r["event"]==event]
    emit("TERRACE_DECISION_EXAMPLES",dict(event=event,count=len(selected),examples=selected[:3]))
emit("TERRACE_RETAINED_AUDIT_OK",dict(physical_valid=True,ready_capture_valid=False,java_replay_accepted=False,protected_ready_violation_proven=False,decision_rows=len(receipts),scope="Retained evidence only; no simulation or inferred causal viability"))
