import struct
def rv(b,i):
    r=0;s=0
    while True:
        x=b[i];i+=1;r|=(x&0x7f)<<s;s+=7
        if x<0x80:return r,i
def wv(v):
    o=bytearray()
    while True:
        x=v&0x7f;v>>=7
        if v:o.append(x|0x80)
        else:o.append(x);return bytes(o)
def parse(b):
    i=0;out=[]
    while i<len(b):
        k,i=rv(b,i);f,w=k>>3,k&7
        if w==0:v,i=rv(b,i)
        elif w==1:v=b[i:i+8];i+=8
        elif w==5:v=b[i:i+4];i+=4
        elif w==2:
            l,i=rv(b,i);v=bytes(b[i:i+l]);i+=l
        else:raise Exception(w)
        out.append([f,w,v])
    return out
def ser(fs):
    o=bytearray()
    for f,w,v in fs:
        o+=wv(f<<3|w)
        if w==0:o+=wv(v)
        elif w==2:o+=wv(len(v))+v
        else:o+=v
    return bytes(o)
