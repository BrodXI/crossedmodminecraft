"""Original 1px-per-unit textures and cuboid specs for the physical props (Java block-model limits:
-16..32 box, one rotation axis per cube, 22.5 degree steps).  python props.py -> textures + specs/props.json"""
import json, os, random
from PIL import Image
HERE=os.path.dirname(os.path.abspath(__file__)); TX=os.path.join(HERE,'..','textures','props')
def rgb(h): return tuple(int(h[i:i+2],16) for i in(1,3,5))+(255,)
TEX={}
def noise(name,pal,w=16,h=16,seed=1,fn=None):
    """fn(x,y,r)->palette index; default soft mottling."""
    r=random.Random(seed); im=Image.new('RGBA',(w,h)); p=[rgb(c) for c in pal]
    for y in range(h):
        for x in range(w):
            k=fn(x,y,r) if fn else int(r.random()*len(p)); im.putpixel((x,y),p[max(0,min(len(p)-1,int(k)))])
    TEX[name]=im; return im
def art(im,ox,oy,rows,pal):
    for j,row in enumerate(rows):
        for i,c in enumerate(row):
            if c in pal: im.putpixel((ox+i,oy+j),rgb(pal[c]) if pal[c] else (0,0,0,0))
def textures():
    col=[random.Random(5).random() for _ in range(32)]
    bark=lambda x,y,r:(col[x%16]*2.6+r.random()*1.5)
    noise('stake_wood',['#33251a','#453323','#57412b','#6a5136','#7b6142'],16,32,2,bark)
    b=TEX['stake_wood'].copy(); r=random.Random(9)               # blood soaked down from the top
    for x in range(16):
        n=int(5+r.random()*13)
        for y in range(n): b.putpixel((x,y),rgb(['#3e070a','#620c0e','#851311'][min(2,int(r.random()*3))]))
    TEX['stake_wood_bloody']=b
    noise('stake_cut',['#a78350','#b8925a','#c9a56a','#d8b77e'],seed=3)
    noise('twine',['#6d5a3a','#85704a','#9d8759','#5a4a2f'],seed=4,fn=lambda x,y,r:((x+y)%3)+(r.random()<.2))
    noise('burlap',['#6f5a3c','#80694636'[:7],'#927a53','#a48b61'],32,32,5,lambda x,y,r:1+((x+y)%2)*.9+r.random()*1.2-(y%5==0)*.8)
    noise('leather',['#4a2c1b','#5d3822','#70452a','#835233'],32,32,6,lambda x,y,r:1+r.random()*1.7-(r.random()<.1))
    noise('leather_dark',['#2c1a11','#3a2317','#482c1d'],seed=7)
    noise('iron',['#6f7173','#8b8d8f','#a5a7a8','#c3c5c5'],32,32,8,lambda x,y,r:1+r.random()*1.5+((x+y)%11==0)-(r.random()<.08))
    noise('rust',['#5b3320','#74412a','#8c5636','#7d7a75'],seed=9)
    noise('stone',['#5b5d5c','#6d6f6d','#808280','#939592'],32,32,10,lambda x,y,r:1+r.random()*2-(r.random()<.15))
    noise('stone_moss',['#4a5b34','#5a6d3e','#6d6f6d','#808280'],32,32,11)
    noise('bone',['#a69d82','#bdb497','#d2caae','#e2dcc4'],seed=12,fn=lambda x,y,r:1+r.random()*2.2)
    noise('soil',['#4b3323','#5d402b','#6e4d34','#7f5a3d'],seed=13)
    noise('blood_pool',['#3e070a','#620c0e','#851311'],seed=14,fn=lambda x,y,r:r.random()*2.4)
    noise('gore',['#3e070a','#6d1413','#8f2a22','#b8a58c'],seed=15,fn=lambda x,y,r:3 if (x%8 in(3,4) and y%8 in(3,4)) else r.random()*2.9)
    noise('wax',['#cfc39a','#ddd2ad','#e9e0c2'],seed=16)
    noise('char',['#1b1816','#262220','#322d29'],seed=17)
    noise('cloth',['#35505a','#3f5e69','#4a6d79','#587d88'],32,32,18,lambda x,y,r:1+r.random()*1.6-(x%7==0)*.8)
    noise('hair_red',['#8a3f1c','#9d4b22','#b35c2c'],seed=36)
    heads()
    d=noise('taken_door',['#2f2013','#3f2c1a','#4f3821','#5e4429'],16,32,19,lambda x,y,r:1+col[(x)%16]*1.4+r.random()*.9)
    for y in range(32):
        for x in range(16):
            if x in(0,15) or y in(0,31,15,16): d.putpixel((x,y),rgb('#2a1c10'))
            if x in(1,) or y in(1,17): d.putpixel((x,y),rgb('#6b4e30'))
    for ox in(3,9):
        for y in range(4,12):
            for x in range(ox,ox+4): d.putpixel((x,y),(0,0,0,0) if ox==3 or y>7 else rgb('#1a1712'))
    for x,y in((13,18),(13,19),(12,18)): d.putpixel((x,y),rgb('#8b8d8f'))
    for y in range(8,15):
        for x in range(2,14):
            if d.getpixel((x,y))[3]==0 or y>=8: d.putpixel((x,y),rgb(['#3f2c1a','#4f3821','#5e4429'][(x*7+y)%3]))
    X=["......bb......","......bbb.....",".....bbb......","......bb......",".bb...bb..bbb.","bbbbbbbbbbbbb.","..bbbbbbbbb...","......bb......",".....bbb......",".....bb..b....",".....bb.......","......bb......",".....bbb......","......b.......","......b.......","......b......."]
    art(d,1,12,X,{'b':'#8f1712'}); r2=random.Random(3)
    for y in range(12,28):
        for x in range(1,15):
            if d.getpixel((x,y))==rgb('#8f1712') and r2.random()<.4: d.putpixel((x,y),rgb('#620c0e'))
    noise('crate_wood',['#3b2a19','#4c3722','#5c4530','#6b5238'],32,16,26,lambda x,y,r:0 if y%4==3 or x%11==0 else 1.2+r.random()*1.8)
    noise('lantern_iron',['#2c3036','#3a4048','#4a525c'],seed=27)
    st=Image.new('RGBA',(16,16)); q=random.Random(28)
    for y in range(16):
        for x in range(16):
            dd=((x-7.5)/7.4)**2+((y-7.5)/6.2)**2+.55*(q.random()-.5)+.25*((x*3+y*5)%7==0)
            if dd<.95: st.putpixel((x,y),rgb(['#3e070a','#620c0e','#851311'][int(q.random()*2.5)]))
    TEX['stain']=st
    for n,i in list(TEX.items()):                              # square sheets only: 1:2 images are read as animation strips
        if i.width!=i.height:
            q=Image.new('RGBA',(32,32)); [q.paste(i,(x,y)) for x in range(0,32,i.width) for y in range(0,32,i.height)]; TEX[n]=q
