from clone import *
import score,json,os
from sv import sv
from phrases import P
D={p[0]:p for p in P}
VS=os.environ.get('VS','wm'); J0=os.environ.get('LOG','full/log.json')
m=load(torch.bfloat16); pr={v:prompt(m,v) for v in VS}
J=W+J0; L=json.load(open(J)) if os.path.exists(J) else {}
import re
def dd(h,p):
    """쓸 부분만 비교: 쉼 앞만 쓰는 조각은 앞부분만"""
    a=score.norm(h); a=re.sub(r'^([일이삼사오육칠])십([일이삼사오육칠])차로',r'\1\2차로',a)
    if p[2]=='a': a=a[:len(score.norm(p[3]))]; return score.dist(a,p[3])
    return score.dist(a,p[1])
def two(y,sr,h,p): return min(dd(h,p),dd(sv(y,sr),p))
for k,v in L.items():
    for t in v:
        if 'two' not in t and t['d']: y,sr=sf.read(W+t['f']); t['d']=two(y,sr,t['h'],D[k[1:]])
        t['two']=1
json.dump(L,open(J,'w'),ensure_ascii=False); print('다시 채점',len(L),sum(any(t['d']==0 and t['cut'] for t in v) for v in L.values()),flush=True)
def ok(v,i): return any(t['d']==0 and t['cut'] for t in L.get(v+i,[]))
t0=time.time()
for turn in range(1,5):
    for v in VS:
        todo=sorted([p for p in P if len(L.get(v+p[0],[]))<turn and not ok(v,p[0])],key=lambda p:len(p[1])); print('차례',turn,v,len(todo),flush=True)
        for k in range(0,len(todo),12):
            b=todo[k:k+12]; w,sr=make(m,pr[v],[p[1] for p in b],turn*1000+k,.7 if turn<4 else .85)
            for p,y in zip(b,w):
                y=np.asarray(y,dtype='f8'); f=f'full/{v}_{p[0]}_{turn}.wav'; sf.write(W+f,y,sr); h=score.asr(y,sr); z=score.cut(y,sr,p[2]); L.setdefault(v+p[0],[]).append({'f':f,'d':two(y,sr,h,p),'two':1,'h':h,'cut':z is not None,'p':score.pitch(z if z is not None else y,sr),'s':0 if z is None else len(z)/sr})
            json.dump(L,open(J,'w'),ensure_ascii=False)
        print('  맞음',sum(ok(v,p[0]) for p in P),'/',len(P),f'{time.time()-t0:.0f}초',flush=True)
print('끝',flush=True)
