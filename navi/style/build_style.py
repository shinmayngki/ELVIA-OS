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
GLYPHS = "https://protomaps.github.io/basemaps-assets/fonts/{fontstack}/{range}.pbf"  # 웹 미리보기용. 앱은 내장 글리프(style/glyphs)를 기기 안 서버로 바꿔 씀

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
}

# ── 확정 디자인(ELVIA Navigation Signature)의 지도 테마 5종 ── navi/design/signature/project/Map.dc.html 값 그대로
_D = {
 "day": dict(land='#EDF1F4', block='#E3E9EE', bldg='#D5DDE4', park='#CDEBD8', road='#FFFFFF', major='#F9FBFC', water='#9FCBF0', shore='#88BBE6', waterText='#2E6FA6', route='#19D195', lane='#B9C4CE', bldgSide='#C3CDD6', tree='#B5DEC3', minorCase='#D3DCE4', artCase='#C3CDD6', hwFill='#FCE7A6', hwCase='#E0BF66', label='#3C4A57', halo='#FFFFFF', parkText='#2F8A57', b3top='#F4F7FA', b3side='#C9D3DC', b3front='#DDE4EA'),
 "night": dict(land='#0F171F', block='#141E27', bldg='#1A2631', park='#132A21', road='#24313D', major='#2C3B49', water='#0D2840', shore='#163A58', waterText='#6E9CC4', route='#2EE6A6', lane='#4A5A68', bldgSide='#121B23', tree='#18372A', minorCase='#1C2731', artCase='#18222B', hwFill='#5A4A24', hwCase='#3A3018', label='#B8C6D2', halo='#0F171F', parkText='#5FAF84', b3top='#2A3846', b3side='#1A242E', b3front='#222E3A'),
}
_DV = {  # 테마별 덮어쓰기 (낮, 밤) — 바꿨을 때 한눈에 다르게 보이도록 바탕·도로·고속도로·물 색을 크게 다르게
 "default": ({}, {}),
 # 고대비: 흰 바탕 + 진한 도로 테두리 + 진한 파랑 고속도로 / 밤은 완전 검정 + 밝은 도로 + 노란 고속도로
 "contrast": (dict(land='#FFFFFF', block='#F2F4F6', bldg='#E1E5EA', road='#FFFFFF', major='#FFFFFF', minorCase='#8C97A3', artCase='#5D6975', hwFill='#2F6FD6', hwCase='#163F86',
                   water='#5FA8EE', shore='#1F6FC0', waterText='#0F4C8A', lane='#5D6975', label='#0B1117', halo='#FFFFFF', park='#BDE8C9'),
              dict(land='#000000', block='#06090C', bldg='#10161C', road='#5C6B7A', major='#9AA9B8', minorCase='#2A333C', artCase='#3A4651', hwFill='#F2C230', hwCase='#8A6A0E',
                   water='#00376A', shore='#0B5BA8', waterText='#8CC4FF', label='#FFFFFF', halo='#000000', lane='#7A8896')),
 # 단순하게: 회색 한 톤, 건물·공원 색을 거의 없애 길만 보이게
 "simple": (dict(land='#F1F2F3', block='#F1F2F3', bldg='#F1F2F3', b3top='#F1F2F3', b3front='#ECEDEE', b3side='#E2E4E6', park='#E8ECE9', tree='#E8ECE9', water='#C9D3DC', shore='#B5C1CC',
                 road='#FFFFFF', major='#FFFFFF', minorCase='#D9DCDF', artCase='#C4C8CC', hwFill='#D5D9DE', hwCase='#A9B0B8', label='#4A5056', parkText='#6E7A72', waterText='#5F7385'),
            dict(land='#16181A', block='#16181A', bldg='#16181A', b3top='#1E2023', b3front='#1A1C1F', b3side='#121416', park='#181C1A', tree='#181C1A', water='#20272E', shore='#2A333C',
                 road='#2E3236', major='#3A3F44', minorCase='#202326', artCase='#25292D', hwFill='#4A5056', hwCase='#2C3034', label='#B4BAC0', halo='#16181A')),
 # 따뜻한 색: 베이지 바탕 + 주황 고속도로 + 갈색 글자
 "warm": (dict(land='#F4EBDC', block='#EBDFCB', bldg='#DFCDB2', b3top='#F3E7D4', b3front='#E6D6BE', b3side='#CDB797', park='#D5E4BC', tree='#C3D9A6', road='#FFFDF8', major='#FFF6E6',
               minorCase='#DCCBB0', artCase='#C9AE86', hwFill='#F4A259', hwCase='#C46F23', water='#9CC9E3', shore='#7DB3D4', label='#5A3E24', halo='#FFF9EF', waterText='#2F6A8C', parkText='#4E7A32', lane='#C2A47E'),
          dict(land='#1C150F', block='#251C14', bldg='#30251A', b3top='#3E3022', b3front='#352A1E', b3side='#231A12', park='#1E2715', tree='#22301A', road='#47392B', major='#5A4733',
               minorCase='#2E241A', artCase='#3A2D1F', hwFill='#B5652A', hwCase='#6E3A14', water='#14293A', shore='#1E3D55', label='#E8D2B8', halo='#1C150F', lane='#6B563F')),
 # 순정: 차가운 회청색 (차량 순정 내비 느낌)
 "oem": (dict(land='#DDE3E9', block='#D2D9E0', bldg='#C3CCD5', bldgSide='#AEB9C4', park='#C7DFCF', road='#FFFFFF', major='#FFFFFF', minorCase='#C2CBD4', artCase='#A9B5C1', hwFill='#E4ECF4', hwCase='#7F90A2', water='#9DC0DE', shore='#7FA8CC', waterText='#3F6688', label='#36414C', halo='#FFFFFF', b3top='#F7F9FB', b3side='#AEB9C4', b3front='#D3DAE1', parkText='#3F7A55', lane='#94A3B2'),
         dict(land='#0A0F14', block='#0F161D', bldg='#151E27', bldgSide='#0C1218', park='#0F1C17', road='#1E2833', major='#26323E', minorCase='#141C24', artCase='#121920', hwFill='#2E3B49', hwCase='#1A232D', water='#0B1A28', shore='#12283C', waterText='#4E7090', label='#9AA8B5', halo='#0A0F14', b3top='#24303C', b3side='#111921', b3front='#1B2530', parkText='#4F8A6A', lane='#3C4956')),
 # 선명하게: 진한 초록 공원·파란 물·노란 고속도로·주황 간선도로 (색으로 길 종류가 바로 구분)
 "vivid": (dict(land='#F7F7F2', block='#EFEFE8', bldg='#E2E1D8', park='#A9DDA0', tree='#8FCF86', water='#6EC1F5', shore='#3FA4E6', waterText='#11609A', road='#FFFFFF', major='#FFD9A0', artCase='#E0A24A',
                minorCase='#D8D8CF', hwFill='#FFD23F', hwCase='#D49A00', label='#222222', halo='#FFFFFF', parkText='#1E7A2E'),
           dict(land='#101418', block='#151A20', bldg='#1D242C', park='#123B1E', tree='#164A24', water='#08355E', shore='#0E5798', waterText='#7CC4FF', road='#2C343D', major='#7A5426', artCase='#4A3216',
                minorCase='#1E252C', hwFill='#C89A12', hwCase='#6E5408', label='#F0F0F0', halo='#101418')),
 # 보라 밤: 낮은 라벤더, 밤은 짙은 보라 + 분홍빛 고속도로
 "violet": (dict(land='#EEEAF6', block='#E5E0F0', bldg='#D8D1E8', b3top='#F3F0FA', b3front='#DED8EC', b3side='#C4BBDB', park='#D3E6D6', water='#B3C4F0', shore='#8EA5E6', road='#FFFFFF', major='#FFFFFF',
                 minorCase='#D2CBE2', artCase='#B9AED6', hwFill='#C9B3F2', hwCase='#8A6FCB', label='#3B3155', halo='#FFFFFF', waterText='#3F55A8', lane='#A89CC8'),
            dict(land='#120E1F', block='#181329', bldg='#211A36', b3top='#2E2548', b3front='#271F3F', b3side='#18122A', park='#13221F', water='#141C45', shore='#22307A', road='#2C2443', major='#3A3058',
                 minorCase='#1D1730', artCase='#251E3B', hwFill='#8E5BD6', hwCase='#4E2F86', label='#D8CFF0', halo='#120E1F', waterText='#8EA0F0', lane='#4D4270')),
}
DESIGN_THEMES = {"default": "ELVIA 기본", "contrast": "고대비", "simple": "단순하게", "warm": "따뜻한 색", "oem": "순정", "vivid": "선명하게", "violet": "보라"}


