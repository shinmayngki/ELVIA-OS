"""OSM에서 고속도로 휴게소·졸음쉼터 → kr-rest.tsv

줄 형식: 종류 \t 위도 \t 경도 \t 이름     (종류: services 휴게소 / shelter 졸음쉼터·쉼터)
  highway=services  → 휴게소
  highway=rest_area → 졸음쉼터(이름에 '휴게소'가 있으면 휴게소로)
출처: © OpenStreetMap contributors (ODbL)

사용: python build_rest.py rest.osm.pbf OUT.tsv
"""
import sys
import osmium


class H(osmium.SimpleHandler):
    def __init__(self, out):
        super().__init__(); self.out = out; self.n = {"services": 0, "shelter": 0}

    def emit(self, t, lat, lon):
        hw = t.get("highway")
        if hw not in ("services", "rest_area"): return
        name = (t.get("name:ko") or t.get("name") or "").replace("\t", " ").strip()
        kind = "services" if hw == "services" or "휴게소" in name else "shelter"
        if not name: name = "휴게소" if kind == "services" else "졸음쉼터"
        self.out.write(f"{kind}\t{lat:.6f}\t{lon:.6f}\t{name}\n"); self.n[kind] += 1

    def node(self, n):
        if "highway" in n.tags: self.emit(n.tags, n.location.lat, n.location.lon)

    def way(self, w):
        if "highway" not in w.tags: return
        try:
            pts = [(nd.location.lat, nd.location.lon) for nd in w.nodes if nd.location.valid()]
        except osmium.InvalidLocationError:
            return
        if pts: self.emit(w.tags, sum(p[0] for p in pts) / len(pts), sum(p[1] for p in pts) / len(pts))


if __name__ == "__main__":
    with open(sys.argv[2], "w", encoding="utf-8") as f:
        h = H(f); h.apply_file(sys.argv[1], locations=True)
    print("rest", h.n)
    if sum(h.n.values()) < 100: sys.exit("휴게소·쉼터가 너무 적음")
