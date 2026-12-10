#!/usr/bin/env python3
"""Counterfactual connectivity using final geometry and earlier recorded positions.
Does not certify historical route availability, native movement or acceptance."""
import csv,hashlib,json,math,sys
from collections import defaultdict,deque
from pathlib import Path
root=Path(sys.argv[1])
def sha(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def one(n,expected=None):
    ps=list(root.rglob(n))
    assert ps and len({sha(p) for p in ps})==1,(n,ps)
    if expected: assert sha(ps[0])==expected,n
    return ps[0]
v=json.loads(one("w11-verdict.json").read_text())
m=json.loads(one("w11-measured-verdict.json").read_text())
assert v==dict(m,shutdown_qualified=True)
assert v["fixture_qualified"] and v["shutdown_qualified"]
assert v["source_lock"]["unmodified_source"]["commit"]=="e4558daff5a36db5a3a2995bd8c23e9023410f8c"
assert v["source_lock"]["actual_fixture_sha256"]=="4f0b5d611c414bf00ac642ebfbeac24f62c6e4218c7ece9ce82a7b36e7efa5a2"
assert v["ticks"]==480 and v["actor_tick_denominator"]==30720
for n,d in v["raw_sha256"].items(): one(n,d)
g=v["contour_diagnostic"]
assert g["sha256"]=="ef60f382ed851d014a1fdea0da05611483ea8ee022ff5eaf84955056da973b7d"
stands={}; adj=defaultdict(list); rev=defaultdict(list)
for line in one("terrace-contour.tsv",g["sha256"]).read_text().splitlines():
    a=line.split("\t")
    if a[0]=="bounds": bounds=list(map(int,a[1:]))
    elif a[0]=="stand": stands[tuple(map(int,a[1:4]))]=float(a[4])
    elif a[0]=="edge":
        u,w=tuple(map(int,a[1:4])),tuple(map(int,a[4:7]))
        adj[u].append(w);rev[w].append(u)
    else: raise ValueError(a[0])
assert bounds==g["bounds"] and len(stands)==g["stands"] and sum(map(len,adj.values()))==g["edges"]
assert all(u in stands and all(w in stands for w in ws) for u,ws in adj.items())
ticks=list(csv.DictReader(one("w11-ticks.csv").open()))[:480]
actors=list(csv.DictReader(one("w11-actors.csv").open()))[:30720]
assert len(ticks)==480 and len(actors)==30720
assert all(int(a["slot"])==i%64 and a["tick"]==ticks[i//64]["tick"] for i,a in enumerate(actors))
assert [int(t["tick"]) for t in ticks]==list(range(int(ticks[0]["tick"]),int(ticks[0]["tick"])+480))
def xyz(r,p=""): return tuple(float(r[p+k]) for k in "xyz")
def center(s): return s[0]+.5,stands[s],s[2]+.5
def bfs(seeds,graph):
    d=dict.fromkeys(seeds,0); parent={}; q=deque(d)
    while q:
        u=q.popleft()
        for w in graph[u]:
            if w not in d:
                d[w]=d[u]+1;parent[w]=u;q.append(w)
    return d,parent
def starts(p):
    x,y,z=p
    return [s for i in range(math.floor(x)-1,math.floor(x)+2)
              for j in range(math.floor(y)-1,math.floor(y)+2)
              for k in range(math.floor(z)-1,math.floor(z)+2)
              if (s:=(i,j,k)) in stands and abs(i+.5-x)<=.7999
              and abs(k+.5-z)<=.7999 and abs(stands[s]-y)<=.125]
def path(s,parent):
    p=[s]
    while s in parent:
        s=parent[s];p.append(s)
    return p[::max(1,len(p)//15)]+[p[-1]]
route=[s for s in stands if 18<=s[0]<141 and -15<=s[2]<16 and
       ((s[0]<43 and stands[s]>=83.9) or (43<=s[0]<55 and stands[s]>=77.9)
        or (s[0]>=55 and 76.9<=stands[s]<78.1))]
rd,_=bfs(route,rev)
for f in (0,30,60,120,167,180,240,300,360,420,479):
    goal=xyz(ticks[f],"player_")
    source=[starts(xyz(a)) if a["ground"]=="true" else [] for a in actors[f*64:(f+1)*64]]
    d,p=bfs((s for s in stands if math.dist(center(s),goal)<=10),rev)
    reach,forward=bfs({s for ss in source for s in ss},adj)
    best=min(reach,key=lambda s:math.dist(center(s),goal),default=None)
    connected=[i for i,ss in enumerate(source) if any(s in d for s in ss)]
    entries=[i for i,ss in enumerate(source) if any(s in rd for s in ss)]
    ex=None
    if connected:
        i=connected[0]; s=min((s for s in source[i] if s in d),key=d.get)
        ex={"slot":i,"steps":d[s],"route":path(s,p)}
    boundary=[s for s in reach if s[0] in (bounds[0],bounds[1]) or s[2] in (bounds[2],bounds[3]) or s[1] in (bounds[4],bounds[5])]
    print("TERRACE_RETAINED_FRAME",json.dumps(dict(frame=f,runner=goal,grounded_overlap=sum(bool(ss) for ss in source),connected10=len(connected),connected_route=len(entries),connected_slots=connected,route_slots=entries,reachable_stands=len(reach),reachable_boundary_stands=len(boundary),closest_reachable=best,closest_distance=math.dist(center(best),goal) if best else None,closest_route=path(best,forward) if best else [],example=ex)),flush=True)
    if f==479:
        candidates=[]
        for u in reach:
            for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
                for h in range(-3,9):
                    w=(u[0]+dx,u[1]+h,u[2]+dz)
                    if w in d and w not in reach: candidates.append((abs(h),d[w],reach[u],u,w))
        candidates.sort()
        print("TERRACE_COMPONENT_BOUNDARY",json.dumps(dict(count=len(candidates),examples=candidates[:24])),flush=True)
print("TERRACE_RETAINED_AUDIT_OK",g["sha256"],flush=True)
