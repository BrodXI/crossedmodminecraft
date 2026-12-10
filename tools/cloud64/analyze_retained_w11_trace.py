#!/usr/bin/env python3
"""Analyze a retained W11 decision trace without rerunning the fixture."""
import collections
import csv
import datetime as dt
import hashlib
import json
import re
import subprocess
import sys
from pathlib import Path

def unique(root, name):
    matches = list(root.rglob(name))
    if len(matches) != 1:
        raise ValueError(f"expected exactly one {name}, found {matches}")
    return matches[0]

def emit(label, value):
    print(label, json.dumps(value, sort_keys=True), flush=True)

def block(text):
    m = re.search(r"BlockPos\{x=(-?\d+), y=(-?\d+), z=(-?\d+)\}", text)
    return tuple(map(int, m.groups())) if m else None

def target(state):
    return block(state.get("objective", ""))

def witness_target(state):
    return block(state.get("stair", "").split(":target=", 1)[-1])

def squared(a, b):
    return sum((x-y)**2 for x,y in zip(a,b)) if a and b else None

def main(root, expected_sha):
    measured = json.loads(unique(root, "w11-measured-verdict.json").read_text())
    verdict = json.loads(unique(root, "w11-verdict.json").read_text())
    assert verdict == dict(measured, shutdown_qualified=True)
    assert verdict["source_lock"]["unmodified_source"]["commit"] == expected_sha
    assert verdict["fixture_qualified"] and verdict["shutdown_qualified"]
    for name, digest in verdict["raw_sha256"].items():
        assert hashlib.sha256(unique(root, name).read_bytes()).hexdigest() == digest
    profile = unique(root, "server.jfr")
    assert hashlib.sha256(profile.read_bytes()).hexdigest() == verdict["jfr_sha256"]
    with unique(root, "w11-ticks.csv").open() as handle:
        ticks = list(csv.DictReader(handle))[:480]
    assert len(ticks) == 480
    first_ms = int(ticks[0]["epoch_ms"]) - round(int(ticks[0]["work_ns"])/1e6)
    last_ms = int(ticks[-1]["epoch_ms"])
    states = collections.defaultdict(list)
    events = collections.Counter()
    nanos = collections.Counter()
    for line in unique(root, "w11-decision-trace.tsv").open(encoding="utf8"):
        p = line.rstrip("\n").split("\t")
        if p[0] == "state" and len(p) == 9:
            frame, slot, tick = map(int,p[1:4])
            x,y,z = map(float,p[4:7])
            state = dict(s.split("=",1) for s in p[8].split("|") if "=" in s)
            states[slot].append((frame,tick,x,y,z,p[7]=="true",state))
        elif p[0] == "event" and len(p) == 10:
            frame, slot, tick = map(int,p[1:4])
            kind, site, outcome = p[4:7]
            expanded, elapsed = map(int,p[7:9])
            if kind == "RESULT":
                result = "null" if expanded < 0 else "plan"
                events[(kind,site,outcome,result)] += 1
                nanos[(site,result)] += elapsed
            else:
                events[(kind,site,outcome,"")] += 1
    assert set(states) == set(range(64))
    assert all([r[0] for r in v] == list(range(480)) for v in states.values())
    emit("TRACE_PLANNER_OUTCOMES", {"|".join(k):v for k,v in events.items()})
    emit("TRACE_PLANNER_NANOS", {"|".join(k):v for k,v in nanos.items()})
    counts = collections.Counter()
    gaps = collections.Counter()
    cancels = collections.Counter()
    lost = []
    first_witness = []
    final = []
    for slot, rows in sorted(states.items()):
        last, probes = None, []
        for row in rows:
            f,t,x,y,z,g,s = row
            stair = s.get("stair","none")
            if stair != "none":
                counts["stair_frames"] += 1
                if ":completed=true" in stair:
                    counts["completed_stair_frames"] += 1
            if last is not None:
                pf,pt,px,py,pz,pg,ps = last
                old = ps.get("stair","none")
                if old == "none" and stair != "none":
                    first_witness.append(dict(slot=slot,frame=f,pos=[x,y,z],stair=stair,action=s.get("action")))
                if old != "none" and stair == "none":
                    lost.append(dict(slot=slot,frame=f,pos=[x,y,z],old_stair=old,
                                     old_action=ps.get("action"),new_action=s.get("action"),
                                     cancellation=s.get("cancel"),cancelAt=s.get("cancelAt"),
                                     target=target(s),target_drift_squared=squared(witness_target(ps),target(s)),
                                     probe=s.get("probe"),old_probe=ps.get("probe"),
                                     old_nav=ps.get("nav"),nav=s.get("nav")))
                if s.get("cancelAt") != ps.get("cancelAt") and s.get("cancelAt") != "-9223372036854775808":
                    cancels[s.get("cancel","unknown")] += 1
                if s.get("lastFresh") != ps.get("lastFresh") and int(s.get("lastFresh","0")) >= 0:
                    if probes:
                        gap=int(s["lastFresh"])-probes[-1]
                        gaps[gap]+=1
                        if 0 < gap < 10 and s.get("action") == "none" and ps.get("action") == "none":
                            counts["short_gap_no_pending_action"]+=1
                    probes.append(int(s["lastFresh"]))
                if target(s) != target(ps) and int(ps.get("nextProbe","0")) > t and int(s.get("nextProbe","0")) <= t:
                    counts["target_cell_changed_and_probe_deadline_cleared"]+=1
                if target(s) != target(ps) and int(ps.get("nextTerrain","0")) > t and int(s.get("nextTerrain","0")) <= t:
                    counts["target_cell_changed_and_terrain_deadline_cleared"]+=1
            last=row
        final.append(dict(slot=slot,probes=len(probes),last_pos=list(last[2:5]),last_stair=last[-1].get("stair")))
    emit("TRACE_COUNTS",dict(counts,stair_armed=len(first_witness),stair_lost=len(lost)))
    emit("TRACE_PROBE_GAPS",dict(gaps))
    emit("TRACE_CANCELLATIONS",dict(cancels))
    emit("TRACE_STAIR_FIRST",first_witness[:30])
    emit("TRACE_STAIR_LOSS",lost[:40])
    emit("TRACE_PER_ACTOR_FINAL",final)
    # JFR recording includes startup; restrict samples to the actual 480 frames.
    raw=subprocess.check_output(["jfr","print","--json","--events","jdk.ExecutionSample,jdk.ObjectAllocationSample","--stack-depth","64",str(profile)],text=True)
    inclus, leaves, allocations, owners = [collections.Counter() for _ in range(4)]
    nsamples=0
    for event in json.loads(raw)["recording"]["events"]:
        v=event["values"]
        ts=dt.datetime.fromisoformat(v["startTime"].replace("Z","+00:00")).timestamp()*1000
        if not first_ms <= ts <= last_ms: continue
        thread=v.get("sampledThread") or v.get("eventThread") or {}
        if thread.get("javaName") != "Server thread": continue
        frames=(v.get("stackTrace") or {}).get("frames") or []
        names=[f["method"]["type"]["name"]+"."+f["method"]["name"] for f in frames if f.get("method") and f["method"].get("type")]
        if not names: continue
        owner=next((n for n in names if "com/branrod/crossednomad/" in n or "com.branrod.crossednomad." in n),"other")
        if event["type"] == "jdk.ExecutionSample":
            nsamples+=1
            inclus.update(set(names)); leaves[names[0]]+=1; owners[owner]+=1
        else:
            allocations[owner]+=int(v.get("weight",0))
    emit("TRACE_WINDOW_PROFILE",dict(samples=nsamples,inclusive=inclus.most_common(60),leaf=leaves.most_common(30),first_mod_frame=owners.most_common(30),allocation_sample_weight=allocations.most_common(30)))

if __name__=="__main__":
    main(Path(sys.argv[1]),sys.argv[2])
