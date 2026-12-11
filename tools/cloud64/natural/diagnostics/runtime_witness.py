"""Independent hosted Carpet application witness, not a natural acceptance workload."""
import importlib.util
import json
import math
import os
from pathlib import Path
import re
import shutil
import signal
import subprocess
import sys
import tempfile
import time

from canopy_input_receipt import ClientBoundaryReceipt, HELPERS, CARPET, sha
from correlate_receipts import correlate, require
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
sys.path.insert(0,str(ROOT/"tools/cloud64"))
import run_cloud64 as cloud

RUNNER="FSC2Runner"
EVIDENCE=ROOT/"build/canopy-runtime-witness"
FLOOR_Y=79
FEET_Y=80
BOUNDS=(-4,48,-5,5)
UUID_RE=re.compile(r"\[I;\s*(-?\d+(?:,\s*-?\d+){3})\]")
POS_RE=re.compile(r"[-+]?\d+(?:\.\d+)?(?:[eE][-+]?\d+)?d")

def checked(r, command):
    result=r.cmd(command)
    if any(x in result for x in ("Unknown or incomplete command","Incorrect argument","No entities found","No player was found","No player found")):
        raise RuntimeError("Command failed: "+command+" => "+result)
    return result

def pos(r):
    values=POS_RE.findall(r.cmd("data get entity "+RUNNER+" Pos"))
    return [float(x[:-1]) for x in values[-3:]] if len(values)>=3 else None

def endpoint(r):
    ident=UUID_RE.search(checked(r,"data get entity "+RUNNER+" UUID"))
    require(ident is not None,"endpoint UUID")
    require(re.search(r"\b0\s*$",checked(r,"data get entity "+RUNNER+" playerGameType")) is not None,"endpoint Survival")
    xyz=pos(r)
    require(xyz is not None and abs(xyz[1]-FEET_Y)<.01,"endpoint supported height")
    require(re.search(r"\b1b\b|\btrue\b",checked(r,"data get entity "+RUNNER+" OnGround"),re.I) is not None,"endpoint grounded")
    x,y,z=map(math.floor,xyz)
    require("Seed:" in checked(r,f"execute if block {x} {y-1} {z} minecraft:stone run seed"),"endpoint actual stone")
    return {"uuid":ident.group(1).replace(" ",""),"pos":xyz,"grounded":True,"survival":True}

