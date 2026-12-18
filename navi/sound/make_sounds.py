"""ELVIA 내비 효과음 세트 — 전부 코드로 새로 합성 (다른 내비 소리를 베끼지 않음, 저작권 걱정 없음)

음색: 맑은 벨(카메라·도착), 부드러운 마림바(보호구역·제안), 둥근 비프(과속·위험), 글라이드(재탐색·AI 마이크)
출력: navi/sound/out/*.wav (44.1kHz 16bit) + .ogg (앱용)
"""
import numpy as np, subprocess, sys
from pathlib import Path
from scipy.io import wavfile

SR = 44100
OUT = Path(sys.argv[1] if len(sys.argv) > 1 else Path(__file__).parent / "out"); OUT.mkdir(parents=True, exist_ok=True)
N = lambda name: 440.0 * 2 ** ((("C C# D D# E F F# G G# A A# B".split().index(name[:-1])) - 9) / 12 + int(name[-1]) - 4)


def t(d): return np.arange(int(SR * d)) / SR


def env(x, a=0.004, r=0.03):
    n = len(x); e = np.ones(n); na, nr = int(SR * a), int(SR * r)
    if na: e[:na] = np.linspace(0, 1, na) ** 2
    if nr: e[-nr:] *= np.linspace(1, 0, nr) ** 2
    return x * e


def bell(f, d=0.9, decay=3.2, bright=1.0):
    x = t(d); s = np.zeros_like(x)
    for k, (m, a, dk) in enumerate([(1, 1, 1), (2.0, .38 * bright, 1.6), (3.01, .16 * bright, 2.4), (4.2, .07 * bright, 3.5), (5.43, .03 * bright, 4.5)]):
        s += a * np.sin(2 * np.pi * f * m * x) * np.exp(-decay * dk * x)
    return env(s, .002, .05)


def marimba(f, d=0.5):
    x = t(d)
    s = np.sin(2 * np.pi * f * x) * np.exp(-7 * x) + .35 * np.sin(2 * np.pi * f * 4 * x) * np.exp(-22 * x) + .1 * np.sin(2 * np.pi * f * 10 * x) * np.exp(-60 * x)
    return env(s, .001, .04)


def beep(f, d=0.13, soft=0.35):
    x = t(d)   # 둥근 사각파: 사인 + 홀수 배음 약하게
    s = np.sin(2 * np.pi * f * x) + soft * np.sin(2 * np.pi * 3 * f * x) / 3 + soft * .5 * np.sin(2 * np.pi * 5 * f * x) / 5
    return env(s, .006, .03)


def glide(f0, f1, d=0.28, shape=2.0):
    x = t(d); f = f0 + (f1 - f0) * (x / d) ** (1 / shape); ph = 2 * np.pi * np.cumsum(f) / SR
    s = np.sin(ph) + .25 * np.sin(2 * ph) * np.exp(-6 * x)
    return env(s * np.exp(-1.5 * x), .01, .08)


def seq(*parts):
    """(시작초, 소리) 목록을 합침"""
    end = max(st + len(p) / SR for st, p in parts); out = np.zeros(int(SR * end) + 1)
    for st, p in parts: i = int(SR * st); out[i:i + len(p)] += p
    return out


def reverb(x, amt=0.18):
    out = x.copy()
    for dl, g in [(0.029, .5), (0.047, .4), (0.071, .3), (0.113, .2), (0.163, .12)]:
        i = int(SR * dl); out[i:] += amt * g * x[:-i]
    return np.concatenate([out, np.zeros(int(SR * .2))])


def save(name, x, gain=0.8, desc=""):
    x = reverb(x); x = x / (np.max(np.abs(x)) + 1e-9) * gain
    pcm = (x * 32767).astype(np.int16); w = OUT / f"{name}.wav"; wavfile.write(w, SR, pcm)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(w), "-c:a", "libvorbis", "-q:a", "5", str(OUT / f"{name}.ogg")], check=True)
    print(f"{name:16s} {len(x) / SR:4.2f}s  {desc}")
    return x


