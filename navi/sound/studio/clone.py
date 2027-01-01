import os
import torch,time,sys,numpy as np,soundfile as sf
from qwen_tts import Qwen3TTSModel
torch.set_num_threads(4)
W=os.environ.get('STUDIO_WORK','.')+'/'
src=open(W+'mk3.py').read(); exec('import numpy as np\ndef tidy'+src.split('def tidy')[1].split('\nt=0;o=')[0])
REF={'w':('w2_23',5.1,15.65),'m':('m2_23',5.1,15.85),'x':('w2_11',4.62,15.45),'y':('w3_11',4.73,16.18),'n':('m1_11',4.17,14.42)}
RT='삼백 미터 앞, 대학로 방향 좌회전입니다. 오백 미터 앞, 과속 단속 구간입니다. 제한속도는 시속 육십 킬로미터입니다.'
def load(dtype):
    return Qwen3TTSModel.from_pretrained(W+'b',device_map='cpu',dtype=dtype,attn_implementation='sdpa')
def prompt(m,v):
    f,a,b=REF[v]; y,sr=sf.read(W+f'out2/{f}.wav'); y=tidy(y[int(a*sr):int(b*sr)],sr); return m.create_voice_clone_prompt(ref_audio=(y,sr),ref_text=RT)
def make(m,p,texts,seed,temp=.7):
    torch.manual_seed(seed); w,sr=m.generate_voice_clone(text=texts,language=['Korean']*len(texts),voice_clone_prompt=p,max_new_tokens=110,temperature=temp,subtalker_temperature=temp,non_streaming_mode=True); return w,sr
