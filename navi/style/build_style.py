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
SPRITE = "asset://sprite-{theme}"          # 앱에서는 내장 자산, 미리보기에서는 서버 주소로 교체
CAMERAS = "asset://kr-cameras.geojson"
STORES = "pmtiles://kr-stores.pmtiles"      # navi-stores Release (소상공인 상가정보)      # navi-cameras Release 결과물
GLYPHS = "https://protomaps.github.io/basemaps-assets/fonts/{fontstack}/{range}.pbf"  # 앱 배포 시 내장 예정

THEMES = {
    "day": dict(
        bg="#E9EDF2", residential="#E3E8EE", commercial="#E0E4EC", industrial="#E1E3E8",
        park="#CFE3D4", wood="#C3DACB", grass="#D7E7DA", sand="#ECEAE2", school="#E5E3EC",
        hospital="#EBE1E4", water="#A8C3DC", water_line="#8FB0D0", building="#DDE2E9",
        building_top="#EEF1F5", building_side="#D2D8E1", boundary="#9AA6B8",
        rail="#B9C1CC", tunnel_alpha=0.55, building_alpha=0.92,
        bld_low="#D6DCE5", bld_mid="#E2E7EE", bld_high="#F1F4F9", shore="#8DB1D6", glow="#6F96D0", glow_alpha=0.0,
        sky="#C9DCF3", horizon="#EEF3FA", fog="#E6ECF4", bridge_shadow="#9AA7BA",
        motorway="#8FAED4", motorway_case="#6F8FB8", trunk="#FFFFFF", trunk_case="#AEBACB",
        primary="#FFFFFF", primary_case="#B9C3D1", secondary="#FFFFFF", secondary_case="#C3CBD7",
        minor="#FFFFFF", minor_case="#CDD3DC", service="#F7F8FA",
        label="#334055", label_minor="#56637A", halo="#F4F6F9", road_label="#3F4B5E",
        water_label="#5B7FA6", poi_label="#5A6578", shield="#FFFFFF", shield_text="#2D4F86",
        city_label="#1F2A3B",
    ),
    "night": dict(
        bg="#0E1424", residential="#111829", commercial="#121A2C", industrial="#111726",
        park="#0F222B", wood="#0D2029", grass="#11232C", sand="#16192A", school="#141A2E",
        hospital="#171A2D", water="#1A2B4C", water_line="#23396A", building="#1A2234",
        building_top="#26314A", building_side="#161D2E", boundary="#3D4B6E",
        rail="#2A3450", tunnel_alpha=0.5, building_alpha=0.66,
        bld_low="#141A2C", bld_mid="#1A2338", bld_high="#24304D", shore="#2F4C84", glow="#4F82D8", glow_alpha=0.55,
        sky="#070C1A", horizon="#1F2F5C", fog="#0E1424", bridge_shadow="#05080F",
        motorway="#3F6DB0", motorway_case="#2B4F86", trunk="#435276", trunk_case="#202A44",
        primary="#3B4A6D", primary_case="#1D2640", secondary="#2D3957", secondary_case="#1B233B",
        minor="#263150", minor_case="#182037", service="#1F2944",
        label="#C3D0E6", label_minor="#8E9CB8", halo="#0E1424", road_label="#AEBBD3",
        water_label="#7F9FD0", poi_label="#93A2BF", shield="#22345A", shield_text="#BFD3F5",
        city_label="#E2E9F5",
    ),
    # ── 시그니처 (처음 디자인: ELVIA Navigation Signature) ── 밝은 회백색 바탕, 흰 도로, 연두 공원, 하늘색 물, 초록 경로
    "sig-day": dict(
        bg="#EEF1F1", residential="#ECEFEF", commercial="#EAEDEE", industrial="#E8EBEC",
        park="#CDEBD3", wood="#C1E4C9", grass="#D5EEDA", sand="#EFEDE6", school="#E9ECEA",
        hospital="#EEE8E9", water="#AFD8F2", water_line="#93C6EA", building="#E1E5E7",
        building_top="#F4F6F7", building_side="#D9DEE2", boundary="#A9B1B8",
        rail="#C3C9CE", tunnel_alpha=0.55, building_alpha=0.9,
        bld_low="#DEE2E5", bld_mid="#E6E9EC", bld_high="#F1F3F5", shore="#8FC3E7", glow="#6F96D0", glow_alpha=0.0,
        sky="#DCEAF2", horizon="#F3F6F7", fog="#EEF1F1", bridge_shadow="#A7B0B8",
        motorway="#FFFFFF", motorway_case="#C4CCD3", trunk="#FFFFFF", trunk_case="#CBD2D8",
        primary="#FFFFFF", primary_case="#D0D6DB", secondary="#FFFFFF", secondary_case="#D5DADF",
        minor="#FFFFFF", minor_case="#DCE0E4", service="#F8F9F9",
        label="#2D3338", label_minor="#5D656C", halo="#F7F9F9", road_label="#4A5157",
        water_label="#4A8CBE", poi_label="#5B646E", shield="#FFFFFF", shield_text="#2D4F86",
        city_label="#1E2327", flat_bld="#DCE1E4", flat_bld_line="#CBD1D6",
        route=dict(line="#2FC688", case="#14A06A", done="#B9C1C8", arrow_case="#0E5A3C"),
    ),
    "sig-night": dict(
        bg="#11161D", residential="#131921", commercial="#141A23", industrial="#131820",
        park="#132A22", wood="#112720", grass="#152C24", sand="#1A1C20", school="#161B22",
        hospital="#1B1A1F", water="#163247", water_line="#1E4560", building="#1C222B",
        building_top="#29313C", building_side="#171C24", boundary="#3D4652",
        rail="#2B323C", tunnel_alpha=0.5, building_alpha=0.66,
        bld_low="#161B23", bld_mid="#1C232D", bld_high="#26303C", shore="#25506E", glow="#2FC688", glow_alpha=0.0,
        sky="#0A0E14", horizon="#1D2A33", fog="#11161D", bridge_shadow="#05070A",
        motorway="#4A5566", motorway_case="#262D38", trunk="#3E4756", trunk_case="#1F252F",
        primary="#363E4C", primary_case="#1C222B", secondary="#2D3440", secondary_case="#1A1F27",
        minor="#272E39", minor_case="#181D24", service="#222832",
        label="#D3DAE2", label_minor="#97A1AD", halo="#11161D", road_label="#B4BDC8",
        water_label="#6FA9CF", poi_label="#9BA5B1", shield="#2A3442", shield_text="#CFE0F0",
        city_label="#E8EDF2", flat_bld="#222A34", flat_bld_line="#2E3743",
        route=dict(line="#36D394", case="#0B5A3C", done="#3A4452", arrow_case="#0B4A31"),
    ),
}

