"""OSM에서 이름으로 찾을 장소 → kr-places.tsv (인터넷·키 없이 '대전역', '인천공항' 같은 검색용)

줄 형식: 종류 \t 위도 \t 경도 \t 이름
  rail 기차역 / subway 지하철역 (이름 끝에 '역'을 붙임: OSM은 보통 '대전'처럼 적음)
  airport 공항 / terminal 버스터미널 / ferry 여객터미널 / univ 대학 / hospital 병원 / office 시청·구청 등
  school 학교 / tour 관광지·박물관 / stadium 경기장 / park 공원 / mall 백화점·쇼핑몰 / area 시·읍·면·동·마을
출처: © OpenStreetMap contributors (ODbL)

사용: python build_places.py places.osm.pbf OUT.tsv
"""
import sys
import osmium


def kind(t):
    rw = t.get("railway")
    if rw in ("station", "halt"):
        if t.get("station") == "subway" or t.get("subway") == "yes": return "subway"
        if t.get("station") in ("light_rail", "monorail") or t.get("light_rail") == "yes": return "subway"
        return "rail"
    if t.get("aeroway") == "aerodrome" and (t.get("iata") or t.get("aerodrome:type") in ("international", "public") or "공항" in (t.get("name") or "")): return "airport"
    a = t.get("amenity")
    if a == "bus_station": return "terminal"
    if a == "ferry_terminal": return "ferry"
    if a in ("university", "college"): return "univ"
    if a == "hospital": return "hospital"
    if a == "townhall": return "office"
    if a == "school": return "school"
    to = t.get("tourism")
    if to in ("attraction", "museum", "theme_park", "zoo", "aquarium"): return "tour"
    le = t.get("leisure")
    if le == "stadium": return "stadium"
    if le == "park": return "park"
    if t.get("shop") in ("mall", "department_store"): return "mall"
    if t.get("place") in ("city", "town", "village", "suburb", "quarter", "borough"): return "area"
    return None


class H(osmium.SimpleHandler):
    def __init__(self):
        super().__init__(); self.rows = []

    def emit(self, t, lat, lon):
        k = kind(t)
        if not k: return
        name = (t.get("name:ko") or t.get("name") or "").replace("\t", " ").strip()
        if not name: return
        if k in ("rail", "subway") and not name.endswith("역"): name += "역"
        self.rows.append((k, lat, lon, name))

    def node(self, n):
        self.emit(n.tags, n.location.lat, n.location.lon)

    def way(self, w):
        if not any(k in w.tags for k in ("amenity", "tourism", "leisure", "shop", "aeroway", "railway")): return
        try:
            pts = [(nd.location.lat, nd.location.lon) for nd in w.nodes if nd.location.valid()]
        except osmium.InvalidLocationError:
            return
        if pts: self.emit(w.tags, sum(p[0] for p in pts) / len(pts), sum(p[1] for p in pts) / len(pts))


if __name__ == "__main__":
    h = H(); h.apply_file(sys.argv[1], locations=True)
    # 같은 이름·종류가 400m 안에 여러 번(역 건물과 역 지점 등) → 하나만
    seen = {}; out = []
    for r in h.rows:
        key = (r[0], r[3]); dup = False
        for (la, lo) in seen.get(key, []):
            if abs(la - r[1]) < 0.0036 and abs(lo - r[2]) < 0.0045: dup = True; break
        if dup: continue
        seen.setdefault(key, []).append((r[1], r[2])); out.append(r)
    with open(sys.argv[2], "w", encoding="utf-8") as f:
        for k, la, lo, n in out: f.write(f"{k}\t{la:.6f}\t{lo:.6f}\t{n}\n")
    from collections import Counter
    c = Counter(r[0] for r in out); print("places", len(out), dict(c))
    if c["rail"] < 200: sys.exit("기차역이 너무 적음")
