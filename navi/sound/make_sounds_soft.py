"""ELVIA 내비 효과음 '부드러운 소리' 세트 — 전부 코드로 새로 합성 (다른 차나 내비의 소리를 녹음·복제하지 않음)

방향: 요즘 전기차 느낌의 짧고 깨끗한 음 + 순정 인포테인먼트 느낌의 따뜻하고 둥근 울림. 모든 소리가 한 음계(D 장조 5음)를 써서 서로 어울림.
급할수록 짧고 밝고 여러 번, 덜 급할수록 낮고 길게. 출력: OUT/soft_*.ogg (44.1kHz 스테레오), 들어보기용 demo
사용: python make_sounds_soft.py OUT_DIR
"""
import numpy as np, subprocess, sys
from pathlib import Path
from scipy.io import wavfile
from scipy.signal import butter, sosfilt, fftconvolve

SR = 44100
OUT = Path(sys.argv[1] if len(sys.argv) > 1 else Path(__file__).parent / "out_soft"); OUT.mkdir(parents=True, exist_ok=True)
N = lambda s: 440.0 * 2 ** (("C C# D D# E F F# G G# A A# B".split().index(s[:-1]) - 9) / 12 + int(s[-1]) - 4)
rng = np.random.default_rng(7)


def lp(x, f): return sosfilt(butter(2, f, "low", fs=SR, output="sos"), x, axis=0)
def hp(x, f): return sosfilt(butter(2, f, "high", fs=SR, output="sos"), x, axis=0)


def tone(f, d=.5, dec=7., att=.006, warm=.25, air=.35, spread=.8):
    """유리처럼 맑은 배음 + 한 옥타브 아래 따뜻한 몸통. 좌우를 아주 조금 다르게 조율해 넓게 들림"""
    x = np.arange(int(SR * d)) / SR; ch = []
    for sg in (-1, 1):
        k = 2 ** (sg * spread / 1200)
        s = np.sin(2 * np.pi * f * k * x) * np.exp(-dec * x)
        s += air * np.sin(2 * np.pi * 2 * f * k * x + .4) * np.exp(-dec * 1.7 * x)
        s += air * .45 * np.sin(2 * np.pi * 3.003 * f * k * x) * np.exp(-dec * 2.6 * x)
        s += air * .12 * np.sin(2 * np.pi * 5.01 * f * k * x) * np.exp(-dec * 5 * x)
        s += warm * np.sin(2 * np.pi * .5 * f * k * x) * np.exp(-dec * .9 * x)
        ch.append(s)
    s = np.stack(ch, 1); n = int(SR * att); s[:n] *= (.5 - .5 * np.cos(np.pi * np.arange(n) / n))[:, None]
    m = int(SR * min(.06, d / 4)); s[-m:] *= (.5 + .5 * np.cos(np.pi * np.arange(m) / m))[:, None]
    return s


def alert(f, d=.3, hold=.09, dec=14., bright=.12):
    """경고용: 홀수 배음을 위상을 맞춰 얹어, 같은 최고점에서도 잘 들리지만 귀를 찌르지 않는 둥근 음. 시작과 끝은 부드럽게"""
    x = np.arange(int(SR * d)) / SR; e = np.exp(-dec * np.maximum(x - hold, 0)); n = int(SR * .008); e[:n] *= .5 - .5 * np.cos(np.pi * np.arange(n) / n); m = int(SR * .03); e[-m:] *= .5 + .5 * np.cos(np.pi * np.arange(m) / m)
    ch = [np.sin(2 * np.pi * f * k * x) + bright * np.sin(2 * np.pi * 3 * f * k * x) + bright * .3 * np.sin(2 * np.pi * 5 * f * k * x) + .06 * np.sin(np.pi * f * k * x) for k in (2 ** (-.5 / 1200), 2 ** (.5 / 1200))]
    return np.stack(ch, 1) * e[:, None]


def pad(fs, d=1.0, att=.12, dec=2.2):
    """뒤에 깔리는 은은한 화음"""
    x = np.arange(int(SR * d)) / SR; s = np.zeros((len(x), 2))
    for f in fs:
        for c, sg in ((0, -1), (1, 1)):
            for det in (-3, 2.5): s[:, c] += np.sin(2 * np.pi * f * 2 ** ((det + sg) / 1200) * x + rng.uniform(0, 6))
    e = np.minimum(x / att, 1) ** 1.5 * np.exp(-dec * np.maximum(x - att, 0)); m = int(SR * .15); e[-m:] *= np.linspace(1, 0, m) ** 2
    return lp(s * e[:, None], 2500) / (2 * len(fs))


