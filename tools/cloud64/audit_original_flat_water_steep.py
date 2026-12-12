"""Retained evidence only; never run Minecraft, change fixtures, or qualify invalid water."""
import hashlib,io,json,math,statistics,subprocess,sys,zipfile
from pathlib import Path
import run_cloud64 as cloud
import run_w11 as w
import run_water64 as water
import run_flat64 as flat
import run_steep as steep
SOURCE="4d5f0039cc11d9525f4ecb789237c751c9ea3b13"
CASES=[
("water",48912572398,16589456041,"crossed-64-water64-229","f9206f90ebf7a62f7985edb2869b8fbbaca5e2c530eb4d4196ad9e98c3fe40de"),
("steep",48912575253,16589118156,"crossed-64-natural-steep-230","16b84531d85905a1ac3c8328aeac39500871d01ff5a2adf29010014436cb0016"),
("flat",48912569677,16590515655,"crossed-flat64-18","6dd427ac1e6c670b6d0f602db1ebde4dd017b1c2d2bed96f7037fb1488872ff3")]
def sha(b):return hashlib.sha256(b).hexdigest()
def git(*args):return subprocess.check_output(["git",*args],text=True).strip()
def load(p):return json.loads(p.read_text())
def emit(k,v):print(k,json.dumps(v,sort_keys=True),flush=True)
def xyz(r,p=""):return tuple(float(r[p+s]) for s in ("x","y","z"))
def shutdown(p):
    lines=p.read_text(errors="replace").splitlines()
    return [l for l in lines if any(s in l.lower() for s in ("stopping server","saving worlds","all dimensions are saved","all chunks are saved","build successful","build failed","carpet"))][-25:]
def lockcheck(p,driver,paths,sites):
    lock=load(p/"source-lock.json")
    assert lock["unmodified_source"]==dict(cloud.active_source_receipt(),commit=SOURCE)
    assert lock["asset_locks"]==driver.LOCKS and lock["carpet_sha256"]==cloud.CARPET_SHA256
    assert all(lock[k]==v for k,v in sites.items()) and sites["planner_callsites"]==8 and sites["probe_callsites"]==3
    assert lock["staged_files"]=={q.relative_to(w.ROOT).as_posix():sha(x.encode()) for q,x in paths.items()}
    files={q:q.read_bytes() for q in (w.ROOT/"src").rglob("*") if q.is_file() and not q.is_symlink()}
    for q,x in paths.items():
        if q.is_relative_to(w.ROOT/"src"):files[q]=x.encode()
    tree=hashlib.sha256()
    for q in sorted(files):tree.update(q.relative_to(w.ROOT).as_posix().encode()+b"\0"+hashlib.sha256(files[q]).digest())
    assert lock["staged_source"]=={"active_source_tree_sha256":tree.hexdigest(),"active_source_files":len(files),"active_candidate_name":None}
    if "checked_out_source" in lock:
        checked=lock["checked_out_source"]
        assert checked["commit"]==SOURCE and all(git("rev-parse",SOURCE+":"+k)==v for k,v in checked["git_trees"].items())
    assert sha((p/"fixture"/"fixture.py").read_bytes())==lock["actual_fixture_sha256"]
    return lock
def census(ids,actors):
    assert len(ids)==64 and [int(r["slot"]) for r in ids]==list(range(64))
    assert all(int(r["requests"])==int(r["admitted"])+int(r["denied"]) for r in ids)
    requesters=[r for r in ids if int(r["requests"])>0]
    missing=[r for r in requesters if int(r["admitted"])==0]
    return dict(requesters=len(requesters),admitted=len(requesters)-len(missing),missing=missing,never_requested=[int(r["slot"]) for r in ids if int(r["requests"])==0],never_near10=[i for i in range(64) if not any(float(r["dist"])<=10 for r in actors[i::64])])
