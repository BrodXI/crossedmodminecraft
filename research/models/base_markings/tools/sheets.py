"""Composes the Blockbench renders into numbered sheets. python sheets.py <render dir>"""
import json, os, shutil, sys
from PIL import Image, ImageDraw, ImageEnhance, ImageFont
W=sys.argv[1]; HERE=os.path.dirname(os.path.abspath(__file__)); P=os.path.join(HERE,'..','previews')
F=lambda s,b=True: ImageFont.truetype('C:/Windows/Fonts/'+('segoeuib' if b else 'segoeui')+'.ttf',s)
BG,FG,DIM,RED=(23,24,28),(236,234,228),(158,156,150),(214,72,58)
rows=json.load(open(f'{HERE}/specs/catalog.json'))['rows']; cats=[]
for r in rows:
    if r['cat'] not in cats: cats.append(r['cat'])
NOTE={'handprint_press':'Press','handprint_partial':'Partial','handprint_slide_down':'Slide down','handprint_finger_drag':'Finger drag','handprint_edge_grip':'Edge grip','handprint_brute':'Brute hand',
'cross_single_quick':'Quick slash','cross_single_heavy':'Heavy, dripping','cross_single_interrupted':'Interrupted','cross_single_fingertip':'Fingertip dabs','cross_double_side':'Side by side','cross_double_stacked':'Stacked','cross_double_barred':'Double-barred','cross_double_large_small':'Large and small',
'scratch_rake':'Claw rake','scratch_arrow':'Broken arrow','scratch_distance':'Arrow + distance','scratch_over':'Go up / over','scratch_here':'Here','cross_circled_open':'Open ring','cross_circled_frenzied':'Frenzied ring','cross_circled_small':'Small ring','cross_circled_fingertips':'Fingertip ring',
'claim_two_crews':'Two crews','claim_three_crews':'Three crews','claim_struck_out':'Rival struck out','claim_overlap_row':'Linked row','crew_hounds':'Hounds','crew_crows':'Crows','crew_watchers':'Watchers','crew_serpents':'Serpents','crew_butchers':'Butchers','crew_knives':'Knives','crew_fangs':'Fangs','crew_reapers':'Reapers',
'headcount':'Headcount','face_press':'Face on glass','floor_plan':'Floor plan','boot_prints':'Boot prints','night_tally':'Nights watched'}
MAT={'oak_planks':'planks','oak_log':'log','cobblestone':'cobble','stone_bricks':'bricks'}
def head(w,h,t,sub=''):
    im=Image.new('RGB',(w,h),BG); d=ImageDraw.Draw(im); d.text((36,24),t,font=F(40),fill=FG); d.text((38,78),sub,font=F(22,False),fill=DIM); return im,d
thumbs=[]
for i,c in enumerate(cats):
    q=[r for r in rows if r['cat']==c]; src=ImageEnhance.Brightness(Image.open(f'{W}/cat_{i}.png').convert('RGB')).enhance(1.25)
    im,d=head(1840,130+40+len(q)*250+20,c,'Rendered in Blockbench, 16 px per block, on the materials they would be left on')
    same=all(r['cols']==q[0]['cols'] for r in q)
    for k,r in enumerate(q):
        y=170+k*250; im.paste(src.crop((0,k*250,1500,k*250+250)),(320,y)); d.text((36,y+70),r['id'],font=F(44),fill=RED); d.text((36,y+126),NOTE[r['name']],font=F(27),fill=FG)
        if same and k==0 or not same:
            for x,(s,m) in enumerate(r['cols']): d.text((330+x*250,132 if same else y+4),f"{s.replace('_',' ').replace('wood weathered','old wood').replace('stone weathered','old stone')} / {MAT[m]}",font=F(17 if not same else 20,False),fill=DIM if same else (255,255,255),stroke_width=0 if same else 3,stroke_fill=(0,0,0))
        row=src.crop((0,k*250,750,k*250+250)).resize((2250,750),0); row.save(f"{P}/closeups/{r['id']}_{r['name']}.png")
        thumbs.append((r['id'],NOTE[r['name']],src.crop((5,k*250+5,245,k*250+245))))
    im.save(f"{P}/sheets/{['01_handprints_all','02_cross_markings','03_cross_markings','04_scratch_markings','05_cross_markings','06_claim_markings','07_crew_markings','10_night_markings'][i]}.png")
