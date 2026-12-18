"""로컬 GraphHopper 서버에서 길안내 시험용 실제 경로를 받아 JSON으로 저장한다.
사용: python routes.py OUT_DIR   (서버: localhost:8989)
각 파일: 경로 좌표, 회전 안내(종류·거리·도로명), 구간별 도로 등급·제한속도
"""
import json, sys, urllib.request, urllib.parse
from pathlib import Path

out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
TRIPS = {
    "city_cityhall_to_gangnam": [(37.5663, 126.9779), (37.4979, 127.0276)],      # 도심: 시청 → 강남역
    "highway_pangyo_to_yeongtong": [(37.3948, 127.1112), (37.2517, 127.0717)],   # 고속도로·분기점
    "residential_suwon_school_to_station": [(37.23975, 127.0265), (37.2664, 127.0001)],  # 주택가 → 수원역
}
for name, pts in TRIPS.items():
    q = [("point", f"{a},{b}") for a, b in pts] + [
        ("profile", "car"), ("locale", "ko"), ("instructions", "true"), ("points_encoded", "false"),
        ("details", "road_class"), ("details", "max_speed"), ("details", "street_name")]
    url = "http://localhost:8989/route?" + urllib.parse.urlencode(q)
    d = json.load(urllib.request.urlopen(url, timeout=60))
    p = d["paths"][0]
    route = {
        "name": name, "distance_m": round(p["distance"]), "time_s": round(p["time"] / 1000),
        "coordinates": p["points"]["coordinates"],          # [경도, 위도]
        "instructions": [{"sign": i["sign"], "text": i["text"], "street": i.get("street_name", ""),
                          "distance_m": round(i["distance"]), "time_s": round(i["time"] / 1000),
                          "interval": i["interval"], **({"exit": i["exit_number"]} if "exit_number" in i else {})}
                         for i in p["instructions"]],
        "details": p.get("details", {}),
    }
    (out / f"{name}.json").write_text(json.dumps(route, ensure_ascii=False), encoding="utf-8")
    print(f"{name}: {route['distance_m']/1000:.1f}km {route['time_s']//60}분, 회전안내 {len(route['instructions'])}개")
    for i in route["instructions"][:6]:
        print("   ", i["sign"], i["text"], i["distance_m"], "m")