NAME = ["coalesce", ["get", "name:ko"], ["get", "name"]]
FONT = ["Noto Sans Regular"]
FONT_B = ["Noto Sans Medium"]


# OpenMapTiles POI -> ELVIA 아이콘 이름 ("" 이면 표시 안 함)
POI_ICON = ["case",
            ["==", ["get", "subclass"], "charging_station"], "poi-charging",
            ["in", ["get", "subclass"], ["literal", ["services", "rest_area"]]], "poi-rest",
            ["match", ["get", "class"],
             "fuel", "poi-fuel", "parking", "poi-parking", "hospital", "poi-hospital",
             "railway", "poi-train", "bus", "poi-bus", "cafe", "poi-cafe",
             ["restaurant", "fast_food"], "poi-food", ["grocery", "shop"], "poi-shop",
             "bank", "poi-bank", "lodging", "poi-lodging", ["school", "college"], "poi-school",
             "police", "poi-police", "toilets", "poi-toilet", "attraction", "poi-attraction", ""]]


sys.path.insert(0, str(Path(__file__).parent / "icons"))
from brands import BRANDS  # noqa: E402


def _brand_hit(name_expr, terms, cat, cat_expr):
    return ["all", ["==", cat_expr, cat], ["any", *[["in", t, name_expr] for t in terms]]]


