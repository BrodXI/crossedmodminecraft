"""Inspect exact already-built hosted artifacts; no rebuild, no simulation."""
import hashlib, io, json, subprocess, sys, zipfile
from pathlib import Path

BUILDS = [
    (48814982695,16538500583,"4d5f0039cc11d9525f4ecb789237c751c9ea3b13","crossed-build-259","209fe1ad93d8a83a9925cea85e65522c4c494b3b5e08e06f8fe0ee06c443a29e"),
]
out=Path(sys.argv[1])
out.mkdir(parents=True,exist_ok=True)
repo="repos/BrodXI/crossedmodminecraft"
def git(*args):
    return subprocess.check_output(["git",*args],text=True)
def sha(data):
    return hashlib.sha256(data).hexdigest()
for run,aid,commit,artifact,digest in BUILDS:
    metadata=json.loads(subprocess.check_output(["gh","api",f"{repo}/actions/artifacts/{aid}"]))
    assert metadata["id"]==aid and metadata["name"]==artifact and not metadata["expired"]
    assert metadata["digest"]=="sha256:"+digest
    assert metadata["workflow_run"]["id"]==run and metadata["workflow_run"]["head_sha"]==commit
    raw=subprocess.check_output(["gh","api",f"{repo}/actions/artifacts/{aid}/zip"])
    assert sha(raw)==digest
    testfiles=git("ls-tree","-r","--name-only",commit,"src/gametest").splitlines()
    testclasses={s.removeprefix("src/gametest/java/").removesuffix(".java") for s in testfiles if s.startswith("src/gametest/java/") and s.endswith(".java")}
    assert any(c.endswith("/EquippedStairLedgerMixin") for c in testclasses)
    assert any(c.endswith("/EquippedStairLedgerAccess") for c in testclasses)
    assert any(c.endswith("/LateStepPlacementReceipt") for c in testclasses)
    assert any(c.endswith("/LateStepPlacementReceiptMixin") for c in testclasses)
    assert any(c.endswith("/NamedCrewMultiWaterBankObservationGameTests") for c in testclasses)
    assert len(testclasses)==63
    assert any(c.endswith("/NamedCrewOverheadDiagonalObservationGameTests") for c in testclasses)
    base="a688d27f496a9bb71baccf5054e6602198b49167"
    oldfiles=git("ls-tree","-r","--name-only",base,"src/gametest").splitlines()
    assert set(oldfiles)==set(testfiles)
    for path in oldfiles:
        if path.endswith("/NamedCrewReusableStaircaseGameTests.java"):
            old=git("show",base+":"+path)
            new=git("show",commit+":"+path)
            start=new.index("    /** Same autonomous dual-stair geometry as the qualified RED;")
            end=new.index("    /**\n     * Separate real placement contention regression.",start)
            assert "namedAlignedDualStairAtLiveOwnerEdge" in new[start:end]
            assert new[:start]+new[end:]==old
        else:
            assert git("rev-parse",base+":"+path)==git("rev-parse",commit+":"+path)
    testresources={s.removeprefix("src/gametest/resources/") for s in testfiles if s.startswith("src/gametest/resources/") and s!="src/gametest/resources/fabric.mod.json"}
    main=json.loads(git("show",commit+":src/main/resources/fabric.mod.json"))
    mixins=json.loads(git("show",commit+":src/main/resources/crossed_nomad.mixins.json"))
    receipts=[]
    with zipfile.ZipFile(io.BytesIO(raw)) as artifact_zip:
        assert artifact_zip.testzip() is None
        jars=[n for n in artifact_zip.namelist() if n.endswith(".jar")]
        assert jars, "No retained JAR"
        playable=[]
        for n in jars:
            data=artifact_zip.read(n)
            with zipfile.ZipFile(io.BytesIO(data)) as jar:
                assert jar.testzip() is None
                names=set(jar.namelist())
                forbidden=[e for e in names if e in testresources or e.startswith("com/branrod/crossednomad/gametest/") or
                    (e.endswith(".class") and e.removesuffix(".class").split("$")[0] in testclasses) or
                    (e.endswith(".java") and e.removesuffix(".java") in testclasses)]
                assert not forbidden,(n,forbidden)
                if "fabric.mod.json" not in names:
                    continue
                manifest=json.loads(jar.read("fabric.mod.json"))
                assert manifest["id"]=="crossed_nomad" and manifest["entrypoints"]==main["entrypoints"]
                assert manifest["mixins"]==main["mixins"] and "fabric-gametest" not in manifest["entrypoints"]
                assert json.loads(jar.read("crossed_nomad.mixins.json"))==mixins
                if "com/branrod/crossednomad/CrossedNomad.class" in names and not n.endswith(("-dev.jar","-sources.jar")):
                    assert "com/branrod/crossednomad/entity/ai/CrossedTraversalGoal.class" in names
                    assert "com/branrod/crossednomad/entity/ai/CrossedTerrainActionExecutor.class" in names
                    assert "${version}" not in manifest["version"]
                    playable.append(n)
                receipts.append({"name":n,"sha256":sha(data),"entries":len(names),"mod_id":manifest["id"],"version":manifest["version"],"forbidden_entries":len(forbidden)})
        assert len(playable)==1,playable
    receipt={"source":commit,"run":run,"artifact":aid,"archive_sha256":digest,"test_source_stems_checked":len(testclasses),"test_resources_checked":len(testresources),"playable_jar":playable[0],"jars":receipts,"test_isolation":True}
    print("PLAYABLE_JAR_ISOLATION_OK",json.dumps(receipt,sort_keys=True),flush=True)
    (out/f"{run}.json").write_text(json.dumps(receipt,indent=2)+"\n")
