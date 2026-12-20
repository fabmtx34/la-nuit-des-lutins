"""Minimal PNG reader/writer: 8-bit RGB/RGBA/palette, non interlaced."""
import struct, zlib
def read(path):
    d=open(path,'rb').read(); assert d[:8]==b'\x89PNG\r\n\x1a\n'
    i=8; idat=b''; plte=None; trns=None
    while i<len(d):
        n,t=struct.unpack('>I4s',d[i:i+8]); c=d[i+8:i+8+n]; i+=12+n
        if t==b'IHDR': w,h,bd,ct,_,_,il=struct.unpack('>IIBBBBB',c)
        elif t==b'PLTE': plte=[tuple(c[k:k+3]) for k in range(0,len(c),3)]
        elif t==b'tRNS': trns=c
        elif t==b'IDAT': idat+=c
    assert bd==8 and il==0, (bd,il)
    ch={6:4,2:3,3:1,4:2,0:1}[ct]; raw=zlib.decompress(idat); st=w*ch
    rows=[]; prev=bytearray(st); p=0
    for y in range(h):
        f=raw[p]; line=bytearray(raw[p+1:p+1+st]); p+=1+st
        for x in range(st):
            a=line[x-ch] if x>=ch else 0; b=prev[x]; cc=prev[x-ch] if x>=ch else 0
            if f==1: line[x]=(line[x]+a)&255
            elif f==2: line[x]=(line[x]+b)&255
            elif f==3: line[x]=(line[x]+(a+b)//2)&255
            elif f==4:
                pa=abs(b-cc); pb=abs(a-cc); pc=abs(a+b-2*cc)
                pr=a if pa<=pb and pa<=pc else (b if pb<=pc else cc)
                line[x]=(line[x]+pr)&255
        rows.append(line); prev=line
    px=[]
    for line in rows:
        for x in range(w):
            if ct==6: px.append(tuple(line[x*4:x*4+4]))
            elif ct==2: px.append(tuple(line[x*3:x*3+3])+(255,))
            elif ct==3:
                k=line[x]; px.append(plte[k]+((trns[k] if trns and k<len(trns) else 255),))
            elif ct==4: px.append((line[x*2],)*3+(line[x*2+1],))
            else: px.append((line[x],)*3+(255,))
    return w,h,px
def write(path,w,h,px):
    raw=b''.join(b'\x00'+bytes(v for p in px[y*w:(y+1)*w] for v in p) for y in range(h))
    def chunk(t,c): return struct.pack('>I',len(c))+t+c+struct.pack('>I',zlib.crc32(t+c)&0xffffffff)
    open(path,'wb').write(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',w,h,8,6,0,0,0))
        +chunk(b'IDAT',zlib.compress(raw,9))+chunk(b'IEND',b''))