S = {}
S["cam_approach"] = save("cam_approach", seq((0, bell(N("E6"), 0.6)), (0.17, bell(N("B5"), 0.9))), desc="단속카메라 접근 — 맑은 두 음 '띵동' (음성 안내 바로 앞)")
S["speed_warn"] = save("speed_warn", seq((0, beep(1320, .1)), (0.14, beep(1320, .1))), .75, "과속 경고 — 짧은 '삐삐' (넘은 만큼 더 자주 반복)")
S["speed_warn_hi"] = save("speed_warn_hi", seq((0, beep(1560, .08)), (0.1, beep(1560, .08)), (0.2, beep(1560, .08))), .8, "과속 경고(많이 초과) — 더 높고 빠른 '삐삐삐'")
S["section_warn"] = save("section_warn", seq((0, beep(880, .12)), (0.16, beep(1175, .16))), .75, "구간단속 평균속도 초과 — 낮은음·높은음")
S["school_zone"] = save("school_zone", seq((0, marimba(N("G5"))), (0.12, marimba(N("B5"))), (0.24, marimba(N("D6"), .8))), desc="어린이보호구역 진입 — 마림바 세 음 올라감")
S["hazard"] = save("hazard", seq((0, beep(988, .09, .6)), (0.13, beep(988, .09, .6)), (0.32, beep(988, .09, .6)), (0.45, beep(988, .09, .6))), .75, "위험 구간(급커브·사고다발·방지턱) — 두 번씩 끊어 울림")
S["turn_soon"] = save("turn_soon", bell(N("A6"), .45, 6, .5), .6, "회전 직전 — 짧고 가벼운 '띵' ('잠시 후' 앞)")
S["reroute"] = save("reroute", seq((0, glide(N("E6"), N("B5"), .22)), (0.2, glide(N("G5"), N("E6"), .3))), .7, "경로 이탈·재탐색 — 내려갔다 올라가는 음")
S["arrive"] = save("arrive", seq((0, marimba(N("C6"))), (0.12, marimba(N("E6"))), (0.24, marimba(N("G6"))), (0.38, bell(N("C7"), 1.2, 2.2, .6))), desc="목적지 도착 — 밝게 올라가는 네 음")
S["gps_lost"] = save("gps_lost", seq((0, marimba(N("A5"))), (0.16, marimba(N("E5"), .6))), .65, "GPS 끊김 — 내려가는 두 음")
S["gps_ok"] = save("gps_ok", seq((0, marimba(N("E5"))), (0.13, marimba(N("A5"), .6))), .65, "GPS 복구 — 올라가는 두 음")
S["tunnel"] = save("tunnel", glide(220, 330, .5, 1.2), .5, "터널 진입 — 낮고 부드러운 음 (추측 항법 시작)")
S["suggest"] = save("suggest", seq((0, marimba(N("D6"))), (0.14, marimba(N("A6"), .7))), .65, "AI 제안(휴게소·주유) — 부드러운 두 음")
S["mic_open"] = save("mic_open", glide(N("C6"), N("G6"), .2, 1.5), .6, "ELVIA AI 듣기 시작 — 올라가는 짧은 음")
S["mic_close"] = save("mic_close", glide(N("G6"), N("C6"), .2, 1.5), .55, "ELVIA AI 듣기 끝 — 내려가는 짧은 음")
S["tap"] = save("tap", env(np.sin(2 * np.pi * 1800 * t(.03)) * np.exp(-120 * t(.03)), .001, .01), .35, "버튼 탭 — 아주 짧은 '톡'")

# 들어보기용: 전부 이어 붙인 한 파일
gap = np.zeros(int(SR * .7)); demo = np.concatenate([np.concatenate([v / np.max(np.abs(v)) * .8, gap]) for v in S.values()])
wavfile.write(OUT / "elvia_sounds_demo.wav", SR, (demo * 32767).astype(np.int16))
subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(OUT / "elvia_sounds_demo.wav"), "-b:a", "160k", str(OUT / "elvia_sounds_demo.mp3")], check=True)
print("demo", len(demo) / SR, "s")
