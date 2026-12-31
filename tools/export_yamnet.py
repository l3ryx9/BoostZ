"""Convertit le modèle officiel YAMNet (Google, Apache 2.0) en fichier compact lu par YamNet.kt.

Usage : python3 tools/export_yamnet.py lite-model_yamnet_classification_tflite_1.tflite app/src/main/assets/yamnet.bin
Source : https://github.com/googlecodelabs/odml-pathways (audio_classification/codelab1)
SHA-256 : 10c95ea3eb9a7bb4cb8bddf6feb023250381008177ac162ce169694d05c317de
Les poids ne sont pas modifiés : seul le conteneur change.
"""
import hashlib
import io
import struct
import sys
import zipfile

import numpy as np

SHA = "10c95ea3eb9a7bb4cb8bddf6feb023250381008177ac162ce169694d05c317de"
B = open(sys.argv[1], "rb").read()
assert hashlib.sha256(B).hexdigest() == SHA, "fichier modèle inattendu"
u32=lambda o:struct.unpack_from('<I',B,o)[0]; i32=lambda o:struct.unpack_from('<i',B,o)[0]; u16=lambda o:struct.unpack_from('<H',B,o)[0]
class T:
    def __init__(s,o): s.o=o; s.v=o-i32(o); s.n=u16(s.v)
    def f(s,i):
        p=4+2*i
        if p>=s.n: return 0
        r=u16(s.v+p); return s.o+r if r else 0
    def tab(s,i): p=s.f(i); return T(p+u32(p)) if p else None
    def vec(s,i):
        p=s.f(i)
        if not p: return None
        p+=u32(p); return p+4,u32(p)
    def tabs(s,i):
        r=s.vec(i)
        return [T(r[0]+4*k+u32(r[0]+4*k)) for k in range(r[1])] if r else []
    def arr(s,i,dt):
        r=s.vec(i)
        return np.frombuffer(B,dt,r[1],r[0]) if r else None
    def s_(s,i): r=s.vec(i); return B[r[0]:r[0]+r[1]].decode('utf8','replace') if r else ''
    def num(s,i,fmt,d=0): p=s.f(i); return struct.unpack_from(fmt,B,p)[0] if p else d
m=T(u32(0)); codes=[(max(c.num(0,'<b'),c.num(3,'<i')),c.s_(1)) for c in m.tabs(1)]
bufs=m.tabs(4); g=m.tabs(2)[0]
DT={0:np.float32,1:np.float16,2:np.int32,3:np.uint8,4:np.int64,9:np.int8,7:np.int16,6:np.bool_,8:np.complex64}
class Ten: pass
tens=[]
for t in g.tabs(0):
    x=Ten(); x.shape=tuple(t.arr(0,np.int32)) if t.vec(0) else (); x.type=t.num(1,'<b'); x.name=t.s_(3); q=t.tab(4)
    x.scale=q.arr(2,np.float32) if q else None; x.zp=q.arr(3,np.int64) if q else None; x.qdim=q.num(6,'<i') if q else 0
    d=bufs[t.num(2,'<I')].arr(0,np.uint8); x.data=np.frombuffer(d.tobytes(),DT[x.type]).reshape(x.shape) if d is not None and len(d) else None
    tens.append(x)
ops=[(codes[o.num(0,'<I')],list(o.arr(1,np.int32)),list(o.arr(2,np.int32)),o.num(3,'<B'),o.tab(4)) for o in g.tabs(3)]
inputs=list(g.arr(1,np.int32)); outputs=list(g.arr(2,np.int32))
z=zipfile.ZipFile(io.BytesIO(B)); names=z.namelist(); labels=z.read(names[0]).decode().split('\n')


def w(fmt, *a):
    out.write(struct.pack("<" + fmt, *a))


def same_stride(o):
    return o.num(1, "<i"), o.num(2, "<i")


out = io.BytesIO()
labels = [l for l in labels if l]
assert len(labels) == 521 and tens[inputs[0]].shape == (15600,)
w("4sII", b"YAM1", 1, len(labels))
for l in labels:
    b = l.encode()
    w("H", len(b)); out.write(b)
by = lambda c: [o for o in ops if o[0][0] == c]
window = tens[by(18)[0][1][1]].data
mel, bias = (tens[k].data for k in by(9)[0][1][1:3])
out.write(window.astype("<f4").tobytes())
w("f", float(bias[0]))
for row in mel:
    nz = np.nonzero(row)[0]
    a, n = (int(nz[0]), int(nz[-1] - nz[0] + 1)) if len(nz) else (0, 0)
    w("HH", a, n); out.write(row[a:a + n].astype("<f4").tobytes())
q = tens[by(114)[0][2][0]]
w("fi", float(q.scale[0]), int(q.zp[0]))
convs = [o for o in ops if o[0][0] in (3, 4)]
w("I", len(convs))
for (code, _), i, o, _, opt in convs:
    X, W, Y = tens[i[0]], tens[i[1]], tens[o[0]]
    sw, sh = same_stride(opt)
    assert opt.num(0, "<b") == 0 and sw == sh and (code == 3 or opt.num(3, "<i") == 1)
    w("BBBHHHH", 1 if code == 4 else 0, W.shape[1], sw, X.shape[3], Y.shape[3], X.shape[1], X.shape[2])
    w("fifi", float(X.scale[0]), int(X.zp[0]), float(Y.scale[0]), int(Y.zp[0]))
    out.write(W.scale.astype("<f4").tobytes())
    out.write(tens[i[2]].data.astype("<i4").tobytes())
    out.write(W.data.tobytes())
m = by(40)[0]
X, Y = tens[m[1][0]], tens[m[2][0]]
w("fifi", float(X.scale[0]), int(X.zp[0]), float(Y.scale[0]), int(Y.zp[0]))
d = by(9)[1]
X, W, Y = tens[d[1][0]], tens[d[1][1]], tens[d[2][0]]
assert int(W.zp[0]) == 0
w("fififI", float(X.scale[0]), int(X.zp[0]), float(Y.scale[0]), int(Y.zp[0]), float(W.scale[0]), W.shape[1])
out.write(tens[d[1][2]].data.astype("<i4").tobytes())
out.write(W.data.tobytes())
s = tens[by(14)[0][2][0]]
w("fi", float(s.scale[0]), int(s.zp[0]))
open(sys.argv[2], "wb").write(out.getvalue())
print(len(out.getvalue()), "octets")
