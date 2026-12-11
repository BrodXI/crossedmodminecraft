"""Check reflective intermediary/named aliases against the exact project Yarn version."""
import io
import json
import os
from pathlib import Path
import urllib.request
import zipfile
from canopy_input_receipt import sha

URL="https://maven.fabricmc.net/net/fabricmc/yarn/1.21.1%2Bbuild.3/yarn-1.21.1%2Bbuild.3-v2.jar"
PAIRS={
 "method_7334":"getGameProfile","field_13974":"interactionManager",
 "method_14257":"getGameMode","method_5667":"getUuid","method_37908":"getWorld",
 "method_18798":"getVelocity","method_8510":"getTime","method_23317":"getX",
 "method_23318":"getY","method_23321":"getZ","method_10216":"getX",
 "method_10214":"getY","method_10215":"getZ","method_36454":"getYaw",
 "method_36455":"getPitch","method_24828":"isOnGround","field_5976":"horizontalCollision",
 "field_5992":"verticalCollision","field_6250":"forwardSpeed","field_6212":"sidewaysSpeed",
}
def main():
    if os.environ.get("GITHUB_ACTIONS")!="true" or os.name!="posix":raise RuntimeError("Hosted Linux only")
    with urllib.request.urlopen(URL,timeout=60) as r: data=r.read()
    with zipfile.ZipFile(io.BytesIO(data)) as z: lines=z.read("mappings/mappings.tiny").decode().splitlines()
    if lines[0]!="tiny\t2\t0\tintermediary\tnamed":raise RuntimeError("Unexpected mapping namespaces")
    owner=None;found={}
    for line in lines[1:]:
        parts=line.split("\t")
        if parts[0]=="c":owner=parts[1:]
        elif len(parts)==5 and parts[0]=="" and parts[1] in ("m","f") and parts[3] in PAIRS:
            if parts[4]!=PAIRS[parts[3]]:raise RuntimeError("Mapping alias mismatch "+repr(parts))
            found.setdefault(parts[3],[]).append({"owner":owner,"descriptor":parts[2],"named":parts[4]})
    if set(found)!=set(PAIRS):raise RuntimeError("Missing aliases "+repr(set(PAIRS)-set(found)))
    out={"yarn":"1.21.1+build.3","jar_sha256":sha(data),"aliases":found,"runtime_verified":False}
    path=Path("build/canopy-input-overlay/yarn-aliases.json")
    with path.open("x") as f:json.dump(out,f,indent=2)
    print("CANOPY_YARN_ALIASES",json.dumps(out),flush=True)
if __name__=="__main__":main()
