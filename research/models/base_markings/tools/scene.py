"""Forest cabin showcase -> specs/scene.json (cubes, embedded textures, baked light volume).
Needs vanilla textures extracted from the user's own 1.21.1 jar: python scene.py <.../textures/block>"""
import base64, io, json, os, random, sys
import numpy as np
from PIL import Image
import props
HERE=os.path.dirname(os.path.abspath(__file__)); V=sys.argv[1]; MK=os.path.join(HERE,'..','textures','markings')
C=[]; TX={}; SOL={}; LIGHTS=[]; G='base'; r=random.Random(77)
def url(im): b=io.BytesIO(); im.save(b,'PNG'); return 'data:image/png;base64,'+base64.b64encode(b.getvalue()).decode()
def tex(n,tint=None):
    im=Image.open(f'{V}/{n}.png').convert('RGBA'); im=im.crop((0,0,im.width,min(im.height,16)))
    if tint: a=np.array(im).astype(float); a[...,:3]*=np.array(tint)/255; im=Image.fromarray(a.astype('uint8'))
    TX['mc/'+n]=im; return 'mc/'+n
for n in 'oak_planks oak_log oak_log_top cobblestone mossy_cobblestone stone_bricks spruce_planks spruce_log spruce_log_top oak_door_bottom oak_door_top glass lantern torch stripped_oak_log'.split(): tex(n)
tex('oak_leaves',(89,164,58)); tex('spruce_leaves',(82,128,82)); tex('short_grass',(112,176,82));
DIRS={'east':(1,0,0),'west':(-1,0,0),'up':(0,1,0),'down':(0,-1,0),'south':(0,0,1),'north':(0,0,-1)}
BLK={}
def block(x,y,z,side,top=None,axis='y'): BLK[(x,y,z)]=(side,top or side,axis)
def cube(name,f,t,tx,faces,rot=None,g=None): C.append(dict(name=name,f=[round(v,3) for v in f],t=[round(v,3) for v in t],tex=tx,faces=faces,rot=rot,g=g or G))
def part(name,x,y,z,f,t,tx,off=None,skip=()):
    """Cuboid inside a block cell, UVs taken from its position like a vanilla block model."""
    a,b=f,t; F={'north':[16-b[0],16-b[1],16-a[0],16-a[1]],'south':[a[0],16-b[1],b[0],16-a[1]],'west':[a[2],16-b[1],b[2],16-a[1]],'east':[16-b[2],16-b[1],16-a[2],16-a[1]],'up':[a[0],a[2],b[0],b[2]],'down':[a[0],16-b[2],b[0],16-a[2]]}
    if off: F={k:off[k] for k in F if k in off}
    cube(name,[x*16+a[0],y*16+a[1],z*16+a[2]],[x*16+b[0],y*16+b[1],z*16+b[2]],tx,{k:v for k,v in F.items() if k not in skip})
def flush():
    for (x,y,z),(s,t,ax) in BLK.items():
        leaf='leaves' in s; fc={}
        for d,v in DIRS.items():
            q=(x+v[0],y+v[1],z+v[2]); n=BLK.get(q)
            if (n and (leaf or 'leaves' not in n[0])) or q[1]<0: continue
            end={'y':('up','down'),'x':('east','west'),'z':('north','south')}[ax]; tt=t if d in end else s
            rot=90 if (ax=='x' and d in('north','south','up','down')) or (ax=='z' and d in('east','west')) else 0
            fc[d]=[0,0,16,16,tt,rot]
        if fc: cube(s.split('/')[-1],(x*16,y*16,z*16),(x*16+16,y*16+16,z*16+16),s,fc)
        if not leaf: SOL[(x,y,z)]=1
        else: SOL.setdefault((x,y,z),.5)
def tree(x,z,h=5,kind='oak'):
    L=f'mc/{kind}_log'
    for y in range(h): block(x,y,z,L,L+'_top')
    if kind=='oak':
        for y,R in((h-2,2),(h-1,2),(h,1),(h+1,1)):
            for i in range(-R,R+1):
                for j in range(-R,R+1):
                    if abs(i)==R and abs(j)==R and (y>=h or r.random()<.6): continue
                    if (x+i,y,z+j) not in BLK: block(x+i,y,z+j,'mc/oak_leaves')
    else:
        for y in range(2,h+2):
            k=h+1-y; R=0 if k==0 else [1,2,1,3,2][(k-1)%5] if k>1 else 1
            for i in range(-R,R+1):
                for j in range(-R,R+1):
                    if R and abs(i)==R and abs(j)==R: continue
                    if (x+i,y,z+j) not in BLK: block(x+i,y,z+j,'mc/spruce_leaves')
