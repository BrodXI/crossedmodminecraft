"""Numbered playthrough storyboard from the P1..P10 renders.  python story_sheet.py <render dir>"""
import os, sys, textwrap
from PIL import Image, ImageDraw, ImageFont
W=sys.argv[1]; O=os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','previews'); F=lambda s,b=True: ImageFont.truetype('C:/Windows/Fonts/'+('segoeuib' if b else 'segoeui')+'.ttf',s)
T=[('Day 3, night','A Pack finds the base and marks the wall while you are inside.'),('Day 4, morning','You find a handprint and a cross. The warning has started.'),('You break the block','The mark comes off with it. Place the block again and the mark is still on it.'),('Or you wash it','A water bucket cleans one block. It hides the mark; it does not call off the raid.'),('Day 5, night: raid','You stayed, so the Pack comes about two days after the first mark.'),('Day 9: no warning','A different Pack skips the marks and attacks. About 1 raid in 5.'),('Day 15: marked for death','You keep surviving, so Hunters take over. Third visit: ring and stake.'),('You break the stake','It drops the head, two sticks, string and cobblestone.'),('Day 15, night: raid','Hunters attack on the night after the last warning.'),('If you had left','They raid an empty house. Nobody follows you to the new base.')]
w,h,g=800,450,24; C=3; R=4; im=Image.new('RGB',(C*(w+g)+g,130+R*(h+130)),(23,24,28)); d=ImageDraw.Draw(im)
d.text((g,22),'One simulated playthrough',font=F(44),fill=(236,234,228)); d.text((g,82),'Timeline from playthrough_sim.py, seed 8. Staged in Blockbench, not captured in Minecraft',font=F(24,False),fill=(158,156,150))
for i,(a,b) in enumerate(T):
    x,y=g+i%C*(w+g),130+i//C*(h+130); im.paste(Image.open(f'{W}/P{i+1}.png').convert('RGB').resize((w,h),Image.LANCZOS),(x,y)); d.text((x,y+h+8),str(i+1),font=F(32),fill=(214,72,58)); d.text((x+48,y+h+10),a,font=F(28),fill=(236,234,228)); d.text((x,y+h+52),textwrap.shorten(b,120),font=F(21,False),fill=(190,188,182))
im.save(f'{O}/sheets/13_playthrough.png')
