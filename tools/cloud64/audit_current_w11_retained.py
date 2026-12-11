"""Audit already retained W11, no Minecraft launch or source instrumentation."""
import collections
import csv
import hashlib
import json
import math
import subprocess
import sys
from pathlib import Path
import run_w11 as w
import run_cloud64 as cloud

SOURCE = "a688d27f496a9bb71baccf5054e6602198b49167"
EXPECTED = {
    "w11-ticks.csv": "7e4e4c5613fa8ab1519782724e229a686dbb2a1b97448b49065ac760d6c9bb0c",
    "w11-actors.csv": "335bac1bee243b9110a95a80d3f0f4c1f796467aff5ebed9a4a3f3fa10af36fe",
    "w11-identity.csv": "46331ab628f029fab6455c4371c1b27b620710ca90898274288f11d409e3bbc5",
    "w11-closed.ack": "3642287b2515888b03939279fcf9a2f74b3d87cef0f7a0c772205fde355917f8",
    "server.jfr": "bd0c96ed4fce4e8a7c1c1205556c96ef2eb0485c0b1eb177382673e67de8609c",
}
def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()
def emit(name, data):
    print(name, json.dumps(data, sort_keys=True), flush=True)
def xyz(r):
    return tuple(float(r[k]) for k in ("x","y","z"))
def wall(r):
    x,y,z=xyz(r)
    return x>=16 and -15<=z<=15
def ground(r):
    return r["ground"]=="true"

archive=Path(sys.argv[1])
out=Path(sys.argv[2])
out.mkdir(parents=True,exist_ok=True)
roots=list(archive.rglob("w11-verdict.json"))
assert len(roots)==1, roots
p=roots[0].parent
v=json.loads(roots[0].read_text())
measured=json.loads((p/"w11-measured-verdict.json").read_text())
assert v==dict(measured,shutdown_qualified=True) and measured["shutdown_qualified"] is False
assert {k:sha(p/k) for k in EXPECTED}==EXPECTED
assert v["raw_sha256"]=={k:EXPECTED[k] for k in w.NAMES}
assert v["jfr_sha256"]==EXPECTED["server.jfr"]
lock=json.loads((p/"source-lock.json").read_text())
assert v["source_lock"]==lock and lock["unmodified_source"]["commit"]==SOURCE
assert lock["unmodified_source"]["active_candidate_name"] is None
assert lock["planner_callsites"]==8 and lock["probe_callsites"]==3
w.verify_assets()
assert lock["asset_locks"]==w.LOCKS
assert cloud.active_source_receipt()["active_source_tree_sha256"]==lock["unmodified_source"]["active_source_tree_sha256"]
expected_fixture=w.stage_fixture((w.ASSETS/"fixture.py").read_text(encoding="utf8"))
assert (p/"fixture"/"fixture.py").read_text(encoding="utf8")==expected_fixture
assert sha(p/"fixture"/"fixture.py")==lock["actual_fixture_sha256"]
actual=w.summarize(p,p/"fixture")
assert all(v[k]==value for k,value in actual.items()), [k for k in actual if v[k]!=actual[k]]
ticks, actors, ids=w.closed(p)
ticks=ticks[:480]
actors=actors[:480*64]
assert len(ticks)==480 and len(actors)==30720 and len(ids)==64
assert len({r["uuid"] for r in ids})==64
gate=w.pursuit_gate(v,1,1)
assert gate["pursuit_gate_passed"] is False
requesters=[r for r in ids if int(r["requests"])>0]
admitted=[r for r in requesters if int(r["admitted"])>0]
missing=[int(r["slot"]) for r in requesters if int(r["admitted"])==0]
assert missing==v["ascent_diagnostics"]["never_admitted_slots"]==[41]
assert len(requesters)-len(admitted)==v["requesting_actors_without_planner_admission"]==1
first=int(ticks[0]["epoch_ms"])-round(int(ticks[0]["work_ns"])/1e6)
last=int(ticks[-1]["epoch_ms"])
cpu=w.cpu_metrics(json.loads((p/"jfr-cpu-load.json").read_text()),first,last)
assert all(v[k]==value for k,value in cpu.items())
emit("W11_RETAINED_LOCK",dict(source=SOURCE,hashes=EXPECTED,fixture=lock["actual_fixture_sha256"],frames=480,actors=64,requesters=len(requesters),admitted_requesters=len(admitted),missing=missing,planner_peak=v["planner_peak"],probe_peak=v["probe_peak"],gate=gate))
traces=[]
for i,r in enumerate(ids):
    rows=actors[i::64]
    a=v["per_actor"][i]
    # Strict positional observations. A stationary interval is not a claim,
    # route choice, denial, material debit, or proof of collision.
    stops=[]
    start=None
    for f in range(1,480):
        prev,cur=rows[f-1:f+1]
        same=ground(prev) and ground(cur) and wall(prev) and wall(cur) and math.dist(xyz(prev),xyz(cur))<=.005
        if same:
            if start is None:start=f-1
        elif start is not None:
            if f-1-start>=8:stops.append((start,f-1))
            start=None
    if start is not None and 479-start>=8:stops.append((start,479))
    max_stop=max(stops,key=lambda pair:pair[1]-pair[0],default=None)
    rise=a["first_grounded_rise_ticks"]
    samples={str(f):xyz(rows[f]) for f in sorted({0,479,*[x for x in rise if x is not None],*([max_stop[0],max_stop[1]] if max_stop else [])})}
    t=dict(slot=i,uuid=r["uuid"],first_wall=a["first_wall_band_tick"],rise_frames=rise,max_grounded_y=a["max_grounded_y"],closest=a["closest_distance"],requests=int(r["requests"]),admitted=int(r["admitted"]),denied=int(r["denied"]),probe_units=int(r["probe_units"]),unresolved_denied_since=r["unresolved_denied_since"],max_denial_to_admission_ticks=r["max_denial_to_admission_ticks"],longest_stationary_interval=max_stop,stationary_intervals=stops,samples=samples)
    traces.append(t)
    emit("W11_ACTOR_POSITIONAL",t)
