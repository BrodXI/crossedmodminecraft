"""Read only the exact previously retained combined W11 diagnostic, never launch a server."""
import collections
import hashlib
import json
import re
import subprocess
import sys
from pathlib import Path
import run_w11 as w
import ready_audit_overlay as ready

SOURCE="ce449529519be24a674fddf23c6170b7cea1b773"
BASE="b13a0de9ad53c8890dbb8ffe09b70a1e8c8ceeab"
EXPECTED={
    "w11-ticks.csv":"13a4dcd4ea671e2d47a2dec2000d8f77719af64f4eb293ec679d4eb2bfdad255",
    "w11-actors.csv":"172ab84068cffc99d0a201b76966dc62cf0f519e5d7b5e9aba242ab2e0ff94ec",
    "w11-identity.csv":"8e7f3aa5b82561744aec8d834835290ec05f9b30e0a3a8c29eab7ac163fcb064",
    "w11-closed.ack":"f09cb7b895c33ce4c00a92a8c9674b6d2e8a2e7ff9bf986aff332267cb7123f4",
    "server.jfr":"c39579c3b210802faad0dc0e2a220853c311cdf36c38b863aaceb0176218c6b5",
    "w11-lifecycle.jsonl":"979fe2a702459d7cd8c6c42ea29c5c6bb2eb67ecabf6b456b2db265b32061bc9",
}
def sha(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def emit(name,data): print(name,json.dumps(data,sort_keys=True),flush=True)
def check(v,msg):
    if not v: raise RuntimeError(msg)
def field(s,k):
    m=re.search(r"(?:^|\|)"+re.escape(k)+r"=([^|]*)",s)
    return m.group(1) if m else None
def split_detail(r):
    d=r["detail"]
    if not isinstance(d,str): return d,""
    m=re.search(r"(?:^|\|)objective=[^|]*\|probe=[^|]*\|probeCount=",d)
    if not m: return d,""
    return d[:m.start()],d[m.start():].lstrip("|")
def compact(r):
    prefix,state=split_detail(r)
    result={k:r[k] for k in ("order","frame","slot","actorUuid","worldTick","kind","position","grounded")}
    if isinstance(prefix,str):
        result["event"]=prefix
        if state:
            result["goal"]={k:field(state,k) for k in ("objective","probe","action","routeReserved","lastFresh","request","ownedRequest","nav","material","frontWitness")}
            for name in ("constructionExecutor","breachExecutor"):
                part=state.partition("|"+name+"=")[2].split("|breachExecutor=")[0]
                result[name]={k:field(part,k) for k in ("mode","terrainTick","objectiveToken","objectiveSource","plan","generation","index","initialized","claimed","ticks","invalid","claimWait","clearanceWait")}
    else: result["event"]=prefix
    return result

archive,out=map(Path,sys.argv[1:])
out.mkdir(parents=True,exist_ok=True)
roots=list(archive.rglob("w11-verdict.json"))
check(len(roots)==1,"Unique verdict required")
p=roots[0].parent
v=json.loads(roots[0].read_text())
measured=json.loads((p/"w11-measured-verdict.json").read_text())
check(v==dict(measured,shutdown_qualified=True) and not measured["shutdown_qualified"],"Shutdown receipt mismatch")
check({k:sha(p/k) for k in EXPECTED}==EXPECTED,"Raw file hash mismatch")
lock=json.loads((p/"source-lock.json").read_text())
check(v["source_lock"]==lock and lock["unmodified_source"]["commit"]==SOURCE,"Source receipt mismatch")
check(lock["base"]==BASE and lock["overlay_commit"]==SOURCE and lock["diagnostic_only"] and not lock["matched_performance_eligible"],"Diagnostic provenance mismatch")
check(lock["planner_callsites"]==8 and lock["probe_callsites"]==3,"Callsite mismatch")
check(v["raw_sha256"]=={k:EXPECTED[k] for k in w.NAMES} and v["jfr_sha256"]==EXPECTED["server.jfr"] and v["lifecycle_sha256"]==EXPECTED["w11-lifecycle.jsonl"],"Verdict hashes mismatch")
w.verify_assets()
check(lock["asset_locks"]==w.LOCKS,"Asset lock mismatch")
check((p/"fixture"/"fixture.py").read_text()==w.stage_fixture((w.ASSETS/"fixture.py").read_text()),"Original fixture changed")
check(sha(p/"fixture"/"fixture.py")==lock["actual_fixture_sha256"],"Fixture hash mismatch")
actual=w.summarize(p,p/"fixture")
check(all(v[k]==value for k,value in actual.items()),"Recomputed physical receipt mismatch")
ticks,actors,ids=w.closed(p)
check(len(ids)==64 and len(ticks)>=480,"Original census incomplete")
requesters=[r for r in ids if int(r["requests"])>0]
admitted=[r for r in requesters if int(r["admitted"])>0]
check(len(requesters)-len(admitted)==v["requesting_actors_without_planner_admission"],"Requester count mismatch")
scope=json.loads((p/"ready-audit-scope.json").read_text())
recomputed=ready.audit_scope((p/"server-console.log").read_text().splitlines(),ticks,ids,SOURCE)
check(scope==dict(recomputed,java_replay_exit=0),"READY replay scope mismatch")
replay=(p/"ready-audit-java.txt").read_text().strip()
check("Report[" in replay and "violations=[]" in replay and "PROTECTED_READY_VIOLATION" not in replay,"READY report missing or failed")
emit("W11_COMBINED_READY",dict(scope=scope,java_report=replay,requesters=len(requesters),admitted=len(admitted)))
idmap={int(r["slot"]):r["uuid"] for r in ids}
rows=[]
counts=collections.Counter()
states=set()
by_frame=collections.defaultdict(list)
by_actor=collections.defaultdict(list)
for n,line in enumerate((p/"w11-lifecycle.jsonl").open(),1):
    r=json.loads(line)
    f,s=r["frame"],r["slot"]
    check(r["order"]==n and 0<=f<480 and idmap[s]==r["actorUuid"],"Lifecycle order/identity")
    counts[r["kind"]]+=1
    if r["kind"]=="STATE":
        check((f,s) not in states and r["worldTick"]==int(ticks[f]["tick"]),"State tick mismatch")
        states.add((f,s))
    rows.append(r)
    by_actor[s].append(r)
    by_frame[f,s].append(r)
check(len(states)==30720 and dict(counts)==v["lifecycle_counts"],"Incomplete event census")
emit("W11_COMBINED_RETAINED_LOCK",dict(source=SOURCE,base=BASE,fixture=lock["actual_fixture_sha256"],hashes=EXPECTED,events=len(rows),counts=counts,states=len(states),requesters=len(requesters),admitted=len(admitted),diagnostic_only=True))
reason_counts=collections.defaultdict(collections.Counter)
for r in rows:
    prefix,_=split_detail(r)
    if not isinstance(prefix,str): continue
    if r["kind"] in ("YIELD_LEASE","INDEPENDENT_LEASE","ACQUIRE_LEASE","INDEPENDENT_FRONT_GATE","CANCEL","INVALIDATED","FRONT_GATE_REJECT","V3_SELECTION","CERTIFICATE"):
        reason=field(prefix,"reason") or field(prefix,"stage") or field(prefix,"selection") or field(prefix,"site")
        reason_counts[r["kind"]][reason or "UNPARSED"]+=1
emit("W11_DECISION_REASONS",{k:dict(c) for k,c in reason_counts.items()})
# Every actual shared yield has same-frame decisions; only correlate already emitted
# identities and events. Never infer an unqueried independent corridor or viability.
chains=[]
for r in rows:
    if r["kind"]!="SHARED_ROUTE_YIELD": continue
    prior=[q for q in by_frame[r["frame"],r["slot"]] if q["order"]<r["order"]]
    observed=[q for q in prior if q["kind"] in ("CERTIFICATE","INDEPENDENT_FRONT_GATE","INDEPENDENT_LEASE","YIELD_LEASE","PROBE_CLASSIFIED","PARTIAL_ASSESSED")]
    chains.append({"yield":compact(r),"earlier_same_frame":[compact(q) for q in observed]})
(out/"yield-chains.json").write_text(json.dumps(chains,indent=2))
yield_stats=collections.Counter()
yield_examples={}
for c in chains:
    e=c["yield"]["event"]
    plan=field(e,"frontPlan")
    gates=[q for q in c["earlier_same_frame"] if q["kind"]=="INDEPENDENT_FRONT_GATE"]
    reason=field(gates[-1]["event"],"reason") if gates else "NO_RECORDED_GATE"
    cert=[q for q in c["earlier_same_frame"] if q["kind"]=="CERTIFICATE" and field(q["event"],"plan")==plan]
    key=(reason or "UNPARSED",str(bool(cert)),str(plan not in (None,"0")))
    yield_stats[key]+=1
    if key not in yield_examples and plan not in (None,"0"): yield_examples[key]=c
emit("W11_YIELD_CORRELATION",[dict(gate=k[0],same_frame_cert=k[1],nonzero_plan=k[2],count=n) for k,n in yield_stats.most_common()])
# Full raw references are retained separately; console stays bounded.
for k,c in yield_examples.items():
    emit("W11_YIELD_EXAMPLE",dict(gate=k[0],same_frame_cert=k[1],yield_event=c["yield"],earlier_same_frame=c["earlier_same_frame"][-5:]))
important=("RESERVED","RESERVATION_DENIED","CLAIM_INSTALLED","INITIALIZED","INVALIDATED","CANCEL","PAID_COMMIT","PAID_GROUNDED_CONTACT","EXECUTOR_COMPLETE")
compact_rows=[compact(r) for r in rows if r["kind"] in important]
(out/"exact-action-events.json").write_text(json.dumps(compact_rows,indent=2))
for r in rows:
    if r["kind"] not in ("CANCEL","PAID_COMMIT","PAID_GROUNDED_CONTACT"):continue
    s=r["slot"]; f=r["frame"]
    preceding=[q for q in by_actor[s] if q["order"]<r["order"] and q["kind"] in ("RESERVED","CLAIM_INSTALLED","INITIALIZED","MUTATION_PERMIT","ACQUIRE_LEASE","CERTIFICATE")]
    # A prior event is a chronology reference, not proof its lease remains live.
    refs={}
    for q in preceding:refs[q["kind"]]=compact(q)
    c=compact(r)
    emit("W11_ACTION_CHRONOLOGY",dict(event=c,prior_event_orders={k:val["order"] for k,val in refs.items()}))
(out/"ready-audit-scope.json").write_text(json.dumps(scope,indent=2))
(out/"ready-audit-java.txt").write_text(replay+"\n")
emit("W11_COMBINED_RETAINED_OK",dict(requesters=len(requesters),admitted=len(admitted),events=len(rows),states=len(states),scope="Exact actual events; no new simulation or inferred viability"))