PR=[('8','Player heads on improvised stakes',[('stake_survivor','Fresh kill'),('stake_leaning','Leaning'),('stake_old','Old warning'),('stake_blindfold','Blindfolded'),('stake_stacked','Stacked pair')]),
    ('9','Displays built from abandoned belongings',[('boots_waiting','Boots at the door'),('effigy','Effigy'),('hanging_keepsakes','Hanging keepsakes'),('place_setting','A place laid for you'),('taken_door',"Somebody else's door")]),('10b','Original 3D marker',[('pointer_cairn','Pointer cairn')])]
for num,t,ms in PR:
    im,d=head(20+len(ms)*400+16,1130 if len(ms)>1 else 1130,t,'Front and back' if len(ms)<2 else 'Front view above, back view below; every texel is 1/16 block')
    for k,(m,n) in enumerate(ms):
        a,b=(Image.open(f'{W}/p_{m}_{v}.png').convert('RGB') for v in 'ab'); x=20+k*400; idn='10.6' if num=='10b' else f'{num}.{k+1}'
        for j,v in enumerate((a,b)): im.paste(v.resize((390,433),Image.LANCZOS),(x,130+j*440))
        d.text((x+4,1020),idn,font=F(40),fill=RED); d.text((x+4,1070),n,font=F(25),fill=FG); thumbs.append((idn,n,a.crop((0,50,900,950)).resize((240,240),Image.LANCZOS)))
        c=Image.new('RGB',(1810,1000),BG); c.paste(a,(0,0)); c.paste(b,(910,0)); c.save(f'{P}/closeups/{idn}_{m}.png')
    im.save(f"{P}/sheets/{'10_pointer_cairn' if num=='10b' else num.zfill(2)+('_head_stakes' if num=='8' else '_belongings')}.png")
thumbs.sort(key=lambda t:[int(v) for v in t[0].split('.')])
n=13; im,d=head(40+n*256,130+-(-len(thumbs)//n)*320,'Crossed base markings: all prototypes',f'{len(thumbs)} designs. Flat markings shown in their first state only')
for k,(i,nm,t) in enumerate(thumbs):
    x,y=28+k%n*256,130+k//n*320; im.paste(t,(x,y)); d.text((x+2,y+244),i,font=F(24),fill=RED); d.text((x+2+d.textlength(i+'  ',font=F(24)),y+247),nm,font=F(19,False),fill=FG)
im.save(f'{P}/sheets/00_overview.png')
D=[('D1','1.1 Handprint','subtle'),('D2','2.2 Heavy cross','clear'),('D3','5.2 Frenzied ring','loud'),('D4','8.1 Head stake','intimidating')]
im,d=head(2010,130+44+4*290,'Readability at gameplay distance','Centre crop of a first-person view, eye height, FOV 70. Left: day. Right: night beside one torch')
for c in range(6): d.text((250+c*292,134),f"{(4,9,15)[c%3]} blocks, {'day' if c<3 else 'night'}",font=F(20,False),fill=DIM)
for k,(g,n,l) in enumerate(D):
    y=174+k*290; d.text((24,y+90),n,font=F(23),fill=FG); d.text((24,y+124),l,font=F(20,False),fill=RED)
    for c in range(6): 
        v=Image.open(f"{W}/{g}_{(4,9,15)[c%3]}{'n' if c>2 else ''}.png").convert('RGB'); im.paste(v.crop((338,128,622,412)),(248+c*292,y))
im.save(f'{P}/sheets/11_distance_test.png')
im,d=head(2010,680,'What happens when the player breaks a marked block','A large marking is one 16 px tile per block, so damage stays local')
for c,(g,t) in enumerate((('D5','Marked'),('D6','Player breaks one block'),('D7','Block replaced: clean gap remains'))):
    im.paste(Image.open(f'{W}/{g}.png').convert('RGB').resize((640,498),Image.LANCZOS),(24+c*660,130)); d.text((28+c*660,636),t,font=F(24),fill=FG)
im.save(f'{P}/sheets/12_block_breaking.png')
for a,b in dict(base_day='00_cabin_unmarked',s1_day='01_discovery_day',s1_night='01_discovery_night',s1_close='01_discovery_close',s2_day='02_handprint_day',s2_night='02_handprint_night',s3_day='03_surveillance_day',s3_night='03_surveillance_night',s4_day='04_intimidation_day',s4_night='04_intimidation_night',s4_near='04_intimidation_near_day',s5_day='05_attack_day',s5_night='05_attack_night',s5_near='05_attack_near_night').items(): shutil.copy(f'{W}/{a}.png',f'{P}/scenes/{b}.png')
print(len(thumbs),sorted(os.listdir(f'{P}/sheets')))
