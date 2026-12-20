#!/usr/bin/env python3
"""ELVIA 내비 차선 정보 색인 만들기 (OSM turn:lanes, ODbL 1.0 — 앱에 '© OpenStreetMap contributors' 표시).

입력: 도로만 거른 OSM pbf (kr-roads.osm.pbf, 릴리스 자산)
출력: TSV  way_id \t 끝점 위도 \t 끝점 경도 \t 차선(| 구분, 각 차선은 ; 구분 방향)
  - 진행 방향 끝(교차로 쪽)의 좌표를 함께 적어, 앱에서 '회전 직전 도로의 끝 = 회전 지점'일 때만 보여 줌
  - 일방통행(oneway=yes/-1, 고속도로·램프)은 turn:lanes, 양방향은 turn:lanes:forward / :backward
사용: python3 build_lanes.py kr-roads.osm.pbf kr-lanes.tsv
"""
import sys
import osmium

ONEWAY_CLASSES = {"motorway", "motorway_link", "trunk_link", "primary_link", "secondary_link", "tertiary_link"}
OK = {"left", "slight_left", "sharp_left", "through", "right", "slight_right", "sharp_right", "reverse",
      "merge_to_left", "merge_to_right", "none", ""}


def clean(v):
    lanes = []
    for lane in v.split("|"):
        dirs = [d.strip() for d in lane.split(";")]
        dirs = [d for d in dirs if d in OK]
        lanes.append(";".join(d for d in dirs if d) or "none")
    if not 1 <= len(lanes) <= 12:
        return None
    if all(l == "none" for l in lanes):
        return None
    return "|".join(lanes)


class H(osmium.SimpleHandler):
    def __init__(self, out):
        super().__init__()
        self.out = out
        self.n = 0

    def way(self, w):
        t = w.tags
        if "highway" not in t:
            return
        nodes = w.nodes
        if len(nodes) < 2:
            return
        try:
            first = (nodes[0].lat, nodes[0].lon)
            last = (nodes[-1].lat, nodes[-1].lon)
        except osmium.InvalidLocationError:
            return
        oneway = t.get("oneway", "")
        if oneway in ("yes", "true", "1") or (oneway == "" and (t.get("highway") in ONEWAY_CLASSES or t.get("junction") == "roundabout")):
            rows = [("turn:lanes", last)]
        elif oneway == "-1":
            rows = [("turn:lanes", first)]
        else:
            rows = [("turn:lanes:forward", last), ("turn:lanes:backward", first)]
        for key, end in rows:
            v = t.get(key)
            if not v:
                continue
            c = clean(v)
            if c:
                self.out.write(f"{w.id}\t{end[0]:.6f}\t{end[1]:.6f}\t{c}\n")
                self.n += 1


def main(src, dst):
    with open(dst, "w", encoding="utf-8") as out:
        h = H(out)
        h.apply_file(src, locations=True)
    print(f"lanes rows: {h.n}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