def post(x,y,z,con=''):
    P='mc/oak_planks'; part('fence',x,y,z,(6,0,6),(10,16,10),P)
    for d in con:
        a={'e':((10,6,7),(16,9,9)),'w':((0,6,7),(6,9,9)),'s':((7,6,10),(9,9,16)),'n':((7,6,0),(9,9,6))}[d]
        for dy in(0,6): part('rail',x,y,z,(a[0][0],a[0][1]+dy,a[0][2]),(a[1][0],a[1][1]+dy,a[1][2]),P)
def build():
    P,L='mc/oak_planks','mc/oak_log'
    for x in range(-4,5):
        for z in range(-3,4):
            edge=x in(-4,4) or z in(-3,3)
            if not edge: continue
            for y in range(4):
                if x==0 and z==3 and y<2: continue
                if y==1 and ((x in(-3,3) and z in(3,-3)) or (z==0 and x==4)): continue
                corner=x in(-4,4) and z in(-3,3)
                if corner: block(x,y,z,L,L+'_top')
                elif y==0: block(x,y,z,'mc/mossy_cobblestone' if r.random()<.25 else 'mc/cobblestone')
                elif y==3 and z in(-3,3): block(x,y,z,L,L+'_top','x')
                else: block(x,y,z,P)
    for x in(-4,4):
        for y in range(4,8):
            for z in range(-(6-y),7-y): block(x,y,z,P)
    for y in range(9): block(-5,y,-1,'mc/cobblestone' if y<6 else 'mc/stone_bricks')
    R='mc/spruce_planks'
    for x in range(-5,6):
        if x==-5: pass
        for k in range(5):
            y=3+k; zs=4-k
            for s in(1,-1):
                z=zs*s
                if (x,y,z) in BLK: continue
                if k==4 and s==-1: continue
                if k==4: part('ridge',x,y,z,(0,0,0),(16,8,16),R); SOL[(x,y,z)]=1; continue
                part('stair',x,y,z,(0,0,0),(16,8,16),R); part('stair_step',x,y,z,(0,8,0) if s==1 else (0,8,8),(16,16,8) if s==1 else (16,16,16),R,skip=('down',)); SOL[(x,y,z)]=1
    for x,z in((-3,3),(3,3),(-3,-3),(3,-3)): part('window',x,1,z,(0,0,7),(16,16,9),'mc/glass',skip=('up','down','east','west'));
    part('window',4,1,0,(7,0,0),(9,16,16),'mc/glass',skip=('up','down','north','south'))
    for y,n in((0,'oak_door_bottom'),(1,'oak_door_top')): part('door',0,y,3,(0,0,12),(16,16,15),'mc/'+n)
    cube('floor',(-48,0,-32),(64,.4,48),P,{'up':[0,0,16,16]}) if False else None
    for x in range(-9,10):
        if x==0: continue
        post(x,0,11,('' if x in(-9,-1) else '')+('e' if x not in(-1,9) else '')+('w' if x not in(-9,1) else '')+('n' if x==9 else ''))
    for z in range(-4,11):
        post(9,0,z,'s'+('n' if z>-4 else ''))
        part('wall_post',-9,0,z,(4,0,4),(12,16,12),'mc/mossy_cobblestone' if z%4==0 else 'mc/cobblestone') if z%3==0 else None
        part('wall',-9,0,z,(5,0,0),(11,14,16),'mc/mossy_cobblestone' if z%5==1 else 'mc/cobblestone')
    LF={d:[0,2,6,9] for d in('north','south','east','west')}; LF.update(up=[0,9,6,15],down=[0,9,6,15])
    part('lantern_glow',-5,1,11,(5,0,5),(11,7,11),'mc/lantern',LF); part('lantern_cap',-5,1,11,(6,7,6),(10,9,10),'mc/lantern',{**{d:[1,0,5,2] for d in('north','south','east','west')},'up':[1,10,5,14]}); LIGHTS.append((-5,1,11,15))
    cube('torch_glow',(7,32+3.5,64.5),(9,32+13.5,66.5),'mc/torch',{**{d:[7,6,9,16] for d in('north','south','east','west')},'up':[7,6,9,8]},rot=dict(axis='x',angle=22.5,origin=[8,32+3.5,64])); LIGHTS.append((0,2,4,14)); LIGHTS.append((0,2,0,14))
    tree(3,13,5); tree(-6,8,6); tree(7,6,5); tree(-13,4,5); tree(12,-1,6); tree(-8,-8,5); tree(5,-9,7,'spruce'); tree(-1,-10,9,'spruce'); tree(-4,16,5); tree(13,9,9,'spruce'); tree(-14,12,9,'spruce'); tree(9,16,6)
    for x,z in((-18,-3),(-17,-12),(-9,-16),(3,-17),(11,-13),(18,-7),(18,3),(18,13),(-19,8),(-11,18),(14,18),(-5,-19),(16,-18)): tree(x,z,9 if (x+z)%2 else 6,'spruce' if (x+z)%2 else 'oak')
    flush()
    n=44; g=Image.new('RGBA',(n*16,n*16)); a={k:Image.open(f'{V}/{k}.png').convert('RGBA') for k in('grass_block_top','dirt_path_top','coarse_dirt','dirt')}
    t=np.array(a['grass_block_top']).astype(float); t[...,:3]*=np.array((112,176,82))/255; a['grass_block_top']=Image.fromarray(t.astype('uint8'))
    for i in range(n):
        for j in range(n):
            x,z=i-22,j-22; k='grass_block_top'
            if x==0 and z>=4 or (x in(-1,1) and z==4) or (x==1 and z in(8,9,14)) or (x==-1 and z in(6,15,16)): k='dirt_path_top'
            elif (x,z) in((2,8),(-2,15),(4,4),(-3,5),(2,4)): k='coarse_dirt'
            g.paste(a[k],(i*16,j*16))
    im=np.array(g); TX['ground']=Image.fromarray(im); cube('ground',(-22*16,-16,-22*16),(22*16,0,22*16),'ground',{'up':[0,0,n*16,n*16]})
    used={(c[0],c[2]) for c in SOL if c[1]==0}
    for _ in range(150):
        x,z=r.randint(-16,16),r.randint(-14,19)
        if (x,z) in used or (abs(x)<=1 and z>3) or (-5<=x<=5 and -4<=z<=4) or z==11 or x in(-9,9): continue
        used.add((x,z)); h=13
        for ang in(45,-45): cube('prop_grass',(x*16+1,0,z*16+8),(x*16+15,h,z*16+8),'mc/short_grass',{'south':[1,3,15,16],'north':[1,3,15,16]},rot=dict(axis='y',angle=ang,origin=[x*16+8,0,z*16+8]))
