"""Exact retained original physical evidence only; no Minecraft launch or staged writes."""
import collections,hashlib,io,json,math,subprocess,sys,zipfile
from pathlib import Path
import run_w11 as w
import run_cloud64 as cloud
import run_terrace64_bounded as bounded

SOURCE="4d5f0039cc11d9525f4ecb789237c751c9ea3b13"
CASES=json.loads("{\"w11\":{\"run\":48818296844,\"id\":16540452272,\"name\":\"crossed-64-w11-223\",\"archive\":\"c8f27427cf6d6360a575f1b4420b307ef67d0e2ad09ec1379fdc0b7c673d1182\",\"raw\":{\"w11-ticks.csv\":\"de0755b5979fb08e83c5d48a188b18562941c362253e4667f7345a67eb9c7f1f\",\"w11-actors.csv\":\"0bada33ff442e596b639870e55155c90b61958ea24adeba98bec41dc2379504f\",\"w11-identity.csv\":\"a563a7b42010ef27ff0f641b4b0fdacc9cf02599b62f3b08eaf2793c1aa7bf1b\",\"w11-closed.ack\":\"4e5d308fd337c2c98784215a3cb4181ae117fbb5c0ce9986a227cdb351c3da93\",\"server.jfr\":\"213690aab8b0c684af7307624f21d24f353b50ffdf315c98e77d73bc8c971c73\"}},\"terrace\":{\"run\":48818302214,\"id\":16539703113,\"name\":\"crossed-64-terrace64-bounded-224\",\"archive\":\"bbfc29c467c76bd17ad0c44a936e18b103c56faaf07458e80ee4c875b1e9a3f4\",\"raw\":{\"w11-ticks.csv\":\"8c2504555fda6208e5a2e6215c4c8e1270ffd3573a13c98de2a5c5fefe662ae3\",\"w11-actors.csv\":\"f527c7d9d29e6b2e03886ca3464e2748736ca362ca991933ceacaee0e25ef118\",\"w11-identity.csv\":\"4d00aa19d920c7fcc1ab29da724974aedbffd5a74b29105a8182f26e6969fa82\",\"w11-closed.ack\":\"802f8dfb86daf9d1d5b46ef4ff33dc685dd92e7204ebd6aa684a5aa01cdac354\",\"server.jfr\":\"52a461e08a8de9e5edef1b35f5de282a663742112c29fdd626269521c67db162\"}}}")
def sha(data): return hashlib.sha256(data).hexdigest()
def emit(tag,value): print(tag,json.dumps(value,sort_keys=True),flush=True)
def git(*args): return subprocess.check_output(["git",*args],text=True).strip()
def source_digest(paths):
    files={p:p.read_bytes() for p in (w.ROOT/"src").rglob("*") if p.is_file() and not p.is_symlink()}
    for p,content in paths.items():
        if p.is_relative_to(w.ROOT/"src"): files[p]=content.encode("utf8")
    tree=hashlib.sha256()
    for p in sorted(files):
        tree.update(p.relative_to(w.ROOT).as_posix().encode("utf8")+b"\0"+hashlib.sha256(files[p]).digest())
    return {"active_source_tree_sha256":tree.hexdigest(),"active_source_files":len(files),"active_candidate_name":None}