def profile(p,dest,ticks):
    first=int(ticks[0]["epoch_ms"])-round(int(ticks[0]["work_ns"])/1e6);last=int(ticks[479]["epoch_ms"])
    jf=p/"server.jfr"
    if not jf.is_file():return {"available":False}
    with (dest/"profile.tsv").open("w") as f:
        subprocess.run(["java",str(Path(__file__).with_name("W11ProfileSummary.java")),str(jf),str(first),str(last)],stdout=f,check=True)
    for line in (dest/"profile.tsv").read_text().splitlines():
        if line.startswith(("JFR_WINDOW","CATEGORY\t","ALLOCATION_FIRST_MOD_FRAME\t")):print(dest.name,line,flush=True)
    cpu=json.loads(subprocess.check_output(["jfr","print","--json","--events","jdk.CPULoad",str(jf)]))
    return dict(available=True,sha256=sha(jf.read_bytes()),**w.cpu_metrics(cpu,first,last))
out=Path(sys.argv[1]);out.mkdir(parents=True,exist_ok=True)
assert git("rev-parse","HEAD^")==SOURCE
for case,run,aid,name,digest in CASES:
    repo="repos/BrodXI/crossedmodminecraft"
    meta=json.loads(subprocess.check_output(["gh","api",f"{repo}/actions/artifacts/{aid}"]))
    assert meta["name"]==name and not meta["expired"] and meta["workflow_run"]["id"]==run and meta["workflow_run"]["head_sha"]==SOURCE and meta["digest"]=="sha256:"+digest
    data=subprocess.check_output(["gh","api",f"{repo}/actions/artifacts/{aid}/zip"])
    assert sha(data)==digest
    dest=out/case;dest.mkdir()
    archive=Path("retained")/case;archive.mkdir(parents=True)
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        assert z.testzip() is None
        manifest={i.filename:sha(z.read(i)) for i in z.infolist() if not i.is_dir()}
        z.extractall(archive)
    (dest/"raw-hashes.json").write_text(json.dumps(manifest,indent=2))
    receipt=dict(case=case,source=SOURCE,archive=aid,digest=digest,raw_hashes=manifest)
    if case=="steep":
        p=next(archive.rglob("steep-result.json")).parent
        v=load(p/"steep-result.json");route=steep.verify();samples=v["samples"]
        assert v["commit"]==SOURCE and all(v[k]==x for k,x in cloud.active_source_receipt().items())
        assert v["route"]==route and v["route_lock"]==steep.LOCK and v["driver_sha256"]==sha(Path(steep.__file__).read_bytes())
        assert len(v["identities"])==2 and len(set(v["identities"]))==2
        assert len(samples)==v["sample_count"]==450 and all(abs(math.dist(s["runner"],s["mob"])-s["distance"])<1e-9 for s in samples)
        assert v["near6"]==sum(s["distance"]<=6 for s in samples) and v["near10"]==sum(s["distance"]<=10 for s in samples)
        assert v["mob_upper_ground_samples"]==sum(s["mob_grounded"] and s["mob"][1]>=route["route"][0][1]+8 for s in samples)
        assert v["player_max_ground_y"]>=route["route"][-1][1]-.15 and v["waypoint_reached"]==len(route["route"])-1 and v["duration"]>=48 and v["ticks"]>=800 and v["jump_inputs"]>=8
        assert v["preflight"]["seed"]==route["seed"]==424242 and len(v["preflight"]["face"])==11 and v["preflight"]["route_cells"]==len(route["route"])
        assert v["fixture_qualified"] and len(v["gates"])==9 and all(v["gates"].values())
        assert abs(sum(math.dist(a["runner"],b["runner"]) for a,b in zip(samples,samples[1:]))-v["player_travel"])<1e-7
        receipt.update(verdict={k:x for k,x in v.items() if k not in ("samples","route")},shutdown_lines=shutdown(p/"steep-server.log"))
    else:
        p=next(archive.rglob("w11-ticks.csv")).parent
        driver=flat if case=="flat" else w
        paths,sites=(flat.patches() if case=="flat" else water.patches())
        lock=lockcheck(p,driver,paths,sites)
        ticks,actors,ids=driver.closed(p)
        assert len(ticks)>=480 and len(actors)==len(ticks)*64
        t=ticks[:480];a=actors[:30720]
        assert all(int(r["named_count"])==64 and int(r["bad_identity"])==0 and r["survival"]=="true" for r in ticks)
        assert [int(r["tick"]) for r in ticks]==list(range(int(ticks[0]["tick"]),int(ticks[0]["tick"])+len(ticks)))
        assert all(0<=int(r["planner_admits"])<=4 and 0<=int(r["probe_units"])<=32 for r in ticks)
        assert all(int(r["slot"])==i%64 and int(r["tick"])==int(ticks[i//64]["tick"]) and abs(math.dist(xyz(r),xyz(ticks[i//64],"player_"))-float(r["dist"]))<1e-6 for i,r in enumerate(actors))
        receipt.update(census=census(ids,a),frames=len(ticks),measured_frames=480,actor_ticks=len(a),near6=sum(float(r["dist"])<=6 for r in a),near10=sum(float(r["dist"])<=10 for r in a),tps=480/(int(t[-1]["elapsed_ns"])/1e9),planner_peak=max(int(r["planner_admits"]) for r in t),probe_peak=max(int(r["probe_units"]) for r in t),profile=profile(p,dest,t),shutdown_lines=shutdown(p/"server-console.log"))
        if case=="flat":
            fixture=flat.once((flat.ASSETS/"fixture.py").read_text(),"import json\n","import json\nimport os\n")
            fixture=flat.once(fixture,"closed=wait_closed(HERE.parent)","closed=wait_closed(pathlib.Path(os.environ['CROSSED64_RUNTIME']))")
            assert (p/"fixture"/"fixture.py").read_text()==fixture
            v=load(p/"flat64-verdict.json");m=load(p/"flat64-preclose-metrics.json")
            assert v==dict(m,clean_shutdown=True) and load(p/"shutdown-status.json")=={"clean_shutdown":True,"returncode":0}
            assert v["source_lock"]==lock and v["raw_sha256"]=={n:sha((p/n).read_bytes()) for n in flat.NAMES} and v["jfr_sha256"]==receipt["profile"]["sha256"]
            actual=flat.summarize(p,p/"fixture")
            assert all(v[k]==x for k,x in actual.items()) and actual["pursuit_gate"]=={"all_actors_reached_near10":True,"near10_at_least_80_percent":True}
            receipt.update(fixture_qualified=True,clean_shutdown=True,pursuit_gate=actual["pursuit_gate"])
        else:
            assert lock["original_fixture"]==water.LOCK and (p/"fixture"/"fixture.py").read_bytes()==water.FIXTURE.read_bytes()
            assert len(ticks)==480
            try:water.summarize(p,p/"fixture")
            except RuntimeError as e:
                assert str(e)=="Runner left physical fixture"
            else:raise AssertionError("Expected original runner-bounds failure")
            pos=[xyz(r,"player_") for r in t];wet=[r["player_wet"]=="true" for r in t]
            entry=next((i for i,v in enumerate(wet) if v),480)
            exit_tick=next((i for i in range(entry+1,480) if not wet[i] and t[i]["player_ground"]=="true" and pos[i][0]>=50),480)
            invalid=[{"frame":i,"tick":int(t[i]["tick"]),"position":p0,"x_bad":not 14<=p0[0]<=100,"y_bad":not 72.9<=p0[1]<=80,"z_bad":abs(p0[2]-.5)>3} for i,p0 in enumerate(pos) if not water.v1_runner_bounds(i,p0,exit_tick)]
            assert invalid
            counts=[0,0,0];missing_exit=[]
            for i in range(64):
                rs=a[i::64];first=next((f for f,r in enumerate(rs) if r["wet"]=="true"),480)
                sw=any(r["swim"]=="true" for r in rs)
                ex=any(r["wet"]=="false" and r["ground"]=="true" and float(r["x"])>=50 and float(r["y"])>=76.9 for r in rs[first+1:])
                counts[0]+=first<480;counts[1]+=sw;counts[2]+=ex
                if not ex:missing_exit.append(i)
            receipt.update(fixture_qualified=False,clean_shutdown=False,invalid_count=len(invalid),first_invalid=invalid[0],last_invalid=invalid[-1],runner_entry=entry,runner_exit=exit_tick,runner_ranges=[[min(p[i] for p in pos),max(p[i] for p in pos)] for i in range(3)],entry_swim_exit=counts,missing_exit=missing_exit,first_invalid_context=[dict(frame=i,**t[i]) for i in range(max(0,invalid[0]["frame"]-3),min(480,invalid[0]["frame"]+4))])
            (dest/"runner-bounds.json").write_text(json.dumps(invalid,indent=2))
    (dest/"receipt.json").write_text(json.dumps(receipt,indent=2))
    emit("RETAINED_ORIGINAL",receipt)
