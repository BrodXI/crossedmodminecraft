"""Opt-in original route diagnostic on exact a688d27f source. No change to historical helper bytes."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import runpy
import shutil
import subprocess
import sys

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
sys.path.insert(0,str(ROOT/"tools/cloud64"))
import run_cloud64 as cloud
import run_natural as natural
import canopy_input_receipt as client

BASE="a688d27f496a9bb71baccf5054e6602198b49167"
SRC_TREE="7738f95d43dcba3d5f512bd588ee8e10b8091d6d"
QUALIFIED="e5ea2048b71b29e9bdda1f6c58f20288baa2f802"
DERIVED="710cd4bf21dcba42056e5a90eac70dbe09d125545c996b8527f836eff47bee62"
BLOBS={
    "java/Receipt.java":"2cd4dceafcd2e80fecf307ba961cf883eb4fb996",
    "java/Overlay.java":"373b8ae3cab740bef4dece9d445fc5d56fe0d41e",
    "canopy_input_receipt.py":"da5a7ed0f8c77eab2efa6706e2325cb5af707df4",
    "correlate_receipts.py":"6d6861bc5d66e5fde9e22ac2934733c308de0379",
}
def require(ok,reason):
    if not ok:raise RuntimeError("NATURAL_OBSERVER_INVALID "+reason)

def git(*args):
    return subprocess.check_output(["git",*args],cwd=ROOT,text=True).strip()

def blob(path):
    data=path.read_bytes()
    return hashlib.sha1(("blob "+str(len(data))+"\0").encode()+data).hexdigest()

def verify_checkout():
    require(os.environ.get("GITHUB_ACTIONS")=="true" and os.environ.get("RUNNER_ENVIRONMENT")=="github-hosted" and sys.platform=="linux","hosted Linux only")
    require(Path(os.environ["GITHUB_WORKSPACE"]).resolve()==ROOT,"workspace")
    require(not os.environ.get("CROSSED64_CANDIDATE"),"no archived candidate substitution")
    require(git("rev-parse","HEAD")==os.environ["GITHUB_SHA"],"exact workflow commit")
    subprocess.check_call(["git","merge-base","--is-ancestor",BASE,"HEAD"],cwd=ROOT)
    allowed={".github/workflows/crossed-64-named.yml",*(str((HERE/name).relative_to(ROOT)) for name in BLOBS),str((HERE/"natural_observer.py").relative_to(ROOT)),str((HERE/"NATURAL_OBSERVER_SCOPE.md").relative_to(ROOT))}
    require(set(git("diff","--name-only",BASE,"HEAD").splitlines())==allowed,"only diagnostic files differ from qualified candidate")
    require(git("rev-parse","HEAD:src")==SRC_TREE,"exact production source tree")
    # Verify raw working-tree bytes against exact committed blobs, not merely index or diff.
    for line in git("ls-tree","-r","HEAD","src","tools/cloud64","gradle","build.gradle","settings.gradle","gradle.properties","gradlew").splitlines():
        meta,name=line.split("\t",1)
        mode,kind,oid=meta.split()
        path=ROOT/name
        require(kind=="blob" and mode in ("100644","100755") and path.is_file() and not path.is_symlink() and blob(path)==oid,"working tree "+name)
    require(not git("ls-files","--others","--exclude-standard","src"),"unexpected source files")
    require(len([p for p in (ROOT/"src").rglob("*") if p.is_file()])==284,"source file census")
    for name,expected in BLOBS.items():
        require(blob(HERE/name)==expected,"qualified observer blob "+name)
    # Original driver and identity observer unchanged from the historical exact locks.
    client.check_file(ROOT/"tools/cloud64/run_natural.py",client.DRIVER)
    client.check_file(ROOT/"tools/cloud64/natural/observe.py",client.OBSERVER)
    require(natural.LOCKS==client.HELPERS,"historical helper manifest")
    natural.verify()
    return cloud.active_source_receipt()

def configure_lock(runtime,pristine):
    source=verify_checkout()
    client.BASE=BASE
    client.SOURCE=source["active_source_tree_sha256"]
    def preflight(repo,staged,jar):
        require(Path(repo)==ROOT and Path(staged)==runtime and Path(jar)==pristine,"capture paths")
        client.check_file(ROOT/"tools/cloud64/run_natural.py",client.DRIVER)
        client.check_file(runtime/"forest/observe.py",client.OBSERVER)
        for name,digest in client.HELPERS.items():
            client.check_file(ROOT/"tools/cloud64/natural"/name,digest)
            client.check_file(runtime/name,digest)
        client.check_file(pristine,client.CARPET)
        return {"base":BASE,"source":client.SOURCE,"driver":client.DRIVER,"observer":client.OBSERVER,"helpers":dict(client.HELPERS),"carpet":client.CARPET}
    client.preflight=preflight

def child():
    # Only invoked in the exact original fixture subprocess, not the server.
    runtime=ROOT/"run"
    require(Path.cwd()==runtime/"forest","original fixture cwd")
    require(sys.argv[1]=="--child","bootstrap argument")
    sys.argv=["observe.py",*sys.argv[2:]]
    label=sys.argv[sys.argv.index("--label")+1]
    pristine=Path(os.environ["CANOPY_PRISTINE_CARPET"])
    configure_lock(runtime,pristine)
    sys.path.insert(0,str(runtime))
    sys.path.insert(0,str(runtime/"forest"))
    from rcon_client import Rcon
    capture=client.ClientBoundaryReceipt(ROOT,runtime,pristine,label)
    Rcon.cmd=capture.wrap(Rcon.cmd)
    # Original observer saves this exact wrapped method and retains all existing identity probes.
    try:
        runpy.run_path(str(runtime/"forest/observe.py"),run_name="__main__")
    finally:
        capture.write_closed(cloud.EVIDENCE/"canopy-client-receipt.json")

def main(case):
    source=verify_checkout()
    require(case in natural.CASES,"original canopy case only")
    label=natural.CASES[case][0]
    original_setup=cloud.setup_ephemeral_server
    original_run=subprocess.run
    pristine=Path(os.environ["RUNNER_TEMP"])/("carpet-pristine-"+os.environ["GITHUB_RUN_ID"]+".jar")
    classes=Path(os.environ["RUNNER_TEMP"])/("carpet-observer-classes-"+os.environ["GITHUB_RUN_ID"])
    evidence=cloud.EVIDENCE
    def setup():
        runtime,password=original_setup()
        original=runtime/"mods"/cloud.CARPET_NAME
        client.check_file(original,client.CARPET)
        require(not pristine.exists() and not classes.exists(),"exclusive derived paths")
        original.rename(pristine)
        classes.mkdir()
        exports="java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED"
        original_run(["javac","--add-exports",exports,"-d",str(classes),str(HERE/"java/Overlay.java"),str(HERE/"java/Receipt.java")],check=True)
        original_run(["java","--add-exports",exports,"-cp",str(classes),"canopydiag.Overlay",str(pristine),str(original),str(classes)],check=True)
        derived=client.sha(original.read_bytes())
        # Build output can differ in ZIP metadata; retain actual bytes and exact source/entry identity.
        (evidence/"canopy-overlay-lock.json").write_text(json.dumps({"production_parent":BASE,"production_git_tree":SRC_TREE,"qualified_hook_commit":QUALIFIED,"qualified_hook_blobs":BLOBS,"qualified_prior_derived_sha256":DERIVED,"actual_derived_sha256":derived,"original_carpet_sha256":client.CARPET,**source,"case":case,"scope":"instrumented_diagnostic_not_original_acceptance","overhead":"same qualified bounded reflective capture, one runner only; no added RCON queries, waits or tick operations; overhead included, no matched timing baseline"},indent=2))
        os.environ["JAVA_TOOL_OPTIONS"]=os.environ.get("JAVA_TOOL_OPTIONS","")+" -Dcrossed.canopy.receipt.runner=FSC"+label+"Runner -Dcrossed.canopy.receipt.path="+str(evidence/"canopy-server-receipt.tsv")
        os.environ["CANOPY_PRISTINE_CARPET"]=str(pristine)
        return runtime,password
    def launch(args,*a,**kw):
        if isinstance(args,list) and args[:3]==[sys.executable,"-u","observe.py"]:
            require(Path(kw["cwd"])==ROOT/"run/forest","fixture launch cwd")
            require(args[3:]==["--label",label,"--revision","cloud-original-v4","--live-world",f"forest-canopy-seed{label}-{str(natural.CASES[case][1]).replace('-','neg')}-cloud-original-v4","--seconds",str(natural.CASES[case][2]),"--ground-pursuit-debug"]+(["--challenge-gap"] if natural.CASES[case][3] else []),"original fixture arguments")
            return original_run([sys.executable,"-u",str(HERE/"natural_observer.py"),"--child",*args[3:]],*a,**kw)
        return original_run(args,*a,**kw)
    cloud.setup_ephemeral_server=setup
    subprocess.run=launch
    # The original driver owns exact world, seed, route, observer, timing, cleanup and verdict.
    # Invalid fixture status remains invalid. Diagnostic correlation runs even after an invalid route.
    try:
        natural.run(case)
    finally:
        subprocess.run=original_run
        cloud.setup_ephemeral_server=original_setup
        configure_lock(ROOT/"run",pristine)
        from correlate_receipts import correlate
        paths=[evidence/name for name in ("canopy-client-receipt.json","canopy-server-receipt.tsv","natural-identity.json")]
        if all(p.is_file() for p in paths):
            try:
                result=correlate(json.loads(paths[0].read_text()),paths[1].read_text(),json.loads(paths[2].read_text()))
                result.update({"case":case,"production_parent":BASE,"qualified_hook_commit":QUALIFIED,"original_acceptance_qualified":False})
                (evidence/"canopy-correlation.json").write_text(json.dumps(result,indent=2))
                print("CANOPY_DIAGNOSTIC_CORRELATION",json.dumps({"case":case,"commands":len(result["commands"]),"motion_intervals":len(result["motion_intervals"]),"grounded_takeoff_calls":len(result["grounded_takeoff_call_exits"]),"runner_uuid":result["runner_uuid"],"scope":"instrumented diagnostic only"}),flush=True)
            except Exception as exc:
                print("CANOPY_DIAGNOSTIC_CORRELATION_INVALID",type(exc).__name__,str(exc)[:300],flush=True)
                raise
        else:
            raise RuntimeError("CANOPY_DIAGNOSTIC_MISSING_RECEIPT "+",".join(p.name for p in paths if not p.is_file()))

if __name__=="__main__":
    if len(sys.argv)>1 and sys.argv[1]=="--child":child()
    else:
        parser=argparse.ArgumentParser()
        parser.add_argument("--scenario",required=True,choices=["natural-"+x for x in natural.CASES])
        main(parser.parse_args().scenario.removeprefix("natural-"))