def _mix(a, b, f):
    ca = [int(a[i:i + 2], 16) for i in (1, 3, 5)]; cb = [int(b[i:i + 2], 16) for i in (1, 3, 5)]
    return "#%02X%02X%02X" % tuple(round(x + (y - x) * f) for x, y in zip(ca, cb))


def design_theme(name, night):
    m = dict(_D["night" if night else "day"]); m.update(_DV[name][1 if night else 0])
    return dict(
        bg=m["land"], residential=m["block"], commercial=m["block"], industrial=m["block"],
        park=m["park"], wood=m["tree"], grass=m["park"], sand=_mix(m["land"], "#E8DFC8" if not night else "#2A2418", .3),
        school=m["block"], hospital=m["block"], water=m["water"], water_line=m["shore"], building=m["bldg"],
        building_top=m["b3top"], building_side=m["b3side"], boundary=m["lane"],
        rail=m["lane"], tunnel_alpha=0.55, building_alpha=0.92 if not night else 0.7,
        bld_low=m["bldg"], bld_mid=m["b3front"], bld_high=m["b3top"], shore=m["shore"], glow=m["route"], glow_alpha=0.0,
        sky=_mix(m["land"], "#CFE3F5" if not night else "#05080C", .5), horizon=m["land"], fog=m["land"], bridge_shadow=m["bldgSide"],
        motorway=m["hwFill"], motorway_case=m["hwCase"], trunk=m["major"], trunk_case=m["artCase"],
        primary=m["major"], primary_case=m["artCase"], secondary=m["road"], secondary_case=m["minorCase"],
        minor=m["road"], minor_case=m["minorCase"], service=m["road"],
        label=m["label"], label_minor=_mix(m["label"], m["land"], .25), halo=m["halo"], road_label=m["label"],
        water_label=m["waterText"], poi_label=m["label"], shield="#FFFFFF" if not night else "#22303C",
        shield_text="#2D4F86" if not night else "#CFE0F0", city_label=_mix(m["label"], "#000000" if not night else "#FFFFFF", .35),
        flat_bld=m["bldg"], flat_bld_line=m["b3side"],
        route=dict(line=m["route"], case=_mix(m["route"], "#000000", .3), done=m["lane"], arrow_case=_mix(m["route"], "#000000", .6)),
    )


