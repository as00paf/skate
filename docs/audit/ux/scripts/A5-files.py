# QA-51 A5: makes the test files (good and broken) in src/; run it from a folder that has src/
import math,struct,wave,json,os,random
from PIL import Image,ImageDraw
o='src/'
def w(n,b): open(o+n,'wb').write(b)
# an L-shaped, clearly non-cube model with a material and texture
def box(x0,y0,z0,x1,y1,z1):
    return [((x0,y0,z1),(x1,y0,z1),(x1,y1,z1),(x0,y1,z1),(0,0,1)),((x1,y0,z0),(x0,y0,z0),(x0,y1,z0),(x1,y1,z0),(0,0,-1)),
     ((x1,y0,z1),(x1,y0,z0),(x1,y1,z0),(x1,y1,z1),(1,0,0)),((x0,y0,z0),(x0,y0,z1),(x0,y1,z1),(x0,y1,z0),(-1,0,0)),
     ((x0,y1,z1),(x1,y1,z1),(x1,y1,z0),(x0,y1,z0),(0,1,0)),((x0,y0,z0),(x1,y0,z0),(x1,y0,z1),(x0,y0,z1),(0,-1,0))]
f=box(-1,0,-.3,1,.5,.3)+box(-1,.5,-.3,-.5,2,.3)
v=[];n=[];t=[];s=[]
for q in f:
    b=len(v)//3+1
    for p in q[:4]: v+=p
    for uv in((0,0),(1,0),(1,1),(0,1)): t+=uv
    n+=q[4]; k=len(n)//3
    s.append('f '+' '.join(f'{b+i}/{b+i}/{k}' for i in range(4)))
L=['mtllib QaChair.mtl','o Chair']+['v %g %g %g'%tuple(v[i:i+3]) for i in range(0,len(v),3)]+['vt %g %g'%tuple(t[i:i+2]) for i in range(0,len(t),2)]+['vn %g %g %g'%tuple(n[i:i+3]) for i in range(0,len(n),3)]+['usemtl m']+s
w('QaChair.obj','\n'.join(L).encode()); w('QaChair.mtl',b'newmtl m\nKd 1 1 1\nmap_Kd QaChecker.png\n')
im=Image.new('RGB',(256,256),(230,40,40)); d=ImageDraw.Draw(im)
for i in range(4):
    for j in range(4):
        if (i+j)%2: d.rectangle((i*64,j*64,i*64+63,j*64+63),fill=(250,220,40))
im.save(o+'QaChecker.png')
with wave.open(o+'QaBeep.wav','wb') as x:
    x.setnchannels(1);x.setsampwidth(2);x.setframerate(44100)
    x.writeframes(b''.join(struct.pack('<h',int(12000*math.sin(i*.0627))) for i in range(44100)))
w('QaFont.ttf',open('/mnt/c/Windows/Fonts/impact.ttf','rb').read())
random.seed(1); g=bytes(random.randrange(256) for _ in range(4000))
w('BrokenModel.obj',b'v 1 2\nf 1 2 99999\nthis is not a model\n'); w('BrokenGlb.glb',b'glTF\x02\0\0\0\xff\xff\0\0'+g)
w('BrokenTexture.png',b'\x89PNG\r\n\x1a\n'+g); w('BrokenSound.wav',b'RIFF\xff\xff\0\0WAVE'+g); w('BrokenFont.ttf',g)
w('EmptyModel.glb',b''); w('EmptyTexture.png',b'')