LAY={}
def decal(n,face,x,y,z,rot=0,flip=False):
    """(x,y,z) = lower-left block of the marked face, seen from outside. z/x is the wall's outer plane."""
    k='markings/'+n; im=Image.open(f'{MK}/{n}.png'); TX[k]=im; w,h=im.size
    if rot in(90,270): w,h=h,w
    e=.06+.03*LAY.setdefault((G,face),0); LAY[(G,face)]+=1; X,Y,Z=x*16,y*16,z*16
    f,t={'south':((X,Y,Z+e),(X+w,Y+h,Z+e)),'north':((X,Y,Z-e),(X+w,Y+h,Z-e)),'east':((X+e,Y,Z),(X+e,Y+h,Z+w)),'west':((X-e,Y,Z),(X-e,Y+h,Z+w)),'up':((X,Y+e,Z),(X+w,Y+e,Z+h))}[face]
    uv=[im.width,0,0,im.height] if flip else [0,0,im.width,im.height]; cube(n.split('/')[-1],f,t,k,{face:uv+[k,rot]})
def place(m,x,y,z,q=0):
    """Prop at block cell, q quarter turns (0 faces south, 1 west, 2 north, 3 east)."""
    turn={'south':'west','west':'north','north':'east','east':'south','up':'up','down':'down'}
    for c in props.M[m].c:
        f,t,rt=list(c['f']),list(c['t']),c['rot'] and dict(c['rot']); fc=dict(c['faces']); ro=0
        for _ in range(q):
            f,t=[16-t[2],f[1],f[0]],[16-f[2],t[1],t[0]]; fc={turn[d]:v for d,v in fc.items()}; ro=(ro+90)%360
            if rt:
                o=rt['origin']; rt['origin']=[16-o[2],o[1],o[0]]
                if rt['axis']=='x': rt['axis']='z'
                elif rt['axis']=='z': rt['axis'],rt['angle']='x',-rt['angle']
        if ro:
            for d in('up','down'):
                if d in fc: fc[d]=list(fc[d][:4])+['props/'+c['tex'],ro if d=='up' else (360-ro)%360]
        o=(x*16,y*16,z*16); TX['props/'+c['tex']]=props.TEX[c['tex']]
        if rt: rt['origin']=[a+b for a,b in zip(rt['origin'],o)]
        cube('prop_'+c['name'],[a+b for a,b in zip(f,o)],[a+b for a,b in zip(t,o)],'props/'+c['tex'],fc,rt,G+'/'+m)
