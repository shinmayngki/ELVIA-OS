"""ELVIA 내비 지도 스타일 생성기 (MapLibre, OpenMapTiles 규격 PMTiles용)

디자인 방향: 순정 내비 느낌 (플레오스·기아 CCNC 참고) + ELVIA 정체성
  - 낮: 실버 블루 호수 톤. 차분한 회청색 바탕, 흰 도로, 고속도로만 은은한 블루
  - 밤: 인디고 호수 톤. 짙은 남색 바탕, 낮은 대비의 도로, 고속도로는 푸른 빛
  - 살구색·과한 민트 금지, 정보는 주행 중 한눈에 보이는 것만 (POI는 확대 시)

출력: elvia-day.json, elvia-night.json
사용: python build_style.py [OUT_DIR] [TILE_URL]
"""
import json, sys
from pathlib import Path

OUT = Path(sys.argv[1] if len(sys.argv) > 1 else Path(__file__).parent)
TILES = sys.argv[2] if len(sys.argv) > 2 else "pmtiles://korea.pmtiles"
GLYPHS = "https://protomaps.github.io/basemaps-assets/fonts/{fontstack}/{range}.pbf"  # 앱 배포 시 내장 예정

THEMES = {
    "day": dict(
        bg="#E9EDF2", residential="#E3E8EE", commercial="#E0E4EC", industrial="#E1E3E8",
        park="#D5E2D9", wood="#CCDDD2", grass="#D9E5DC", sand="#ECEAE2", school="#E5E3EC",
        hospital="#EBE1E4", water="#A8C3DC", water_line="#8FB0D0", building="#DDE2E9",
        building_top="#EEF1F5", building_side="#D2D8E1", boundary="#9AA6B8",
        rail="#B9C1CC", tunnel_alpha=0.55, building_alpha=0.9,
        motorway="#8FAED4", motorway_case="#6F8FB8", trunk="#FFFFFF", trunk_case="#AEBACB",
        primary="#FFFFFF", primary_case="#B9C3D1", secondary="#FFFFFF", secondary_case="#C3CBD7",
        minor="#FFFFFF", minor_case="#CDD3DC", service="#F7F8FA",
        label="#334055", label_minor="#56637A", halo="#F4F6F9", road_label="#3F4B5E",
        water_label="#5B7FA6", poi_label="#5A6578", shield="#FFFFFF", shield_text="#2D4F86",
        city_label="#1F2A3B",
    ),
    "night": dict(
        bg="#0E1424", residential="#111829", commercial="#121A2C", industrial="#111726",
        park="#102028", wood="#0F1E27", grass="#112029", sand="#16192A", school="#141A2E",
        hospital="#171A2D", water="#1A2B4C", water_line="#23396A", building="#1A2234",
        building_top="#26314A", building_side="#161D2E", boundary="#3D4B6E",
        rail="#2A3450", tunnel_alpha=0.5, building_alpha=0.72,
        motorway="#3F6DB0", motorway_case="#2B4F86", trunk="#435276", trunk_case="#202A44",
        primary="#3B4A6D", primary_case="#1D2640", secondary="#2D3957", secondary_case="#1B233B",
        minor="#263150", minor_case="#182037", service="#1F2944",
        label="#C3D0E6", label_minor="#8E9CB8", halo="#0E1424", road_label="#AEBBD3",
        water_label="#7F9FD0", poi_label="#93A2BF", shield="#22345A", shield_text="#BFD3F5",
        city_label="#E2E9F5",
    ),
}

NAME = ["coalesce", ["get", "name:ko"], ["get", "name"]]
FONT = ["Noto Sans Regular"]
FONT_B = ["Noto Sans Medium"]


def z(*stops, base=1.4):
    """줌별 값: z(10, 1, 18, 20) -> exponential interpolate"""
    return ["interpolate", ["exponential", base], ["zoom"], *stops]


def cls(*names):
    return ["in", ["get", "class"], ["literal", list(names)]]


def brunnel(kind, neg=False):
    e = ["==", ["get", "brunnel"], kind]
    return ["!", e] if neg else e


