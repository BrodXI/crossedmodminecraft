"""python3 audit_camp.py raider_camp.bbmodel : z-fighting, floating parts, parts of different groups poking into each other,
marks without a surface behind them, texture density. Reads the finished project, so hand edits are checked too."""
import base64, io, json, math, sys
from collections import Counter, defaultdict
import numpy as np
from PIL import Image
d=json.load(open(sys.argv[1])); V='-v' in sys.argv
def rot(r):
    x,y,z=np.radians(r); c,s=np.cos,np.sin
    return np.array([[c(z),-s(z),0],[s(z),c(z),0],[0,0,1]])@np.array([[c(y),0,s(y)],[0,1,0],[-s(y),0,c(y)]])@np.array([[1,0,0],[0,c(x),-s(x)],[0,s(x),c(x)]])
def about(o,r): m=np.eye(4); R=rot(r); m[:3,:3]=R; m[:3,3]=np.array(o)-R@np.array(o); return m
G={g['uuid']:g for g in d.get('groups',[])}; E={e['uuid']:e for e in d['elements']}; C=[]
tx=[np.array(Image.open(io.BytesIO(base64.b64decode(t['source'].split(',')[1]))).convert('RGBA')) for t in d['textures']]
def walk(n,m,path):
    if isinstance(n,str):
        e=E[n]; M=m@about(e['origin'],e.get('rotation',[0,0,0])); f,t=np.array(e['from'],float),np.array(e['to'],float)
        C.append(dict(e=e,M=M,c=(M@np.append((f+t)/2,1))[:3],h=(t-f)/2,A=M[:3,:3].T,g='/'.join(path))); return
    g=G.get(n['uuid'],n); M=m@about(g.get('origin',[0,0,0]),g.get('rotation',[0,0,0])) ; [walk(k,M,path+[g['name']]) for k in n.get('children',[])]
for n in d['outliner']: walk(n,np.eye(4),[])
label=lambda c:c['g']+':'+c['e']['name']; bad=Counter(); show=defaultdict(list)
def say(kind,msg): bad[kind]+=1; show[kind].append(msg)
for c in C: c['r']=np.linalg.norm(c['h']); c['flat']=min(c['h'])<1e-6
# faces
AX={'east':(0,1),'west':(0,-1),'up':(1,1),'down':(1,-1),'south':(2,1),'north':(2,-1)}; F=[]
for i,c in enumerate(C):
    for s,(ax,sg) in AX.items():
        q=c['e']['faces'].get(s)
        if not q or q.get('texture') is None or q.get('enabled') is False: continue
        u,v=[a for a in range(3) if a!=ax]; n=c['A'][ax]*sg; p=c['c']+n*c['h'][ax]
        F.append(dict(i=i,s=s,n=n,p=p,U=c['A'][u],W=c['A'][v],hu=c['h'][u],hv=c['h'][v],r=math.hypot(c['h'][u],c['h'][v]),q=q))
        T=tx[q['texture']]; H,Wd=T.shape[:2]; t=d['textures'][q['texture']]; a=np.array(q['uv'],float)*np.tile([Wd/t['uv_width'],H/t['uv_height']],2)
        if min(a)<-.01 or max(a[0],a[2])>Wd+.01 or max(a[1],a[3])>H+.01: say('texture outside its image',label(c)+'.'+s)
        a=np.array(q['uv'],float); w,h=abs(a[2]-a[0])*Wd/t['uv_width'],abs(a[3]-a[1])*H/t['uv_height']; w,h=(h,w) if q.get('rotation',0)%180 else (w,h)
        X,Y={0:(2,1),1:(0,2),2:(0,1)}[ax]; kx,ky=w/(2*c['h'][X]),h/(2*c['h'][Y])
        if max(kx,ky)/min(kx,ky)>1.35 and 2*min(c['h'][X],c['h'][Y])>=1: say('stretched texture',f"{label(c)}.{s} {kx:.2f} x {ky:.2f} px per unit")
def poly(f): return [f['p']+f['U']*a*f['hu']+f['W']*b*f['hv'] for a,b in((-1,-1),(1,-1),(1,1),(-1,1))]
def clip(P,Q):
    def area(p): return .5*sum(p[k][0]*p[(k+1)%len(p)][1]-p[(k+1)%len(p)][0]*p[k][1] for k in range(len(p)))
    if area(Q)<0: Q=Q[::-1]
    for k in range(len(Q)):
        a,b=Q[k],Q[(k+1)%len(Q)]; o=[]; g=lambda p:(b[0]-a[0])*(p[1]-a[1])-(b[1]-a[1])*(p[0]-a[0])
        for j in range(len(P)):
            p,q=P[j],P[(j+1)%len(P)]; gp,gq=g(p),g(q)
            if gp>=0: o.append(p)
            if gp*gq<0: s=gp/(gp-gq); o.append((p[0]+(q[0]-p[0])*s,p[1]+(q[1]-p[1])*s))
        P=o
        if len(P)<3: return 0
    return abs(area(P))