def verify_motion(server, result):
    rows=[line.split("\t") for line in server.splitlines()[1:-1]]
    def f(r,i):return float(r[i])
    def grounded(r):return r[13]=="true"
    def inside(r):return BOUNDS[0]<=f(r,5)<BOUNDS[1]+1 and BOUNDS[2]<=f(r,7)<BOUNDS[3]+1 and f(r,6)>=FEET_Y-.001
    jump_commands=[c for c in result["commands"] if c["command"]==f"player {RUNNER} jump"]
    require(len(jump_commands)==1,"exactly one jump command")
    jump=jump_commands[0]; js=jump["server_serial"]
    require(len(result["grounded_takeoff_call_exits"])==1,"exactly one actual grounded takeoff call")
    s,t,j=result["grounded_takeoff_call_exits"][0]
    require(s==js and j>jump["exit_row"],"takeoff not linked to jump serial")
    enter=rows[j-1]; exit=rows[j]
    require(enter[3]=="takeoff_enter" and grounded(enter) and int(enter[4])==t and f(exit,9)>f(enter,9)+.1,"actual vertical velocity not changed by takeoff")
    j_exit=rows[jump["exit_row"]]
    require(j_exit[22]=="true","jump command did not queue JUMP")
    motions=[]; prior=None
    for tick,serial,start,end in result["motion_intervals"]:
        a,b=rows[start],rows[end]
        require(inside(a) and inside(b),"motion left support platform bounds")
        if prior is not None:require(tick==prior+1,"nonconsecutive real runner tick")
        prior=tick
        pack=[r for r in rows[start+1:end] if r[3]=="pack_exit"]
        require(len(pack)==1,"motion lacks exact pack exit")
        motions.append((tick,serial,a,b,pack[0]))
    applied=[]
    for c in result["commands"]:
        r=rows[c["exit_row"]]
        if c["command"].endswith(" move forward"):
            require(f(r,18)>0,"forward not queued")
            for tick,serial,a,b,pack in motions:
                if serial==c["server_serial"] and f(pack,16)>0 and f(b,5)>f(a,5)+.001:
                    applied.append((c["server_serial"],tick));break
        elif c["command"].endswith(" stop"):require(f(r,18)==0,"stop did not clear pack forward")
        elif " look " in c["command"]:require(abs(f(r,11)+90)<.01 and abs(f(r,12))<.01,"look not applied")
    require(bool(applied),"no exact forward command followed by applied input and physical east motion")
    airborne=[(tick,b) for tick,serial,a,b,pack in motions if tick>=t and not grounded(b) and f(b,6)>FEET_Y+.1]
    require(bool(airborne),"no actual airborne displacement")
    landing=[(tick,b) for tick,serial,a,b,pack in motions if tick>airborne[-1][0] and grounded(b) and abs(f(b,6)-FEET_Y)<.01]
    require(bool(landing),"no actual grounded landing")
    takeoff_motion=[(tick,a,b) for tick,serial,a,b,pack in motions if tick==t and serial==js]
    require(len(takeoff_motion)==1 and f(takeoff_motion[0][2],6)>f(takeoff_motion[0][1],6)+.05,"takeoff did not produce same-tick real movement")
    return {"jump_command_serial":js,"takeoff_tick":t,"takeoff_velocity_y_before":f(enter,9),"takeoff_velocity_y_after":f(exit,9),
            "first_airborne_tick":airborne[0][0],"maximum_feet_y":max(f(b,6) for tick,b in airborne),"grounded_landing_tick":landing[0][0],
            "forward_application_serial_ticks":applied,"captured_motion_ticks":len(motions),
            "start_position":[f(motions[0][2],i) for i in (5,6,7)],"end_position":[f(motions[-1][3],i) for i in (5,6,7)]}

