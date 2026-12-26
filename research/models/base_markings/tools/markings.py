"""Generates every flat Crossed marking as a 16px/block, binary-alpha PNG.
Run: python markings.py   (writes ../textures/markings)"""
import math, os, random
from PIL import Image
HERE=os.path.dirname(os.path.abspath(__file__)); OUT=os.path.join(HERE,'..','textures','markings')

BLOOD={'fresh':['#3e070a','#620c0e','#851311','#a92219'],
       'dried':['#260b09','#3a110d','#4e1912','#652519'],
       'weathered':['#3b1d17','#4c271e','#5d3327','#6e4030']}
GOUGE={'wood':dict(dark=['#1f140a','#33220f'],pale=['#b8925a','#d3b077','#e4c791']),
       'stone':dict(dark=['#2b2b2d','#3c3c3e'],pale=['#a9a9a6','#c4c4c0','#d8d8d2'])}
def rgb(h): return tuple(int(h[i:i+2],16) for i in (1,3,5))+(255,)

class Paint:
    """Deposit field: 0 = bare, 1 = thick blood."""
    def __init__(s,w,h,seed): s.w,s.h=w,h; s.r=random.Random(seed); s.p=[[0.0]*w for _ in range(h)]
    def put(s,x,y,v):
        if 0<=x<s.w and 0<=y<s.h: s.p[y][x]=max(s.p[y][x],v)
    def stroke(s,pts,width=2.4,load=1.0,dry=.45,wob=.35,taper=.35):
        """One pass of a hand: starts loaded, runs dry, wobbles off line."""
        L=[math.dist(a,b) for a,b in zip(pts,pts[1:])]; T=sum(L) or 1; d0=0
        lanes={i:s.r.random() for i in range(-4,5)}; ph=s.r.random()*6
        for (a,b),l in zip(zip(pts,pts[1:]),L):
            n=max(1,int(l*4)); nx,ny=(-(b[1]-a[1])/(l or 1),(b[0]-a[0])/(l or 1))
            for k in range(n+1):
                t=(d0+l*k/n)/T; o=wob*math.sin(ph+t*5.3)+wob*.5*math.sin(ph*2+t*13)
                cx=a[0]+(b[0]-a[0])*k/n+nx*o; cy=a[1]+(b[1]-a[1])*k/n+ny*o
                w=width*(1-taper*t)*(1+.18*math.sin(ph+t*9)); hw=w/2
                for y in range(int(cy-hw-1),int(cy+hw+2)):
                    for x in range(int(cx-hw-1),int(cx+hw+2)):
                        q=math.hypot(x+.5-cx,y+.5-cy)
                        if q>max(hw,.55): continue
                        lane=round((x+.5-cx)*nx+(y+.5-cy)*ny)
                        v=load*(1-dry*t)*(1-.25*q/max(hw,.5))
                        if t>.5 and lanes.get(lane,0)<dry*(t-.4)*1.3: continue   # bristle/finger gap
                        s.put(x,y,v)
            d0+=l
        return s
    def arc(s,cx,cy,rx,ry,a0,a1,**k):
        n=22; pts=[(cx+rx*math.cos(math.radians(a0+(a1-a0)*i/n)),cy+ry*math.sin(math.radians(a0+(a1-a0)*i/n))) for i in range(n+1)]
        return s.stroke(pts,**k)
    def dab(s,x,y,r=1.1,v=.9):
        for j in range(int(y-r-1),int(y+r+2)):
            for i in range(int(x-r-1),int(x+r+2)):
                if math.hypot(i+.5-x,j+.5-y)<=r: s.put(i,j,v*(1-.2*s.r.random()))
        return s
    def stamp(s,rows,ox,oy,scale=1.0,flip=False):
        for j,row in enumerate(rows):
            if flip: row=row[::-1]
            for i,c in enumerate(row):
                if c.isdigit(): s.put(ox+i,oy+j,int(c)/4*scale)
        return s
    def drip(s,x,y,n,v=.85):
        """Runs 1px wide, thins, ends in a bead."""
        for k in range(n):
            s.put(x,y+k,v*(1-.35*k/n) if k<n-1 else .95)
        return s
    def drips(s,count,lo,hi):
        c=[(x,y) for y in range(s.h-2) for x in range(s.w) if s.p[y][x]>.72 and s.p[y+1][x]==0]
        s.r.shuffle(c); used=[]
        for x,y in c:
            if len(used)>=count: break
            if any(abs(x-u)<2 for u in used): continue
            used.append(x); s.drip(x,y+1,s.r.randint(lo,hi))
        return s
    def spatter(s,cx,cy,n,rad):
        for _ in range(n):
            a=s.r.random()*6.3; q=rad*(.4+.6*s.r.random()); s.put(int(cx+q*math.cos(a)),int(cy+q*math.sin(a)),.6)
        return s
    def render(s,state,seed=7):
        r=random.Random(seed); pal=[rgb(c) for c in BLOOD[state]]
        im=Image.new('RGBA',(s.w,s.h),(0,0,0,0)); px=im.load()
        lump=[[r.random() for _ in range(s.w//2+2)] for _ in range(s.h//2+2)]
        for y in range(s.h):
            for x in range(s.w):
                v=s.p[y][x]
                if v<=0: continue
                nb=lambda i,j: 0<=i<s.w and 0<=j<s.h and s.p[j][i]>0
                edge=sum(not nb(x+i,y+j) for i,j in((1,0),(-1,0),(0,1),(0,-1)))
                n=lump[y//2][x//2]*.6+r.random()*.4
                if state=='fresh':
                    # wet: thick paint is saturated mid red, lit on the upper-left lip, dark pooled below
                    k=2 if v>.5 else 1
                    if not edge and n<.52: k=1                                       # pooled centre
                    if n<.24 or (v>.6 and nb(x,y-1) and not nb(x,y+1)): k=max(0,k-1)
                    if v>.6 and not nb(x,y-1) and n>.5: k=3
                elif state=='dried':
                    if v<.3 and n<.35: continue
                    k=0 if edge and v>.6 and n<.6 else (1 if n<.45 else 2)      # dark dried rim
                    if v<.45: k=min(3,k+1)
                    if v>.6 and not edge and n>.8: k=3                              # flaked centre
                else:
                    if n>.32+.62*v or (edge>=3 and n>.35): continue                 # thin paint goes first
                    k=int(n*3.2)+(v<.5)
                px[x,y]=pal[min(3,k)]
        return im

class Cut:
    """Knife/claw gouge. Pale exposed core plus a dark undercut so it reads on bark, planks and stone."""
    def __init__(s,w,h,seed): s.w,s.h=w,h; s.r=random.Random(seed); s.c={}
    def cut(s,pts,deep=1.0,wide=1):
        T=sum(math.dist(a,b) for a,b in zip(pts,pts[1:])) or 1; d=0
        for a,b in zip(pts,pts[1:]):
            l=math.dist(a,b); n=max(1,int(l*3))
            for k in range(n+1):
                t=(d+l*k/n)/T; v=deep*(1-.55*t)
                x=a[0]+(b[0]-a[0])*k/n; y=a[1]+(b[1]-a[1])*k/n
                for o in range(wide if t<.7 else 1):
                    steep=abs(b[1]-a[1])>abs(b[0]-a[0]); q=(int(x)+(o if steep else 0),int(y)+(0 if steep else o))
                    s.c[q]=max(s.c.get(q,0),v)
            d+=l
        return s
    def pit(s,x,y,r=1.4):
        for j in range(s.h):
            for i in range(s.w):
                if math.hypot(i+.5-x,j+.5-y)<=r: s.c[(i,j)]=1
        return s
    def render(s,mat,old=False,seed=3):
        r=random.Random(seed); g=GOUGE[mat]; im=Image.new('RGBA',(s.w,s.h),(0,0,0,0)); px=im.load()
        for (x,y),v in s.c.items():                          # undercut shadow: up-left of the cut
            for dx,dy in((-1,0),(0,-1)):
                q=(x+dx,y+dy)
                if q not in s.c and 0<=q[0]<s.w and 0<=q[1]<s.h and v>.42 and r.random()<(.72 if old else .85):
                    px[q]=rgb(g['dark'][0 if v>.7 else 1])
        for (x,y),v in s.c.items():
            if not(0<=x<s.w and 0<=y<s.h): continue
            k=2 if v>.8 else 1 if v>.55 else 0
            if r.random()<.25: k=max(0,k-1)
            c=rgb(g['pale'][k])
            if old:
                if r.random()<.14: continue
                base=(96,84,62) if mat=='wood' else (118,122,112); m=.62 if mat=='wood' else .86; c=tuple(int(a*m+b*(1-m)) for a,b in zip(c,base))+(255,)
            px[x,y]=c
        return im

def cross(p,cx,cy,h,w,tilt=0,bar=-.12,width=2.6,load=1,over=0,**k):
    """The face-rash cross: long down-stroke, bar slapped across high. Never square."""
    a=math.radians(tilt); R=lambda x,y:(cx+x*math.cos(a)-y*math.sin(a),cy+x*math.sin(a)+y*math.cos(a))
    p.stroke([R(over,-h/2),R(0,0),R(-over*.6,h/2)],width=width,load=load,**k)
    p.stroke([R(-w/2,h*bar+w*.06),R(0,h*bar),R(w/2,h*bar-w*.09)],width=width*.92,load=load*.95,**k)
    return p

HAND=["......3.........","....3.4.3.......","....4.4.4..2....","......4.3.3.....","....3.3.4.4.....","....4.4.4.3.....",
      "2....44.44......","43..344344......",".44.4421.43.....","..34431..34.....","....4.1.244.....","....34.3443.....",".....3443......."]
PALM=["................","................","........1.2.....","......2.3.3.....","......3.3.4.....","........3.3.....",
      ".......3344.....",".......34443....",".....1..2344....","........1344....",".......12444....","........3443....",".........33....."]
BRUTE=["......33.33.....","...33.44.44.....","...44.44.44.33..","...44.43.44.44..","...43.44.34.44..","...44.44.44.43..","...34.33.43.44..",
       "33..4434434444..","443.4444444344..","4444444311344...",".444443111134...","..44444211344...","...4344331444...","....443444443...",".....3444433...."]
HOOKED=["44..44.44.......","44.444.44.33....","43.444.43.44....","34..43.44.44....","44..44.34.43....","33..44.33.34....","....33....33...."]
BOOT=[".444.","44444","43334","44444","43334",".444.",".333.",".....","44444","43334",".444."]
FACE=["....33443.......","..3344344433....","..344343443.3...","..3..344...23...","......44....33..",".3....43....4.3.",".443.3443.444332",".3444.44.444333.","..43.3..3.43.2..","................","..4..........4..","..43.4.44.4.43..","...4434.434433..","....44343443.3..","......3443..2...","..........2....."]
B={}  # blood id -> (painter, group)
def add(name,p,group): B[name]=(p,group)
def build():
    g='01_handprints'
    add('handprint_press',Paint(16,16,11).stamp(HAND,2,1).drips(1,2,2),g)
    add('handprint_partial',Paint(16,16,12).stamp(PALM,0,1),g)
    p=Paint(16,32,13).stamp(HAND,1,1)                          # heavy print, then the arm gives way
    for x,n,o in((5,14,13),(6,18,14),(7,9,14),(8,17,14),(9,14,13),(11,8,11),(3,6,10)):
        for k in range(n):
            t=k/n
            if t<.45+.3*((x*7)%3)/2 or p.r.random()>.55: p.put(x+(1 if t>.55 and x>8 else 0),o+k,.9*(1-.75*t))
    p.drip(7,29,2); add('handprint_slide_down',p,g)
    p=Paint(32,16,14)                                          # four fingers dragged along a wall while walking
    for i,(y,n) in enumerate(((3,25),(6,29),(9,27),(12,18))): p.stroke([(2+i%2,y),(12,y+.6),(2+n,y+1.8-i*.3)],width=1.7,load=1,dry=.95,wob=.25,taper=.3)
    for i,y in enumerate((3,6,9,12)): p.dab(3+i%2,y+.3,1.25,1)
    add('handprint_finger_drag',p,g)
    p=Paint(16,16,15).stamp(HOOKED,2,0); p.drip(3,6,7).drip(6,7,3).drip(12,7,5); add('handprint_edge_grip',p,g)
    add('handprint_brute',Paint(16,16,16).stamp(BRUTE,0,1),g)
    g='02_single_cross'
    add('cross_single_quick',cross(Paint(16,16,21),8,8,12.5,9.5,7,width=2.5),g)
    add('cross_single_heavy',cross(Paint(16,32,22),8,9,15,12.5,-6,width=3.3,taper=.15,dry=.25).drip(9,17,12).drip(7,16,6).drip(10,9,17).drip(5,10,4),g)
    p=Paint(16,16,23).stroke([(8,1),(8.6,7),(7.4,14.5)],width=2.7); p.stroke([(2,6.6),(7,5.6)],width=2.3,dry=.5); p.spatter(12,7,4,3); add('cross_single_interrupted',p,g)
    p=Paint(16,16,24)
    for q in((7.6,1.6),(8.4,5),(7.6,8.4),(8.2,11.6),(7.2,14.6),(1.8,6.6),(4.9,5.6),(11.6,5),(14.6,4.2)): p.dab(*q,1.2,.95)
    add('cross_single_fingertip',p,g)
    g='03_double_cross'
    p=cross(Paint(32,16,31),8,8,13.5,10,5,width=2.5,wob=.2); cross(p,23.5,8.5,12,9,-9,width=2.4,wob=.2); add('cross_double_side',p,g)
    p=cross(Paint(16,32,32),8,8,13,11,-6,width=2.7); cross(p,7.6,22,12,10,8,width=2.4); add('cross_double_stacked',p.drips(2,2,5),g)
    p=Paint(16,16,33).stroke([(7.5,1),(8,8),(7,15)],width=2.4,dry=.3); p.stroke([(2.5,5.2),(13,4.2)],width=2,dry=.4); p.stroke([(3.4,10.6),(12.6,9.4)],width=2,dry=.5); add('cross_double_barred',p,g)
    p=cross(Paint(32,32,34),12,13,21,15,-8,width=3.4,dry=.3); cross(p,23,20,14,11,12,width=2.4); add('cross_double_large_small',p.drips(4,3,8),g)
    g='05_circled_cross'
    p=cross(Paint(32,32,51),16,15,17,13,5,width=3); p.arc(16,15.5,12.6,12,-70,262,width=2.9,dry=.6); add('cross_circled_open',p.drips(3,3,5),g)
    p=cross(Paint(32,32,52),15,16,15,12,-7,width=3); p.arc(16,16,13,11.5,20,395,width=2.2,dry=.5); p.arc(15,15.6,11,12.8,190,470,width=1.9,dry=.8); add('cross_circled_frenzied',p.drips(3,2,5),g)
    p=cross(Paint(16,16,53),8,8,8.5,7,6,width=1.9,taper=.1); p.arc(8,8,6.6,6.4,-120,200,width=1.6,dry=.45,wob=.2,taper=.1); add('cross_circled_small',p,g)
    p=cross(Paint(32,32,54),16,16,16,12,3,width=3.1)
    for i in range(13):
        a=math.radians(-100+i*27);
        if i!=8: p.dab(16+12.4*math.cos(a),16+12*math.sin(a),1.55 if i%3 else 1.9,.95)
    add('cross_circled_fingertips',p.drips(3,2,5),g)
    g='07_signatures'
    p=Paint(32,32,71)                                          # knuckles + fingertips = paw, claws pulled up
    for q in((14,20),(18,20),(16,22.5),(13.5,23.5),(18.8,23.3)): p.dab(*q,3.3,1)
    for x,y,dx in((6.5,14.5,-1.4),(12.6,10,-.5),(19.4,10,.6),(25.4,14,1.6)): p.dab(x,y,2.2,1); p.stroke([(x+dx*.3,y-2),(x+dx*1.6,y-7)],width=1.6,dry=.6)
    add('crew_hounds',p.drips(2,2,4),g)
    p=Paint(32,32,72)                                          # crow foot
    for e in((5,5),(16.5,2),(27.5,6)): p.stroke([(16,20),((16+e[0])/2+(e[0]-16)*.08,(20+e[1])/2),e],width=2.9,dry=.6,taper=.5)
    p.stroke([(16,19),(14.8,30)],width=2.7,taper=.5); p.stroke([(9.5,25.5),(21,23.4)],width=2,dry=.7); add('crew_crows',p,g)
    p=Paint(32,32,73); p.arc(16,21,14,11,200,338,width=2.7,dry=.4); p.arc(16,10.5,13.4,10.5,28,152,width=2.4,dry=.6)
    cross(p,16,15.7,9,7,4,width=2.3,taper=.1)
    for a,b in(((7,7),(5,3)),((13,4.5),(12.4,.8)),((20,4.7),(21,.8)),((26,8),(28.6,4))): p.stroke([a,b],width=1.6)
    add('crew_watchers',p.drips(3,3,6),g)
    p=Paint(32,32,74).stroke([(2,25),(6,29),(13,29),(17,25),(13,21),(6,19),(4,14),(8,9),(15,9),(20,12)],width=1.7,dry=.12,taper=-1.1,wob=.3)   # tail first, swelling to the neck
    p.stroke([(20,12),(23,9)],width=3.4,dry=.05,taper=0,wob=.1).dab(24.6,7.4,3.4,1).dab(27,6.6,2.1,1)
    p.stroke([(28.6,6),(31,3)],width=1.1,wob=0); p.stroke([(28.8,7),(31.4,8.6)],width=1.1,wob=0)
    for q in((24,5),(25,5)): p.p[q[1]][q[0]]=0
    add('crew_serpents',p.drip(22,12,5).drip(8,30,2),g)
    p=Paint(32,32,75)                                          # cleaver: blade slabbed on with a palm, cross smeared below
    for k,y in enumerate(range(3,16)): p.stroke([(2.5+(k%3)*.4,y+1.6),(19.5-(k%4)*.3,y+.3)],width=1.5,dry=.12 if k%4 else .5,wob=.1,taper=0)
    p.stroke([(19,4.6),(30,2.6)],width=3.4,dry=.1,taper=.1)
    for i,j in((4,6),(5,6),(4,7),(5,7)): p.p[j][i]=0
    for x,n in((4,12),(9,7),(14,9),(17,4)): p.drip(x,16,n)
    p.stroke([(23,14),(22.4,29)],width=2.4); p.stroke([(18,19.4),(28,18)],width=2.2); add('crew_butchers',p,g)
    p=Paint(32,32,76)
    for x,t,b in((8,7,24),(16,2,29),(24,8,23)): p.stroke([(x+.8,t),(x,b)],width=2.9,taper=.7,dry=.3); p.stroke([(x-3,t+5),(x+3.4,t+4.3)],width=1.8,dry=.4)
    add('crew_knives',p,g)
    p=Paint(32,32,77); p.arc(16,3,13,8,8,172,width=3,dry=.25)
    for x,l,w in((8.5,16,7),(23,18.5,7.4)): p.stroke([(x,10),(x+(1.6 if x<16 else -1.8),10+l)],width=w,taper=.92,dry=.12,wob=.1)
    for x in(14,18): p.stroke([(x,11),(x,15.5)],width=2.2,taper=.7)
    add('crew_fangs',p.drip(10,27,3),g)
    p=Paint(32,32,78); p.arc(17,13,11.5,10.5,-215,40,width=4.6,dry=.15,taper=.75,wob=.2); p.stroke([(8,19),(4.6,24),(2.6,30)],width=3,dry=.3,taper=.2); p.stroke([(1.5,23.6),(9.5,26)],width=1.9); p.stroke([(18,10),(17.4,19)],width=1.9); p.stroke([(14,13),(21,12)],width=1.8); add('crew_reapers',p.drips(3,3,7),g)
    g='10_extras'
    p=Paint(32,16,101)                                         # who lives here, and who no longer does
    for x,t in((5,2),(16.5,1),(27,6)):
        p.dab(x,t+1.4,1.6,.95); p.stroke([(x,t+3),(x,t+3+(13-t)*.5)],width=1.5,wob=.1,taper=0); hy=t+3+(13-t)*.5
        p.stroke([(x-2.4,t+5.4),(x+2.4,t+4.8)],width=1.2,wob=.1); p.stroke([(x,hy),(x-2,15)],width=1.2,wob=.1); p.stroke([(x,hy),(x+2,15)],width=1.2,wob=.1)
    p.stroke([(23,5),(31,14.5)],width=1.7,dry=.1); p.stroke([(31,6),(22.6,14)],width=1.7,dry=.1); add('headcount',p,g)
    add('face_press',Paint(16,16,102).stamp(FACE,0,0),g)                                 # forehead, nose, cheeks and a grin pushed against the glass
    p=Paint(32,32,103)                                         # the player's house from above, bed marked, two ways in
    p.stroke([(6,7),(26,6)],width=2,dry=.3); p.stroke([(26,6),(27,23)],width=1.9,dry=.3); p.stroke([(27,24),(18.5,24.6)],width=1.9,dry=.2); p.stroke([(12.5,25),(5.4,25)],width=1.9,dry=.2); p.stroke([(5.4,25),(6,7)],width=1.9,dry=.4)
    p.stroke([(17,6.6),(16.6,13)],width=1.6)
    p.stroke([(19.5,10),(24.4,16)],width=1.7,wob=.1,dry=.1); p.stroke([(24.6,10),(19.4,16)],width=1.7,wob=.1,dry=.1)
    for y in(31,28.4,22,19): p.dab(15.4,y,1,.9)
    for x in(1,3.4,9,11.6): p.dab(x,15.4,1,.9)
    add('floor_plan',p,g)
    p=Paint(16,32,104).stamp(BOOT,2,20,1).stamp(BOOT,9,10,.75,True).stamp(BOOT,3,0,.5); add('boot_prints',p,g)

SCR={}
def scratches():
    SCR['scratch_rake']=Cut(16,16,1).cut([(1,1),(6,4),(14,7)],1,2).cut([(0,7),(7,7),(12,8)],1,2).cut([(2,14),(8,11),(15,8)],1,2)   # claws converge on the target
    SCR['scratch_arrow']=Cut(16,16,2).cut([(1,10),(7,8),(14,7)],1,2).cut([(14,7),(8,1)],.9,2).cut([(14,8),(11,12)],.8)
    s=Cut(32,16,3).cut([(1,11),(15,10),(29,8)],1,2).cut([(29,8),(22,2)],.9,2).cut([(29,9),(25,14)],.7)
    for x,t in((5,4),(10,6),(15,4)): s.cut([(x+1,t),(x,15)],1)
    SCR['scratch_distance']=s                                      # one tick per hundred-odd blocks
    SCR['scratch_over']=Cut(16,16,4).cut([(5,15),(7,8),(8,1)],1,2).cut([(8,1),(2,8)],.9,2).cut([(9,1),(13,4)],.8).cut([(10,15),(11,9)],.7)
    SCR['scratch_here']=Cut(16,16,5).cut([(1,2),(6,6)],1,2).cut([(14,1),(9,6)],1,2).cut([(2,14),(6,9)],.9,2).cut([(15,13),(9,9)],.9).pit(8,8,2)
    s=Cut(16,16,6)                                                 # nights watched: a struck-through bundle, then the count resumes
    for a,b in(((3,1),(1,8)),((6,2),(4,9)),((9,1),(8,8)),((13,2),(11,9))): s.cut([a,b],1)
    s.cut([(0,7),(15,3)],1).cut([(5,11),(4,15)],1).cut([(9,11),(8,15)],.9); SCR['night_tally']=s

LAY={}
def layered():
    """Claims: later crews paint over earlier ones, so ages stack."""
    def comp(w,h,layers):
        im=Image.new('RGBA',(w,h),(0,0,0,0))
        for p,st in layers: q=p.render(st); im.paste(q,(0,0),q)
        return im
    a=lambda s,*c,**k: cross(Paint(32,32,s),*c,**k)
    LAY['claim_two_crews']=lambda f:comp(32,32,[(a(61,14,15,22,17,-10,width=3.3),f[1]),(a(62,18,17,21,16,14,width=2.8).drips(3,2,5),f[0])])
    LAY['claim_three_crews']=lambda f:comp(32,32,[(a(63,16,17,26,20,4,width=3.4),f[2]),(a(64,12,14,18,15,-24,width=2.8),f[1]),(a(65,20,18,19,15,27,width=2.7).drips(3,3,6),f[0])])
    def struck(f):
        o=a(66,12,13,18,14,-4,width=2.8); s=Paint(32,32,67)
        for y in(6,10,14,19): s.stroke([(2,y+4),(12,y+1),(23,y-3)],width=2.1,dry=.7)
        n=cross(Paint(32,32,68),23,21,16,12,9,width=3.1).drips(3,2,4); return comp(32,32,[(o,f[1]),(s,f[0]),(n,f[0])])
    LAY['claim_struck_out']=struck
    def fence(f):
        p=[Paint(32,16,69+i) for i in range(3)]
        cross(p[0],8,8,13,10,-8,width=2.4); cross(p[1],24,8,12,10,10,width=2.4); cross(p[2],16,8,14,13,3,width=2.7); return comp(32,16,[(p[0],f[2]),(p[1],f[1]),(p[2],f[0])])
    LAY['claim_overlap_row']=fence

def main():
    os.makedirs(OUT,exist_ok=True); build(); scratches(); layered(); idx=[]
    def save(im,g,n): d=os.path.join(OUT,g); os.makedirs(d,exist_ok=True); im.save(os.path.join(d,n+'.png')); idx.append((g,n,im.size))
    for n,(p,g) in B.items():
        for st in BLOOD: save(p.render(st),g,f'{n}_{st}')
    for n,s in SCR.items():
        g='10_extras' if n=='night_tally' else '04_scratches'
        for m in GOUGE: save(s.render(m),g,f'{n}_{m}'); save(s.render(m,True),g,f'{n}_{m}_weathered')
    for n,f in LAY.items():
        save(f(('fresh','dried','weathered')),'06_overlapping_crosses',n+'_recent'); save(f(('dried','weathered','weathered')),'06_overlapping_crosses',n+'_old')
    print(len(idx),'textures')
if __name__=='__main__': main()