# 상가정보 가게: 프랜차이즈면 브랜드 색 아이콘 + 지점명 뺀 브랜드 이름, 아니면 업종 아이콘 + 상호명
STORE_ICON = ["case", *[x for bid, _, _, _, terms, cat in BRANDS if cat != "poi-fuel"
                        for x in (_brand_hit(["get", "name"], terms, cat, ["get", "icon"]), bid)], ["get", "icon"]]
STORE_NAME = ["case", *[x for _, label, _, _, terms, cat in BRANDS if cat != "poi-fuel"
                        for x in (_brand_hit(["get", "name"], terms, cat, ["get", "icon"]), label)], ["get", "name"]]
# OSM 주유소: 정유사 색 아이콘 (이름은 그대로)
POI_ICON_B = ["case", *[x for bid, _, _, _, terms, cat in BRANDS if cat == "poi-fuel"
                        for x in (_brand_hit(NAME, terms, cat, POI_ICON), bid)], POI_ICON]

STORE_ICONS = ["poi-cafe", "poi-food", "poi-shop", "poi-hospital", "poi-lodging"]   # 상가정보가 담당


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


BLUE_ROUTE = {"day": dict(line="#3D7BFF", case="#1E4FB5", done="#A9B4C6", arrow_case="#0E2A66"),
              "night": dict(line="#4C8DFF", case="#0B1C46", done="#3A4660", arrow_case="#0E2A66")}


