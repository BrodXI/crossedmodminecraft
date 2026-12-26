"""Numbered wall of every flat marking -> specs/catalog.json, plus contrast report. python catalog.py <vanilla block textures>"""
import base64, io, json, os, sys
import numpy as np
from PIL import Image
HERE=os.path.dirname(os.path.abspath(__file__)); V=sys.argv[1]; MK=os.path.join(HERE,'..','textures','markings')
CATS=[('1','01_handprints','Bloody handprints',['handprint_press','handprint_partial','handprint_slide_down','handprint_finger_drag','handprint_edge_grip','handprint_brute']),
('2','02_single_cross','Single crosses: suspected survivor activity',['cross_single_quick','cross_single_heavy','cross_single_interrupted','cross_single_fingertip']),
('3','03_double_cross','Double crosses: confirmed settlement',['cross_double_side','cross_double_stacked','cross_double_barred','cross_double_large_small']),
('4','04_scratches','Directional scratches',['scratch_rake','scratch_arrow','scratch_distance','scratch_over','scratch_here']),
('5','05_circled_cross','Circled crosses: high-value target',['cross_circled_open','cross_circled_frenzied','cross_circled_small','cross_circled_fingertips']),
('6','06_overlapping_crosses','Overlapping crosses: claimed by crews',['claim_two_crews','claim_three_crews','claim_struck_out','claim_overlap_row']),
('7','07_signatures','Crew signatures',['crew_hounds','crew_crows','crew_watchers','crew_serpents','crew_butchers','crew_knives','crew_fangs','crew_reapers']),
('10','10_extras','Original markings',['headcount','face_press','floor_plan','boot_prints','night_tally'])]
def cols(n):
    if n.startswith(('scratch','night')): return [('wood','oak_log'),('wood_weathered','oak_log'),('wood','oak_planks'),('stone','cobblestone'),('stone_weathered','cobblestone'),('stone','stone_bricks')]
    if n.startswith('claim'): return [('recent','oak_planks'),('old','oak_planks'),('recent','oak_log'),('old','oak_log'),('recent','cobblestone'),('old','cobblestone')]
    return [('fresh','oak_planks'),('dried','oak_planks'),('weathered','oak_planks'),('fresh','oak_log'),('dried','cobblestone'),('weathered','cobblestone')]
def url(im): b=io.BytesIO(); im.save(b,'PNG'); return 'data:image/png;base64,'+base64.b64encode(b.getvalue()).decode()
bg={}
for n in('oak_planks','oak_log','cobblestone','stone_bricks'):
    t=Image.open(f'{V}/{n}.png').convert('RGBA'); w=Image.new('RGBA',(48,48)); [w.paste(t,(x-8,y-8)) for x in range(0,64,16) for y in range(0,64,16)]; bg[n]=w
def lum(a): return a[...,0]*.299+a[...,1]*.587+a[...,2]*.114
C=[]; TX={'wall/'+k:url(v) for k,v in bg.items()}; rows=[]; rep=[]; y=0
for num,d,title,ns in CATS:
    for k,n in enumerate(ns):
        for c,(st,mat) in enumerate(cols(n)):
            f=f'{n}_{st}'; im=Image.open(f'{MK}/{d}/{f}.png'); key=f'markings/{d}/{f}'; TX[key]=url(im); w,h=im.size; X,Y=c*50,-y*50; g=f'{num}_{d[3:]}/{num}.{k+1}_{n}'
            C.append(dict(name=f'wall_{mat}',f=[X,Y,-2],t=[X+48,Y+48,0],tex='wall/'+mat,faces={'south':[0,0,48,48]},rot=None,g=g))
            ox,oy=X+(48-w)//2,Y+(48-h)//2; C.append(dict(name=f,f=[ox,oy,.1],t=[ox+w,oy+h,.1],tex=key,faces={'south':[0,0,w,h]},rot=None,g=g))
            b=np.array(bg[mat].crop(((48-w)//2,(48-h)//2,(48-w)//2+w,(48-h)//2+h))).astype(float); a=np.array(im).astype(float); m=a[...,3]>0
            dl=np.abs(lum(a)[m]-lum(b)[m]).mean(); ch=np.linalg.norm(a[m][:,:3].mean(0)-b[m][:,:3].mean(0)); rep.append((round(ch),round(dl),f,mat,int(m.sum())))
        rows.append(dict(id=f'{num}.{k+1}',name=n,cat=title,row=y,cols=cols(n))); y+=1
json.dump(dict(cubes=C,tex=TX,rows=rows),open(f'{HERE}/specs/catalog.json','w')); rep.sort()
print(len(rows),'designs'); print('weakest contrast:'); [print(*r) for r in rep[:14]]
