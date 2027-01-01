import os
import sherpa_onnx,numpy as np
from math import gcd
from scipy.signal import resample_poly
V=os.environ.get('SENSEVOICE','.')+'/'
Q=sherpa_onnx.OfflineRecognizer.from_sense_voice(model=V+'model.int8.onnx',tokens=V+'tokens.txt',language='ko',use_itn=False,num_threads=2)
def sv(y,sr):
    y=y/max(1e-6,np.abs(y).max())*.7; g=gcd(16000,sr); y=resample_poly(y,16000//g,sr//g); s=Q.create_stream(); s.accept_waveform(16000,np.concatenate([np.zeros(4800),y,np.zeros(4800)]).astype('f4')); Q.decode_stream(s); return s.result.text