def scenarios():
    global G
    H,X1,X2,SC,XC,OV,SG,EX='01_handprints/','02_single_cross/','03_double_cross/','04_scratches/','05_circled_cross/','06_overlapping_crosses/','07_signatures/','10_extras/'
    G='S1_discovery'; decal(SC+'scratch_rake_wood','south',3,0,14,flip=True); decal(X1+'cross_single_quick_dried','west',3,0,13)
    G='S2_handprint'; decal(H+'handprint_press_fresh','south',1,1,4)
    G='S3_surveillance'; decal(EX+'face_press_dried','south',3,1,3+9/16); decal(EX+'boot_prints_dried','up',3,0,4); decal(EX+'night_tally_wood','south',4,1,4); decal(H+'handprint_edge_grip_dried','south',3,2,4,180); decal(X1+'cross_single_fingertip_weathered','south',1,1,4)
    G='S4_intimidation'; decal(SG+'crew_crows_fresh','south',1,1,4); decal(X2+'cross_double_barred_dried','south',0,1,3+15/16); place('boots_waiting',0,0,5,2); place('effigy',-3,0,7,0); place('stake_survivor',-2,0,12,0); place('hanging_keepsakes',-3,2,5,0)
    G='S5_attack'; decal(OV+'claim_three_crews_recent','south',1,1,4); decal(XC+'cross_circled_frenzied_fresh','south',-2,1,4); decal(EX+'headcount_dried','south',-3,0,4); decal(X1+'cross_single_heavy_fresh','south',0,0,3+15/16); decal(H+'handprint_brute_fresh','south',-4,1,4); decal(H+'handprint_finger_drag_fresh','south',3,2,4)
    decal(EX+'floor_plan_dried','up',-3,0,5); decal(EX+'boot_prints_fresh','up',1,0,5)
    place('stake_stacked',-2,0,9,0); place('stake_blindfold',2,0,9,0); place('stake_old',4,0,9,0); place('taken_door',5,0,6,0); place('pointer_cairn',-3,0,13,3)
def distance():
    global G
    G='D1'; decal('01_handprints/handprint_press_fresh','south',1,1,4)
    G='D2'; decal('02_single_cross/cross_single_heavy_fresh','south',1,1,4)
    G='D3'; decal('05_circled_cross/cross_circled_frenzied_fresh','south',1,1,4)
    G='D4'; place('stake_survivor',1,0,4,0)
def breaking():
    """A 2x2-block marking is four 16 px tiles, one per block. Breaking a block only takes its own tile."""
    global G
    n='05_circled_cross/cross_circled_frenzied_fresh'; k='markings/'+n; TX[k]=Image.open(f'{MK}/{n}.png')
    for G,gone in(('D5',()),('D6',((1,1),)),('D7',((1,1),))):
        for i in range(2):
            for j in range(2):
                if (i,j) not in gone: X,Y=(1+i)*16,(1+j)*16; cube('tile',(X,Y,64.06),(X+16,Y+16,64.06),k,{'south':[i*16,(1-j)*16,i*16+16,(1-j)*16+16]})
        if G=='D6':
            for nm,f,t,d in(('hole_w',(32,32,48),(32,48,64),'east'),('hole_e',(48,32,48),(48,48,64),'west'),('hole_d',(32,32,48),(48,32,64),'up'),('hole_u',(32,48,48),(48,48,64),'down')): cube(nm,f,t,'mc/oak_planks',{d:[0,0,16,16]})