P=np.array([f['p'] for f in F]); N=np.array([f['n'] for f in F]); Rr=np.array([f['r'] for f in F]); Fi=np.array([f['i'] for f in F])
def inside(p,i): c=C[i]; return not c['flat'] and np.all(abs(c['A']@(p-c['c']))<c['h']-.02)
for i,f in enumerate(F):
    D=P[i+1:]-f['p']; near=(np.linalg.norm(D,axis=1)<Rr[i+1:]+f['r'])&(abs(N[i+1:]@f['n'])>.9999)&(Fi[i+1:]!=f['i'])
    for j in np.nonzero(near)[0]+i+1:
        g=F[j]; corners=[abs((q-f['p'])@f['n']) for q in poly(g)]; gap=max(corners); same=f['n']@g['n']>0; pl=C[f['i']]['flat'] or C[g['i']]['flat']
        if gap>(.09 if pl else .04) or not same: continue
        a=clip([((q-f['p'])@f['U'],(q-f['p'])@f['W']) for q in poly(f)],[((q-f['p'])@f['U'],(q-f['p'])@f['W']) for q in poly(g)])
        if a>.25: say('flicker (faces in one plane)',f"{label(C[f['i']])}.{f['s']} / {label(C[g['i']])}.{g['s']} gap {gap:.3f} area {a:.1f}")
# solid overlap by separating axes
def depth(a,b):
    d0=b['c']-a['c']
    if np.linalg.norm(d0)>a['r']+b['r']+.5: return -1
    axes=list(a['A'])+list(b['A'])+[np.cross(x,y) for x in a['A'] for y in b['A']]; m=9e9
    for x in axes:
        l=np.linalg.norm(x)
        if l<1e-6: continue
        x=x/l; m=min(m,abs(a['A']@x)@a['h']+abs(b['A']@x)@b['h']-abs(d0@x))
        if m<-.5: return m
    return m
adj=defaultdict(set); clash=defaultdict(list); top=lambda c:c['g'].split('/')[0]
for i,a in enumerate(C):
    for j in range(i+1,len(C)):
        b=C[j]; m=depth(a,b)
        if m<(-.5 if a['flat'] or b['flat'] else -.12): continue
        adj[i].add(j); adj[j].add(i)
        if 'ground' in(top(a),top(b)): continue
        sa,sb=a['g'].split('/'),b['g'].split('/')
        if top(a)!=top(b) and m>.05 or 'palisade'==top(a)==top(b) and sa[1]!=sb[1] and m>.5 or 'palisade'==top(a)==top(b) and sa!=sb and {'doors'}&{sa[1],sb[1]} and m>.5: clash[(a['g'],b['g'])].append((round(m,1),a['e']['name'],b['e']['name']))
for k,v in clash.items(): m=max(v); say('parts poke into each other',f"{k[0]} / {k[1]}: {m[1]} into {m[2]}, {m[0]} deep")
seen={i for i,c in enumerate(C) if top(c)=='ground'}; todo=list(seen)
while todo:
    for j in adj[todo.pop()]-seen: seen.add(j); todo.append(j)
for i,c in enumerate(C):
    if i not in seen: say('floating',label(c))
    lo=(c['c'][1]-abs(c['A'][:,1])@c['h'])
    if top(c)!='ground' and lo<-5.9: say('sticks out below the ground',f"{label(c)} {lo:.1f}")
# marks: every painted pixel needs something close behind it
for i,c in enumerate(C):
    if not c['flat']: continue
    ax=int(np.argmin(c['h'])); q=next((s,f) for s,f in c['e']['faces'].items() if f.get('texture') is not None and f.get('enabled') is not False)
    if not d['textures'][q[1]['texture']]['name'].startswith(('hand','cross','crew','floor','head','night','boot')): continue
    T=tx[q[1]['texture']]; H,W=T.shape[:2]; n=c['A'][ax]*AX[q[0]][1]; ys,xs=np.nonzero(T[...,3]>127); miss=buried=0
    ex,ey=(c['A'][0]*c['h'][0]*(1 if AX[q[0]][1]>0 else -1),-c['A'][1]*c['h'][1]) if ax==2 else (c['A'][0]*c['h'][0],c['A'][2]*c['h'][2])
    near=[k for k in range(len(C)) if k!=i and np.linalg.norm(C[k]['c']-c['c'])<C[k]['r']+c['r']]
    for y,x in zip(ys,xs):
        p=c['c']+ex*((x+.5)/W*2-1)+ey*((y+.5)/H*2-1)
        if any(inside(p,k) for k in near): buried+=1
        elif not any(inside(p-n*s,k) or C[k]['flat'] and np.all(abs(C[k]['A']@(p-n*s-C[k]['c']))<C[k]['h']+.12) for k in near for s in(.15,.3,.5,.8)): miss+=1
    if miss+buried>len(xs)*.02: say('mark off its surface',f"{label(c)}: {100*miss//len(xs)}% in the air, {100*buried//len(xs)}% buried")
print(len(C),'cubes',len(F),'faces'); print(dict(bad) or 'no issues')
for k,v in show.items(): print('\n'+k); print('\n'.join('  '+x for x in v[:999 if V else 45]))
sys.exit(bool(bad))
