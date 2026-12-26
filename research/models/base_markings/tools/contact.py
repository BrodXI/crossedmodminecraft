import sys,glob
from PIL import Image
W,out,cols,sc,*fs=sys.argv[1:]; cols=int(cols); sc=float(sc)
ims=[Image.open(W+f).convert('RGB') for f in fs]; ims=[i.resize((int(i.width*sc),int(i.height*sc)),Image.LANCZOS) for i in ims]; w,h=ims[0].size
S=Image.new('RGB',(cols*(w+4),-(-len(ims)//cols)*(h+4)))
for k,i in enumerate(ims): S.paste(i,(k%cols*(w+4),k//cols*(h+4)))
S.save(W+out)
