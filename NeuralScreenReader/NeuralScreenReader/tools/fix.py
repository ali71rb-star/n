import sys,numpy as np;sys.path.insert(0,'.')
from pb import *
src,dst=sys.argv[1],sys.argv[2]
m=parse(open(src,'rb').read())
gi=[i for i,x in enumerate(m) if x[0]==7][0]
gf=parse(m[gi][2])
use={}
for x in gf:
    if x[0]==1:
        n=parse(x[2]);op=[v for f,w,v in n if f==4][0].decode()
        for f,w,v in n:
            if f==1: use.setdefault(v.decode(),set()).add(op)
want=set()
for x in gf:
    if x[0]==1:
        n=parse(x[2]);op=[v for f,w,v in n if f==4][0].decode()
        if op=='ConvInteger':
            ins=[v.decode() for f,w,v in n if f==1]
            want.add(ins[1]); 
            if len(ins)>3 and ins[3]: want.add(ins[3])
for nme in want: assert use[nme]=={'ConvInteger'},(nme,use[nme])
cnt=0
for x in gf:
    if x[0]==5:
        t=parse(x[2]);name=[v for f,w,v in t if f==8][0].decode()
        if name in want:
            dt=[v for f,w,v in t if f==2][0]; assert dt==3
            for e in t:
                if e[0]==2: e[2]=2
                if e[0]==9:
                    a=np.frombuffer(e[2],dtype=np.int8).astype(np.int16)+128
                    e[2]=a.astype(np.uint8).tobytes()
                if e[0]==5:
                    assert e[1]==2
                    vals=[];i=0
                    while i<len(e[2]):
                        v,i=rv(e[2],i)
                        if v>=1<<63: v-=1<<64
                        vals.append(v)
                    e[2]=b''.join(wv(v+128) for v in vals)
            x[2]=ser(t);cnt+=1
print('patched',cnt,'of',len(want))
m[gi][2]=ser(gf)
open(dst,'wb').write(ser(m))