ITEM=os.path.join(V,'..','item'); MOB=os.path.join(HERE,*['..']*4,'src','main','resources','assets','crossed_nomad','textures','entity')
def people():
    """The mod's own Crossed textures on the vanilla biped it renders with, facing south."""
    def limb(m,n,x,y,z,w,h,d,u,v,rot=None,k=''): m.box(n,(x,y,z),(x+w,y+h,z+d),k,faces=dict(west=(u,v+d),south=(u+d,v+d),east=(u+d+w,v+d),north=(u+2*d+w,v+d),up=(u+d,v),down=(u+d+w,v)),rot=rot)
    for k in('pack','hunter'):
        t='mob_'+k; props.TEX[t]=Image.open(f'{MOB}/{k}_crossed.png').convert('RGBA')
        for pose,(al,ar,ll,lr) in dict(paint=(-8,-100,0,0),run=(-85,-95,28,-28),rush=(-100,-75,-28,28)).items():
            m=props.Model(f'{k}_{pose}',k); R=lambda a,y:dict(axis='x',angle=a,origin=[8,y,8])
            limb(m,'head',4,24,4,8,8,8,0,0,k=t); limb(m,'body',4,12,6,8,12,4,16,16,k=t)
            limb(m,'arm_r',0,12,6,4,12,4,40,16,R(ar,22),t); limb(m,'arm_l',12,12,6,4,12,4,40,16,R(al,22),t); limb(m,'leg_r',4,0,6,4,12,4,0,16,R(lr,12),t); limb(m,'leg_l',8,0,6,4,12,4,0,16,R(ll,12),t)
def held(eye,tile=None,item=None):
    """Something in the player's right hand: a plank block still wearing its piece of the mark, or a flat item."""
    x,y,z=eye[0]*16+7.5,eye[1]*16-8.5,eye[2]*16-13; rot=dict(axis='y',angle=-28,origin=[x+3,y+3,z-3])
    if item:
        k='mc/item_'+item; TX[k]=Image.open(f'{ITEM}/{item}.png').convert('RGBA'); cube('prop_item',(x-2,y-2,z),(x+6,y+6,z),k,{'south':[0,0,16,16],'north':[16,0,0,16]},rot); return
    cube('prop_block',(x,y,z-6),(x+6,y+6,z),'mc/oak_planks',{d:[0,0,16,16] for d in DIRS},rot); k='markings/'+tile; TX[k]=Image.open(f'{MK}/{tile}.png'); cube('prop_piece',(x,y,z+.03),(x+6,y+6,z+.03),k,{'south':[0,0,16,16]},rot)
def hole(x,y,z,below='mc/oak_planks'):
    a,b,c=x*16,y*16,z*16
    for nm,f,t,d in(('hole_w',(a,b,c),(a,b+16,c+16),'east'),('hole_e',(a+16,b,c),(a+16,b+16,c+16),'west'),('hole_d',(a,b,c),(a+16,b,c+16),'up'),('hole_u',(a,b+16,c),(a+16,b+16,c+16),'down')): cube(nm,f,t,below if d=='up' else 'mc/oak_planks',{d:[0,0,16,16]})