# Census actual crowd geometry at early wall approach and all observed rises.
census=[]
for f in range(480):
    frame=actors[f*64:(f+1)*64]
    pts=[xyz(r) for r in frame]
    pairs=[(i,j) for i in range(64) for j in range(i+1,64)
        if ground(frame[i]) and ground(frame[j]) and wall(frame[i]) and wall(frame[j])
        and abs(pts[i][1]-pts[j][1])<.2 and math.hypot(pts[i][0]-pts[j][0],pts[i][2]-pts[j][2])<.7]
    census.append(dict(frame=f,wall=sum(wall(r) for r in frame),grounded_wall=sum(ground(r) and wall(r) for r in frame),nearby_grounded_pairs=len(pairs),pairs=pairs))
emit("W11_POSITIONAL_CENSUS",dict(rise_counts=v["ascent_diagnostics"]["grounded_rise_distinct_actors"],first_rises=v["ascent_diagnostics"]["first_grounded_rise_frames"],second_rise_slots=[a["slot"] for a in traces if a["rise_frames"][1] is not None],stationary8_or_more=sum(bool(a["stationary_intervals"]) for a in traces),peak_nearby_grounded_pairs=max(r["nearby_grounded_pairs"] for r in census),scope="Position-only geometric proximity; not body intersections or reservation ownership"))
(out/"actor-trajectories.json").write_text(json.dumps(traces,indent=2)+"\n")
(out/"positional-census.json").write_text(json.dumps(census,indent=2)+"\n")
# Inventory retained actual log markers. Do not infer missing event telemetry.
logs=[q for q in archive.rglob("*.log") if q.name in ("server-console.log","latest.log")]
markers=("GroundPursuitDebug","PLACE_STEP","PILLAR_UP","FRONT_WALL","COMPLETED_STAIR_APPROACH","objective-changed-or-target-drift","STEP_CLEARANCE","EQUIPPED_STANDARD")
for q in logs:
    lines=q.read_text(errors="replace").splitlines()
    emit("W11_RETAINED_EVENT_COVERAGE",dict(file=str(q.relative_to(archive)),lines=len(lines),counts={m:sum(m in line for line in lines) for m in markers}))
with (out/"profile.tsv").open("w") as f:
    subprocess.run(["java",str(Path(__file__).with_name("W11ProfileSummary.java")),str(p/"server.jfr"),str(first),str(last)],stdout=f,check=True)
lines=(out/"profile.tsv").read_text().splitlines()
totals={}
stacks=collections.Counter()
for line in lines:
    a=line.split("\t")
    if a[0]=="TYPE_TOTAL":totals[a[1]]=int(a[2])
    elif a[0]=="TYPE_STACK":stacks[a[1]]+=int(a[2])
assert totals and totals==dict(stacks)
for line in lines:
    if line.startswith(("JFR_WINDOW","CATEGORY\t","ALLOCATION_TYPE\t","ALLOCATION_FIRST_MOD_FRAME\t","FIRST_MOD_FRAME\t","LEAF\t")):print(line)
ranked=sorted((l for l in lines if l.startswith("TYPE_STACK\t") and "CrossedTerrainPlanner" in l),key=lambda l:int(l.split("\t")[2]),reverse=True)
for line in ranked[:20]:print("PLANNER_"+line)
emit("W11_RETAINED_AUDIT_OK",dict(requesters=len(requesters),admitted=len(admitted),missing=missing,scope="Exact retained original run; no new simulation, positional evidence is not planner/executor causal telemetry"))