def heads():
    """64x64 player-skin layout (head region only), so any real skin can replace these.
    Wounds live on separate overlays worn like the vanilla hat layer."""
    P={'w':'#d9d6cc','k':'#1a0f0d'}
    def skin(name,sk,hair,seed,face,fringe,iris):
        r=random.Random(seed); im=Image.new('RGBA',(64,64)); S=[rgb(c) for c in sk]; H=[rgb(c) for c in hair]
        for y in range(8,16):
            for x in range(32):
                f,lx,ly=x//8,x%8,y-8                         # 0 right side, 1 face, 2 left side, 3 back
                hair_=ly<2 if f==1 else ly<fringe+(lx%3==1) if f==3 else (ly<fringe and (lx<5 if f==0 else lx>2)) or ly<2
                im.putpixel((x,y),(H if hair_ else S)[min(2,int(r.random()*2)+(ly>5 and r.random()<.6))])
        for y in range(8):
            for x in range(8,16): im.putpixel((x,y),H[int(r.random()*3)])
            for x in range(16,24): im.putpixel((x,y),TEX['gore'].getpixel((x-16,y)))
        art(im,8,8,face,{**P,'h':hair[0],'H':hair[2],'i':iris,'s':sk[2],'m':'#7a4038','b':hair[1]}); TEX[name]=im
    skin('player_a',['#c79f83','#ba9176','#a67d63'],['#3a2719','#46301f','#533b28'],31,["hhhhhhhh","hHhhhHhh","h......h","........",".wi..iw.","...ss...","..mmmm..","........"],5,'#3f6f86')
    skin('player_b',['#dcb79c','#d0a88c','#bd9378'],['#8a3f1c','#9d4b22','#b35c2c'],32,["hhhhhhhh","hhHhhhhh","hh.hh..h","h......h","hwi..iwh","h..ss..h","h..mm..h","H......H"],8,'#4c7a3f')
    skin('player_c',['#7a5037','#6d462f','#5c3a27'],['#17120f','#211a16','#2b231d'],33,["hhhhhhhh","hhhhhhhh","........",".bb..bb.",".wi..iw.","...ss...",".bbbbbb.",".bbmmbb."],3,'#2c1a10')
    skin('player_d',['#cda27a','#bf946c','#aa805a'],['#c0984a','#cfa858','#ddba6c'],34,["hHhhhhHh","hhhhHhhh","hh....hh","........",".wi..iw.","...ss...","..mmm...","........"],6,'#5a6f7a')
    B={'b':'#851311','B':'#620c0e','D':'#3e070a','k':'#1a0f0d','n':'#cfc6ac','N':'#a69d82','g':'#5a6d3e','G':'#46562f','d':'#3a110d','e':'#4e1912'}
    def over(name,right,face,left,back,top):
        im=Image.new('RGBA',(64,64)); [art(im,x,y,a,B) for x,y,a in((0,8,right),(8,8,face),(16,8,left),(24,8,back),(8,0,top))]; TEX[name]=im
    over('wound_fresh',["","","","","","b.......","bB..b..b","bbBbbbBb"],["...b....","...bb...","...b....",".bBbbbb.","...b....","...B..b.","..b..bB.","bBbbBbbb"],["","","",".......","","b......b","bb..b.bb","BbbbbBbb"],["","","","","","b...b...","bb.bb..b","bBbbbbBb"],["","","","",".......","...b....","...bb...","...b...."])
    over('wound_dried',["","","","","","","d..e....","deedded."],["...d....","...e....","...d....","..eddde.",".kk.....",".dk.....",".d..d...","dedd.ded"],["","","","","","","....e..d",".deddeed"],["","","","","","","e...d..d","dde.dded"],["","","","","","","...e....","...d...."])
    over('wound_old',["..g.....",".gG.....","..g.....","......N.",".....nN.",".g...N..","GG......","dGg..d.d"],["......g.",".....gG.","..d.....",".kk..kk.",".kk..kk.","...kk...",".nNnNnN.",".kNkNkN."],["g.......","gG......","","..n.....",".nN.....","......g.",".....gG.","d..d.gGd"],["...g....","..gGg...","","",".....g..",".g..gG..","gGg.....","dGg.d..d"],["..gG....",".gGgG...","..gg....","",".....g..","....gGg.",".....g..",""])
    # blindfold: torn burlap wound twice round the eyes
    c=['#6f5a3c','#806946','#927a53']; q=random.Random(35); im=TEX['wound_dried'].copy()
    for x in range(32):
        for y in(11,12,13):
            if y==13 and x%7 in(2,3): continue
            im.putpixel((x,y),rgb(c[(x+y)%2+(q.random()<.3)]))
    for x,y in((10,12),(10,13),(13,12),(13,13),(13,14),(14,12),(10,14)): im.putpixel((x,y),rgb('#620c0e'))
    TEX['blindfold']=im
    r=random.Random(25); k=TEX['iron'].copy(); art(k,0,0,[".........","....bb...","....bb...",".bbbbbbb.","b...bb...","....b....","....bb...","....b...."],P); TEX['bucket_marked']=k
    t=TEX['leather'].copy(); art(t,8,8,["........","..k.....",".kk.b...","..kbb...","..bbbB..","..bBBb..","...bb...","...b.b..","...b....","........",".....b.."],P); TEX['tunic']=t

