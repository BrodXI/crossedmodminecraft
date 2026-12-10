#!/usr/bin/env python3
"""Read already qualified measurements; never change a scenario or acceptance gate."""
import collections,csv,hashlib,json,math,statistics,subprocess,sys
from pathlib import Path
from profile_retained_w11 import one
SHA="7d5a14fb6a7444e85433b3758a30ef6cb8a1caa0"
def rows(path):
    with path.open(newline="",encoding="utf8") as f: return list(csv.DictReader(f))
def xyz(row,prefix=""):
    return tuple(float(row[prefix+k]) for k in "xyz")
def emit(label,data):
    print(label,json.dumps(data,sort_keys=True),flush=True)
def audit(root,scenario):
    flat=scenario=="flat"
    v=json.loads(one(root,"flat64-verdict.json" if flat else "w11-verdict.json").read_text())
    assert v["fixture_qualified"] and v["clean_shutdown" if flat else "shutdown_qualified"]
    assert v["source_lock"]["unmodified_source"]["commit"]==SHA
    for name,h in v["raw_sha256"].items():
        assert hashlib.sha256(one(root,name).read_bytes()).hexdigest()==h
    p=one(root,"server.jfr")
    assert hashlib.sha256(p.read_bytes()).hexdigest()==v["jfr_sha256"]
    ticks=rows(one(root,"w11-ticks.csv"))[:480]
    identities=rows(one(root,"w11-identity.csv"))
    assert len(ticks)==480 and len(identities)==64
    assert len({r["uuid"] for r in identities})==64
    assert all(int(r["named_count"])==64 and int(r["bad_identity"])==0 and r["survival"]=="true" for r in ticks)
    assert all(int(b["tick"])==int(a["tick"])+1 for a,b in zip(ticks,ticks[1:]))
    assert all(int(r["planner_admits"])<=4 and int(r["probe_units"])<=32 for r in ticks)
    assert all(int(r["requests"])==int(r["admitted"])+int(r["denied"]) for r in identities)
    actor_rows=rows(one(root,"w11-actors.csv"))[:480*64]
    assert len(actor_rows)==480*64
    tracks=collections.defaultdict(list)
    for j,r in enumerate(actor_rows):
        f,i=divmod(j,64)
        assert int(r["slot"])==i and r["tick"]==ticks[f]["tick"]
        p0=xyz(r); d=float(r["dist"])
        assert math.isfinite(d) and abs(math.dist(p0,xyz(ticks[f],"player_"))-d)<1e-6
        tracks[i].append((p0,d,r["ground"]=="true"))
    summary=[]
    for i,track in sorted(tracks.items()):
        ident=identities[i]
        assert int(ident["slot"])==i
        near6=sum(d<=6 for _,d,_ in track); near10=sum(d<=10 for _,d,_ in track)
        summary.append(dict(slot=i,start=track[0][0],end=track[-1][0],
            min_x=min(p[0] for p,_,_ in track),max_x=max(p[0] for p,_,_ in track),
            min_z=min(p[2] for p,_,_ in track),max_z=max(p[2] for p,_,_ in track),
            max_ground_y=max((p[1] for p,_,g in track if g),default=None),
            travel=sum(math.dist(a[0],b[0]) for a,b in zip(track,track[1:])),
            closest=min(d for _,d,_ in track),near6=near6,near10=near10,
            requested=int(ident["requests"]),admitted=int(ident["admitted"]),probes=int(ident["probe_calls"])))
    assert sum(s["near6"] for s in summary)==v["near6_pairs"]
    assert sum(s["near10"] for s in summary)==v["near10_pairs"]
    emit("TERRAIN_AUDIT",dict(scenario=scenario,source=SHA,tps=v["tps"],near6=v["near6_fraction"],near10=v["near10_fraction"],
        near6_actors=sum(s["near6"]>0 for s in summary),near10_actors=sum(s["near10"]>0 for s in summary),
        requesting=sum(s["requested"]>0 for s in summary),never_admitted=[s["slot"] for s in summary if s["requested"] and not s["admitted"]],
        total_probes=sum(s["probes"] for s in summary),mean_actor_travel=statistics.mean(s["travel"] for s in summary),
        min_actor_closest=min(s["closest"] for s in summary),max_actor_closest=max(s["closest"] for s in summary)))
    emit("TERRAIN_ACTORS",dict(scenario=scenario,actors=summary))
    for frame in (0,60,120,180,240,300,360,420,479):
        positions=[tracks[i][frame][0] for i in range(64)]
        emit("TERRAIN_FRAME",dict(scenario=scenario,frame=frame,runner=xyz(ticks[frame],"player_"),
             mean=[round(statistics.mean(p[k] for p in positions),3) for k in range(3)],
             minimum=[min(p[k] for p in positions) for k in range(3)],
             maximum=[max(p[k] for p in positions) for k in range(3)],
             near10=sum(tracks[i][frame][1]<=10 for i in range(64))))
    first=int(ticks[0]["epoch_ms"])-round(int(ticks[0]["work_ns"])/1e6)
    last=int(ticks[-1]["epoch_ms"])
    subprocess.run(["java",str(Path(__file__).with_name("W11ProfileSummary.java")),str(p),str(first),str(last)],check=True)
if __name__=="__main__": audit(Path(sys.argv[1]),sys.argv[2])
