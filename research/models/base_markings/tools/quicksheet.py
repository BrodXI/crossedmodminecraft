import sys,glob,os
from PIL import Image
T=sys.argv[1]+'/vanilla/assets/minecraft/textures/block/'; O=sys.argv[1]+'/work/'
R=os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','textures','markings')
bg=[Image.open(T+n+'.png').convert('RGBA').crop((0,0,16,16)) for n in('oak_planks','oak_log','cobblestone')]
def sheet(fs,name,z=5,cols=9):
    c=34*z; W=Image.new('RGB',(cols*c,-(-len(fs)//cols)*c),(20,20,24))
    for k,f in enumerate(fs):
        i=Image.open(f); b=Image.new('RGBA',(32,32)); t=bg[k//3%3 if 'scratch' in f or 'tally' in f else k//9%3]
        t=bg[1] if '_wood' in f else bg[2] if '_stone' in f else t
        for x in(0,16):
            for y in(0,16): b.paste(t,(x,y))
        b.paste(i,((32-i.width)//2,(32-i.height)//2),i); W.paste(b.resize((32*z,32*z),0).convert('RGB'),(k%cols*c,k//cols*c))
    W.save(O+name)
g=lambda *d:[f for x in d for f in sorted(glob.glob(f'{R}/{x}*/*.png'))]
sheet(g('01','02','03'),'q1.png'); sheet(g('05','07'),'q2.png'); sheet(g('04','06','10'),'q3.png')
