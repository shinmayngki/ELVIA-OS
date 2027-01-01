import sys; A=sys.argv[1]
import os,re,json,subprocess,numpy as np,soundfile as sf,score
from sv import sv
from phrases import P
D={p[0]:p[3] for p in P}; O='demo/'; os.makedirs(O,exist_ok=True)
S=[['start'],['h500','a_right'],['ln3'],['h0','a_left','t_keepr'],['h300','c_spd','l50','slow'],['h150','w_bump'],['h200','w_curvel'],['z_child','slow'],['h1000','a_ex2'],['sec_in','l100','k12'],['h100','a_uturn'],['h850','a_keepr'],['h2000','r_rest'],['h1500','a_slr'],['z_senior','slow'],['lnL'],['reroute'],['arrive','end','thanks']]
def rd(v,i): return np.frombuffer(subprocess.run(['ffmpeg','-v','error','-i',f'{A}/{v}/{i}.ogg','-f','f32le','-ar','48000','-ac','1','-'],capture_output=True,check=True).stdout,'<f4')
bad=0; seg=[]; T=0; au=[]
VO={'w':'여자 1','x':'여자 2','y':'여자 3','m':'남자 1','n':'남자 2'}; VS=os.environ.get('VS','wm')
for v,who in ((k,VO[k]) for k in VS):
    for s in S:
        y=[]
        for k,i in enumerate(s):
            y.append(rd(v,i))
            if k+1<len(s): y.append(np.zeros(int(48000*(.11 if re.match(r'h\d',i) else .26)),'f4'))
        y=np.concatenate(y); t=' '.join((D[i]+(',' if re.match(r'h\d',i) else '')) for i in s); h=min((score.asr(y.astype('f8'),48000),sv(y.astype('f8'),48000)),key=lambda h:score.dist(h,t)); d=score.dist(h,t); bad+=d>0
        print(who,d,t,'|',h if d else '',f'{len(y)/48000:.1f}s 최대 {abs(y).max():.2f}'); z=np.concatenate([y,np.zeros(int(.7*48000),'f4')]); au.append(z); seg.append((who,t,len(z)/48000))
print('어긋남',bad,'/',len(VS)*len(S)); sf.write(O+'a.wav',np.concatenate(au),48000); json.dump(seg,open(O+'seg.json','w'),ensure_ascii=False)
