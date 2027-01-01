"""자른 뒤의 소리가 쓸 글과 같은지: 나눠 쓰는 조각(앞·뒤)은 자른 것을 다시 받아써서 확인"""
import os,sys,json,re; VS=os.environ.get('VS','wm'); LF=os.environ.get('LOG','full/log.json'); part=int(sys.argv[1]); of=int(sys.argv[2])
import score,numpy as np,soundfile as sf
from sv import sv
from phrases import P
W=os.getcwd()+'/'; W=os.environ.get('STUDIO_WORK','.')+'/'; L=json.load(open(W+LF)); C={}
J=[(v,p,t) for v in VS for p in P if p[2]!='w' for t in L.get(v+p[0],[])]
for v,p,t in J[part::of]:
    y,sr=sf.read(W+t['f']); z=score.cut(y,sr,p[2])
    if z is None: continue
    z=np.concatenate([np.zeros(int(.25*sr)),z,np.zeros(int(.25*sr))]); a,b=score.asr(z,sr),sv(z,sr); C[t['f']]=[min(score.dist(a,p[3]),score.dist(b,p[3])),a,b,p[3],len(z)/sr-.5]
json.dump(C,open(W+f'full/cut_{"".join(VS)}_{part}.json','w'),ensure_ascii=False)
