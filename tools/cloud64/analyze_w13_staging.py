"""Read-only W13 W11 diagnostic. Counts witnessed, not executed, approaches."""
import csv
import json
import math
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

root = Path(sys.argv[1])
with (root / "w11-ticks.csv").open(encoding="utf8") as f:
    ticks = list(csv.DictReader(f))[:480]
lo, hi = int(ticks[0]["tick"]), int(ticks[-1]["tick"])
pattern = re.compile(r"W13_STAGE tick=(\d+) actor=([^ ]+) pos=([^ ]+) width=([^ ]+) height=([^ ]+) target=([^ ]+) length=(\d+) index=(\d+) nodes=([^ ]+) sweep=([^ ]+) owners=(.*)$")
rows = []
def pos(s):
    return tuple(map(float, s.split(",")))
def cell(s):
    return tuple(map(int, s.split(","))) if s != "-" else None
def center(p):
    return (p[0]+.5,p[1],p[2]+.5)
def distance(a,b):
    return math.hypot(a[0]-b[0],a[2]-b[2])
def action(s):
    if s in ("none","-"): return None
    a=s.split(":")
    return (a[0],cell(a[1]),cell(a[2]),*a[3:])
def owner(s):
    a=s.split("/")
    w=a[8].split("~")
    pending=action(w[0]) if len(w)==3 else None
    stair=action(w[1]) if len(w)==3 else None
    pillar=w[2].split(":") if len(w)==3 else None
    return dict(id=a[0],type=a[1],seq=int(a[2]),expiry=int(a[3]),block=cell(a[4]),stand=cell(a[5]),
                footprint=[cell(x) for x in a[6].split(";") if x],body=pos(a[7]) if a[7]!="-" else None,
                pending=pending,stair=stair,pillar=pillar)
for line in (root/"server-console.log").read_text(encoding="utf8",errors="replace").splitlines():
    m=pattern.search(line)
    if not m or not lo<=int(m[1])<=hi: continue
    if m[11]=="-": raise ValueError("yield without live conflicting owner")
    rows.append(dict(tick=int(m[1]),id=m[2],pos=pos(m[3]),width=float(m[4]),height=float(m[5]),
                     target=cell(m[6]),length=int(m[7]),index=int(m[8]),nodes=[cell(x) for x in m[9].split(";")],
                     sweep=m[10],owners=[owner(x) for x in m[11].split("|")]))
assert rows, "no telemetry"

# Record each actual autonomous owner's earliest observed lower stair source.
# A later step on top of a pillar cannot be called a reusable floor entrance.
starts={}
certified_floor_starts={}
history=defaultdict(set)
for r in rows:
    for o in r["owners"]:
        for a in (o["pending"],o["stair"]):
            if a is not None:
                history[o["id"]].add((a[0],a[1],a[2]))
                if a[0]=="PLACE_STEP" and a[1][1]==77:
                    starts.setdefault(o["id"],a[1])
        if o["stair"] and o["stair"][0]=="PLACE_STEP" and o["stair"][1][1]==77:
            certified_floor_starts.setdefault(o["id"],o["stair"][1])

def bodybox(p,w,h):
    return (p[0]-w/2,p[1],p[2]-w/2,p[0]+w/2,p[1]+h,p[2]+w/2)
def cellbox(p):
    return (*p,p[0]+1,p[1]+1,p[2]+1)
def union(a,b):
    return tuple(min(a[i],b[i]) if i<3 else max(a[i],b[i]) for i in range(6))
def intersects(a,b,margin):
    # Horizontal stopping margin only; action/source/stand columns include body height.
    return all(a[i]- (margin if i!=1 else 0) < b[i+3] and a[i+3]+ (margin if i!=1 else 0)>b[i] for i in range(3))
def workboxes(o):
    cells=set(o["footprint"]+[o["block"],o["stand"]])
    for a in (o["pending"],o["stair"]):
        if a: cells.update((a[1],a[2]))
    boxes=[(p[0],p[1],p[2],p[0]+1,p[1]+3,p[2]+1) for p in cells]
    if o["body"]: boxes.append(bodybox(o["body"][:3],o["body"][3],o["body"][4]))
    return boxes

counts=Counter()
per_type=Counter()
ids=defaultdict(set)
events=defaultdict(set)
gains=defaultdict(list)
examples={}
def record(key,r,value=None):
    counts[key]+=1
    ids[key].add(r["id"])
    events[key].add((r["tick"],r["id"]))
    if value is not None: gains[key].append(value)