for _n in DESIGN_THEMES:
    THEMES[f"{_n}-day"] = design_theme(_n, False)
    THEMES[f"{_n}-night"] = design_theme(_n, True)

# 0.2.46 높은 건물은 낮춰 그림: 25m까지는 그대로, 그 위는 40%만. 앞 건물이 달릴 길을 가리지 않게 (색은 실제 높이대로). 앱의 목적지 건물(NaviMap.markBuilding)과 같은 식
_H = ["coalesce", ["get", "render_height"], 6]
_B = ["coalesce", ["get", "render_min_height"], 0]
LOW, LOW_BASE = (["case", ["<=", x, 25], x, ["+", 15, ["*", 0.4, x]]] for x in (_H, _B))
STATION = ["case", ["==", ["slice", ["coalesce", ["get", "name:ko"], ["get", "name"]], ["-", ["length", ["coalesce", ["get", "name:ko"], ["get", "name"]]], 1]], "역"],
           ["coalesce", ["get", "name:ko"], ["get", "name"]], ["concat", ["coalesce", ["get", "name:ko"], ["get", "name"]], "역"]]
NAME = ["coalesce", ["get", "name:ko"], ["get", "name"]]
FONT = ["Noto Sans Regular"]
FONT_B = ["Noto Sans Medium"]
FONT_X = ["Noto Sans Bold"]   # 이름에 Bold가 있으면 지도 엔진이 한글을 굵게 그림(도로 이름용)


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
    theme: day/night = 블루 테마, {default|contrast|simple|warm|oem}-{day|night} = 확정 디자인 지도 테마 (지도 설정에서 선택)"""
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
    # 0.2.46 일방통행: 골목·작은 길을 가까이 볼 때만. 고속도로·나뉜 큰길은 당연해서 뺌
    L += [{"id": "oneway", "type": "symbol", "source": "omt", "source-layer": "transportation", "minzoom": 16.4,
           "filter": ["all", cls("minor", "tertiary"), ["==", ["get", "oneway"], 1], ["!=", ["get", "ramp"], 1], brunnel("tunnel", True)],
           "layout": {"symbol-placement": "line", "symbol-spacing": 130, "icon-image": "oneway", "icon-size": z(16.4, 0.7, 18, 1.1),
                      "icon-rotation-alignment": "map", "icon-pitch-alignment": "map", "icon-allow-overlap": True, "icon-ignore-placement": True},
           "paint": {"icon-opacity": z(16.4, 0, 16.7, 0.9)}}]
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
             "fill-extrusion-height": ["interpolate", ["linear"], ["zoom"], 15, 0, 15.5, LOW],   # 0.2.46 갑자기 나타나지 않고 솟아오르게
             "fill-extrusion-base": ["interpolate", ["linear"], ["zoom"], 15, 0, 15.5, LOW_BASE],
             "fill-extrusion-opacity": 1 if t["building_alpha"] > .9 else t["building_alpha"]}},   # 0.2.42 낮에는 불투명(두 번 그리지 않아 가벼움)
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
        # 일반 가게: 도로 이름·체인점보다 아래라 자리가 모자라면 양보. 배율 조건은 filter의 ["zoom"]이 정수로만 계산되어 minzoom으로 둠.
        # 얼마나 보일지는 앱이 설정·속도에 맞춰 바꿈 (StoreLabels.kt)
        {"id": "store-more", "type": "symbol", "source": "stores", "source-layer": "stores", "minzoom": 16.2,
         "filter": ["all", ["!", ["in", ["get", "icon"], ["literal", ["poi-fuel", "poi-charging"]]]], [">", ["get", "rank"], 4]],
         "layout": {"icon-image": STORE_ICON, "icon-size": z(16, 0.8, 18, 1.0),
                    "text-field": STORE_NAME, "text-font": FONT, "text-size": 11.5, "text-max-width": 8,
                    "text-anchor": "top", "text-offset": [0, 1.25], "text-optional": True,
                    "icon-padding": 6, "symbol-sort-key": ["get", "rank"]},
         "paint": {"text-color": t["poi_label"], "text-halo-color": t["halo"], "text-halo-width": 1.4}},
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
        # 상가정보 가게 (카페·음식점·편의점·병원·약국·숙박): 유명 체인점(rank 4 이하). 일반 가게는 store-more
        {"id": "store-poi", "type": "symbol", "source": "stores", "source-layer": "stores", "minzoom": 15.2,
         "filter": ["all", ["!", ["in", ["get", "icon"], ["literal", ["poi-fuel", "poi-charging"]]]], ["<=", ["get", "rank"], 4]],
         "layout": {"icon-image": STORE_ICON, "icon-size": z(16, 0.8, 18, 1.0),
                    "text-field": STORE_NAME, "text-font": FONT, "text-size": 11.5, "text-max-width": 8,
                    "text-anchor": "top", "text-offset": [0, 1.25], "text-optional": True,
                    "icon-padding": 6, "symbol-sort-key": ["get", "rank"]},
         "paint": {"text-color": t["poi_label"], "text-halo-color": t["halo"], "text-halo-width": 1.4}},
        # POI: 운전에 중요한 곳(주유·충전·주차·휴게소)은 15부터, 나머지는 16부터
        {"id": "poi", "type": "symbol", "source": "omt", "source-layer": "poi", "minzoom": 15,
         "filter": ["all", ["!=", POI_ICON, ""], ["!=", ["get", "class"], "railway"], ["!", ["in", POI_ICON, ["literal", STORE_ICONS]]],
                    ["any", ["in", POI_ICON, ["literal", ["poi-fuel", "poi-charging", "poi-rest"]]],
                     ["all", [">=", ["zoom"], 16], ["<=", ["get", "rank"], 8],
                      ["any", ["!", ["in", POI_ICON, ["literal", ["poi-parking", "poi-bus", "poi-train"]]]],
                       [">=", ["zoom"], 17.5]]]]],
         "layout": {"icon-image": POI_ICON_B, "icon-size": z(15, 0.8, 18, 1.0),
                    "text-field": NAME, "text-font": FONT, "text-size": 11.5, "text-max-width": 8,
                    "text-anchor": "top", "text-offset": [0, 1.25], "text-optional": True,
                    "icon-padding": 6, "symbol-sort-key": ["get", "rank"]},
         "paint": {"text-color": t["poi_label"], "text-halo-color": t["halo"], "text-halo-width": 1.4}},
        # 0.2.46 역 이름: 길을 찾을 때 기준이 되는 곳이라 일찍부터, 가게보다 크게
        {"id": "station", "type": "symbol", "source": "omt", "source-layer": "poi", "minzoom": 14,
         "filter": ["all", cls("railway"), ["in", ["get", "subclass"], ["literal", ["station", "subway", "halt"]]], ["any", ["has", "name"], ["has", "name:ko"]]],
         "layout": {"icon-image": "poi-train", "icon-size": z(14, 0.75, 17, 1.05),
                    "text-field": STATION, "text-font": FONT_B, "text-size": z(14, 12, 17, 15), "text-max-width": 9,
                    "text-anchor": "top", "text-offset": [0, 1.2], "icon-padding": 12, "text-padding": 6,
                    "symbol-sort-key": ["get", "rank"]},
         "paint": {"text-color": "#1E5FC2" if light else "#9CC2FF", "text-halo-color": t["halo"], "text-halo-width": 1.8}},
        {"id": "place-minor", "type": "symbol", "source": "omt", "source-layer": "place", "minzoom": 12,
         "filter": cls("suburb", "quarter", "village"),
         "layout": {"text-field": NAME, "text-font": FONT, "text-size": z(12, 11, 16, 14),
                    "text-max-width": 7},
         "paint": {"text-color": t["label_minor"], "text-halo-color": t["halo"], "text-halo-width": 1.5}},
        # 0.2.42 도로 이름: 굵고 크게, 3D에서도 바닥에 눕히지 않고 세워서 그림(눕히면 멀수록 납작해져 못 읽었음).
        # 가게·동네 이름보다 먼저 자리를 잡고, 큰길일수록 우선. 3D에서 가로로 세우는 것은 앱이 기울기에 맞춰 바꿈(NaviMap.applyRoadNames)
        {"id": "road-name", "type": "symbol", "source": "omt", "source-layer": "transportation_name",
         "minzoom": 13, "filter": ["!", cls("rail", "transit", "path", "service", "track")],
         "layout": {"text-field": NAME, "text-font": FONT_X, "symbol-placement": "line",
                    "text-pitch-alignment": "viewport", "text-size": z(13, 13, 16, 16, 18, 18), "text-max-angle": 30,
                    "symbol-spacing": 650, "text-padding": 10,
                    "symbol-sort-key": ["match", ["get", "class"], "motorway", 0, "trunk", 1, "primary", 2, "secondary", 3, "tertiary", 4, 5]},
         "paint": {"text-color": t["city_label"], "text-halo-color": t["halo"], "text-halo-width": 2.2}},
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
                l["filter"] = ["all", ["!=", POI_ICON, ""], ["!=", ["get", "class"], "railway"], ["!", ["in", POI_ICON, ["literal", STORE_ICONS]]],
                               ["any", ["in", POI_ICON, ["literal", ["poi-fuel", "poi-charging", "poi-rest"]]],
                                ["all", [">=", ["zoom"], 16], ["<=", ["get", "rank"], 30],
                                 ["any", ["!", ["in", POI_ICON, ["literal", ["poi-bus", "poi-train"]]]], [">=", ["zoom"], 17.5]]]]]
                l["layout"]["text-size"] = z(15, 12, 18, 15)
                l["layout"]["icon-size"] = z(15, 0.9, 18, 1.15)
            if l["id"] in ("store-poi", "store-more"):
                l["layout"]["text-size"] = z(15.2, 12, 18, 15)
                l["layout"]["icon-size"] = z(15.2, 0.85, 18, 1.15)
    return {
        "version": 8,
        "name": f"ELVIA {DESIGN_THEMES.get(theme.rsplit('-', 1)[0], '블루')} {'Day' if light else 'Night'}",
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
