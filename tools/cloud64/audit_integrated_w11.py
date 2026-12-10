#!/usr/bin/env python3
"""Read-only original W11 evidence. Positional exposure is not proof of a plan."""
import csv,hashlib,json,math,statistics,subprocess,sys
from collections import Counter
from pathlib import Path
root=Path(sys.argv[1])
def sha(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def one(n,d=None):
    ps=list(root.rglob(n))
    assert ps and len({sha(p) for p in ps})==1,(n,ps)
    if d: assert sha(ps[0])==d,n
    return ps[0]
v=json.loads(one("w11-verdict.json").read_text())
m=json.loads(one("w11-measured-verdict.json").read_text())
assert v==dict(m,shutdown_qualified=True)
assert v["fixture_qualified"] and v["shutdown_qualified"]
assert v["source_lock"]["unmodified_source"]["commit"]=="93215b440150a9360a83aef7951601f4be0c5152"
assert v["source_lock"]["actual_fixture_sha256"]=="afe2e45676f8e57f1162439219ceb7dd56dcc68d052e99872ec8e82ddf4df5bc"
assert v["ticks"]==480 and v["actor_tick_denominator"]==30720
for n,d in v["raw_sha256"].items(): one(n,d)
ticks=list(csv.DictReader(one("w11-ticks.csv").open()))[:480]
rows=list(csv.DictReader(one("w11-actors.csv").open()))[:30720]
ids=list(csv.DictReader(one("w11-identity.csv").open()))
assert len(ticks)==480 and len(rows)==30720 and len(ids)==64 and len({r["uuid"] for r in ids})==64
assert all(int(a["slot"])==i%64 and a["tick"]==ticks[i//64]["tick"] for i,a in enumerate(rows))
assert all(int(t["named_count"])==64 and int(t["bad_identity"])==0 and t["survival"]=="true" and int(t["planner_admits"])<=4 and int(t["probe_units"])<=32 for t in ticks)
def xyz(r,p=""):return tuple(float(r[p+k]) for k in "xyz")
def band(r):return float(r["x"])>=16 and -15<=float(r["z"])<=15
def rise(r):return max(0,min(7,math.floor(float(r["y"])-76.9))) if band(r) and r["ground"]=="true" else 0
def cell(r):return tuple(map(math.floor,xyz(r)))
def public(r):return [round(f,4) for f in xyz(r)]
def stats(fs):return {"frames":len(fs),"mean_mspt":statistics.mean(int(ticks[f]["work_ns"])/1e6 for f in fs),"probe_units":sum(int(ticks[f]["probe_units"]) for f in fs),"planner_admits":sum(int(ticks[f]["planner_admits"]) for f in fs)}
print("W11_SOURCE_RECEIPT",v["source_lock"]["unmodified_source"]["commit"],v["source_lock"]["actual_fixture_sha256"],v["ascent_diagnostics"])
for i in range(64):
    series=rows[i::64]; heights=[rise(r) for r in series]; first=[next((f for f,h in enumerate(heights) if h>=k),None) for k in range(1,8)]
    assert first==v["per_actor"][i]["first_grounded_rise_ticks"],(i,first)
    peaks=max(heights); f=first[0]; e=first[1]; wall=[k for k,r in enumerate(series) if band(r) and r["ground"]=="true"]
    near=[sum(1 for other in rows[j*64:(j+1)*64] if int(other["slot"])!=i and math.dist(xyz(series[j]),xyz(other))<=1.5) for j in wall]
    changes=[]
    if f is not None:
        for j in range(max(1,f-5),min(480,f+40)):
            if cell(series[j])!=cell(series[j-1]) or series[j]["ground"]!=series[j-1]["ground"]:
                changes.append([j,public(series[j]),series[j]["ground"]])
    print("W11_ACTOR_RETAINED",json.dumps(dict(slot=i,first_wall=wall[0] if wall else None,first_rises=first,peak=peaks,
        first_rise_position=public(series[f]) if f is not None else None,runner_at_first_rise=xyz(ticks[f],"player_") if f is not None else None,
        second_rise_position=public(series[e]) if e is not None else None,second_rise_runner=xyz(ticks[e],"player_") if e is not None else None,
        after_first_grounded_rise_frames=sum(h>=1 for h in heights),last_pos=public(series[-1]),wall_frames=len(wall),mean_wall_neighbors=statistics.mean(near) if near else None,
        admissions=int(ids[i]["admitted"]),requests=int(ids[i]["requests"]),probe_units=int(ids[i]["probe_units"]),max_wait=int(ids[i]["max_actual_ticket_admitted_age"]),first_rise_transitions=changes if peaks>=2 else changes[:12])),flush=True)
for begin in range(0,480,60):
    f=range(begin,begin+60); current=rows[begin*64:(begin+60)*64]; counts=Counter(rise(r) for r in current)
    cells=Counter(cell(r) for r in current if band(r) and r["ground"]=="true")
    print("W11_PHASE_RETAINED",json.dumps(dict(start=begin,runner_start=xyz(ticks[begin],"player_"),runner_end=xyz(ticks[begin+59],"player_"),height_frames=dict(counts),hot_grounded_cells=cells.most_common(12),**stats(f))),flush=True)
profile=one("server.jfr",v["jfr_sha256"])
first=int(ticks[0]["epoch_ms"])-round(int(ticks[0]["work_ns"])/1e6);last=int(ticks[-1]["epoch_ms"])
subprocess.run(["java",str(Path(__file__).with_name("W11ProfileSummary.java")),str(profile),str(first),str(last)],check=True)
print("W11_RETAINED_AUDIT_OK",flush=True)
