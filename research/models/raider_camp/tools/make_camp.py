"""Writes the raider camp as a cube list (camp.json) and paints its textures. 16 units = 1 block, y 0 = ground, south (+z) = entrance."""
import base64, glob, io, json, math, os, random, sys
import numpy as np
from PIL import Image
H=os.path.dirname(os.path.abspath(__file__)); R=os.path.dirname(H); M=os.path.join(os.path.dirname(R),'base_markings')
rnd=random.Random(11); rng=np.random.default_rng(11); cubes=[]; groups={}; tex={}; size={}
def put(name,im,save=False):
    b=io.BytesIO(); im.save(b,'PNG'); tex[name]='data:image/png;base64,'+base64.b64encode(b.getvalue()).decode(); size[name]=im.size
    if save: im.save(os.path.join(R,'textures',name+'.png'))
def shade(cols,idx): return np.array(cols,dtype=np.uint8)[np.clip(idx,0,len(cols)-1)]
def smear(n,h,w): # noise stretched along x: wood grain
    a=rng.random((h,w//n+2)); return np.repeat(a,n,axis=1)[:,:w]
def wood(name,cols):
    g=(smear(9,128,128)*.6+smear(4,128,128)*.4); i=np.floor((g-.2)/.6*len(cols)).astype(int); a=shade(cols,i)
    for _ in range(26):
        y,x=rng.integers(0,126),rng.integers(0,118); a[y:y+1,x:x+rng.integers(4,10)]=cols[0]
    im=Image.fromarray(a); put(name+'_h',im,True); put(name+'_v',im.transpose(Image.Transpose.ROTATE_90),True)
wood('board_old',[(74,60,45),(93,76,56),(108,90,67),(120,101,76)])
wood('board_dark',[(45,31,21),(58,41,27),(69,50,33),(79,58,39)])
wood('board_grey',[(76,74,69),(94,91,84),(108,104,96),(120,116,107)])
wood('board_blue',[(74,60,45),(63,82,92),(73,95,105),(84,107,116)])
wood('board_red',[(74,56,43),(96,48,40),(110,56,46),(121,65,53)])
wood('log',[(40,29,20),(53,39,27),(64,48,33),(75,57,40)])
wood('charred',[(18,16,15),(27,24,22),(36,32,29),(47,41,36)])
def blot(cols,n,name,s=128,extra=None):
    k=rng.random((s//n+2,s//n+2)); a=np.kron(k,np.ones((n,n)))[:s,:s]*.45+rng.random((s,s))*.55
    i=np.floor((a-.15)/.7*len(cols)).astype(int); c=shade(cols,i)
    if extra is not None: c=extra(c)
    put(name,Image.fromarray(c),True)
def specks(cols,n,k=2):
    def f(c):
        for _ in range(n):
            y,x=rng.integers(0,126,2); c[y:y+rng.integers(1,k+1),x:x+rng.integers(1,k+1)]=cols[rng.integers(len(cols))]
        return c
    return f
blot([(62,47,34),(74,57,41),(85,66,48),(95,75,55)],4,'dirt',extra=specks([(112,106,98),(48,36,26)],170))
blot([(52,41,32),(61,49,38),(70,56,43)],4,'mud',extra=specks([(40,31,25),(88,72,54)],150))
blot([(36,33,31),(46,42,39),(57,52,48),(70,64,59)],3,'ash',extra=specks([(24,22,21),(98,92,86)],220))
blot([(70,84,45),(82,97,52),(94,110,60),(76,72,44)],4,'grass',extra=specks([(85,66,48)],200))
blot([(84,72,58),(97,84,68),(108,95,78),(116,103,86)],3,'canvas',extra=specks([(70,59,47)],160))
def cut():
    a=np.zeros((16,16,3),np.uint8)
    for y in range(16):
        for x in range(16):
            d=max(abs(x-7.5),abs(y-7.5)); a[y,x]=[(131,104,72),(112,86,58),(126,99,68),(105,80,54)][int(d/1.5)%4] if d<7 else (60,45,31)
    put('cut',Image.fromarray(a),True)
cut()
def flame():
    a=np.zeros((20,16,4),np.uint8)
    for x in range(16):
        h=int(19*math.exp(-((x-7.5)/4.6)**2)*(.6+.55*rng.random())+2)
        for k in range(h):
            q=k/max(h,1)+abs(x-7.5)/16; a[19-k,x]=(*[(255,236,150),(255,190,70),(240,120,32),(190,62,22)][min(3,int(q*3.4))],255)
    put('torch',Image.fromarray(a,'RGBA'),True)         # the renderer treats this name as a light source
flame()
e=np.kron(rng.random((8,8)),np.ones((2,2))); put('ember',Image.fromarray(shade([(38,20,16),(96,30,16),(176,62,22),(232,128,44)],(e*4).astype(int))),True)
rag=np.array(Image.open(os.path.join(R,'textures','canvas.png')).convert('RGBA'))[:48,:64].copy()
for x in range(64):
    n=int(rng.integers(0,9)) if x%3 else int(rng.integers(2,13)); rag[48-n:,x]=0
rag[14:19,50:55]=0; rag[30:33,8:13]=0
put('rag',Image.fromarray(rag),True)
v=np.array(Image.open(os.path.join(R,'textures','canvas.png')).convert('RGBA'))[60:88,:76].copy()
for x in range(76): v[28-(int(rng.integers(0,5)) if x%3 else int(rng.integers(1,8))):,x]=0
put('valance',Image.fromarray(v),True)
blot([(26,26,28),(36,36,39),(46,46,49),(62,50,42)],3,'black_iron')
for f in glob.glob(M+'/textures/props/*.png'): put('prop/'+os.path.basename(f)[:-4],Image.open(f).convert('RGBA'))
for a,k,n in(('twine','rope',4),('ember','ember_bed',2)):
    im=np.array(Image.open(io.BytesIO(base64.b64decode(tex['prop/twine' if a=='twine' else a].split(',')[1]))).convert('RGBA')); put(k,Image.fromarray(np.tile(im,(n,2,1))),True)
def mark(n):
    k='mark/'+n
    if k not in tex: put(k,Image.open(glob.glob(f'{M}/textures/markings/*/{n}.png')[0]).convert('RGBA'))
    return k
AX={'north':(0,1,2),'south':(0,1,2),'east':(2,1,0),'west':(2,1,0),'up':(0,2,1),'down':(0,2,1)}
def cube(g,name,f,t,tx,rot=None,o=None,skip=()):
    """tx: a wood (grain follows the longest side, sawn ends) or a plain texture."""
    if f[1]<=0 and tx not in('ash','mud','dirt','grass'): skip=tuple(skip)+('down',)      # stands on the ground, nobody sees it
    d=[t[i]-f[i] for i in range(3)]; L=max(range(3),key=lambda i:d[i]); fc={}; isw=tx+'_h' in tex
    for s,(u,v,n) in AX.items():
        if s in skip: continue
        q=tx
        if isw: q='cut' if n==L and max(d[u],d[v])<=16 else tx+('_h' if d[u]>=d[v] else '_v')
        w,h=size[q]; a,b=min(d[u],w),min(d[v],h); x=rnd.randint(0,int(w-math.ceil(a))); y=rnd.randint(0,int(h-math.ceil(b)))
        if q=='cut': x,y=(16-a)/2,(16-b)/2
        fc[s]=[x,y,x+a,y+b,q]
    cubes.append(dict(g=g,name=name,f=f,t=t,faces=fc,rot=rot or [0,0,0],o=o or [(f[i]+t[i])/2 for i in range(3)]))
def plane(g,name,side,x,y,z,tx,rot=None,o=None,both=False,scale=1):
    """A flat picture. x,y,z = its middle. side = where it faces."""
    w,h=size[tx]; w*=scale; h*=scale; W,Hh=size[tx]
    if side in('north','south'): f,t=[x-w/2,y-h/2,z],[x+w/2,y+h/2,z]
    elif side in('east','west'): f,t=[x,y-h/2,z-w/2],[x,y+h/2,z+w/2]
    else: f,t=[x-w/2,y,z-h/2],[x+w/2,y,z+h/2]
    fc={side:[0,0,W,Hh,tx]}
    if both: fc[{'north':'south','south':'north','east':'west','west':'east'}[side]]=[W,0,0,Hh,tx]
    cubes.append(dict(g=g,name=name,f=f,t=t,faces=fc,rot=rot or [0,0,0],o=o or [x,y,z]))
def prop(g,file,x,y,z,rot=(0,0,0),drop=()):
    """One of the approved base-marking props, its base centre at x,y,z."""
    d=json.load(open(f'{M}/bbmodel/{file}.bbmodel')); k=g+'/'+file+str(sum(q.startswith(g+'/'+file) for q in groups)+1)
    groups[k]=dict(o=[x,y,z],rot=list(rot)); T=[t['name'][:-4] for t in d['textures']]; m=[x-8,y,z-8]
    for e in d['elements']:
        if any(e['name'].startswith(n) for n in drop): continue
        fc={}
        for s,q in e['faces'].items():
            if q.get('texture') is None: continue
            tx='prop/'+T[q['texture']]; w,h=size[tx]; u=q['uv']; fc[s]=[u[0]*w/16,u[1]*h/16,u[2]*w/16,u[3]*h/16,tx,q.get('rotation',0)]
        cubes.append(dict(g=k,name=e['name'],f=[e['from'][i]+m[i] for i in range(3)],t=[e['to'][i]+m[i] for i in range(3)],faces=fc,rot=e.get('rotation',[0,0,0]),o=[e['origin'][i]+m[i] for i in range(3)]))
B=['board_old','board_dark','board_grey','board_old','board_blue','board_dark','board_old','board_red']
def lash(g,x,y,z,s,h=4): cube(g,'lashing',[x-s/2,y,z-s/2],[x+s/2,y+h,z+s/2],'prop/twine')

# ---- ground
for i in range(-11,11):
    for k in range(-11,11):
        x,z=i*16+8,k*16+8; d=math.hypot(x,z)/16+rnd.uniform(-.45,.45)
        if d>10: continue
        path=abs(x)<20 and z>10
        t='ash' if math.hypot(x,z-10)<26 else 'mud' if path or d<3.6 else 'dirt' if d<7.9 else 'grass'
        cube('ground','ground',[i*16,-6,k*16],[i*16+16,0,k*16+16],t)
plane('ground','prints','up',2,.12,66,mark('boot_prints_dried'))
plane('ground','prints','up',-8,.14,112,mark('boot_prints_weathered'))

# ---- watchtower, back left
g='watchtower'; X,Z=-54,-50; P=84
for sx in(-1,1):
    for sz in(-1,1):
        x,z=X+sx*26,Z+sz*26; h=137 if sz>0 else 129.5
        cube(g+'/frame','post',[x-4,0,z-4],[x+4,h,z+4],'log'); lash(g+'/frame',x,P-9,z,9.4,5); lash(g+'/frame',x,34+3*sx,z,9.2,3)
        cube(g+'/frame','footing',[x-7,0,z-6],[x+6,3+rnd.random()*2,z+7],'prop/stone')
for sz,s in((1,1),(1,-1),(-1,1)): cube(g+'/frame','brace',[X-36,40,Z+sz*26+(4.2 if s>0 else 1.6)*sz-1],[X+36,46,Z+sz*26+(4.2 if s>0 else 1.6)*sz+1],B[1],[0,0,s*46])
for sx in(-1,1): cube(g+'/frame','brace',[X+sx*31-1,40,Z-36],[X+sx*31+1,46,Z+36],B[2],[sx*46,0,0])
for sz in(-1,1): cube(g+'/frame','joist',[X+sz*18-3,P-5,Z-35],[X+sz*18+3,P,Z+35],'log')
for n in range(9):
    if n==6: continue                                                                  # a missing board
    z=Z-36+n*8; cube(g+'/platform','floor',[X-36+rnd.randint(-3,2),P,z+.3],[X+36+rnd.randint(-2,5),P+2+rnd.random()*.6,z+7.7],B[n%8],[0,rnd.uniform(-.3,.3),0])
def rail(ax,s):
    for y in(12,21):
        a=[X-32,P+y,Z+s*31-1] if ax=='x' else [X+s*31-1,P+y,Z-29.6]; b=[X+32,P+y+5,Z+s*31+1] if ax=='x' else [X+s*31+1,P+y+5,Z+29.6]
        cube(g+'/platform','rail',a,b,B[rnd.randrange(8)],[0,0,rnd.uniform(-3,3)] if ax=='x' else [rnd.uniform(-3,3),0,0])
rail('x',-1); rail('z',-1); rail('z',1)
cube(g+'/platform','rail',[X-32,P+21,Z+30],[X+6,P+26,Z+32],B[0],[0,0,-1.5])
RO=[X,134,Z]; RA=[-8,0,0]
for n in range(9):
    x=X-38+n*8.5; cube(g+'/roof','roof',[x,134,Z-40-rnd.randint(0,6)],[x+8,136+rnd.random()*.5,Z+38+rnd.randint(0,8)],B[(n*3+1)%8],RA,RO)
for z in(-26,24): cube(g+'/roof','batten',[X-40,131.5,Z+z],[X+40,134,Z+z+5],'log',RA,RO)
cube(g+'/ladder','ladder_rail',[X+10,0,Z+38],[X+13,P+14,Z+41],'log',[-3,0,0],[X+11,0,Z+39]); cube(g+'/ladder','ladder_rail',[X+25,0,Z+38],[X+28,P+16,Z+41],'log',[-3,0,0],[X+26,0,Z+39])
for n in range(11):
    if n!=4: cube(g+'/ladder','rung',[X+8,6+n*8,Z+40.6],[X+30,8.6+n*8,Z+42.6],B[n%3],[0,0,rnd.uniform(-5,5)],None)
for c in cubes:
    if c['name']=='rung': c['o']=[X+19,0,Z+39]; c['rot']=[-3,0,0]
plane(g+'/banner','banner','south',X-13,P-2,Z+37.2,'rag',both=True); cube(g+'/banner','banner_pole',[X-48,P+20,Z+35],[X+22,P+23,Z+38],'log',[0,0,1])
plane(g+'/banner','banner_ring','south',X-13,P+1,Z+37.5,mark('cross_circled_frenzied_fresh'))
cube(g+'/platform','lookout_seat',[X-24,P+2,Z-22],[X-8,P+13,Z-8],'prop/crate_wood')

# ---- the great cross, back centre
g='great_cross'; O=[30,0,-70]; T=[0,0,-3]
cube(g+'/beams','upright',[24,0,-76.3],[36,132,-64.3],'charred',T,O); cube(g+'/beams','arm',[-10,88,-75],[70,99,-65],'charred',T,O)
cube(g+'/beams','lashing',[22.6,86,-77.5],[37.4,90,-62.8],'prop/twine',T,O); cube(g+'/beams','lashing',[22.8,97.4,-77.2],[37.2,101,-63],'prop/twine',T,O)
plane(g+'/beams','blood','south',30,66,-64.1,mark('cross_single_heavy_dried'),T,O,scale=.7)
for s,r in((1,-24),(-1,24)): cube(g+'/beams','prop_pole',[30+s*17-3,-2,-73-s*.4],[30+s*17+3,46,-67-s*.4],'log',[0,0,-r],[30+s*17,0,-70])
for x,z,w,h in((16,-60,12,8),(32,-56,13,7),(45,-64,10,9),(20,-82,14,6),(40,-82,12,8),(9,-70,9,5)): cube(g+'/mound','rock',[x-w/2,0,z-w/2],[x+w/2,h,z+w/2],rnd.choice(['prop/stone','prop/stone_moss']),[0,rnd.randint(-30,30),0])
def skull(x,y,z,r): cube(g+'/mound','bone',[x-3,y,z-3],[x+3,y+5,z+3],'prop/bone',[0,r,0]); cube(g+'/mound','bone_jaw',[x-2,y-1,z-.5],[x+2,y,z+3],'prop/bone',[0,r,0],[x,y,z])
skull(32,7.3,-55,14); skull(44,9.3,-62,-22); skull(16,9,-60,30)
for x,l in((-2,22),(62,30),(54,14)):
    y=87+(30-x)*.05; cube(g+'/hanging','rope',[x-.7,y-l,-70.7],[x+.7,y+2,-69.3],'rope')
    if x!=54: cube(g+'/hanging','bundle',[x-4,y-l-11,-73],[x+4,y-l,-67],'prop/burlap',[0,20,rnd.uniform(-5,5)],[x,y-l,-70])
    else: cube(g+'/hanging','bone',[x-1,y-l-10,-71],[x+1,y-l,-69],'prop/bone',[0,0,8],[x,y-l,-70])

# ---- lean-to, right
g='shelter'; X0,X1=44,100; ZF,ZB=4,-46
for x in(X0+3,(X0+X1)/2,X1-3):
    cube(g+'/frame','post',[x-2.6,0,ZF-2.6],[x+2.6,54.2,ZF+2.6],'log'); cube(g+'/frame','post',[x-2.6,0,ZB-2.6],[x+2.6,27,ZB+2.6],'log'); lash(g+'/frame',x,46,ZF,6.4)
ang=math.degrees(math.atan2(27,ZF-ZB)); RO=[0,54,ZF]; L=math.hypot(27,ZF-ZB)
cube(g+'/frame','beam',[X0-4,53,ZF-3],[X1+4,58,ZF+3],'log',[0,0,1]); cube(g+'/frame','beam',[X0-4,26,ZB-3],[X1+4,31,ZB+3],'log')
n=0; x=X0-6
while x<X1+4:
    w=rnd.choice([7,8,9]); cube(g+'/roof','roof',[x,58.6,ZF-L-9-rnd.randint(0,5)],[x+w-.4,60.4+rnd.random()*.6,ZF+8+rnd.randint(-3,4)],B[(n*5+2)%8],[-ang,0,0],RO); x+=w; n+=1
cube(g+'/roof','patch',[X0+12,60.3,ZF-42],[X0+38,61.6,ZF-12],'canvas',[-ang,0,0],RO)
for n in range(7):                                                                    # back wall
    cube(g+'/wall','wall',[X0+n*8.2,0,ZB-5.4],[X0+n*8.2+7.4,24+rnd.randint(-5,3),ZB-3.4],B[(n*3)%8],[0,0,rnd.uniform(-.8,.8)])
for n in range(4): cube(g+'/wall','wall',[X1-.5,1+n*8,ZB-2],[X1+1.5,8+n*8,ZF-6-n*11],B[(n+2)%8],[rnd.uniform(-2,2),0,0])
for x,tx,r in((58,'prop/burlap',3),(77,'prop/cloth',-3)):
    c=[x,0,-21]; cube(g+'/bedding','bedroll',[x-7,0,-39],[x+7,3.5,-5],'canvas',[0,r,0],c); cube(g+'/bedding','blanket',[x-7.6,.4,-25],[x+7.6,4.6,-3],tx,[0,r,0],c); cube(g+'/bedding','pillow',[x-5,3.5,-38],[x+5,6.5,-31],'prop/burlap',[0,r,0],c)
cube(g+'/loot','crate',[86,0,-39],[97,14,-28],'prop/crate_wood',[0,8,0]); cube(g+'/loot','crate',[87,14,-38],[96,24,-29],'prop/crate_wood',[0,-14,0]); cube(g+'/loot','crate',[87,0,-20],[97,10,-10],'prop/crate_wood',[0,-6,0])
plane(g+'/loot','hand','south',91.5,7,-27.8,mark('handprint_partial_dried'),[0,8,0],[91.5,7,-33.5])
prop(g+'/loot','boots_waiting',82,0,20,(0,24,0))

# ---- fire
g='fire'; F=(0,10)
for n in range(10):
    a=n*math.tau/10; x,z=F[0]+math.cos(a)*17,F[1]+math.sin(a)*17; s=rnd.choice([7,8,9]); cube(g+'/ring','stone',[x-s/2,0,z-s/2],[x+s/2,rnd.choice([4,5,6]),z+s/2],'prop/stone',[0,rnd.randint(0,80),0])
cube(g+'/ring','embers',[-11,0,-1],[11,1.2,21],'ember_bed')
for r,y in((15,1.2),(75,3.2),(130,5.2)): cube(g+'/ring','burning_log',[-13,y,7],[13,y+5,12],'charred',[0,r,0],[0,y,10])
plane(g+'/flames','flame','south',0,15,10,'torch',[0,45,0],both=True); plane(g+'/flames','flame','south',0,15,10,'torch',[0,-45,0],both=True); plane(g+'/flames','flame','south',5,11,14,'torch',[0,10,0],both=True,scale=.7)
for r in(0,120,240): groups[f'{g}/tripod/leg{r}']=dict(o=[0,58,10],rot=[0,r,0]); cube(f'{g}/tripod/leg{r}','leg',[-1.5,-8,8.5],[1.5,64,11.5],'log',[-24,0,0],[0,58,10])
cube(g+'/tripod','lashing',[-4,54,6],[4,58,14],'prop/twine'); cube(g+'/tripod','chain',[-.6,37,9.4],[.6,55,10.6],'prop/iron')
cube(g+'/tripod','pot',[-7,25,3],[7,35,17],'black_iron'); cube(g+'/tripod','pot_rim',[-8,35,2],[8,37,18],'black_iron',skip=('up',)); plane(g+'/tripod','stew','up',0,36.6,10,'prop/blood_pool',scale=.95)
for x,z,r,l in((-34,14,78,40),(30,32,-52,36)): cube(g+'/seats','log_seat',[x-l/2,0,z-5],[x+l/2,9,z+5],'log',[0,r,0])

# ---- planning board: your house, who lives in it, how many nights they have watched
g='planning_board'; groups[g]=dict(o=[-66,0,36],rot=[0,32,0]); x=-66; z=36
for s in(-1,1): cube(g,'leg',[x+s*23-2.5,0,z-4],[x+s*23+2.5,52,z],'log',[0,0,s*1.5])
for n in range(5): cube(g,'board',[x-29+rnd.randint(-2,2),14+n*7,z],[x+29+rnd.randint(-2,2),21+n*7,z+2],['board_old','board_grey','board_old','board_old','board_grey'][n])
plane(g,'floor_plan','south',x-10,32,z+2.25,mark('floor_plan_fresh')); plane(g,'headcount','south',x+16,39,z+2.3,mark('headcount_fresh'),scale=.6); plane(g,'tally','south',x+17,24,z+2.35,mark('night_tally_wood'))
cube(g,'knife',[x-1,38,z+2],[x+1,40,z+9],'prop/iron',[-12,0,0]); cube(g,'knife_grip',[x-1.4,37.6,z+9],[x+1.4,40.4,z+14],'prop/leather_dark',[-12,0,0],[x,39,z+5.5])

# ---- palisade, with stolen doors between the stakes
g='palisade'; doors={22:(1,3),58:(1,-3),130:(1,3),205:(1,-4),318:(1,3)}
def stolen_door(k,x,z,rot):                                                             # upright in the fence, painted side out
    groups[k]=dict(o=[x,0,z],rot=rot); d=json.load(open(M+'/bbmodel/taken_door.bbmodel')); T=[t['name'][:-4] for t in d['textures']]
    e=next(e for e in d['elements'] if e['name'].startswith('door')); m=[x-(e['from'][0]+e['to'][0])/2,-e['from'][1],z-(e['from'][2]+e['to'][2])/2]; fc={}
    for s,q in e['faces'].items():
        if q.get('texture') is not None: t='prop/'+T[q['texture']]; w,h=size[t]; u=q['uv']; fc[s]=[u[0]*w/16,u[1]*h/16,u[2]*w/16,u[3]*h/16,t]
    cubes.append(dict(g=k,name='door',f=[e['from'][i]+m[i] for i in(0,1,2)],t=[e['to'][i]+m[i] for i in(0,1,2)],faces=fc,rot=[0,0,0],o=[x,0,z]))
    for y in(8,23): cube(k,'crossbar',[x-12,y,z-4],[x+12,y+4,z-1.4],B[y%5],[0,0,rnd.uniform(-4,4)])
blocked=sorted([(k-8.8,k+8.8) for k in doors]+[(90-23.5,90+23.5)]); at=[]
for (_,lo),(hi,_) in zip(blocked,blocked[1:]+[(blocked[0][0]+360,0)]):                  # evenly between two obstacles, so no holes
    n=max(1,round((hi-lo)/4.7)); at+=[lo+(hi-lo)*i/n for i in range(n+1)]
for a in at:
    q=math.radians(a); rr=132+rnd.uniform(-2.5,2.5); x,z=math.cos(q)*rr,math.sin(q)*rr
    h=rnd.randint(34,58); s=rnd.choice([7,8]); k=f'{g}/stakes/stake{int(a)%360}'; groups[k]=dict(o=[x,0,z],rot=[rnd.uniform(-2.5,2.5)+math.sin(q)*7,rnd.uniform(-20,20)-a,rnd.uniform(-2.5,2.5)-math.cos(q)*7])
    cube(k,'stake',[x-s/2,-3,z-s/2],[x+s/2,h,z+s/2],'log'); [cube(k,'point',[x-w,h+y,z-w],[x+w,h+y+3,z+w],'board_old') for w,y in((s/2-.7,0),(s/2-1.6,3),(s/2-2.5,6))]
for hit,(_,t) in doors.items():
    q=math.radians(hit); stolen_door(f'{g}/doors/door{hit}',math.cos(q)*132,math.sin(q)*132,[t,90-hit,t*.7])
for s,f in((-1,'stake_survivor'),(1,'stake_old')):
    x=s*38; cube(g+'/gate','gate_post',[x-5,-3,120],[x+5,70+s*4,130],'log',[0,0,s*2]); lash(g+'/gate',x+s*2,58,125,11.4,5); prop(g+'/gate',f,s*58,0,142,(0,s*-12,0))
cube(g+'/gate','gate_beam',[-52,63,121],[54,70,128],'log',[0,0,1.5]); plane(g+'/gate','gate_rag','south',2,51,129.2,'valance',[0,0,1.5],both=True); plane(g+'/gate','gate_mark','south',2,50,129.4,mark('crew_hounds_fresh'),scale=.75)
used={q[4] for c in cubes for q in c['faces'].values()}
json.dump(dict(cubes=cubes,groups=groups,tex={k:v for k,v in tex.items() if k in used}),open(sys.argv[1],'w'))
print(len(cubes),'cubes',len(used),'textures', 'x/z span',[round(min(c['f'][i] for c in cubes)) for i in(0,1,2)],[round(max(c['t'][i] for c in cubes)) for i in(0,1,2)])
