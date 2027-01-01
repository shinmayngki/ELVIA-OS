"""자른 소리까지 확인해서 틀린 것만 표기를 바꿔 다시 만든다"""
from clone import *
import score,json,os,re,glob
from sv import sv
from phrases import P
VS=os.environ.get('VS','wm'); LF=W+os.environ.get('LOG','full/log.json'); R=int(os.environ.get('ROUNDS','6')); L=json.load(open(LF)); D={p[0]:p for p in P}
C={}; [C.update(json.load(open(f))) for f in glob.glob(W+f'full/cut_{VS}_*.json')]
def num12(a): return re.sub(r'^([일이삼사오육칠])십([일이삼사오육칠])차로',r'\1\2차로',a)
def both(y,sr,use): return min(score.dist(num12(score.norm(h)),use) for h in (score.asr(y,sr),sv(y,sr)))
def pad(z,sr): o=np.zeros(int(.25*sr)); return np.concatenate([o,z,o])
for k,v in L.items():
    for t in v:
        if t['f'] in C: t['c']=C[t['f']][0]
def val(t,p): return 99 if not t['cut'] else t.get('c',t['d']) if p[2]!='w' else t['d']
def best(v,p): return min([val(t,p) for t in L.get(v+p[0],[])]+[99])
def words(t,r):
    if r%3==0: return t
    if r%3==1: return t.replace(' 앞, ',' 앞. ').replace(' 점 ','점 ').replace('급커브','급 커브').replace('급좌회전','급 좌회전').replace('급우회전','급 우회전').replace('졸음쉼터','졸음 쉼터').replace(' 차로로','차로로')
    return t.replace(' 미터','미터').replace(' 킬로미터','킬로미터').replace(' 앞, ',' 앞... ').replace(', ',' ').replace('급커브','급커-브').replace('급우회전','급, 우회전').replace('급좌회전','급, 좌회전')
m=load(torch.bfloat16); pr={v:prompt(m,v) for v in VS}; t0=time.time()
for r in range(R):
    for v in VS:
        todo=[p for p in P if best(v,p)>0]; print('다시',r,v,len(todo),[p[0] for p in todo],f'{time.time()-t0:.0f}초',flush=True)
        for k in range(0,len(todo),12):
            b=todo[k:k+12]; w,sr=make(m,pr[v],[words(p[1],r) for p in b],9000+r*100+k,.6 if r%2 else .8)
            for p,y in zip(b,w):
                y=np.asarray(y,dtype='f8'); f=f'full/{v}_{p[0]}_r{r}.wav'; sf.write(W+f,y,sr); z=score.cut(y,sr,p[2]); d=99 if z is None else both(pad(z,sr),sr,p[3]); L.setdefault(v+p[0],[]).append({'f':f,'d':d,'c':d,'two':1,'h':'','cut':z is not None,'p':score.pitch(z if z is not None else y,sr),'s':0 if z is None else len(z)/sr})
            json.dump(L,open(LF,'w'),ensure_ascii=False)
for v in VS: print('남음',v,[(p[0],best(v,p)) for p in P if best(v,p)>0])
json.dump(L,open(LF,'w'),ensure_ascii=False); print('끝')
