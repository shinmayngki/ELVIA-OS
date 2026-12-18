"""생성된 경로 그래프로 실제 경로를 계산해 본다. 결과를 routing_test.txt로 남긴다.
사용: python smoke_test.py OUT_FILE   (GraphHopper 서버가 localhost:8989에서 실행 중이어야 함)
"""
import json, sys, urllib.request

CASES = [  # (이름, 출발 위도,경도, 도착 위도,경도, 예상 거리 범위 km)
    ("서울시청 → 부산시청", (37.5663, 126.9779), (35.1798, 129.0750), (380, 460)),
    ("강남역 → 인천공항", (37.4979, 127.0276), (37.4602, 126.4407), (55, 80)),
    ("대전역 → 광주송정역", (36.3324, 127.4342), (35.1374, 126.7930), (160, 220)),
    ("수원 곡정초교 부근 단거리", (37.2401, 127.0258), (37.2683, 127.0275), (2, 8)),
]

lines, ok = [], True
for name, a, b, (lo, hi) in CASES:
    url = (f"http://localhost:8989/route?point={a[0]},{a[1]}&point={b[0]},{b[1]}"
           f"&profile=car&locale=ko&instructions=true&points_encoded=true")
    try:
        d = json.load(urllib.request.urlopen(url, timeout=60))
        p = d["paths"][0]
        km, mins = p["distance"] / 1000, p["time"] / 60000
        good = lo <= km <= hi
        ok &= good
        first = [i["text"] for i in p["instructions"][:3]]
        lines.append(f"{'OK ' if good else 'BAD'} {name}: {km:.1f} km, {mins:.0f}분, 안내 {len(p['instructions'])}개 "
                     f"(예상 {lo}~{hi} km) 첫 안내: {first}")
    except Exception as e:
        ok = False
        lines.append(f"ERR {name}: {e}")

text = "\n".join(lines)
print(text)
open(sys.argv[1], "w", encoding="utf-8").write(text + "\n")
sys.exit(0 if ok else 1)