M={}
class Model:
    def __init__(s,id,title): s.c=[]; s.id=id; s.title=title; M[id]=s
    def box(s,name,f,t,tex,off=(0,0),faces=None,rot=None,skip=()):
        """faces: {dir:(u,v[,w,h])} overrides px offsets; every face is 1 texel per unit."""
        w,h=TEX[tex].size; dx,dy,dz=(t[i]-f[i] for i in range(3)); fc={}
        for d,(a,b) in dict(north=(dx,dy),south=(dx,dy),east=(dz,dy),west=(dz,dy),up=(dx,dz),down=(dx,dz)).items():
            if d in skip or a==0 or b==0: continue
            q=(faces or {}).get(d,off); a=max(1,a) if q!=0 else a; b=max(1,b)
            u=q[0]%w; v=q[1]%h; u=min(u,w-a); v=min(v,h-b); fc[d]=[u,v,u+a,v+b]
        s.c.append(dict(name=name,f=list(f),t=list(t),tex=tex,faces=fc,rot=rot)); return s
    def head(s,name,x,y,z,skin,over,rot=None):
        """Player head facing south with a wound overlay 0.25 out, like the vanilla hat layer."""
        F=dict(west=(0,8),south=(8,8),east=(16,8),north=(24,8),up=(8,0),down=(16,0))
        s.box(name,(x,y,z),(x+8,y+8,z+8),skin,faces=F,rot=rot); e=.25
        s.box(name+'_overlay',(x-e,y-e,z-e),(x+8+e,y+8+e,z+8+e),over,faces=F,rot=rot,skip=('down',))
        for d,(u,v) in F.items():
            if d!='down': s.c[-1]['faces'][d]=[u,v,u+8,v+8]
        return s