def slide(f0, f1, d=.2, dec=5.):
    x = np.arange(int(SR * d)) / SR; u = np.clip(x / (d * .55), 0, 1); f = f0 * (f1 / f0) ** (u * u * (3 - 2 * u)); ph = 2 * np.pi * np.cumsum(f) / SR
    s = (np.sin(ph) + .22 * np.sin(2 * ph) + .2 * np.sin(.5 * ph)) * np.exp(-dec * x) * np.minimum(x / .012, 1); m = int(SR * .05); s[-m:] *= np.linspace(1, 0, m) ** 2
    return np.stack([s, s], 1)


def drop(f0, f1, d=.1):
    """물방울: 음이 빠르게 올라가며 사라짐"""
    x = np.arange(int(SR * d)) / SR; f = f0 * (f1 / f0) ** ((x / d) ** 1.6); s = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.sin(np.pi * np.minimum(x / (.16 * d), .5)) * np.exp(-3.2 * x / d); m = int(SR * .02); s[-m:] *= np.linspace(1, 0, m) ** 2
    return np.stack([s, s], 1)


def seq(*p):
    out = np.zeros((int(SR * max(t + len(s) / SR for t, s, *_ in p)) + 1, 2))
    for t, s, *g in p: i = int(SR * t); out[i:i + len(s)] += s * (g[0] if g else 1)
    return out


def room(x, amt, d=.45):
    """작은 방 울림: 뒤에 오는 말을 가리지 않게 짧고 약하게"""
    n = int(SR * d); ir = rng.normal(size=(n, 2)) * np.exp(-9 * np.arange(n) / SR / d)[:, None]; ir = hp(lp(ir, 5200), 300); ir /= np.sqrt((ir ** 2).sum(0)); ir[:int(SR * .008)] = 0
    y = np.concatenate([x, np.zeros((n, 2))]); w = np.stack([fftconvolve(x[:, c], ir[:, c])[:len(y)] for c in (0, 1)], 1); w = np.concatenate([w, np.zeros((len(y) - len(w), 2))])
    y = y + amt * w; m = int(SR * .08); y[-m:] *= np.linspace(1, 0, m)[:, None]
    return y


