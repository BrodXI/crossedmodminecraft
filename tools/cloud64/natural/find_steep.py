"""Read-only historical Anvil scan; select a connected rocky ascent beside a cliff."""
import json, sys, math
from collections import deque
from pathlib import Path
sys.path.insert(0, str(Path(__file__).parent / 'forest'))
from inspect_natural_region import World

AIR={'minecraft:air','minecraft:cave_air','minecraft:void_air'}
SOLID={'minecraft:'+b for b in ('stone','granite','diorite','andesite','dirt','grass_block','gravel','coarse_dirt','podzol','sand','sandstone','deepslate','tuff','calcite','snow_block')}
DIR=((1,0),(-1,0),(0,1),(0,-1))
def scan(world, cx=256, cz=-219, radius=40):
    w=World(Path(world)); h={}
    for x in range(cx-radius,cx+radius+1):
        for z in range(cz-radius,cz+radius+1):
            for y in range(180,49,-1):
                b=w.block(x,y,z)
                if b in SOLID and all(w.block(x,y+i,z) in AIR for i in (1,2,3)):
                    h[x,z]=(y+1,b); break
    print('SCAN',len(h),min(v[0] for v in h.values()),max(v[0] for v in h.values()),flush=True)
    def neighbors(p):
        for dx,dz in DIR:
            q=p[0]+dx,p[1]+dz
            if q in h and abs(h[p][0]-h[q][0])<=1: yield q
    def cliff(p):
        return max([abs(h[p][0]-h[q][0]) for dx,dz in DIR if (q:=(p[0]+dx,p[1]+dz)) in h] or [0])
    best=None
    for start in sorted(h)[::5]:
        y=h[start][0]
        parent={start:None}; depth={start:0}; todo=deque([start])
        while todo:
            p=todo.popleft(); d=depth[p]; rise=h[p][0]-y
            if d>=12 and rise>=8 and d<=38:
                path=[]; q=p
                while q is not None: path.append(q); q=parent[q]
                path.reverse(); faces=[cliff(q) for q in path]
                if max(faces)>=5:
                    # A lower spawn, 4–8 blocks away with a genuine traversable route.
                    sp=next((q for q in parent if 4<=depth[q]<=8 and h[q][0]<=y and q not in path),None)
                    if sp:
                        score=(rise,max(faces),-d)
                        if best is None or score>best[0]: best=(score,path,sp,faces)
            if d==38: continue
            for q in neighbors(p):
                if q not in parent and h[q][0]>=y-2: parent[q]=p; depth[q]=d+1; todo.append(q)
    if not best: raise RuntimeError('no steep connected route')
    score,path,sp,faces=best
    def cell(p): return [p[0],h[p][0],p[1],h[p][1]]
    return {'seed':424242,'route':[cell(p) for p in path],'spawn':cell(sp),'cliff_faces':faces,'rise':score[0],'max_adjacent_relief':score[1], 'face_cells':[cell((p[0]+dx,p[1]+dz)) for p in path for dx,dz in DIR if (p[0]+dx,p[1]+dz) in h and abs(h[p][0]-h[p[0]+dx,p[1]+dz][0])>=5]}

if __name__=='__main__':
    data=scan(sys.argv[1]); Path(sys.argv[2]).write_text(json.dumps(data,indent=2)+'\n'); print(json.dumps(data),flush=True)
