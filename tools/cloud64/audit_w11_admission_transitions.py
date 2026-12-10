#!/usr/bin/env python3
"""Read-only per-actor audit of the original retained W11 decision trace.
No simulation, inferred lease ownership, or performance claims."""
import collections
import csv
import hashlib
import json
import math
import re
import sys
from pathlib import Path

SOURCE = "7e51d31591a6b3e537be37c81dd3d9cfb18876b9"
FIXTURE = "afe2e45676f8e57f1162439219ceb7dd56dcc68d052e99872ec8e82ddf4df5bc"
FRAMES, ACTORS = 480, 64

def unique(root, name):
    paths = list(root.rglob(name))
    assert len(paths) == 1, (name, paths)
    return paths[0]

def sha(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()

def emit(label, value):
    print(label, json.dumps(value, sort_keys=True), flush=True)

def position(value):
    m = re.search(r"BlockPos\{x=(-?\d+), y=(-?\d+), z=(-?\d+)\}", value)
    return tuple(map(int, m.groups())) if m else None

def parse(root):
    measured = json.loads(unique(root, "w11-measured-verdict.json").read_text())
    verdict = json.loads(unique(root, "w11-verdict.json").read_text())
    assert verdict == dict(measured, shutdown_qualified=True)
    assert verdict["fixture_qualified"] and verdict["shutdown_qualified"]
    lock = verdict["source_lock"]
    assert lock["unmodified_source"]["commit"] == SOURCE
    assert lock["actual_fixture_sha256"] == FIXTURE
    assert lock["diagnostic_only"] is True
    assert verdict["actor_tick_denominator"] == FRAMES * ACTORS
    for name, digest in verdict["raw_sha256"].items():
        assert sha(unique(root, name)) == digest, name
    assert sha(unique(root, "server.jfr")) == verdict["jfr_sha256"]
    with unique(root, "w11-ticks.csv").open() as f:
        ticks = list(csv.DictReader(f))[:FRAMES]
    assert len(ticks) == FRAMES
    first = int(ticks[0]["tick"])
    assert [int(t["tick"]) for t in ticks] == list(range(first, first + FRAMES))
    assert all(int(t["named_count"]) == ACTORS and int(t["bad_identity"]) == 0
               and t["survival"] == "true" and 0 <= int(t["planner_admits"]) <= 4
               and 0 <= int(t["probe_units"]) <= 32 for t in ticks)
    with unique(root, "w11-identity.csv").open() as f:
        ids = list(csv.DictReader(f))
    assert len(ids) == ACTORS and len({r["uuid"] for r in ids}) == ACTORS
    assert [int(r["slot"]) for r in ids] == list(range(ACTORS))
    states = {}
    events = collections.defaultdict(list)
    trace = unique(root, "w11-decision-trace.tsv")
    for line in trace.open(encoding="utf8"):
        p = line.rstrip("\n").split("\t")
        if p[0] == "state" and len(p) == 9:
            frame, slot, tick = map(int, p[1:4])
            k = frame, slot
            assert k not in states
            states[k] = dict(tick=tick, xyz=list(map(float, p[4:7])), grounded=p[7] == "true",
                             **dict(s.split("=", 1) for s in p[8].split("|") if "=" in s))
        elif p[0] == "event" and len(p) == 10:
            frame, slot, tick = map(int, p[1:4])
            events[frame, slot].append(dict(tick=tick, kind=p[4], site=p[5], outcome=p[6],
                                            nodes=int(p[7]), ns=int(p[8]), snapshot=p[9]))
        else:
            raise AssertionError("Malformed trace row: " + line[:120])
    assert set(states) == {(f, s) for f in range(FRAMES) for s in range(ACTORS)}
    assert set(events) <= set(states)
    with unique(root, "w11-actors.csv").open() as f:
        for i, row in enumerate(csv.DictReader(f)):
            frame, slot = divmod(i, ACTORS)
            if frame >= FRAMES:
                break
            st = states[frame, slot]
            assert int(row["slot"]) == slot and int(row["tick"]) == first + frame
            assert math.dist(st["xyz"], [float(row[a]) for a in "xyz"]) < 1e-6
            assert st["grounded"] == (row["ground"] == "true")
        assert i >= FRAMES * ACTORS - 1
    emit("TRACE_SOURCE_VERIFIED", dict(source=SOURCE, fixture=FIXTURE, trace_sha256=sha(trace),
                                        actors=ACTORS, frames=FRAMES))
    return states, events, ids

def state_summary(st):
    if st is None:
        return None
    fields = ("tick", "xyz", "grounded", "objective", "probe", "escalation", "action",
              "routeReserved", "frontWitness", "stair", "material", "ownedPath", "nav",
              "replay", "movementKit", "nextProbe", "nextTerrain", "lastFresh",
              "constructionStarts", "cancel", "crowdStalled", "crowdYieldUntil")
    return {k: st.get(k) for k in fields}

def front_result(e):
    return e["kind"] == "RESULT" and e["site"] == "FRONT_WALL" and e["nodes"] >= 0

def main(root):
    states, events, ids = parse(root)
    census, candidates = [], []
    for slot in range(ACTORS):
        rows = [states[f, slot] for f in range(FRAMES)]
        requests = [(f, e) for f in range(FRAMES) for e in events[f, slot]
                    if e["kind"] in ("ADMITTED", "DENIED")]
        proof = [(f, e) for f in range(FRAMES) for e in events[f, slot] if front_result(e)]
        rises = [next((f for f, s in enumerate(rows) if s["grounded"] and s["xyz"][0] >= 16
                       and -15 <= s["xyz"][2] <= 15 and s["xyz"][1] >= 77 + h - .1), None)
                 for h in range(1, 8)]
        counts = collections.Counter(e["kind"] + ":" + e["site"] for _, e in requests)
        census.append(dict(slot=slot, raw_requests=int(ids[slot]["requests"]),
                           raw_admitted=int(ids[slot]["admitted"]), event_counts=counts,
                           first_request=requests[0][0] if requests else None,
                           last_request=requests[-1][0] if requests else None,
                           first_admit=next((f for f,e in requests if e["kind"]=="ADMITTED"),None),
                           first_rise=rises[0], second_rise=rises[1], highest_rise=max(
                               (h for h,f in enumerate(rises,1) if f is not None), default=0),
                           front_proofs=len(proof)))
        for f,e in proof:
            s = rows[f]
            t = position(s.get("objective", ""))
            if t is None or not s["grounded"] or s["xyz"][1] < 77.9:
                continue
            x,y,z = map(math.floor,s["xyz"])
            if abs(t[0]-x)+abs(t[2]-z)>80 or t[1]-y<2:
                continue
            if s.get("action")!="none" or s.get("routeReserved")!="false":
                continue
            if s.get("escalation")!="true" or s.get("probe")!="FAILED":
                continue
            candidates.append(dict(slot=slot,frame=f,event=e,
                                   before=state_summary(rows[f-1]) if f else None,
                                   after=state_summary(s),
                                   next_reservation=next((k for k in range(f+1,min(f+41,FRAMES))
                                                         if rows[k].get("routeReserved")=="true"),None),
                                   next_build=next((k for k in range(f+1,min(f+41,FRAMES))
                                                    if rows[k].get("constructionStarts")!=s.get("constructionStarts")),None),
                                   next_rise=next((k for k in range(f+1,min(f+41,FRAMES))
                                                  if rows[k]["grounded"] and rows[k]["xyz"][1]>=y+.9),None)))
    emit("TRACE_PER_ACTOR_ADMISSION",census)
    emit("TRACE_WITHIN_BOUND_PROOF_NO_RESERVATION_COUNT", len(candidates))
    # Bounded log, earliest decisive events for each actor, not just a selected success.
    selected = {}
    for row in sorted(candidates,key=lambda r:(r["frame"],r["slot"])):
        selected.setdefault(row["slot"],row)
    emit("TRACE_EARLIEST_UNRESERVED_PROOFS",list(selected.values()))
    for frame in (64,65,74,84,99,110,128,156,193,194,210,213):
        emit("TRACE_SLOT5",dict(frame=frame,state=state_summary(states[frame,5]),events=events[frame,5]))
    print("TRACE_LIMITATION: post-tick states and admitted plan results do not expose exact lease owner, "
          "selected mutation or replay landing. Do not infer invalid arbitration or a current-production defect.", flush=True)

if __name__ == "__main__":
    main(Path(sys.argv[1]))