def aw(f): f2 = np.maximum(f, 1) ** 2; return (12194 ** 2 * f2 ** 2 / ((f2 + 20.6 ** 2) * np.sqrt((f2 + 107.7 ** 2) * (f2 + 737.9 ** 2)) * (f2 + 12194 ** 2))) * 1.2589
def loud(x):
    """사람 귀 기준(A) 가장 큰 125ms의 크기(dB)"""
    x = x if x.ndim == 1 else x.mean(1); X = np.fft.rfft(np.concatenate([x, np.zeros(SR // 4)])); y = np.fft.irfft(X * aw(np.fft.rfftfreq(len(x) + SR // 4, 1 / SR)))
    k = int(SR * .125); return 10 * np.log10(np.convolve(y ** 2, np.ones(k) / k).max() + 1e-12)


# 이름: (소리, 울림, 크기(A-dB), 설명)
S = {
    "cam_approach": (seq((0, tone(N("A5"), .5, 6)), (.15, tone(N("D6"), .75, 4.6)), (.15, pad([N("D5"), N("A5")], .7), .35)), .16, -9.5, "단속 카메라 앞 — 맑은 두 음이 올라감"),
    "speed_warn": (seq((0, alert(N("F#6"), .14, .1)), (.155, alert(N("F#6"), .34, .11, 12))), .05, -7, "과속 — 둥글고 또렷한 두 번"),
    "speed_warn_hi": (seq((0, alert(N("A6"), .1, .08)), (.115, alert(N("A6"), .1, .08)), (.23, alert(N("A6"), .32, .1, 13))), .05, -5.5, "많이 과속 — 더 높고 빠른 세 번"),
    "section_warn": (seq((0, alert(N("D6"), .15, .11)), (.165, alert(N("F#6"), .42, .13, 10))), .06, -6.5, "구간단속 평균속도 넘음 — 낮은음, 높은음"),
    "school_zone": (seq((0, tone(N("D6"), .4, 7)), (.13, tone(N("E6"), .4, 7)), (.26, tone(N("A6"), .8, 4.5)), (.2, pad([N("D5"), N("A5"), N("E6")], .8), .3)), .18, -11.5, "어린이보호구역 — 부드럽게 올라가는 세 음"),
    "hazard": (seq((0, alert(N("B5"), .12, .09, bright=.16)), (.13, alert(N("A#5"), .2, .1, 16, .16)), (.37, alert(N("B5"), .12, .09, bright=.16)), (.5, alert(N("A#5"), .34, .1, 12, .16))), .05, -7, "위험 구간 — 반음 부딪히는 두 음을 두 번"),
    "turn_soon": (seq((0, tone(N("A6"), .38, 9, .004, .18, .3)), (.0, tone(N("D6"), .38, 9, .005, .1, .2), .5)), .10, -11, "회전 직전 — 가벼운 한 음"),
    "reroute": (seq((0, tone(N("A5"), .3, 9)), (.13, tone(N("E5"), .3, 9), .9), (.27, tone(N("B5"), .6, 5.5))), .16, -11.5, "경로 다시 찾기 — 내려갔다 올라감"),
    "arrive": (seq((0, tone(N("D5"), .6, 5)), (.13, tone(N("F#5"), .6, 5)), (.26, tone(N("A5"), .7, 4.5)), (.42, tone(N("D6"), 1.3, 2.8)), (.42, pad([N("D4"), N("A4"), N("F#5")], 1.5, .1, 1.8), .55)), .24, -12, "도착 — 따뜻한 화음으로 마무리"),
    "gps_lost": (seq((0, tone(N("A5"), .4, 7)), (.17, tone(N("D5"), .6, 5))), .16, -15, "GPS 끊김 — 내려가는 두 음"),
    "gps_ok": (seq((0, tone(N("D5"), .4, 7)), (.14, tone(N("A5"), .6, 5))), .16, -15, "GPS 돌아옴 — 올라가는 두 음"),
    "tunnel": (seq((0, pad([N("D4"), N("A4"), N("D5")], .9, .18, 2.5))), .20, -18, "터널 — 낮고 은은하게 번지는 화음"),
    "suggest": (seq((0, tone(N("E6"), .4, 7, air=.25)), (.15, tone(N("B5"), .7, 5, air=.25))), .18, -15, "휴게소·주유 제안 — 조용한 두 음"),
    "mic_a": (seq((0, tone(N("A5"), .22, 13, .005, .22, .22)), (.085, tone(N("E6"), .36, 9.5, .006, .18, .2)), (.085, pad([N("A4"), N("E5")], .36, .05, 6), .3)), .14, -12.5, "듣기 시작 1 — 맑게 톡 열리는 두 음"),
    "mic_b": (seq((0, tone(N("D5"), .4, 9, .01, .5, .12)), (.05, tone(N("A5"), .4, 8.5, .01, .35, .12), .9), (.10, tone(N("F#6"), .38, 9, .012, .1, .08), .45), (0, pad([N("D4"), N("A4")], .45, .06, 5), .4)), .16, -13, "듣기 시작 2 — 따뜻하게 번지는 화음"),
    "mic_c": (seq((0, drop(620, 1180, .1)), (.11, drop(830, 1660, .15), .85)), .16, -13, "듣기 시작 3 — 물방울 두 개"),
    "mic_close": (seq((0, slide(N("A5"), N("D5"), .22))), .10, -12, "듣기 끝 — 살짝 내려감"),
    "tap": (tone(N("D6"), .05, 90, .001, .2, .3), .02, -26, "버튼 — 아주 짧은 '톡'"),
}

def limit(y, top=.89):
    """넘치는 순간만 부드럽게 낮춤 (파형을 자르지 않아 찌그러지지 않음)"""
    from scipy.ndimage import maximum_filter1d, uniform_filter1d
    k = int(SR * .012); g = np.minimum(1, top / np.maximum(maximum_filter1d(np.abs(y).max(1), 2 * k), 1e-9)); return y * uniform_filter1d(g, k)[:, None]


if __name__ == "__main__":
    demo = []
    for name, (x, amt, db, desc) in S.items():
        y = hp(room(x, amt, .2 if name[:3] in ("mic", "tap") else .45), 90); y *= 10 ** ((db - loud(y)) / 20); peak = np.abs(y).max()
        if peak > .89: y = limit(y)
        pcm = (y * 32767).astype(np.int16); wavfile.write(OUT / f"soft_{name}.wav", SR, pcm)
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(OUT / f"soft_{name}.wav"), "-c:a", "libvorbis", "-q:a", "5", str(OUT / f"soft_{name}.ogg")], check=True)
        print(f"{name:14s} {len(y) / SR:4.2f}초 크기 {loud(y):6.1f} 최고 {np.abs(y).max():.2f}  {desc}"); demo += [y, np.zeros((int(SR * .7), 2))]
    wavfile.write(OUT / "demo.wav", SR, (np.concatenate(demo) * 32767).astype(np.int16))
