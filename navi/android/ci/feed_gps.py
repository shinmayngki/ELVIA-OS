"""가상 기기에 실제 GPS 처럼 위치 넣기 (NMEA $GPRMC, 1초마다) — 터널처럼 중간에 끊어 봄
사용: python3 feed_gps.py 경로.json 속도kmh 총초 끊김시작초 끊김길이초
"""
import json, math, subprocess, sys, time

route = json.load(open(sys.argv[1]))
pts = [(p[1], p[0]) for p in route["coordinates"]]   # (위도, 경도)
v = float(sys.argv[2]) / 3.6; total = int(sys.argv[3]); gap0 = int(sys.argv[4]); gapn = int(sys.argv[5])
cum = [0.0]
for a, b in zip(pts, pts[1:]):
    cum.append(cum[-1] + math.hypot((b[0] - a[0]) * 111320, (b[1] - a[1]) * 111320 * math.cos(math.radians(a[0]))))

def at(d):
    i = max(0, min(len(pts) - 2, next((k for k in range(len(cum) - 1) if cum[k + 1] >= d), len(pts) - 2)))
    a, b = pts[i], pts[i + 1]; k = 0 if cum[i + 1] == cum[i] else (d - cum[i]) / (cum[i + 1] - cum[i])
    brg = (math.degrees(math.atan2((b[1] - a[1]) * math.cos(math.radians(a[0])), b[0] - a[0])) + 360) % 360
    return a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, brg

def dm(x, w):
    d = int(abs(x)); return f"{d:0{w}d}{(abs(x) - d) * 60:07.4f}"

for s in range(total):
    lat, lon, brg = at(80 + v * s)
    if gap0 <= s < gap0 + gapn:
        print(s, "gap"); time.sleep(1); continue
    t = time.gmtime()
    body = f"GPRMC,{time.strftime('%H%M%S', t)}.00,A,{dm(lat, 2)},N,{dm(lon, 3)},E,{v * 1.94384:.1f},{brg:.1f},{time.strftime('%d%m%y', t)},,,A"
    cs = 0
    for ch in body: cs ^= ord(ch)
    subprocess.run(["adb", "emu", "geo", "nmea", f"${body}*{cs:02X}"], capture_output=True)
    print(s, f"{lat:.6f},{lon:.6f} {brg:.0f}")
    time.sleep(1)
