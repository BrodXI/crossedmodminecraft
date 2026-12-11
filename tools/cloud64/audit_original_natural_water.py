"""Retained original mountain/dark/open-bank only. No server launch, no mutation of source."""
import hashlib,io,json,subprocess,sys,zipfile
from pathlib import Path
import run_cloud64 as cloud
import run_natural as n
import run_w11 as w
import run_water64_open_bank_v2 as water
SOURCE="4d5f0039cc11d9525f4ecb789237c751c9ea3b13"
CASES=[
("mountain",48821321783,16541976688,"crossed-64-natural-mountain-225","92b910b51b1c99ccf97996cbd1c255d17c539adfbd0b9b8d58c391111230085d"),
("dark",48821326914,16544386128,"crossed-64-natural-dark-226","92cc9419c4e7c0f6d62c74baa6cf7c4f0aeeff2c758671d12b74b9d08e0850c1"),
("water",48821336584,16542966546,"crossed-64-water64-open-bank-v2-228","05c9b5161d9d5929bd8644cce3a082d2724adc3bdd9c256f76a1a488d0e23ef8")]
RAW={"w11-ticks.csv":"d912741ce34efc76a6af86eedc40200e198fe0ede64d22e66450356a15a745de","w11-actors.csv":"e3eee10652ee810e002f479a03af69af36ef44664242c5b13360aad577fde2da","w11-identity.csv":"47bbb6c8116c77e5587a0e3c6f13693204056b1af628f70c3ace2b3d420f2457","w11-closed.ack":"40b9c32151c35335feae8951a5d75d86ce3f1d7a4ace1a958008650eacdafb57","server.jfr":"2ab0997dd8647417b8cc7744834ffa6f0cb64aea0b717cfb448189c7f91f862f"}
def sha(x):return hashlib.sha256(x).hexdigest()
def git(*a):return subprocess.check_output(["git",*a],text=True).strip()
def emit(k,x):print(k,json.dumps(x,sort_keys=True),flush=True)
def load(p):return json.loads(p.read_text())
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
    if case!="water":
        p=next(archive.rglob("natural-source-lock.json")).parent
        lock=load(p/"natural-source-lock.json");v=load(p/"natural-verdict.json")
        record=load(p/"natural-result.json");ids=load(p/"natural-identity.json")
        label,seed,seconds,gap,route,spawn=n.CASES[case]
        n.verify()
        assert lock["commit"]==SOURCE and lock["active_candidate_name"] is None
        assert all(lock[k]==x for k,x in cloud.active_source_receipt().items())
        assert lock["helper_hashes"]==n.LOCKS and lock["route_sha256"]==route and lock["spawn"]==spawn and lock["seed"]==seed and lock["case"]==case
        assert lock["carpet_sha256"]==cloud.CARPET_SHA256 and lock["driver_sha256"]==sha(Path(n.__file__).read_bytes()) and lock["identity_observer_sha256"]==sha((n.ASSETS/"observe.py").read_bytes())
        actual=n.verdict(case,record,ids,lock["world"]);assert v==dict(lock,**actual)
        t=record["trial"]
        fields={k:t.get(k) for k in ("classification","player_route_valid","player_travel_blocks","verified_trunk_transitions","verified_distinct_trunks","leaf_occupancy_fraction","actual_seconds","ticks","verified_unsupported_air_gap_crossings","sample_count","mob_travel_blocks")}
        physical={"classification":t["classification"]=="valid_canopy_trial","route_valid":t["player_route_valid"],"travel":t["player_travel_blocks"]>=20,"transitions":t["verified_trunk_transitions"]>=2,"trunks":t["verified_distinct_trunks"]>=3,"leaf":t["leaf_occupancy_fraction"]>=.5}
        assert all(physical.values())==actual["gates"]["physical_route"]
        log=(p/"natural-server.log").read_text(errors="replace").splitlines()
        shutdown=[l for l in log if any(s in l.lower() for s in ("stopping server","saving worlds","all dimensions are saved","all chunks are saved","build successful","build failed"))]
        extra={k:x for k,x in t.items() if k!="samples" and any(s in k.lower() for s in ("loss","fail","route","leaf","ground","classif","abort"))}
        receipt=dict(case=case,source=SOURCE,archive=aid,digest=digest,verdict=actual,physical=physical,trial=fields,extra=extra,identity=ids,shutdown_lines=shutdown,raw_hashes={q.name:sha(q.read_bytes()) for q in p.iterdir() if q.is_file()})
        emit("ORIGINAL_NATURAL_RECEIPT",receipt)
    else:
        p=next(archive.rglob("w11-verdict.json")).parent
        v=load(p/"w11-verdict.json");m=load(p/"w11-measured-verdict.json");lock=load(p/"source-lock.json")
        assert v==dict(m,shutdown_qualified=True) and m["shutdown_qualified"] is False
        assert {k:sha((p/k).read_bytes()) for k in RAW}==RAW
        assert v["raw_sha256"]=={k:RAW[k] for k in w.NAMES} and v["jfr_sha256"]==RAW["server.jfr"]
        assert v["source_lock"]==lock and lock["unmodified_source"]["commit"]==SOURCE
        assert cloud.active_source_receipt()=={k:x for k,x in lock["unmodified_source"].items() if k!="commit"}
        assert lock["original_fixture"]==water.LOCK and lock["asset_locks"]==w.LOCKS and lock["carpet_sha256"]==cloud.CARPET_SHA256
        w.verify_assets()
        checked=lock["checked_out_source"]
        assert checked["commit"]==SOURCE and all(git("rev-parse",SOURCE+":"+k)==x for k,x in checked["git_trees"].items())
        paths,sites=water.patches()
        assert sites["planner_callsites"]==8 and sites["probe_callsites"]==3 and all(lock[k]==x for k,x in sites.items())
        assert lock["staged_files"]=={q.relative_to(w.ROOT).as_posix():sha(x.encode()) for q,x in paths.items()}
        files={q:q.read_bytes() for q in (w.ROOT/"src").rglob("*") if q.is_file() and not q.is_symlink()}
        for q,x in paths.items():
            if q.is_relative_to(w.ROOT/"src"):files[q]=x.encode()
        tree=hashlib.sha256()
        for q in sorted(files):tree.update(q.relative_to(w.ROOT).as_posix().encode()+b"\0"+hashlib.sha256(files[q]).digest())
        assert lock["staged_source"]=={"active_source_tree_sha256":tree.hexdigest(),"active_source_files":len(files),"active_candidate_name":None}
        assert (p/"fixture"/"fixture.py").read_bytes()==water.FIXTURE.read_bytes() and sha(water.FIXTURE.read_bytes())==lock["actual_fixture_sha256"]
        actual=json.loads(json.dumps(water.summarize(p,p/"fixture")))
        assert all(v[k]==x for k,x in actual.items())
        ticks,actors,ids=w.closed(p);assert len(ticks)==480 and len(actors)==30720 and len(ids)==64
        assert all(int(r["requests"])==int(r["admitted"])+int(r["denied"]) for r in ids)
        requesters=[r for r in ids if int(r["requests"])>0];missing=[r for r in requesters if int(r["admitted"])==0]
        first=int(ticks[0]["epoch_ms"])-round(int(ticks[0]["work_ns"])/1e6);last=int(ticks[-1]["epoch_ms"])
        cpu=w.cpu_metrics(load(p/"jfr-cpu-load.json"),first,last);assert all(v[k]==x for k,x in cpu.items())
        with (dest/"profile.tsv").open("w") as f:
            subprocess.run(["java",str(Path(__file__).with_name("W11ProfileSummary.java")),str(p/"server.jfr"),str(first),str(last)],stdout=f,check=True)
        for line in (dest/"profile.tsv").read_text().splitlines():
            if line.startswith(("JFR_WINDOW","CATEGORY\t","ALLOCATION_FIRST_MOD_FRAME\t")):print("water",line,flush=True)
        receipt=dict(case=case,source=SOURCE,archive=aid,digest=digest,metrics={k:x for k,x in actual.items() if k not in ("per_actor","per_tick","identity_census")},shutdown=v["shutdown_qualified"],requesters=len(requesters),admitted=len(requesters)-len(missing),missing=missing,never_requested=[int(r["slot"]) for r in ids if int(r["requests"])==0],never_near10=[a["slot"] for a in actual["per_actor"] if a["near10_ticks"]==0],hashes=RAW)
        emit("ORIGINAL_WATER_RECEIPT",receipt)
    (dest/"receipt.json").write_text(json.dumps(receipt,indent=2))
    emit("ORIGINAL_RETAINED_CASE_OK",dict(case=case,source=SOURCE,run=run))
