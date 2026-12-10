"""Retained-only audit of original dac0 flat64; no simulation or source writes."""
import collections
import hashlib
import json
import subprocess
import sys
from pathlib import Path
import run_flat64 as f
import run_cloud64 as cloud

SOURCE = "dac0a355e1128323507b886e3915e614bbe4b547"
HASHES = {
    "w11-ticks.csv": "67eb7a751b8aedf7f856a67d4cc24636af2efb7c2449f36d9b214f7744f32165",
    "w11-actors.csv": "81bb7bd68e0eb297c8631af74b840cf9233896ea77d7a179d1f28be1151633bc",
    "w11-identity.csv": "eebaa7826c7eeb41b25e1baef36ff0c5cea4dcbbd00f6dbf602a7d9da017028e",
    "w11-closed.ack": "8d839ef5bad53b7c5854d1d9f543a4585026032c483ea03fbd1a283a299ef507",
    "server.jfr": "9309716ddcb27713a01069bb8a0a05b2a044d8f3744c1afa8c5ab7fcaef6cde2",
}
def sha(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def read(p): return json.loads(p.read_text(encoding="utf8"))
def emit(label, value): print(label, json.dumps(value, sort_keys=True), flush=True)
def require(condition, why):
    if not condition: raise RuntimeError(why)

root, out = map(Path, sys.argv[1:3])
out.mkdir(parents=True, exist_ok=True)
verdicts = list(root.rglob("flat64-verdict.json"))
require(len(verdicts) == 1, "Expected exactly one original verdict")
p = verdicts[0].parent
v = read(verdicts[0])
measured = read(p/"flat64-preclose-metrics.json")
require(v == dict(measured, clean_shutdown=True) and measured["clean_shutdown"] is False, "Close verdict differs")
require(read(p/"shutdown-status.json") == {"clean_shutdown":True,"returncode":0}, "Not clean shutdown")
require({k:sha(p/k) for k in HASHES} == HASHES, "Exact raw evidence hash mismatch")
require(v["raw_sha256"] == {k:HASHES[k] for k in f.NAMES} and v["jfr_sha256"] == HASHES["server.jfr"], "Recorded hashes disagree")
lock = read(p/"source-lock.json")
require(v["source_lock"] == lock and lock["unmodified_source"]["commit"] == SOURCE, "Wrong source")
require(lock["unmodified_source"]["active_candidate_name"] is None, "Unexpected candidate")
require(dict(cloud.active_source_receipt(), commit=SOURCE) == lock["unmodified_source"], "Unmodified source tree differs")
f.verify_assets()
paths, sites = f.patches()
require(sites == {"planner_callsites":8,"probe_callsites":3}, "Wrong instrumentation census")
require(all(lock[k]==n for k,n in sites.items()) and lock["asset_locks"] == f.LOCKS, "Observer lock mismatch")
require(lock["carpet_sha256"] == cloud.CARPET_SHA256, "Carpet lock mismatch")
require({q.relative_to(f.ROOT).as_posix():cloud.sha(data.encode("utf8")) for q,data in paths.items()} == lock["staged_files"], "Staged observer source mismatch")
# Reconstruct staged source tree hash in memory, without changing checkout.
src = {q:q.read_bytes() for q in (f.ROOT/"src").rglob("*") if q.is_file() and not q.is_symlink()}
src.update({q:data.encode("utf8") for q,data in paths.items() if q.is_relative_to(f.ROOT/"src")})
digest=hashlib.sha256()
for q,data in sorted(src.items()):
    digest.update(q.relative_to(f.ROOT).as_posix().encode("utf8")+b"\0"+hashlib.sha256(data).digest())
require({"active_source_tree_sha256":digest.hexdigest(),"active_source_files":len(src),"active_candidate_name":None} == lock["staged_source"], "Staged source tree differs")
fixture=f.once((f.ASSETS/"fixture.py").read_text(encoding="utf8"),"import json\n","import json\nimport os\n")
fixture=f.once(fixture,"closed=wait_closed(HERE.parent)","closed=wait_closed(pathlib.Path(os.environ['CROSSED64_RUNTIME']))")
require((p/"fixture"/"fixture.py").read_bytes()==fixture.encode("utf8") and sha(p/"fixture"/"fixture.py")==lock["actual_fixture_sha256"], "Fixture mismatch")
require((p/"fixture"/"rcon_client.py").read_bytes()==(f.ROOT/"tools/cloud64/rcon_client.py").read_bytes(), "RCON helper mismatch")
require("W11_OBSERVER_ARTIFACTS_COMPLETE" in (p/"fixture-console.log").read_text(encoding="utf8"), "Missing closure witness")
actual=f.summarize(p,p/"fixture")
require(all(v[k]==value for k,value in actual.items()), "Recomputed physical metrics differ")
ticks, actors, ids=f.closed(p)
require(len(ticks)==483 and len(actors)==483*64 and len(ids)==len({r["uuid"] for r in ids})==64, "Wrong census")
t=ticks[:480]
require(len(t)==480 and actual["actor_tick_denominator"]==30720 and all(actual["pursuit_gate"].values()), "Wrong original proximity gates")
first=int(t[0]["epoch_ms"])-round(int(t[0]["work_ns"])/1e6)
last=int(t[-1]["epoch_ms"])
raw_cpu=json.loads(subprocess.check_output(["jfr","print","--json","--events","jdk.CPULoad",str(p/"server.jfr")],text=True))
cpu=f.cpu_metrics(raw_cpu,first,last)
require(cpu == f.cpu_metrics(read(p/"jfr-cpu-load.json"),first,last) and all(v[k]==n for k,n in cpu.items()), "CPU receipt differs")
emit("FLAT_RETAINED_LOCK",dict(source=SOURCE,fixture=lock["actual_fixture_sha256"],asset_locks=lock["asset_locks"],staged_tree=digest.hexdigest(),sites=sites,frames=len(ticks),measured=480,identities=64,actor_rows=len(actors),raw_hashes=HASHES,clean_shutdown=True))
emit("FLAT_RETAINED_METRICS",{k:n for k,n in v.items() if k not in ("per_actor","per_tick","identity_census","source_lock","raw_sha256")})
sums=lambda rows,keys:{k:sum(int(r[k]) for r in rows) for k in keys}
global_counts=sums(t,("planner_calls","planner_admits","probe_calls","probe_units","ticket_count"))
all_counts=sums(ticks,("planner_calls","planner_admits","probe_calls","probe_units","ticket_count"))
actor_counts=sums(ids,("requests","admitted","denied","probe_calls","probe_units"))
diff={k:global_counts[k]-actor_counts[a] for k,a in (("planner_calls","requests"),("planner_admits","admitted"),("probe_calls","probe_calls"),("probe_units","probe_units"))}
require(all(x>=0 for x in diff.values()),"Actor/global accounting contradiction")
requesters=[r for r in ids if int(r["requests"])>0]
admitted=[r for r in requesters if int(r["admitted"])>0]
never=[int(r["slot"]) for r in requesters if not int(r["admitted"])]
age_fields=("max_actual_ticket_inspected_age","max_actual_ticket_admitted_age","max_denial_to_admission_ticks","last_denial_to_admission_ticks")
ages={k:max(int(r[k]) for r in ids) for k in age_fields}
require(ages["max_actual_ticket_inspected_age"]<=actual["ticket_max_age"] and ages["max_actual_ticket_admitted_age"]<=actual["ticket_admit_max_age"],"Ticket age mismatch")
emit("FLAT_ACCOUNTING",dict(global_measured=global_counts,global_all_retained=all_counts,actor_measured=actor_counts,global_minus_original=diff,requesters=len(requesters),admitted_requesters=len(admitted),never_admitted_slots=never,nonrequesters=[int(r["slot"]) for r in ids if not int(r["requests"])],planner_peak=max(int(r["planner_admits"]) for r in t),probe_peak=max(int(r["probe_units"]) for r in t),planner_cap_ticks=sum(int(r["planner_admits"])==4 for r in t),probe_cap_ticks=sum(int(r["probe_units"])==32 for r in t),actor_age_max=ages,unresolved=[int(r["slot"]) for r in ids if int(r["unresolved_denied_since"])>=0],scope="Actor counts first 480 only; global sums include every observed acquisition; probe units are admitted charged units, not proof every optional reserved search ran."))
for r,a in zip(ids,actual["per_actor"]):
    emit("FLAT_ACTOR",dict(r,near6_ticks=a["near6_ticks"],near10_ticks=a["near10_ticks"],first_near6_tick=a["first_near6_tick"],first_near10_tick=a["first_near10_tick"]))
emit("FLAT_PROXIMITY",dict(near6_actors=sum(a["near6_ticks"]>0 for a in actual["per_actor"]),near10_actors=sum(a["near10_ticks"]>0 for a in actual["per_actor"]),last120_near10=sum(a["near10"] for a in actual["per_tick"][-120:]),near10_min=min(a["near10_ticks"] for a in actual["per_actor"])))
with (out/"profile.tsv").open("w") as stream:
    subprocess.run(["java",str(Path(__file__).with_name("FlatRetainedProfileSummary.java")),str(p/"server.jfr"),str(first),str(last)],stdout=stream,check=True)
lines=(out/"profile.tsv").read_text().splitlines()
totals={}; stacks=collections.Counter()
for line in lines:
    a=line.split("\t")
    if a[0]=="TYPE_TOTAL": totals[a[1]]=int(a[2])
    elif a[0]=="TYPE_STACK": stacks[a[1]]+=int(a[2])
require(totals and totals==dict(stacks),"Profile class/stack totals disagree")
for line in lines:
    if line.startswith(("JFR_WINDOW","CATEGORY\t","LEAF\t","FIRST_MOD_FRAME\t","ALLOCATION_FIRST_MOD_FRAME\t","ALLOCATION_TYPE\t","NATIVE_ALLOCATION_TYPE\t","FRESH_ALLOCATION_TYPE\t")): print(line)
for line in sorted((l for l in lines if l.startswith("TYPE_STACK\t") and ("PathContext" in l or "LandPathNodeMaker" in l)),key=lambda l:int(l.split("\t")[2]),reverse=True)[:20]: print("NATIVE_"+line)
for site in ("PathNodeTypeCache.compute","LandPathNodeMaker.getFeetY","LandPathNodeMaker.getNodeType","VoxelShape.isEmpty","LandPathNodeMaker.method_57086"):
    for line in [l for l in lines if l.startswith("NATIVE_CPU_STACK "+site+"\t")][:8]: print(line)
(out/"recomputed.json").write_text(json.dumps(dict(metrics=actual,cpu=cpu,global_measured=global_counts,actor_measured=actor_counts,global_all_retained=all_counts,global_minus_original=diff),indent=2)+"\n")
emit("FLAT_RETAINED_AUDIT_OK",dict(frames=480,identities=64,requesters=len(requesters),admitted=len(admitted),native_profile="same streaming attribution as retained W11; not matched workloads"))
