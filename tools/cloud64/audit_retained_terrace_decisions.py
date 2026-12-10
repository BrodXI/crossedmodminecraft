#!/usr/bin/env python3
"""Audit the retained locked terrace decision trace without another physical trial."""
import collections
import csv
import hashlib
import json
import sys
from pathlib import Path
import run_cloud64 as cloud

def one(root,name):
    hits=list(root.rglob(name))
    assert hits,(name,hits)
    # The observer uploads both the runtime trace and its evidence copy.
    # Accept duplicate copies only if they are byte-identical.
    assert len({hashlib.sha256(p.read_bytes()).hexdigest() for p in hits})==1,(name,hits)
    return hits[0]
root=Path(sys.argv[1])
v=json.loads(one(root,"w11-verdict.json").read_text())
assert v["fixture_qualified"] and v["shutdown_qualified"]
trace=one(root,"w11-decision-trace.tsv")
assert hashlib.sha256(trace.read_bytes()).hexdigest()==v["decision_summary"]["trace_sha256"]
for name,digest in v["raw_sha256"].items():
    assert hashlib.sha256(one(root,name).read_bytes()).hexdigest()==digest
with one(root,"w11-actors.csv").open() as f:
    positions={(int(r["tick"]),int(r["slot"])):(float(r["x"]),float(r["y"]),float(r["z"])) for r in csv.DictReader(f)}
with one(root,"w11-identity.csv").open() as f:
    ids=list(csv.DictReader(f))
assert len(ids)==64 and len({r["uuid"] for r in ids})==64
states=collections.defaultdict(list)
events=collections.defaultdict(list)
for line in trace.open():
    row=line.rstrip("\n").split("\t")
    if row[0]=="state":
        frame,slot,tick=int(row[1]),int(row[2]),int(row[3])
        xyz=tuple(map(float,row[4:7]))
        assert xyz==positions[tick,slot]
        states[slot].append((frame,xyz,dict(x.split("=",1) for x in row[8].split("|") if "=" in x)))
    elif row[0]=="event":
        events[int(row[2])].append(row[1:])
assert set(states)==set(range(64)) and all(len(x)==480 for x in states.values())
src=cloud.fixture_bytes("terrace")
assert hashlib.sha256(src).hexdigest()=="9857a6be6548d501b8fdf14b54de857b496d399d6e114230cc2bd226550dc0bb"
print("LOCKED_TERRACE_GEOMETRY_SOURCE_BEGIN",flush=True)
for i,line in enumerate(src.decode("utf-8-sig").splitlines(),1):
    if any(k in line.lower() for k in ("fill ","setblock","summon","teleport","spawn","terrace","def setup","def build","bedrock","stone","barrier")):
        print(f"{i}: {line}",flush=True)
print("LOCKED_TERRACE_GEOMETRY_SOURCE_END",flush=True)
fair=[r for r in ids if int(r["requests"])>0 and int(r["admitted"])==0]
print("TERRACE_FAIRNESS",json.dumps({"requested":sum(int(r["requests"])>0 for r in ids),"never_admitted":[r["slot"] for r in fair]}),flush=True)
contacts=[]
for slot,rows in states.items():
    first=next((f for f,p,s in rows if p[0]>=33.0 and p[2]<-15),None)
    if first is not None: contacts.append((first,slot))
print("TERRACE_CONTACT_ORDER",json.dumps(sorted(contacts)),flush=True)
for first,slot in sorted(contacts)[:6]:
    rows=states[slot]
    picks={0,max(0,first-20),max(0,first-5),first,min(479,first+5),min(479,first+30),479}
    print("TERRACE_LEADER",slot,json.dumps([{"frame":f,"position":p,"probe":s.get("probe"),"nav":s.get("nav"),"action":s.get("action"),"escalation":s.get("escalation"),"owned":s.get("ownedPath"),"nextProbe":s.get("nextProbe"),"nextTerrain":s.get("nextTerrain"),"crowdStalled":s.get("crowdStalled")} for f,p,s in rows if f in picks]),flush=True)
    # Preserve actual planner snapshots; sample near first contact and terminal result.
    ev=events[slot]
    near=[r for r in ev if abs(int(r[0])-first)<=35]
    print("TERRACE_LEADER_EVENTS",slot,json.dumps(near[:16]+ev[-4:]),flush=True)
print("TERRACE_RETAINED_AUDIT_OK",flush=True)
