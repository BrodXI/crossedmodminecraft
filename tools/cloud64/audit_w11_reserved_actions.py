#!/usr/bin/env python3
"""Audit actual reserved actions after historical unreserved upward proofs.
Read-only; no new simulation, inferred lease holder, or mutation receipt."""
import collections
import math
import sys
from pathlib import Path
from audit_w11_admission_transitions import parse, emit, position, front_result, FRAMES, ACTORS

def point(value, key):
    import re
    m = re.search(key + r"=BlockPos\{x=(-?\d+), y=(-?\d+), z=(-?\d+)\}", value)
    return tuple(map(int, m.groups())) if m else None

def snapshot(s):
    return {k: s.get(k) for k in ("tick","xyz","grounded","action","routeReserved",
        "material","constructionStarts","cancel","probe","escalation","lastFresh",
        "ownedPath","nav","replay","movementKit","objective","stair")}

def main(root):
    states, events, ids = parse(root)
    candidates, episodes = [], {}
    for slot in range(ACTORS):
        rows = [states[f, slot] for f in range(FRAMES)]
        for f, s in enumerate(rows):
            t = position(s.get("objective",""))
            if t is None or not s["grounded"] or s["xyz"][1] < 77.9:
                continue
            x,y,z = map(math.floor,s["xyz"])
            if abs(t[0]-x)+abs(t[2]-z)>80 or t[1]-y<2:
                continue
            if s.get("action")!="none" or s.get("routeReserved")!="false":
                continue
            if s.get("escalation")!="true" or s.get("probe")!="FAILED":
                continue
            for e in events[f,slot]:
                if not front_result(e):
                    continue
                end = min(f+41,FRAMES)
                reserve = next((k for k in range(f+1,end) if rows[k].get("routeReserved")=="true"),None)
                candidates.append((slot,f,reserve))
                if reserve is None:
                    continue
                key = (slot,reserve)
                if key in episodes:
                    episodes[key]["preceding_proofs"].append(f)
                    continue
                first = rows[reserve]
                # Observe one contiguous actual reservation/action, not inferred
                # lease identity. A different recorded action ends this episode.
                finish = next((k for k in range(reserve+1,FRAMES)
                    if rows[k].get("routeReserved")!="true" or
                    rows[k].get("action")!=first.get("action")),FRAMES)
                samples = rows[reserve:finish]
                src = point(first.get("action",""),"source")
                stand = point(first.get("action",""),"stand")
                def source_distance(row):
                    if src is None: return None
                    return math.hypot(row["xyz"][0]-(src[0]+.5),row["xyz"][2]-(src[2]+.5))
                movement = sum(math.hypot(b["xyz"][0]-a["xyz"][0],b["xyz"][2]-a["xyz"][2])
                    for a,b in zip(samples,samples[1:]))
                changes = [dict(frame=k,prior=rows[k-1].get("material"),current=rows[k].get("material"))
                    for k in range(reserve,min(finish+1,FRAMES)) if k and
                    rows[k].get("material")!=rows[k-1].get("material")]
                later = min(finish+41,FRAMES)
                higher = next((k for k in range(reserve,later) if rows[k]["grounded"]
                    and rows[k]["xyz"][1]>=first["xyz"][1]+.9),None)
                compact = {reserve,finish-1}
                for k in range(reserve+1,finish):
                    if rows[k]["grounded"]!=rows[k-1]["grounded"] or rows[k].get("material")!=rows[k-1].get("material"):
                        compact.add(k)
                compact.update(range(reserve,min(finish,reserve+3)))
                compact.update(range(max(reserve,finish-3),finish))
                episodes[key]=dict(slot=slot,uuid=ids[slot]["uuid"],start=reserve,
                    end_exclusive=finish,preceding_proofs=[f],action=first.get("action"),
                    source=src,stand=stand,source_start_distance=source_distance(first),
                    source_min_distance=min((source_distance(r) for r in samples),default=None) if src else None,
                    horizontal_travel=movement,max_y=max(r["xyz"][1] for r in samples),
                    grounded_frames=sum(r["grounded"] for r in samples),material_changes=changes,
                    higher_grounded_frame=higher,
                    exit_state=snapshot(rows[finish]) if finish<FRAMES else None,
                    samples=[dict(frame=k,**snapshot(rows[k])) for k in sorted(compact)])
    assert len(candidates)==67, ("unexpected original census",len(candidates))
    emit("W11_ACTION_LINKS",dict(proofs=len(candidates),actors=len(set(s for s,_,_ in candidates)),
        with_reservation_within40=sum(r is not None for _,_,r in candidates),
        without_reservation_within40=sum(r is None for _,_,r in candidates),
        unique_observed_reservation_episodes=len(episodes)))
    for key, episode in sorted(episodes.items(),key=lambda p:(p[0][1],p[0][0])):
        emit("W11_ACTUAL_RESERVATION_EPISODE",episode)
    emit("W11_RESERVATION_OUTCOMES",dict(
        episodes=len(episodes),
        exit_cancel_reasons=collections.Counter((e["exit_state"] or {}).get("cancel","window_end") for e in episodes.values()),
        episodes_with_observed_material_change=sum(bool(e["material_changes"]) for e in episodes.values()),
        episodes_with_later_higher_grounded_sample=sum(e["higher_grounded_frame"] is not None for e in episodes.values())))
    print("LIMIT: temporal association only. Material changes are not debit/placement receipts. "
          "No live lease identity, support-cell identity, collision sweep or within-tick cause is retained. "
          "Historical production differs from consolidation; no physical acceptance or new patch implied.",flush=True)

if __name__=="__main__":
    main(Path(sys.argv[1]))