def main():
    require(os.environ.get("GITHUB_ACTIONS")=="true" and os.environ.get("RUNNER_ENVIRONMENT")=="github-hosted" and os.name=="posix","hosted Linux only")
    require(cloud.git_sha()==os.environ["GITHUB_SHA"],"source mismatch")
    EVIDENCE.mkdir(parents=True,exist_ok=False)
    runtime,password=cloud.setup_ephemeral_server()
    props=dict(line.split("=",1) for line in cloud.server_properties(password).splitlines())
    props.update({"level-name":"isolated-carpet-application-witness","level-type":"minecraft:flat","spawn-animals":"false","spawn-monsters":"false","spawn-npcs":"false","difficulty":"peaceful"})
    (runtime/"server.properties").write_text("".join(f"{k}={v}\n" for k,v in props.items()))
    assets=ROOT/"tools/cloud64/natural"
    for name in HELPERS:
        dest=runtime/name;dest.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(assets/name,dest)
    shutil.copyfile(assets/"observe.py",runtime/"forest/observe.py")
    original=runtime/"mods"/cloud.CARPET_NAME
    capture=ClientBoundaryReceipt(ROOT,runtime,original,"2")
    with tempfile.TemporaryDirectory(dir=os.environ["RUNNER_TEMP"]) as tmp:
        tmp=Path(tmp); pristine=tmp/"carpet.jar";original.rename(pristine);classes=tmp/"classes";classes.mkdir()
        exports="java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED"
        subprocess.run(["javac","--add-exports",exports,"-d",str(classes),str(HERE/"java/Overlay.java"),str(HERE/"java/Receipt.java")],check=True)
        subprocess.run(["java","--add-exports",exports,"-cp",str(classes),"canopydiag.Overlay",str(pristine),str(original),str(classes)],check=True)
        overlay_sha=sha(original.read_bytes())
    # Use the byte-identical historical wire client without altering its file.
    spec=importlib.util.spec_from_file_location("natural_witness_rcon",runtime/"rcon_client.py")
    module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
    original_cmd=module.Rcon.cmd;module.Rcon.cmd=capture.wrap(original_cmd)
    receipt=EVIDENCE/"server-receipt.tsv"
    env=dict(os.environ,CROSSED64_RCON_HOST="127.0.0.1",CROSSED64_RCON_PORT="25673",CROSSED64_RCON_PASSWORD=password)
    env["JAVA_TOOL_OPTIONS"]=env.get("JAVA_TOOL_OPTIONS","")+" -Dcrossed.canopy.receipt.runner="+RUNNER+" -Dcrossed.canopy.receipt.path="+str(receipt)
    proc=None;r=None
    with (EVIDENCE/"server-console.log").open("w") as log:
        try:
            proc=subprocess.Popen([str(ROOT/"gradlew"),"runServer","--no-daemon","--max-workers=2","--console=plain"],cwd=ROOT,env=env,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
            cloud.wait_for_rcon(proc,env,timeout=600)
            r=module.Rcon()
            checked(r,"forceload add -16 -16 63 15")
            checked(r,"fill -4 79 -5 48 79 5 minecraft:stone")
            checked(r,"fill -4 80 -5 48 83 5 minecraft:air")
            checked(r,f"player {RUNNER} spawn at 0.50 80.00 0.50 facing -90 0 in minecraft:overworld in survival")
            for _ in range(70):
                if pos(r) is not None:break
                time.sleep(.2)
            else:raise RuntimeError("fake player did not spawn")
            checked(r,f"player {RUNNER} stop")
            time.sleep(.5) # independent witness initial settle, outside measured input sequence
            start=endpoint(r)
            # Original canopy command order and .16 s loop cadence; no extra probes during this witness sequence.
            started=time.monotonic()
            for i in range(14):
                checked(r,f"player {RUNNER} stop")
                checked(r,f"player {RUNNER} look 0 -90.0")
                checked(r,f"player {RUNNER} move forward")
                if i==2:checked(r,f"player {RUNNER} jump")
                time.sleep(.16)
            checked(r,f"player {RUNNER} stop")
            elapsed=time.monotonic()-started
            time.sleep(.5) # independent witness endpoint settle
            end=endpoint(r)
            require(start["uuid"]==end["uuid"] and end["pos"][0]-start["pos"][0]>1,"endpoint identity/motion")
            checked(r,f"player {RUNNER} kill")
            checked(r,"stop")
            r.close();r=None
            require(proc.wait(timeout=90)==0,"server clean shutdown")
            capture.write_closed(EVIDENCE/"client-receipt.json")
            # Same schema as existing identity receipt, independently obtained here.
            observer={"closed":True,"survival":True,"player_checks":2,"player_uuid":start["uuid"],"scope":"independent_flat_witness_endpoints"}
            (EVIDENCE/"endpoint-receipt.json").write_text(json.dumps({"identity":observer,"start":start,"end":end},indent=2))
            server=receipt.read_text()
            result=correlate(json.loads((EVIDENCE/"client-receipt.json").read_text()),server,observer)
            physics=verify_motion(server,result)
            out={"scope":"independent_supported_floor_carpet_runtime_only","source":cloud.git_sha(),"original_carpet_sha256":CARPET,"derived_overlay_sha256":overlay_sha,
                 "runtime_linkage_and_application_witness":True,"original_natural_acceptance_qualified":False,"original_natural_workload_dispatched":False,
                 "fixture_overhead":"read-only bounded per-tick reflection and client capture; overhead included; not an uninstrumented performance comparison",
                 "measured_input_seconds":elapsed,"endpoints":{"start":start,"end":end},"correlation":result,"physics":physics}
            (EVIDENCE/"verdict.json").write_text(json.dumps(out,indent=2))
            print("CARPET_RUNTIME_WITNESS",json.dumps({**out,"correlation":{"runner_uuid":result["runner_uuid"],"commands":result["commands"],"motion_count":len(result["motion_intervals"]),"grounded_takeoff_call_exits":result["grounded_takeoff_call_exits"]}}),flush=True)
        finally:
            if r is not None:r.close()
            if proc is not None and proc.poll() is None:
                os.killpg(proc.pid,signal.SIGTERM)
                try:proc.wait(timeout=25)
                except subprocess.TimeoutExpired:os.killpg(proc.pid,signal.SIGKILL);proc.wait()

if __name__=="__main__":main()
