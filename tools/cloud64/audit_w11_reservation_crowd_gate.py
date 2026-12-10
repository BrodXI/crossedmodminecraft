#!/usr/bin/env python3
"""Retained W11 exact reservation/probe cessation; no simulation."""
import sys
from pathlib import Path
from audit_w11_admission_transitions import parse, emit

def main(root):
    states, events, ids = parse(root)
    for slot,start,end in [(5,128,156),(7,305,334),(9,334,362),(45,421,433),(39,467,480)]:
        rows=[states[f,slot] for f in range(start,end)]
        assert all(r["routeReserved"]=="true" and r["action"]==rows[0]["action"] for r in rows)
        def snap(f):
            s=states[f,slot]
            return dict(frame=f,**{k:s.get(k) for k in ("tick","xyz","grounded","lastFresh","probe","escalation","crowdStalled","crowdYieldUntil","nextProbe","probeDeniedUntil","nextTerrain","material","constructionStarts","routeReserved","action","cancel")})
        gaps=[f for f in range(start,end) if int(states[f,slot]["lastFresh"])!=states[f,slot]["tick"]]
        yielding=[f for f in range(start,end) if int(states[f,slot]["crowdYieldUntil"])>states[f,slot]["tick"]]
        denied=[f for f in range(start,end) if int(states[f,slot]["probeDeniedUntil"])>states[f,slot]["tick"]]
        first_gap=gaps[0] if gaps else None
        first_yield=yielding[0] if yielding else None
        focus={start,end-1}
        if first_gap is not None: focus.update(range(max(start,first_gap-2),min(end,first_gap+3)))
        if first_yield is not None: focus.update(range(max(start,first_yield-1),min(end,first_yield+2)))
        emit("W11_CROWD_GATE_EPISODE",dict(slot=slot,uuid=ids[slot]["uuid"],start=start,end=end,
            first_gap=first_gap,first_yield=first_yield,gap_frames=len(gaps),yield_frames=len(yielding),
            denied_frames=len(denied),every_gap_yielding=all(f in yielding for f in gaps),
            samples=[snap(f) for f in sorted(focus)]))
        # Position-derived nominal entity boxes (ModEntities 0.6F × 1.95F),
        # not actual collision-policy or claim receipts.
        import re
        match=re.search(r"PLACE_STEP:BlockPos\{x=(-?\d+), y=(-?\d+), z=(-?\d+)\}",rows[0]["action"])
        if match:
            bx,by,bz=map(int,match.groups())
            frames=[]
            for f in range(max(0,start-10),min(end,start+13)):
                owner=states[f,slot]
                def overlap(o, y):
                    x,oy,z=o["xyz"]
                    return (x+.3>bx and x-.3<bx+1 and oy+1.95>y and oy<y+1 and z+.3>bz and z-.3<bz+1)
                bodies=[]
                for other in range(64):
                    if other==slot:continue
                    o=states[f,other]
                    if overlap(o,by) or overlap(o,by+1):
                        bodies.append(dict(slot=other,xyz=o["xyz"],ground=o["grounded"],support_overlap=overlap(o,by),stand_overlap=overlap(o,by+1),action=o.get("action")))
                frames.append(dict(frame=f,tick=owner["tick"],counter=owner.get("crowdStalled"),yield_until=owner.get("crowdYieldUntil"),last_fresh=owner.get("lastFresh"),reserved=owner.get("routeReserved"),owner=owner["xyz"],bodies=bodies))
            emit("W11_RESERVED_BODY_WINDOW",dict(slot=slot,start=start,frames=frames))
        if first_gap is not None:
            s=states[first_gap,slot]
            neighbors=[]
            for other in range(64):
                if other==slot:continue
                o=states[first_gap,other]
                dist=sum((a-b)**2 for a,b in zip(s["xyz"],o["xyz"]))
                if dist<=2.25:
                    neighbors.append(dict(slot=other,dist2=dist,xyz=o["xyz"],grounded=o["grounded"],action=o.get("action"),routeReserved=o.get("routeReserved"),objective=o.get("objective")))
            emit("W11_CROWD_NEIGHBORS",dict(slot=slot,frame=first_gap,neighbors=neighbors))
    print("LIMIT: retained state does not show executor within-tick claim/body/policy decisions; crowd yield timestamps and probe cessation are actual recorded fields.",flush=True)

if __name__=="__main__": main(Path(sys.argv[1]))