# 도로 등급별 (OpenMapTiles class, 최소 줌, 선 너비 단계, 테마 색 키)
ROADS = [
    ("service", ["service", "track"], 14, (14, 0.5, 18, 8), "service", "minor_case"),
    ("minor", ["minor"], 12, (12, 0.5, 14, 2.2, 18, 14), "minor", "minor_case"),
    ("tertiary", ["tertiary"], 10, (10, 0.6, 14, 3.5, 18, 18), "secondary", "secondary_case"),
    ("secondary", ["secondary"], 9, (9, 0.7, 14, 4.5, 18, 22), "secondary", "secondary_case"),
    ("primary", ["primary"], 7, (7, 0.6, 14, 6, 18, 26), "primary", "primary_case"),
    ("trunk", ["trunk"], 6, (6, 0.8, 14, 7, 18, 30), "trunk", "trunk_case"),
    ("motorway", ["motorway"], 5, (5, 0.9, 14, 7.5, 18, 32), "motorway", "motorway_case"),
]


def road_layers(t, kind):
    """kind: tunnel / road / bridge 순으로 쌓아야 입체감이 맞다."""
    flt_kind = {"tunnel": brunnel("tunnel"), "bridge": brunnel("bridge"),
                "road": ["all", brunnel("tunnel", True), brunnel("bridge", True)]}[kind]
    case, fill = [], []
    for name, classes, minz, w, col, ccol in ROADS:
        base_f = ["all", cls(*classes), flt_kind]
        stops = list(w)
        case_w = z(*[v + 1.8 if i % 2 else v for i, v in enumerate(stops)])  # 테두리 = 도로 + 1.8px
        paint_c = {"line-color": t[ccol], "line-width": case_w,
                   "line-opacity": t["tunnel_alpha"] if kind == "tunnel" else 1}
        paint_f = {"line-color": t[col], "line-width": z(*stops),
                   "line-opacity": t["tunnel_alpha"] if kind == "tunnel" else 1}
        if kind == "tunnel":
            paint_c["line-dasharray"] = [0.6, 0.4]
        lay = {"line-cap": "butt" if kind == "tunnel" else "round", "line-join": "round"}
        case.append({"id": f"{kind}-{name}-case", "type": "line", "source": "omt",
                     "source-layer": "transportation", "minzoom": max(minz, 10 if name not in ("motorway", "trunk") else minz),
                     "filter": base_f, "layout": lay, "paint": paint_c})
        fill.append({"id": f"{kind}-{name}", "type": "line", "source": "omt",
                     "source-layer": "transportation", "minzoom": minz,
                     "filter": base_f, "layout": lay, "paint": paint_f})
    return case + fill


