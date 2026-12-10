"""Hosted build/static contract; does not start a Minecraft server."""
import json
import os
from pathlib import Path
import subprocess
import tempfile
import urllib.request
import zipfile
from canopy_input_receipt import CARPET, sha
from inspect_carpet_input import URL
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
TARGETS={
 "carpet.commands.PlayerCommand": ("commandEnter","commandExit"),
 "carpet.helpers.EntityPlayerActionPack": ("packEnter","packExit"),
 "carpet.helpers.EntityPlayerActionPack$ActionType$3": ("jumpEnter","jumpExit","takeoffEnter","takeoffExit"),
 "carpet.patches.EntityPlayerMPFake": ("motionEnter","motionExit"),
}
def run(*args):
    proc=subprocess.run(args,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    if proc.returncode:
        print(proc.stdout.decode(),flush=True)
        raise RuntimeError("Static contract subprocess failed")
    return proc.stdout
def main():
    if os.environ.get("GITHUB_ACTIONS")!="true" or os.name!="posix":raise RuntimeError("Hosted Linux only")
    if run("git","rev-parse","HEAD").decode().strip()!=os.environ["GITHUB_SHA"]:raise RuntimeError("Wrong source")
    evidence=ROOT/"build/canopy-input-overlay"
    evidence.mkdir(parents=True,exist_ok=False)
    with tempfile.TemporaryDirectory(dir=os.environ["RUNNER_TEMP"]) as tmp:
        tmp=Path(tmp);original=tmp/"carpet.jar";overlay=tmp/"diagnostic.jar";classes=tmp/"classes"
        with urllib.request.urlopen(urllib.request.Request(URL,headers={"User-Agent":"Crossed-private-CI"}),timeout=60) as response:
            original.write_bytes(response.read())
        if sha(original.read_bytes())!=CARPET:raise RuntimeError("Carpet hash mismatch")
        classes.mkdir()
        exports="java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED"
        run("javac","--add-exports",exports,"-d",str(classes),str(HERE/"java/Overlay.java"),str(HERE/"java/Receipt.java"))
        print(run("java","--add-exports",exports,"-cp",str(classes),"canopydiag.Overlay",str(original),str(overlay),str(classes)).decode(),flush=True)
        with zipfile.ZipFile(original) as a,zipfile.ZipFile(overlay) as b:
            names=set(a.namelist());changed={n for n in names if a.read(n)!=b.read(n)}
            expected={n.replace(".","/")+".class" for n in TARGETS}
            if changed!=expected or any(not n.startswith("canopydiag/Receipt") for n in set(b.namelist())-names):raise RuntimeError("Unexpected overlay mutation "+str(changed))
        for target,hooks in TARGETS.items():
            before=run("javap","-classpath",str(original),"-p","-c","-s",target)
            after=run("javap","-classpath",str(overlay),"-p","-c","-s",target)
            for hook in hooks:
                if after.count(("Method canopydiag/Receipt."+hook+":").encode())!=1:raise RuntimeError("Hook missing/duplicate "+hook)
            (evidence/(target+".original.txt")).write_bytes(before)
            (evidence/(target+".overlay.txt")).write_bytes(after)
        result={"scope":"static_overlay_contract_only","source":os.environ["GITHUB_SHA"],"original_sha256":CARPET,"overlay_sha256":sha(overlay.read_bytes()),"changed_classes":sorted(changed),"hooks":TARGETS,"server_started":False,"application_proven":False}
        (evidence/"receipt.json").write_text(json.dumps(result,indent=2)+"\n")
        print("CANOPY_OVERLAY_CONTRACT",json.dumps(result),flush=True)
if __name__=="__main__":main()
