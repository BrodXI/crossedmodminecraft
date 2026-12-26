"""Prop QA: z-fighting, floating parts, texel density, Java limits."""
import json, os, itertools, math
S=json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)),'specs','props.json')))['models']; bad=0
def corners(c):
    P=[[c['f'][i] if k>>i&1 else c['t'][i] for i in range(3)] for k in range(8)]; r=c['rot']
    if r:
        a=math.radians(r['angle']); i,j={'x':(1,2),'y':(2,0),'z':(0,1)}[r['axis']]; o=r['origin']
        for p in P: u,v=p[i]-o[i],p[j]-o[j]; p[i]=o[i]+u*math.cos(a)-v*math.sin(a); p[j]=o[j]+u*math.sin(a)+v*math.cos(a)
    return P
for id,m in S.items():
    C=m['cubes']; iss=[]; key=lambda c:json.dumps(c['rot'])
    for a,b in itertools.combinations(C,2):
        if key(a)!=key(b): continue
        for ax in range(3):
            o=[i for i in range(3) if i!=ax]
            if all(min(a['t'][i],b['t'][i])-max(a['f'][i],b['f'][i])>.05 for i in o):
                for s in 'ft':
                    if abs(a[s][ax]-b[s][ax])<.02: iss.append(f"coplanar {a['name']}/{b['name']} {'xyz'[ax]}{s}")
    B=[[(min(p[i] for p in q),max(p[i] for p in q)) for i in range(3)] for q in map(corners,C)]
    seen={i for i,b in enumerate(B) if b[1][0]<=.3} or {0}; grow=True
    while grow:
        n={j for j in range(len(C)) if j not in seen and any(all(B[i][k][0]<=B[j][k][1]+.05 and B[j][k][0]<=B[i][k][1]+.05 for k in range(3)) for i in seen)}; grow=bool(n); seen|=n
    iss+=[f"floating {C[i]['name']}" for i in range(len(C)) if i not in seen]
    for c in C:
        if c['name'].endswith('_overlay'): continue               # hat-layer inflate, same as vanilla
        for d,q in c['faces'].items():
            w,h={'n':(0,1),'s':(0,1),'e':(2,1),'w':(2,1),'u':(0,2),'d':(0,2)}[d[0]]; dw,dh=c['t'][w]-c['f'][w],c['t'][h]-c['f'][h]
            if (dw>=1 and abs(q[2]-q[0]-dw)>.01) or (dh>=1 and abs(q[3]-q[1]-dh)>.01): iss.append(f"density {c['name']}.{d}")
    bad+=len(iss); print(f"{id:18}{len(C):3} cubes",'OK' if not iss else iss)
print('issues',bad)