out=Path(sys.argv[1]);out.mkdir(parents=True,exist_ok=True)
repo="repos/BrodXI/crossedmodminecraft"
assert git("rev-parse","HEAD^")==SOURCE
for kind,c in CASES.items():
    dest=out/kind;dest.mkdir()
    raw=c["raw"]
    meta=json.loads(subprocess.check_output(["gh","api",f"{repo}/actions/artifacts/{c['id']}"]))
    assert meta["id"]==c["id"] and meta["name"]==c["name"] and not meta["expired"]
    assert meta["workflow_run"]["id"]==c["run"] and meta["workflow_run"]["head_sha"]==SOURCE
    assert meta["digest"]=="sha256:"+c["archive"]
    data=subprocess.check_output(["gh","api",f"{repo}/actions/artifacts/{c['id']}/zip"])
    assert sha(data)==c["archive"]
    archive=Path("retained")/kind;archive.mkdir(parents=True)
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        assert z.testzip() is None
        z.extractall(archive)
    roots=list(archive.rglob("w11-verdict.json"));assert len(roots)==1
    p=roots[0].parent
    v=json.loads(roots[0].read_text())
    m=json.loads((p/"w11-measured-verdict.json").read_text())
    assert v==dict(m,shutdown_qualified=True) and m["shutdown_qualified"] is False
    assert {k:sha((p/k).read_bytes()) for k in raw}==raw
    assert v["raw_sha256"]=={k:raw[k] for k in w.NAMES} and v["jfr_sha256"]==raw["server.jfr"]
    lock=json.loads((p/"source-lock.json").read_text())
    assert v["source_lock"]==lock and lock["unmodified_source"]["commit"]==SOURCE
    assert lock["unmodified_source"]["active_candidate_name"] is None
    assert cloud.active_source_receipt()=={k:x for k,x in lock["unmodified_source"].items() if k!="commit"}
    assert source_digest({})==cloud.active_source_receipt()
    assert lock["planner_callsites"]==8 and lock["probe_callsites"]==3
    w.verify_assets();assert lock["asset_locks"]==w.LOCKS and lock["carpet_sha256"]==cloud.CARPET_SHA256
    if "checked_out_source" in lock:
        checked=lock["checked_out_source"]
        assert checked["commit"]==SOURCE
        assert all(git("rev-parse",SOURCE+":"+path)==digest for path,digest in checked["git_trees"].items())
    if kind=="terrace":
        paths,sites=bounded.patches()
        assert lock["original_fixture"]==bounded.LOCK and lock["bounded_route_lock"]==bounded.LOCK
        fixture=bounded.stage_fixture(bounded.original())
        actual=bounded.summarize(p,p/"fixture")
        assert len(v["physical_checks"])==13 and all(v["physical_checks"].values())
    else:
        paths,sites=w.patches()
        fixture=w.stage_fixture((w.ASSETS/"fixture.py").read_text(encoding="utf8"))
        actual=w.summarize(p,p/"fixture")
    assert all(lock[k]==x for k,x in sites.items())
    assert lock["staged_files"]=={q.relative_to(w.ROOT).as_posix():sha(x.encode("utf8")) for q,x in paths.items()}
    assert lock["staged_source"]==source_digest(paths)
    assert (p/"fixture"/"fixture.py").read_text(encoding="utf8")==fixture
    assert sha((p/"fixture"/"fixture.py").read_bytes())==lock["actual_fixture_sha256"]
    actual=json.loads(json.dumps(actual))
    assert all(v[k]==x for k,x in actual.items()),[k for k,x in actual.items() if v[k]!=x]
    ticks,actors,ids=w.closed(p)
    assert len(ids)==64 and len({r["uuid"] for r in ids})==64
    frames=ticks[:480];rows=actors[:30720]
    assert len(frames)==480 and len(rows)==30720
    requesters=[r for r in ids if int(r["requests"])>0]
    admitted=[r for r in requesters if int(r["admitted"])>0]
    missing=[r for r in requesters if int(r["admitted"])==0]
    if kind=="w11":
        assert [int(r["slot"]) for r in missing]==v["ascent_diagnostics"]["never_admitted_slots"]==[45]
        assert len(missing)==v["requesting_actors_without_planner_admission"]
    first=int(frames[0]["epoch_ms"])-round(int(frames[0]["work_ns"])/1e6)
    last=int(frames[-1]["epoch_ms"])
    cpu=w.cpu_metrics(json.loads((p/"jfr-cpu-load.json").read_text()),first,last)
    assert all(v[k]==x for k,x in cpu.items())
    result=dict(source=SOURCE,run=c["run"],artifact=c["id"],archive_sha256=c["archive"],raw_hashes=raw,
        fixture=lock["actual_fixture_sha256"],frames=len(frames),retained_frames=len(ticks),actors=len(ids),actor_ticks=len(rows),
        requesters=len(requesters),admitted=len(admitted),missing=missing,
        never_requested=[int(r["slot"]) for r in ids if int(r["requests"])==0],
        planner_peak=v["planner_peak"],probe_peak=v["probe_peak"],tps=v["tps"],near6=v["near6_pairs"],near10=v["near10_pairs"],upper=v["upper_ground_pairs"],
        fixture_qualified=v["fixture_qualified"],shutdown=v["shutdown_qualified"],
        scope="original identity census uses retained closed window semantics; no causal performance or paid support inference")
    if kind=="w11": result.update(ascent=v["ascent_diagnostics"],gate=w.pursuit_gate(v,1,1))
    else: result.update(phases=v["actor_phase_pairs"],physical_checks=v["physical_checks"])
    emit("ORIGINAL_RETAINED_"+kind.upper(),result)
    (dest/"verdict-receipt.json").write_text(json.dumps(result,indent=2)+"\n")
    (dest/"identity-census.json").write_text(json.dumps(ids,indent=2)+"\n")
    if kind=="w11":
        def xyz(r): return tuple(float(r[k]) for k in "xyz")
        def wall(r): return float(r["x"])>=16 and -15<=float(r["z"])<=15
        stationary=0
        for i in range(64):
            track=rows[i::64];streak=0;longest=0
            for a,b in zip(track,track[1:]):
                same=a["ground"]==b["ground"]=="true" and wall(a) and wall(b) and math.dist(xyz(a),xyz(b))<=.005
                streak=streak+1 if same else 0
                longest=max(longest,streak)
            stationary+=longest>=8
        emit("W11_STATIONARY_CENSUS",dict(actors=stationary,scope="grounded wall-band positional only, no causal ownership proof"))
    markers=("GroundPursuitDebug","PLACE_STEP","PILLAR_UP","FRONT_WALL","COMPLETED_STAIR_APPROACH","objective-changed-or-target-drift","PAID_COMMIT","GROUNDED_PAID_CONTACT")
    for q in archive.rglob("*.log"):
        if q.name not in ("server-console.log","latest.log"): continue
        lines=q.read_text(errors="replace").splitlines()
        emit("ORIGINAL_EVENT_COVERAGE",dict(scenario=kind,file=str(q.relative_to(archive)),lines=len(lines),counts={x:sum(x in line for line in lines) for x in markers}))
    with (dest/"profile.tsv").open("w") as f:
        subprocess.run(["java",str(Path(__file__).with_name("W11ProfileSummary.java")),str(p/"server.jfr"),str(first),str(last)],stdout=f,check=True)
    lines=(dest/"profile.tsv").read_text().splitlines()
    totals={};stacks=collections.Counter()
    for line in lines:
        a=line.split("\t")
        if a[0]=="TYPE_TOTAL":totals[a[1]]=int(a[2])
        elif a[0]=="TYPE_STACK":stacks[a[1]]+=int(a[2])
    assert totals and totals==dict(stacks)
    for line in lines:
        if line.startswith(("JFR_WINDOW","CATEGORY\t","FIRST_MOD_FRAME\t","LEAF\t","ALLOCATION_FIRST_MOD_FRAME\t")): print(kind,line,flush=True)
    emit("ORIGINAL_RETAINED_OK",dict(scenario=kind,source=SOURCE,run=c["run"]))