def models():
    B=lambda i,t:Model(i,t)
    # --- 8 severed heads. Poles are two offset lengths lashed together: found wood, not carpentry.
    m=B('stake_survivor','Fresh kill'); m.box('mound',(5,0,5),(11,1,11),'soil').box('wedge_stone',(9.5,-1,8.4),(12.5,2,11.4),'stone',(4,4)).box('pole_low',(7,-1,7),(9,11.2,9),'stake_wood',(2,12)).box('pole_high',(7.5,8.6,6.5),(9.5,20,8.5),'stake_wood_bloody',(0,3)).box('lashing',(6.5,9,6.2),(10,11,9.2),'twine')
    R=dict(axis='z',angle=-22.5,origin=[8.5,19,7.5]); m.head('head',4.5,18,3.5,'player_a','wound_fresh',rot=R).box('tip',(8,26,7),(9,28,8),'stake_wood_bloody',(5,0)).box('neck_shreds',(6,16.5,5),(11,17.9,10),'gore',rot=R).box('hang_flesh',(10.3,14,8),(11.3,17,9),'gore',(3,2),rot=R)
    m=B('stake_leaning','Leaning'); L=dict(axis='x',angle=-22.5,origin=[8,0,8])
    m.box('mound',(4,0,4),(12,1,11),'soil').box('mound_top',(6,1,5),(11,2,9),'soil',(3,5)).box('pole',(7,-1,7),(9,17,9),'stake_wood',(6,8),rot=L).box('splint',(9,3,7.5),(10,12,8.5),'stake_wood',(1,2),rot=L).box('lashing_a',(6.5,4,6.5),(10.4,5,9.4),'twine',rot=L).box('lashing_b',(6.6,9,6.6),(10.3,11,9.3),'twine',(0,3),rot=L)
    m.head('head',4,16,4,'player_b','wound_dried',rot=L).box('neck_shreds',(5.6,14.6,5.6),(10.4,15.9,10.4),'gore',rot=L).box('hair_hang',(4.2,13,3.9),(7.2,15.7,4.9),'hair_red',rot=L).box('hair_hang_b',(8.4,12,3.9),(11.4,15.7,4.9),'hair_red',(3,3),rot=L)
    m=B('stake_old','Old warning'); m.box('stone_a',(4,0,6),(8,3,10),'stone_moss').box('stone_b',(8,0,6.7),(12,2,12),'stone',(6,2)).box('stone_c',(7,0,3),(10,2,6),'stone_moss',(9,5)).box('pole',(7,-1,7),(9,14,9),'stake_wood',(9,6)).box('lashing',(6.5,11,6.5),(9.5,12.6,9.5),'twine')
    m.head('head',4,14,4,'player_c','wound_old',rot=dict(axis='y',angle=-22.5,origin=[8,14,8])).box('neck_dry',(6.2,13,6.2),(9.8,13.9,9.8),'bone')
    m=B('stake_blindfold','Blindfolded'); m.box('pole_low',(7,-1,7),(9,15,9),'stake_wood',(4,4)).box('pole_high',(6.5,11.4,7.5),(8.5,18,9.5),'stake_wood_bloody',(4,0)).box('brace',(9,-1,7.5),(10,11,8.5),'stake_wood',(12,3),rot=dict(axis='z',angle=22.5,origin=[9.5,11,8])).box('lashing',(6,12,6.6),(9.6,14,10),'twine')
    m.head('head',3.5,17,4.5,'player_d','blindfold').box('neck_shreds',(5,15.6,6),(10,16.9,11),'gore').box('knot',(6.5,19.4,3.2),(9,21.8,4.5),'burlap',(3,14)).box('knot_tail',(6.8,15.4,3.4),(7.8,19.4,4.2),'burlap',(9,3)).box('knot_tail_b',(8,16.8,3.3),(8.9,19.4,4.1),'burlap',(12,3))
    m=B('stake_stacked','Two who travelled together'); m.box('mound',(4,0,5),(12,1,12),'soil').box('pole',(7,-1,7),(9,30,9),'stake_wood_bloody',(7,0)).box('tip',(7.5,30,7.5),(8.5,32,8.5),'stake_cut')
    m.head('head_lower',4,9,4,'player_b','wound_dried').head('head_upper',4.5,20,3.5,'player_a','wound_fresh',rot=dict(axis='y',angle=22.5,origin=[8,20,8])).box('neck',(6,17.4,6),(10,19.7,10),'gore').box('neck_low',(6,7.5,6),(10,8.9,10),'gore')
    m.box('crossbar',(1,5,8.5),(15,6.5,10),'stake_wood',(1,9)).box('lashing',(6,4.6,6.4),(10,7,10.4),'twine')
    # --- 9 abandoned belongings
    m=B('boots_waiting','Boots at the door'); m.box('stain',(0,.1,0),(16,.1,16),'stain',skip=('down',))
    for n,x,z in(('l',3,4),('r',9,5)):
        m.box(f'foot_{n}',(x,.2,z),(x+4,3.2,z+7),'leather',(4,3)).box(f'shaft_{n}',(x,3.2,z),(x+4,8.2,z+4),'leather',(12,2),faces={'up':(20,20)}).box(f'sole_{n}',(x-.3,.02,z-.3),(x+4.3,1.2,z+7.3),'leather_dark').box(f'ankle_{n}',(x+.6,8,z+.6),(x+3.4,9,z+3.4),'gore')
    m=B('effigy','Your clothes, standing up'); m.box('mound',(5,0,5),(11,1,11),'soil').box('pole',(7,-1,7),(9,24,9),'stake_wood',(3,7)).box('arm',(-3,18,7.5),(19,19.5,8.5),'stake_wood',(0,5),faces={'north':(0,5),'south':(0,9)})
    T=dict(axis='z',angle=22.5,origin=[8,20,8]);
    m.box('tunic',(4,9,6),(12,20,10),'tunic',(8,8),faces={'north':(20,18)}).box('sleeve_l',(-1,12,6.5),(4,20,9.5),'tunic',(20,2)).box('sleeve_r',(12,15,6.5),(17,20,9.5),'tunic',(0,20)).box('torn_a',(4,6,6.2),(7,9,9.8),'tunic',(2,22)).box('torn_b',(9,7,6.2),(12,9,9.8),'tunic',(22,14)).box('neck_rag',(6,20,6),(10,22,10),'cloth',(4,4))
    m.box('bucket',(4,21,4),(12,29,12),'bucket_marked',faces={'south':(0,0),'north':(16,3),'east':(12,14),'west':(20,14),'up':(14,20),'down':(2,20)},rot=T).box('handle',(3.4,21,7.5),(4,25,8.5),'rust',rot=T).box('glove_r',(17,12.5,6.8),(18.6,18.5,9.2),'leather_dark').box('glove_drip',(17.4,9.5,7.6),(18.2,12.5,8.4),'blood_pool')
    m=B('hanging_keepsakes','Keepsakes on twine'); m.box('branch',(-2,14,7),(18,16,9),'stake_wood',(0,3)).box('knot_a',(1.4,13.6,6.6),(3,16.4,9.4),'twine').box('knot_b',(7.4,13.6,6.6),(9,16.4,9.4),'twine').box('knot_c',(13.4,13.6,6.6),(15,16.4,9.4),'twine')
    for x,y in((2,5),(8,0),(14,6)): m.box(f'cord_{x}',(x-.2,y,7.6),(x+.6,14,8.4),'twine')
    m.box('boot_shaft',(.4,0,6.4),(3.4,5,9.4),'leather',(6,4)).box('boot_foot',(.4,-3,6.4),(3.4,0,12.4),'leather',(14,8)).box('lantern_cap',(6.7,-1,6.5),(9.7,0,9.5),'rust').box('lantern_body',(5.7,-7,5.5),(10.7,-1,10.5),'lantern_iron',(5,6)).box('lantern_dead',(6.7,-6,5.2),(9.7,-2,10.8),'char').box('lantern_dead_side',(5.4,-5.7,6.5),(11,-2.3,9.5),'char',(4,4))
    m.box('toy_body',(12.2,3,7),(16.2,6,9),'stake_cut').box('toy_head',(15.8,5,7.2),(17.8,7.4,8.8),'stake_cut',(5,5)).box('toy_leg_a',(12.4,1,7.2),(13.2,3,8.8),'stake_cut',(2,9)).box('toy_leg_b',(15.2,1,7.2),(16,3,8.8),'stake_cut',(7,9)).box('toy_mark',(13.2,3.6,9),(15.2,5.2,9.2),'blood_pool')
    m=B('place_setting','A place laid for you'); m.box('crate',(2,0,3),(14,7,13),'crate_wood').box('crate_lid',(1.5,7,2.5),(14.5,8,13.5),'stake_wood',(1,3)).box('plate',(5,8,6),(11,8.6,12),'iron',(3,3)).box('serving',(6.4,8.6,7.6),(9.6,10.2,10.4),'gore').box('serving_b',(7.6,10,8),(9,11,9.6),'gore',(2,2)).box('fork',(3.2,8,6.6),(4,8.5,11.6),'iron',(9,9)).box('knife',(12,8,6.4),(12.8,8.5,11.8),'rust').box('candle',(2.6,8,3.6),(4.2,11,5.2),'wax').box('wick',(3.2,11,4.2),(3.7,12,4.7),'char').box('cup',(11,8,3.6),(13.4,10.8,6),'leather',(3,3)).box('cup_fill',(11.4,10.8,4),(13,10.9,5.6),'blood_pool').box('stool',(5,3.5,15),(11,5,20),'stake_cut').box('stool_leg_a',(5.6,0,15.6),(7,3.5,19.4),'stake_wood').box('stool_leg_b',(9,0,15.6),(10.4,3.5,19.4),'stake_wood',(6,3))
    m=B('taken_door','Somebody else\'s door'); K=dict(axis='x',angle=-22.5,origin=[8,0,10]); m.box('door',(0,0,9),(16,32,12),'taken_door',faces={'south':(0,0),'north':(0,0),'east':(2,0),'west':(2,0),'up':(0,0),'down':(0,0)},rot=K)
    m.box('prop_post',(12,-1,-1),(14,24,1),'stake_wood',(3,2)).box('hinge_a',(-.6,25,11),(1,27,12.6),'rust',rot=K).box('hinge_b',(-.6,4,11),(1,6,12.6),'rust',(4,4),rot=K).box('rubble',(2,0,12),(6,2,15),'stone',(3,8)).box('rubble_b',(10,0,12.5),(13,1.5,15),'stone',(12,3))
    # --- 10 extra
    m=B('pointer_cairn','Pointer cairn'); m.box('base_a',(2,0,3),(9,4,11),'stone',(0,2)).box('base_b',(9,0,5),(14,3,13),'stone_moss',(5,1)).box('base_c',(4,0,11),(9,3,14),'stone',(14,7)).box('mid',(4,4,4.6),(11,7,11),'stone',(9,14),rot=dict(axis='y',angle=22.5,origin=[7.5,4,8])).box('top',(5,7,5.6),(10,9.5,10),'stone_moss',(12,12))
    m.box('forearm',(3,9.5,7),(17,11,8.5),'bone',(0,3)).box('hand',(17,9.3,6.4),(20,11.2,9.2),'bone',(4,9)).box('finger',(20,10,7.3),(24,11,8.3),'bone',(6,2)).box('curl_a',(18.6,8,6.4),(19.6,9.3,7.4),'bone').box('curl_b',(18.4,8.2,8.2),(19.4,9.3,9.2),'bone',(5,5)).box('elbow',(1.4,9.2,6.6),(3.4,11.4,9),'bone',(9,5)).box('cap_stone',(5.6,11,6),(9.6,13,9.8),'stone',(20,5)).box('smear',(5.1,9.4,5.7),(9.9,9.7,9.9),'blood_pool')
def main():
    os.makedirs(TX,exist_ok=True); os.makedirs(os.path.join(HERE,'specs'),exist_ok=True); textures(); models()
    for n,i in TEX.items(): i.save(os.path.join(TX,n+'.png'))
    for m in M.values():
        for c in m.c:
            assert all(-16<=v<=32 for v in c['f']+c['t']),(m.id,c['name'])
    import base64
    url=lambda n:'data:image/png;base64,'+base64.b64encode(open(os.path.join(TX,n+'.png'),'rb').read()).decode()
    json.dump(dict(models={k:dict(title=v.title,cubes=v.c) for k,v in M.items()},tex={n:url(n) for n in TEX}),open(os.path.join(HERE,'specs','props.json'),'w'))
    print(len(TEX),'textures',{k:len(v.c) for k,v in M.items()})
if __name__=='__main__': main()