CLOSE=[1.9,1.62,6.6]
def story():
    """playthrough_sim.py seed 8, staged."""
    global G
    people(); HP='01_handprints/handprint_press_fresh'; CR='02_single_cross/cross_single_quick_fresh'; hp=lambda:decal(HP,'south',1,1,4); cr=lambda:decal(CR,'south',2,1,4)
    G='P1'; hp(); cr(); place('pack_paint',2,0,4.45,2); place('pack_run',.2,0,6.3,3)
    G='P2'; hp(); cr()
    G='P3'; cr(); hole(1,1,3,'mc/cobblestone'); held(CLOSE,HP)
    G='P4'; cr(); held(CLOSE,item='water_bucket')
    PK=[(-1.4,7.2,'run'),(.3,9,'rush'),(1.9,6.6,'run'),(-2.6,9.2,'rush'),(3,8.8,'rush')]
    G='P5'; decal('03_double_cross/cross_double_barred_dried','south',0,1,3+15/16); [place('pack_'+p,x,0,z,2) for x,z,p in PK]
    G='P6'; [place('pack_'+p,x,0,z,2) for x,z,p in((-1.5,8,'run'),(.5,7.4,'rush'),(2,8.6,'run'),(.2,11.6,'rush'))]
    ring=lambda:(decal('05_circled_cross/cross_circled_frenzied_fresh','south',1,1,4),decal('03_double_cross/cross_double_barred_dried','south',0,1,3+15/16))
    G='P7'; ring(); place('stake_survivor',-2,0,7,0)
    G='P8'; ring(); TX['props/player_a']=props.TEX['player_a']; F=lambda u,v:[u,v,u+8,v+8]; X,Z=-1.5*16,7.6*16; q=dict(axis='y',angle=25,origin=[X,0,Z])
    cube('prop_drop_head',(X-3,1.5,Z-3),(X+3,7.5,Z+3),'props/player_a',dict(west=F(0,8),south=F(8,8),east=F(16,8),north=F(24,8),up=F(8,0),down=F(16,0)),q)
    for n,dx,dz in(('stick',-13,3),('stick',9,6),('string',15,-4)): k='mc/item_'+n; TX[k]=Image.open(f'{ITEM}/{n}.png').convert('RGBA'); cube('prop_drop',(X+dx-4,1.5,Z+dz),(X+dx+4,9.5,Z+dz),k,{'south':[0,0,16,16],'north':[16,0,0,16]})
    cube('prop_drop_stone',(X-9,1.5,Z-14),(X-5,5.5,Z-10),'mc/cobblestone',{d:[0,0,16,16] for d in DIRS})
    HU=[(-1.4,9.4,'run'),(0,7.2,'rush'),(1.5,8.8,'run'),(.3,11.6,'run'),(-3.2,8.2,'rush'),(3.4,10,'rush')]
    G='P9'; [place('hunter_'+p,x,0,z,2) for x,z,p in HU]
    G='P10'; ring(); [place('hunter_'+p,x,0,z,q) for x,z,p,q in((0,4.6,'paint',2),(-2.6,6.4,'run',1),(2.8,6.2,'run',3),(-1.2,8.4,'rush',2))]
def light():
    lo=(-23,-1,-23); sz=(47,15,47); S=np.zeros(sz,bool); LF=np.zeros(sz,bool)
    for (x,y,z),v in SOL.items():
        q=(x-lo[0],y-lo[1],z-lo[2])
        if all(0<=a<b for a,b in zip(q,sz)): (S if v==1 else LF)[q]=True
    S[:,0,:]=True
    def flood(L):
        for _ in range(16):
            M=L.copy()
            for ax in range(3):
                for s in(1,-1):
                    K=np.roll(L,s,ax)-1; ix=[slice(None)]*3; ix[ax]=0 if s==1 else -1; K[tuple(ix)]=0; M=np.maximum(M,K)
            M[S]=0; M[LF]=np.maximum(0,np.minimum(M[LF],np.maximum(L[LF],M[LF]-1)))
            if (M==L).all(): break
            L=M
        return L
    sky=np.zeros(sz); run=np.full((sz[0],sz[2]),15.)
    for y in range(sz[1]-1,-1,-1): run=np.where(S[:,y],0,np.where(LF[:,y],np.maximum(run-1,0),run)); sky[:,y]=run
    sky=flood(sky); blk=np.zeros(sz)
    for x,y,z,l in LIGHTS: blk[x-lo[0],y-lo[1],z-lo[2]]=l
    blk=flood(blk)
    def fill(L):                                                  # AO carries the darkening, so solids borrow neighbour light
        M=L.copy()
        for ax in range(3):
            for s in(1,-1): M=np.where(S,np.maximum(M,np.roll(L,s,ax)),M)
        return M
    out=np.stack([fill(sky)*17,fill(blk)*17,np.where(S,0,255),np.full(sz,255)],-1).astype('uint8')
    return dict(min=lo,size=sz,data=base64.b64encode(out.transpose(2,1,0,3).tobytes()).decode())
props.textures(); props.models(); build(); scenarios(); distance(); breaking(); story()
os.makedirs(f'{HERE}/specs',exist_ok=True)
json.dump(dict(cubes=C,tex={k:url(v) for k,v in TX.items()},light=light()),open(f'{HERE}/specs/scene.json','w'))
print(len(C),'cubes',len(TX),'textures')
