#!/usr/bin/env python3
"""Retained historical paid-step followthrough; no simulation."""
import sys
from pathlib import Path
from audit_w11_admission_transitions import parse, emit, position

def main(root):
    states, events, ids = parse(root)
    slot=45
    assert states[432,slot]["material"]=="16" and states[433,slot]["material"]=="15"
    assert states[433,slot]["stair"].startswith("BlockPos{x=17, y=79, z=-4}")
    for f in range(420,480):
        s=states[f,slot]
        p=position(s.get("objective",""))
        emit("W11_PAID_STEP_FRAME",dict(slot=slot,uuid=ids[slot]["uuid"],frame=f,
            **{k:s.get(k) for k in ("tick","xyz","grounded","action","routeReserved","material","constructionStarts","cancel","probe","escalation","lastFresh","ownedPath","nav","replay","movementKit","objective","stair","frontWitness","crowdStalled","crowdYieldUntil","nextProbe","nextTerrain","probeDeniedUntil")},
            events=events[f,slot],
            target_distance_xz=(abs(p[0]-17)+abs(p[2]+4)) if p else None))
    print("LIMIT: Observed material change and completed stair metadata, not exact placement/body/claim receipt. No inferred causal link to current source.",flush=True)

if __name__=="__main__":main(Path(sys.argv[1]))
