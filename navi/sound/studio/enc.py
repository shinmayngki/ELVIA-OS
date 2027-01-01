"""고른 소리를 다듬어 앱에 넣을 Opus 로: 맞게 읽은 것 → 그중 목소리 높이·빠르기가 보통에 가까운 것 → 쉼 줄이기 → 크기 맞추기"""
import os; import sys; A=sys.argv[1]
import score,json,os,subprocess,numpy as np,soundfile as sf
from scipy.signal import resample_poly
from phrases import P
OUT=A; W=os.environ.get('STUDIO_WORK','.')+'/'; L={k:v for f in ('full/log.json','full/log5.json') if os.path.exists(W+f) for k,v in json.load(open(W+f)).items()}; MAXGAP=.18
def squeeze(y,sr):
    for a,b in reversed(score.gaps(y,sr,MAXGAP)):
        if a<=.05*sr or b>=len(y)-.05*sr or b-a<=MAXGAP*sr: continue
        k=int(MAXGAP*sr/2); f=int(.004*sr); l=y[:a+k].copy(); r=y[b-k:].copy(); l[-f:]*=np.linspace(1,0,f); r[:f]*=np.linspace(0,1,f); y=np.concatenate([l,r])
    return y
def level(y,sr):
    n=int(.03*sr); e=np.array([np.sqrt((y[i:i+n]**2).mean()) for i in range(0,max(1,len(y)-n),n)]); v=np.sqrt((e[e>e.max()*.1]**2).mean()); y=y*(10**(-17/20)/v)
    t=10**(-3/20); a=np.abs(y); o=a>t; y=y.copy(); y[o]=np.sign(y[o])*(t+(.891-t)*np.tanh((a[o]-t)/(.891-t))); return y
rep={}
for v in os.environ.get('VS','wm'):
    C={}
    for i,_,part,use in P:
        for t in L.get(v+i,[]):
            y,sr=sf.read(W+t['f']); z=score.cut(y,sr,part)
            if z is None: continue
            z=squeeze(z,sr); C.setdefault(i,[]).append((t.get('c',t['d']) if part!='w' else t['d'],z,sr,len(score.norm(use))/max(.1,len(z)/sr-.08),t))
    if not C: continue
    mp=np.median([c[4]['p'] for x in C.values() for c in x if c[0]==0]); miss=[]; bad=[]; os.makedirs(f'{OUT}/{v}',exist_ok=True); rates=[]; ps=[]
    for i,_,part,use in P:
        if i not in C: miss.append(i); continue
        n=len(score.norm(use)); exp=5.2 if n<5 else 6.2
        d,z,sr,r,t=min(C[i],key=lambda c:c[0]*1.0+abs(np.log2(max(60,c[4]['p'])/mp))*3+abs(np.log2(c[3]/exp))*1.5)
        rates.append(r); ps.append(t['p'])
        if d: bad.append((i,d,t['h'],use))
        y=level(resample_poly(z,48000,sr),48000); p=subprocess.run(['ffmpeg','-v','error','-y','-f','f32le','-ar','48000','-ac','1','-i','-','-c:a','libopus','-b:a','40k','-application','audio','-map_metadata','-1',f'{OUT}/{v}/{i}.ogg'],input=y.astype('<f4').tobytes()); assert p.returncode==0
    print(v,'만듦',len(C),'빠짐',len(miss),miss[:10],'발음 확인 안 됨',len(bad),'높이',round(mp),np.round(np.percentile(ps,[5,95])),'빠르기 5/50/95%',np.round(np.percentile(rates,[5,50,95]),1))
    for b in bad: print('  ',*b)