for r in rows:
    counts["useful_yields"]+=1
    for o in r["owners"]: per_type[o["type"]]+=1
    nodes=r["nodes"]
    if len(nodes)!=r["length"]-r["index"] or len(nodes)!=len(r["sweep"]):
        counts["truncated_or_malformed"]+=1; continue
    if nodes[-1][2]==-16: record("detour_terminal_z_minus16",r)
    if len(r["owners"])!=1: record("multiple_owners",r)
    protected=[b for o in r["owners"] for b in workboxes(o)]
    # Exact actual owner entrance: base of an observed floor staircase, or
    # current lower source / retained pillar base (not a staircase witness).
    for o in r["owners"]:
        stair_start=starts.get(o["id"])
        entrance=stair_start
        if entrance is None and o["pending"] and o["pending"][1][1]==77:
            entrance=o["pending"][1]
        if entrance is None and o["pillar"] and o["pillar"][0]=="77":
            retained=cell(o["pillar"][1])
            if retained: entrance=(retained[0],77,retained[2])
        if entrance is None and o["block"][1]==77: entrance=o["block"]
        if entrance is None:
            record("no_lower_entrance",r);continue
        e=center(entrance)
        start=r["pos"]
        # Native route must reach the actual entrance's cardinal-adjacent stand
        # before it becomes a lower detour; a physically remote terminal alone
        # is not authority. Require entire approach suffix to remain supported.
        near_index=next((i for i,n in enumerate(nodes)
                         if n[1]==entrance[1] and abs(n[0]-entrance[0])+abs(n[2]-entrance[2])<=1),None)
        if near_index is None:
            record("no_native_entrance_connection",r);continue
        if any(x!="1" for x in r["sweep"][:near_index+1]):
            record("unsupported_to_entrance",r);continue
        d0=distance(start,e)
        ds=[distance(center(n),e) for n in nodes[:near_index+1]]
        if any(b>a+1e-6 for a,b in zip(ds,ds[1:])) or (ds and ds[0]>d0+1):
            record("heads_away_from_entrance",r);continue
        record("supported_monotonic_entrance_connection",r)
        if stair_start: record("connected_observed_floor_stair",r)
        if o["id"] in certified_floor_starts and o["stair"]:
            record("connected_certified_floor_stair_witness",r)
        for margin in (0.,.5,1.):
            previous=start
            best=0.
            best_end=None
            for n in nodes[:near_index+1]:
                end=center(n)
                swept=union(bodybox(previous,r["width"],r["height"]),bodybox(end,r["width"],r["height"]))
                if any(intersects(swept,b,margin) for b in protected):break
                gain=d0-distance(end,e)
                if gain>best:
                    best=gain
                    best_end=end
                previous=end
            if best>=1.:
                key=f"candidate_margin_{margin:g}"
                record(key,r,best)
                gains[key+"_displacement"].append(distance(start,best_end))
                gains[key+"_remaining_entrance_distance"].append(distance(best_end,e))
                gains[key+"_runner_horizontal_gain"].append(distance(start,center(r["target"]))-distance(best_end,center(r["target"])))
                if nodes[-1][2]==-16:
                    record(key+"_detour_terminal",r)
                if stair_start:
                    record(f"floor_stair_candidate_margin_{margin:g}",r,best)
                if o["id"] in certified_floor_starts and o["stair"]:
                    record(f"certified_floor_stair_candidate_margin_{margin:g}",r,best)
                examples.setdefault(key,dict(tick=r["tick"],actor=r["id"],owner=o["id"],type=o["type"],
                                             entrance=entrance,terminal=nodes[-1],start=start,gain=best,stair=bool(stair_start)))

report=dict(window=[lo,hi],counts=dict(counts),owner_types=dict(per_type),
            distinct_event_counts={k:len(v) for k,v in events.items()},
            distinct_actor_counts={k:len(v) for k,v in ids.items()},
            gain_summary={k:dict(mean=sum(v)/len(v),maximum=max(v),minimum=min(v)) for k,v in gains.items()},
            observed_owner_actions={k:[list(a) for a in sorted(v)] for k,v in history.items()},
            observed_floor_stair_entrances=starts,certified_floor_stair_entrances=certified_floor_starts,examples=examples)
print(json.dumps(report,indent=2))