def style(theme):
    t = THEMES[theme]
    L = [
        {"id": "background", "type": "background", "paint": {"background-color": t["bg"]}},
        {"id": "landuse-residential", "type": "fill", "source": "omt", "source-layer": "landuse",
         "filter": cls("residential", "suburb", "quarter", "neighbourhood"),
         "paint": {"fill-color": t["residential"]}},
        {"id": "landuse-commercial", "type": "fill", "source": "omt", "source-layer": "landuse",
         "minzoom": 12, "filter": cls("commercial", "retail"), "paint": {"fill-color": t["commercial"]}},
        {"id": "landuse-industrial", "type": "fill", "source": "omt", "source-layer": "landuse",
         "minzoom": 12, "filter": cls("industrial", "railway", "garages"), "paint": {"fill-color": t["industrial"]}},
        {"id": "landuse-school", "type": "fill", "source": "omt", "source-layer": "landuse",
         "minzoom": 13, "filter": cls("school", "university", "college", "kindergarten"),
         "paint": {"fill-color": t["school"]}},
        {"id": "landuse-hospital", "type": "fill", "source": "omt", "source-layer": "landuse",
         "minzoom": 13, "filter": cls("hospital"), "paint": {"fill-color": t["hospital"]}},
        {"id": "landcover-wood", "type": "fill", "source": "omt", "source-layer": "landcover",
         "filter": cls("wood", "forest"), "paint": {"fill-color": t["wood"], "fill-opacity": z(6, 0.5, 12, 1)}},
        {"id": "landcover-grass", "type": "fill", "source": "omt", "source-layer": "landcover",
         "filter": cls("grass", "farmland", "wetland"), "paint": {"fill-color": t["grass"], "fill-opacity": 0.7}},
        {"id": "landcover-sand", "type": "fill", "source": "omt", "source-layer": "landcover",
         "filter": cls("sand", "rock"), "paint": {"fill-color": t["sand"]}},
        {"id": "park", "type": "fill", "source": "omt", "source-layer": "park",
         "paint": {"fill-color": t["park"], "fill-opacity": z(6, 0.4, 12, 0.9)}},
        {"id": "landuse-park", "type": "fill", "source": "omt", "source-layer": "landuse",
         "filter": cls("park", "cemetery", "pitch", "playground", "stadium"), "paint": {"fill-color": t["park"]}},
        {"id": "waterway", "type": "line", "source": "omt", "source-layer": "waterway",
         "minzoom": 9, "paint": {"line-color": t["water_line"], "line-width": z(9, 0.5, 14, 2, 18, 6)}},
        {"id": "water", "type": "fill", "source": "omt", "source-layer": "water",
         "filter": ["!=", ["get", "brunnel"], "tunnel"], "paint": {"fill-color": t["water"]}},
        {"id": "aeroway", "type": "line", "source": "omt", "source-layer": "aeroway", "minzoom": 11,
         "filter": ["==", ["geometry-type"], "LineString"],
         "paint": {"line-color": t["minor_case"], "line-width": z(11, 1, 15, 12)}},
        {"id": "boundary-state", "type": "line", "source": "omt", "source-layer": "boundary",
         "filter": ["all", ["<=", ["get", "admin_level"], 4], ["!=", ["get", "maritime"], 1]],
         "paint": {"line-color": t["boundary"], "line-width": z(5, 0.6, 12, 1.4),
                   "line-dasharray": [3, 2], "line-opacity": 0.7}},
    ]
    L += road_layers(t, "tunnel")
    L += [
        {"id": "rail", "type": "line", "source": "omt", "source-layer": "transportation", "minzoom": 11,
         "filter": ["all", cls("rail", "transit"), brunnel("tunnel", True)],
         "paint": {"line-color": t["rail"], "line-width": z(11, 0.6, 16, 2.4)}},
        {"id": "rail-hatch", "type": "line", "source": "omt", "source-layer": "transportation", "minzoom": 14,
         "filter": ["all", cls("rail"), brunnel("tunnel", True)],
         "paint": {"line-color": t["rail"], "line-width": z(14, 4, 18, 8), "line-dasharray": [0.15, 2.5]}},
    ]
    L += road_layers(t, "road")
    L += [
        # 건물: 저배율 평면, 15 이상 입체(순정 내비식 3D)
        {"id": "building-flat", "type": "fill", "source": "omt", "source-layer": "building",
         "minzoom": 13, "maxzoom": 15, "paint": {"fill-color": t["building"],
                                                 "fill-outline-color": t["building_side"]}},
        {"id": "building-3d", "type": "fill-extrusion", "source": "omt", "source-layer": "building",
         "minzoom": 15, "paint": {
             "fill-extrusion-color": ["interpolate", ["linear"], ["coalesce", ["get", "render_height"], 6],
                                      0, t["building_side"], 60, t["building_top"]],
             "fill-extrusion-height": ["coalesce", ["get", "render_height"], 6],
             "fill-extrusion-base": ["coalesce", ["get", "render_min_height"], 0],
             "fill-extrusion-opacity": t["building_alpha"]}},
    ]
    L += road_layers(t, "bridge")
    L += [
        {"id": "water-name", "type": "symbol", "source": "omt", "source-layer": "water_name", "minzoom": 9,
         "filter": ["==", ["geometry-type"], "Point"],
         "layout": {"text-field": NAME, "text-font": FONT, "text-size": z(9, 11, 15, 14)},
         "paint": {"text-color": t["water_label"], "text-halo-color": t["halo"], "text-halo-width": 1.2}},
        {"id": "water-name-line", "type": "symbol", "source": "omt", "source-layer": "water_name", "minzoom": 11,
         "filter": ["==", ["geometry-type"], "LineString"],
         "layout": {"text-field": NAME, "text-font": FONT, "text-size": 12, "symbol-placement": "line"},
         "paint": {"text-color": t["water_label"], "text-halo-color": t["halo"], "text-halo-width": 1.2}},
        {"id": "road-name", "type": "symbol", "source": "omt", "source-layer": "transportation_name",
         "minzoom": 13, "filter": ["!", cls("rail", "transit", "path", "service", "track")],
         "layout": {"text-field": NAME, "text-font": FONT, "symbol-placement": "line",
                    "text-size": z(12, 10.5, 16, 13.5, 18, 15), "text-max-angle": 30,
                    "symbol-spacing": 420, "text-padding": 12},
         "paint": {"text-color": t["road_label"], "text-halo-color": t["halo"], "text-halo-width": 1.6}},
        # 고속도로 번호 (아이콘 없이 박스형 텍스트 - 이후 ELVIA 실드 아이콘으로 교체 예정)
        {"id": "road-shield", "type": "symbol", "source": "omt", "source-layer": "transportation_name",
         "minzoom": 8, "filter": ["all", cls("motorway", "trunk"), ["has", "ref"], ["<=", ["get", "ref_length"], 4]],
         "layout": {"text-field": ["get", "ref"], "text-font": FONT_B, "text-size": 11,
                    "symbol-placement": "line", "symbol-spacing": 500, "text-rotation-alignment": "viewport",
                    "text-padding": 20},
         "paint": {"text-color": t["shield_text"], "text-halo-color": t["shield"], "text-halo-width": 3}},
        {"id": "poi", "type": "symbol", "source": "omt", "source-layer": "poi", "minzoom": 16,
         "filter": ["all", ["<=", ["get", "rank"], 10],
                    cls("fuel", "parking", "hospital", "railway", "bus", "shop", "grocery", "cafe",
                        "restaurant", "fast_food", "bank", "town_hall", "school", "college", "lodging",
                        "attraction", "charging_station")],
         "layout": {"text-field": NAME, "text-font": FONT, "text-size": 11.5, "text-max-width": 8,
                    "text-padding": 16},
         "paint": {"text-color": t["poi_label"], "text-halo-color": t["halo"], "text-halo-width": 1.4}},
        {"id": "place-minor", "type": "symbol", "source": "omt", "source-layer": "place", "minzoom": 12,
         "filter": cls("suburb", "quarter", "village"),
         "layout": {"text-field": NAME, "text-font": FONT, "text-size": z(12, 11, 16, 14),
                    "text-max-width": 7},
         "paint": {"text-color": t["label_minor"], "text-halo-color": t["halo"], "text-halo-width": 1.5}},
        {"id": "place-town", "type": "symbol", "source": "omt", "source-layer": "place", "minzoom": 8,
         "maxzoom": 15, "filter": cls("town"),
         "layout": {"text-field": NAME, "text-font": FONT_B, "text-size": z(8, 11, 13, 15)},
         "paint": {"text-color": t["label"], "text-halo-color": t["halo"], "text-halo-width": 1.6}},
        {"id": "place-city", "type": "symbol", "source": "omt", "source-layer": "place", "minzoom": 5,
         "maxzoom": 14, "filter": cls("city"),
         "layout": {"text-field": NAME, "text-font": FONT_B, "text-size": z(5, 12, 10, 18, 13, 20),
                    "symbol-sort-key": ["get", "rank"]},
         "paint": {"text-color": t["city_label"], "text-halo-color": t["halo"], "text-halo-width": 2}},
    ]
    return {
        "version": 8,
        "name": f"ELVIA {'Day' if theme == 'day' else 'Night'}",
        "metadata": {"elvia:theme": theme, "attribution": "© OpenStreetMap contributors"},
        "glyphs": GLYPHS,
        "sources": {"omt": {"type": "vector", "url": TILES,
                            "attribution": "© OpenStreetMap contributors"}},
        "light": {"anchor": "viewport", "intensity": 0.3 if theme == "day" else 0.2,
                  "color": "#FFFFFF" if theme == "day" else "#C8D3E8", "position": [1.2, 200, 40]},
        "layers": L,
    }


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    for th in THEMES:
        s = style(th)
        (OUT / f"elvia-{th}.json").write_text(json.dumps(s, ensure_ascii=False, indent=1), encoding="utf-8")
        print(f"elvia-{th}.json: {len(s['layers'])} layers")
