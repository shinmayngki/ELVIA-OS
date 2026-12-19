"""오프라인 '주변 주유소·충전소·주차장' 색인 (kr-poi.tsv) — 빠른 메뉴 버튼용

줄 형식: 종류 \t 위도 \t 경도 \t 이름 \t 브랜드   (종류: fuel / charging / parking)
"""
import sys
import osmium

KIND = {"fuel": "fuel", "charging_station": "charging", "parking": "parking"}


class H(osmium.SimpleHandler):
    def __init__(self, out):
        super().__init__(); self.out = out; self.n = 0

    def emit(self, t, lat, lon):
        k = KIND.get(t.get("amenity"))
        if not k: return
        if k == "parking" and (t.get("access") in ("private", "no") or t.get("parking") in ("street_side", "lane")): return
        name = (t.get("name:ko") or t.get("name") or "").replace("\t", " ")
        brand = (t.get("brand") or t.get("operator") or "").replace("\t", " ")
        if k == "parking" and not name: name = "주차장"
        if k == "fuel" and not name: name = brand or "주유소"
        if k == "charging" and not name: name = brand or "전기차 충전소"
        self.out.write(f"{k}\t{lat:.6f}\t{lon:.6f}\t{name}\t{brand}\n"); self.n += 1

    def node(self, n):
        if "amenity" in n.tags: self.emit(n.tags, n.location.lat, n.location.lon)

    def way(self, w):
        if "amenity" not in w.tags: return
        try:
            pts = [(nd.location.lat, nd.location.lon) for nd in w.nodes if nd.location.valid()]
        except osmium.InvalidLocationError:
            return
        if pts: self.emit(w.tags, sum(p[0] for p in pts) / len(pts), sum(p[1] for p in pts) / len(pts))


if __name__ == "__main__":
    with open(sys.argv[2], "w", encoding="utf-8") as f:
        h = H(f); h.apply_file(sys.argv[1], locations=True)
    print("poi", h.n)