def style(theme, mode="3d"):
    """mode: 3d(기울인 주행, 입체 건물) / 2d(위에서 내려다봄, 평면 건물·큰 글자)
    theme: day/night = 블루 테마, sig-day/sig-night = 시그니처 테마 (지도 설정에서 선택)"""
    t = THEMES[theme]
    light = "night" not in theme                      # 낮/밤 (아이콘·조명용)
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
        {"id": "water-shore", "type": "line", "source": "omt", "source-layer": "water",
         "minzoom": 10, "filter": ["!=", ["get", "brunnel"], "tunnel"],
         "paint": {"line-color": t["shore"], "line-width": z(10, 0.6, 16, 1.8), "line-opacity": 0.8}},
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
    # 밤: 고속도로·간선도로 빛 번짐 (낮에는 투명)
    L += [{"id": f"glow-{c}", "type": "line", "source": "omt", "source-layer": "transportation", "minzoom": 6,
           "filter": ["all", cls(c), brunnel("tunnel", True)],
           "layout": {"line-join": "round", "line-cap": "round"},
           "paint": {"line-color": t["motorway"] if c == "motorway" else t["glow"],
                     "line-width": z(6, 3, 12, 10, 16, 34, 18, 60), "line-blur": z(6, 3, 12, 8, 16, 24, 18, 40),
                     "line-opacity": t["glow_alpha"] * (1 if c == "motorway" else 0.45)}}
          for c in ("trunk", "motorway")]
    L += road_layers(t, "road")
    L += [
        # 건물: 저배율 평면, 15 이상 입체(순정 내비식 3D)
        {"id": "building-flat", "type": "fill", "source": "omt", "source-layer": "building",
         "minzoom": 13, "maxzoom": 15, "paint": {"fill-color": t["building"],
                                                 "fill-outline-color": t["building_side"]}},
        {"id": "building-3d", "type": "fill-extrusion", "source": "omt", "source-layer": "building",
         "minzoom": 15, "paint": {
             "fill-extrusion-color": ["interpolate", ["linear"], ["coalesce", ["get", "render_height"], 6],
                                      0, t["bld_low"], 30, t["bld_mid"], 120, t["bld_high"]],
             "fill-extrusion-vertical-gradient": True,
             "fill-extrusion-height": ["coalesce", ["get", "render_height"], 6],
             "fill-extrusion-base": ["coalesce", ["get", "render_min_height"], 0],
             "fill-extrusion-opacity": t["building_alpha"]}},
    ]
    # 다리 그림자: 고가도로가 떠 있는 느낌
    L += [{"id": "bridge-shadow", "type": "line", "source": "omt", "source-layer": "transportation", "minzoom": 13,
           "filter": ["all", brunnel("bridge"), cls("motorway", "trunk", "primary", "secondary", "tertiary", "minor")],
           "layout": {"line-join": "round"},
           "paint": {"line-color": t["bridge_shadow"], "line-width": z(13, 4, 18, 34), "line-blur": z(13, 2, 18, 10),
                     "line-translate": [0, 4], "line-opacity": 0.45}}]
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
        # 고속도로·국도 번호 방패 (AH 아시안하이웨이 번호와 겹침 번호는 제외)
        *[{"id": f"road-shield-{kind}", "type": "symbol", "source": "omt", "source-layer": "transportation_name",
           "minzoom": minz, "filter": ["all", cls(klass), ["has", "ref"], ["<=", ["get", "ref_length"], 3],
                                       ["!", ["in", "AH", ["get", "ref"]]], ["!", ["in", ";", ["get", "ref"]]]],
           "layout": {"icon-image": ["case", ["<=", ["get", "ref_length"], 2], f"shield-{kind}-2", f"shield-{kind}-3"],
                      "icon-rotation-alignment": "viewport", "text-rotation-alignment": "viewport",
                      "text-field": ["get", "ref"], "text-font": FONT_B, "text-size": 11.5,
                      "text-offset": off, "symbol-placement": "line", "symbol-spacing": spacing,
                      "icon-padding": 30},
           "paint": {"text-color": "#FFFFFF"}}
          for kind, klass, minz, off, spacing in (("mw", "motorway", 7, [0, 0.18], 450),
                                                  ("nr", "trunk", 9, [0, 0.05], 550))],
        # 상가정보 가게 (카페·음식점·편의점·병원·약국·숙박): 프랜차이즈(rank 낮음) 먼저
        {"id": "store-poi", "type": "symbol", "source": "stores", "source-layer": "stores", "minzoom": 16.3,
         "filter": ["all", ["!", ["in", ["get", "icon"], ["literal", ["poi-fuel", "poi-charging"]]]], ["<=", ["get", "rank"], 4]],
         "layout": {"icon-image": STORE_ICON, "icon-size": z(16, 0.8, 18, 1.0),
                    "text-field": STORE_NAME, "text-font": FONT, "text-size": 11.5, "text-max-width": 8,
                    "text-anchor": "top", "text-offset": [0, 1.25], "text-optional": True,
                    "icon-padding": 6, "symbol-sort-key": ["get", "rank"]},
         "paint": {"text-color": t["poi_label"], "text-halo-color": t["halo"], "text-halo-width": 1.4}},
        # POI: 운전에 중요한 곳(주유·충전·주차·휴게소)은 15부터, 나머지는 16부터
        {"id": "poi", "type": "symbol", "source": "omt", "source-layer": "poi", "minzoom": 15,
         "filter": ["all", ["!=", POI_ICON, ""], ["!", ["in", POI_ICON, ["literal", STORE_ICONS]]],
                    ["any", ["in", POI_ICON, ["literal", ["poi-fuel", "poi-charging", "poi-rest"]]],
                     ["all", [">=", ["zoom"], 16], ["<=", ["get", "rank"], 8],
                      ["any", ["!", ["in", POI_ICON, ["literal", ["poi-parking", "poi-bus", "poi-train"]]]],
                       [">=", ["zoom"], 17.5]]]]],
         "layout": {"icon-image": POI_ICON_B, "icon-size": z(15, 0.8, 18, 1.0),
                    "text-field": NAME, "text-font": FONT, "text-size": 11.5, "text-max-width": 8,
                    "text-anchor": "top", "text-offset": [0, 1.25], "text-optional": True,
                    "icon-padding": 6, "symbol-sort-key": ["get", "rank"]},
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
        # 단속카메라 (경찰청 표준데이터): 과속은 제한속도 숫자, 신호는 배지
        {"id": "camera-signal", "type": "symbol", "source": "cameras", "minzoom": 15,
         "filter": ["all", ["==", ["get", "과속경고"], "0"], ["in", "신호", ["get", "단속종류"]]],
         "layout": {"icon-image": "cam-signal", "icon-size": z(15, 0.85, 18, 1.0), "icon-padding": 4}},
        {"id": "camera-speed", "type": "symbol", "source": "cameras", "minzoom": 14,
         "filter": ["==", ["get", "과속경고"], "1"],
         "layout": {"icon-image": "cam-speed", "icon-size": z(14, 0.8, 16, 0.95, 18, 1.05),
                    "text-field": ["get", "제한속도"], "text-font": FONT_B,
                    "text-size": z(14, 10, 16, 12, 18, 13), "text-allow-overlap": True,
                    "icon-allow-overlap": False, "icon-padding": 4, "symbol-sort-key": ["-", 0, ["to-number", ["get", "제한속도"]]]},
         "paint": {"text-color": "#1A2233"}},
    ]
    if mode == "2d":
        L = [l for l in L if l["id"] != "building-3d"]
        for l in L:
            if l["id"] == "building-flat":
                l.pop("maxzoom", None)
                l["paint"] = {"fill-color": t.get("flat_bld", "#D6DCE6" if light else "#222B44"),      # 바탕과 대비를 키움
                              "fill-outline-color": t.get("flat_bld_line", "#C2CAD6" if light else "#2F3A5A"), "fill-antialias": True}
            if l["id"] == "poi":       # 2D는 내려다보는 화면이라 이름을 크게, 가게도 더 많이
                l["filter"] = ["all", ["!=", POI_ICON, ""], ["!", ["in", POI_ICON, ["literal", STORE_ICONS]]],
                               ["any", ["in", POI_ICON, ["literal", ["poi-fuel", "poi-charging", "poi-rest"]]],
                                ["all", [">=", ["zoom"], 16], ["<=", ["get", "rank"], 30],
                                 ["any", ["!", ["in", POI_ICON, ["literal", ["poi-bus", "poi-train"]]]], [">=", ["zoom"], 17.5]]]]]
                l["layout"]["text-size"] = z(15, 12, 18, 15)
                l["layout"]["icon-size"] = z(15, 0.9, 18, 1.15)
            if l["id"] == "road-name":
                l["layout"]["text-size"] = z(13, 11.5, 17, 15, 18, 16)
            if l["id"] == "store-poi":
                l["minzoom"] = 15.6
                l["filter"] = ["!", ["in", ["get", "icon"], ["literal", ["poi-fuel", "poi-charging"]]]]
                l["layout"]["text-size"] = z(15.6, 12, 18, 15)
                l["layout"]["icon-size"] = z(15.6, 0.85, 18, 1.15)
    return {
        "version": 8,
        "name": f"ELVIA {'Signature' if theme.startswith('sig') else 'Blue'} {'Day' if light else 'Night'}",
        "metadata": {"elvia:theme": theme, "elvia:route": t.get("route", BLUE_ROUTE["day" if light else "night"]),
                     "attribution": "© OpenStreetMap contributors"},
        "glyphs": GLYPHS,
        "sprite": SPRITE.format(theme="day" if light else "night"),
        "sources": {"omt": {"type": "vector", "url": TILES,
                            "attribution": "© OpenStreetMap contributors"},
                    "stores": {"type": "vector", "url": STORES, "attribution": "소상공인시장진흥공단 상가정보"},
                    "cameras": {"type": "geojson", "data": CAMERAS,
                                "attribution": "경찰청 단속카메라 표준데이터"}},
        "sky": {"sky-color": t["sky"], "horizon-color": t["horizon"], "fog-color": t["fog"],
                "sky-horizon-blend": 0.6, "horizon-fog-blend": 0.7, "fog-ground-blend": 0.35,
                "atmosphere-blend": ["interpolate", ["linear"], ["zoom"], 0, 1, 10, 1, 12, 0]},
        "light": {"anchor": "viewport", "intensity": 0.3 if light else 0.2,
                  "color": "#FFFFFF" if light else "#C8D3E8", "position": [1.2, 200, 40]},
        "layers": L,
    }


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    for th in THEMES:
        for mode, sfx in (("3d", ""), ("2d", "-2d")):
            s = style(th, mode)
            (OUT / f"elvia-{th}{sfx}.json").write_text(json.dumps(s, ensure_ascii=False, indent=1), encoding="utf-8")
            print(f"elvia-{th}{sfx}.json: {len(s['layers'])} layers")
