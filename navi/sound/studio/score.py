from lib import *
import unicodedata
from phrases import num
def norm(t):
    t=re.sub(r'(\d+)\.(\d+)',lambda m:num(int(m[1]))+'점'+''.join(num(int(c)) if c!='0' else '영' for c in m[2]),t)
    t=re.sub(r'(\d+)\s*시 방향',lambda m:['','한','두','세','네','다섯','여섯','일곱','여덟','아홉','열','열한','열두'][int(m[1])%13]+'시방향',t); t=re.sub(r'(\d+)\s*번째',lambda m:['','첫','두','세','네','다섯','여섯','일곱','여덟','아홉'][int(m[1])%10]+'번째',t)
    t=re.sub(r'\d+',lambda m:num(int(m[0])) if int(m[0])<10000 else m[0],t); t=re.sub(r'km|KM|㎞','킬로미터',t); t=re.sub(r'(?<=[가-힣])\s*m(?![a-z])','미터',t); t=re.sub('GPS','지피에스',t,flags=re.I)
    return re.sub(r'[^가-힣a-zA-Z]','',t)
def jamo(t): return unicodedata.normalize('NFD',t)
def dist(a,b):
    a,b=jamo(norm(a)),jamo(norm(b)); p=list(range(len(b)+1))
    for i,x in enumerate(a,1):
        q=[i]
        for j,y in enumerate(b,1): q.append(min(p[j]+1,q[-1]+1,p[j-1]+(x!=y)))
        p=q
    return p[-1]
def cut(y,sr,part):
    """쓸 부분만. 나눌 쉼이 없으면 None"""
    g=gaps(y,sr,.08); a=g[0][1] if g and g[0][0]==0 else 0; b=g[-1][0] if g and g[-1][1]>=len(y)-int(.03*sr) else len(y)
    if b-a<.3*sr: return None
    mid=[x for x in g if x[0]>a+.35*sr and x[1]<b-.25*sr and x[1]-x[0]>=.16*sr]
    if part!='w':
        if not mid: return None
        s=max(mid,key=lambda x:x[1]-x[0]) if part=='a' else mid[0]
        if part=='a': b=s[0]
        else: a=s[1]
    elif any(x[1]-x[0]>.75*sr for x in mid): return None
    k=int(.03*sr); a=max(0,a-k); b=min(len(y),b+int(.05*sr)); z=y[a:b].copy(); f=int(.012*sr); z[:f]*=np.linspace(0,1,f); z[-f*2:]*=np.linspace(1,0,f*2); return z
def pitch(y,sr):
    o=[];n=int(sr*.04)
    for i in range(0,len(y)-n,int(sr*.02)):
        w=y[i:i+n]*np.hanning(n)
        if np.sqrt((w**2).mean())<.01: continue
        a=np.fft.irfft(np.abs(np.fft.rfft(w,2*n))**2)[:n]; lo,hi=int(sr/420),int(sr/75); k=lo+a[lo:hi].argmax()
        if a[k]>.5*a[0]: o.append(sr/k)
    return float(np.median(o)) if o else 0.
