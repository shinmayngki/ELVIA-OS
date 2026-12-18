"""확정 디자인 '01 주행 안내' 화면에 실제 지도 렌더와 실제 경로 값(회전·거리·도착·단속카메라)을 넣어 합성"""
import base64, json, math, sys
from pathlib import Path
from playwright.sync_api import sync_playwright
D = Path(__file__).resolve().parent.parent
maps, routes, out = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3]); out.mkdir(parents=True, exist_ok=True)
cams = json.loads((routes / "cams.geojson").read_text())["features"]
VIEWS = {  # 렌더 이름: (경로, 내 위치 s, 다음 회전 좌표 index, 속도, 제한속도, 시각)
    "20_guide_city": ("city_cityhall_to_gangnam", 267, 7, 32, 50, "14:36"),
    "21_guide_residential": ("residential_suwon_school_to_station", 815, 8, 38, 50, "14:36"),
    "22_guide_highway": ("highway_pangyo_to_yeongtong", 600, 19, 62, 60, "14:36"),
}
ARROW = {  # 64x64 (디자인 우회전 아이콘 기준)
    2: "M18 58V32a10 10 0 0 1 10-10h14V12l16 16-16 16V34H30v24z", 3: "M18 58V32a10 10 0 0 1 10-10h14V12l16 16-16 16V34H30v24z",
    1: "M20 58V38c0-8 4-13 10-17l8-5-4-6h20v20l-6-4-8 5c-4 3-8 6-8 10v17z",
    7: "M20 58V38c0-8 4-13 10-17l8-5-4-6h20v20l-6-4-8 5c-4 3-8 6-8 10v17z",
    0: "M26 58V26H14L32 6l18 20H38v32z", 4: "M32 4a16 16 0 0 1 16 16c0 12-16 30-16 30S16 32 16 20A16 16 0 0 1 32 4zm0 9a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM14 60h36",
}
for k in (-1, -2, -3, -7): ARROW[k] = ARROW[-k]
MIRROR = {-1, -2, -3, -7}


def m(a, b): return math.hypot((b[1] - a[1]) * 111320, (b[0] - a[0]) * 111320 * math.cos(math.radians(a[1])))


def fmt(d): return (f"{d / 1000:.1f}", "km") if d >= 1000 else (str(int(round(d / 10) * 10)), "m")


def next_camera(c, cum, s):
    best = None
    lo = min(p[0] for p in c) - .002; hi = max(p[0] for p in c) + .002; lo2 = min(p[1] for p in c) - .002; hi2 = max(p[1] for p in c) + .002
    for f in cams:
        x, y = f["geometry"]["coordinates"]
        if not (lo < x < hi and lo2 < y < hi2): continue
        for i in range(len(c) - 1):
            if cum[i + 1] < s: continue
            a, b = c[i], c[i + 1]; kx = 111320 * math.cos(math.radians(a[1]))
            bx, by = (b[0] - a[0]) * kx, (b[1] - a[1]) * 111320; px, py = (x - a[0]) * kx, (y - a[1]) * 111320
            l2 = bx * bx + by * by; t = max(0, min(1, (px * bx + py * by) / l2)) if l2 else 0
            if math.hypot(px - bx * t, py - by * t) < 35:
                d = cum[i] + t * math.sqrt(l2) - s
                if d > 0 and (best is None or d < best[0]): best = (d, f["properties"])
                break
    return best


with sync_playwright() as p:
    b = p.chromium.launch(executable_path="/usr/bin/google-chrome", args=["--no-sandbox", "--allow-file-access-from-files"])
    pg = b.new_page(viewport={"width": 1280, "height": 800})
    for theme in sys.argv[4:] or ["default"]:
        for night in (False, True):
            for view, (rn, s, man, spd, lim, now) in VIEWS.items():
                img = maps / f"{theme}-{'night' if night else 'day'}_{view}.png"
                if not img.exists(): print("skip", img); continue
                r = json.loads((routes / f"{rn}.json").read_text()); c = r["coordinates"]
                cum = [0.0]
                for i in range(1, len(c)): cum.append(cum[-1] + m(c[i - 1], c[i]))
                ins = r["instructions"]; k = next(i for i, x in enumerate(ins) if x["interval"][0] == man)
                cur, nxt = ins[k], (ins[k + 1] if k + 1 < len(ins) else None)
                dn, un = fmt(cum[man] - s)
                street = cur["street"] or cur["text"]
                rem = r["distance_m"] - s; secs = r["time_s"] * rem / r["distance_m"]
                hh, mm = map(int, now.split(":")); t = hh * 60 + mm + round(secs / 60); eh, em = divmod(t % 1440, 60)
                eta = f"{'오전' if eh < 12 else '오후'} {eh % 12 or 12}:{em:02d}"
                cam = next_camera(c, cum, s)
                rep = [('1.2<span style="font-size: 26px; font-weight: 700"> km</span>', f'{dn}<span style="font-size: 26px; font-weight: 700"> {un}</span>'),
                       ("올림픽대로 (김포공항 방향)", street), ('aria-label="우회전"><path d="M18 58V32a10 10 0 0 1 10-10h14V12l16 16-16 16V34H30v24z"',
                        f'aria-label="회전"><path d="{ARROW.get(cur["sign"], ARROW[0])}"' + (' transform="matrix(-1 0 0 1 64 0)"' if cur["sign"] in MIRROR else '')),
                       ("오후 3:12", eta), ("36분 · 27.4 km", f"{round(secs / 60)}분 · {rem / 1000:.1f} km"),
                       ('font-size: 44px; font-weight: 800; line-height: 1">72<', f'font-size: 44px; font-weight: 800; line-height: 1">{spd}<'),
                       ('font-size: 22px; font-weight: 800">80</div>', f'font-size: 22px; font-weight: 800">{lim}</div>'),
                       ("left: 24px; top: 370px; display: flex", "left: 24px; top: 370px; display: none"),   # 차선 정보는 데이터 확보 후
                       ("width: 38%; height: 6px", f"width: {max(6, min(96, 100 - (cum[man] - s) / 3)):.0f}%; height: 6px")]
                if nxt and nxt["sign"] != 4:
                    a, u = fmt(cum[nxt["interval"][0]] - cum[man]); rep += [("450 m", f"{a} {u}"), ("한강대교 북단", nxt["street"] or nxt["text"])]
                else:
                    rep += [("450 m", ""), ("이어서", "이어서 목적지"), ("한강대교 북단", "")]
                rep.append(("단속 500 m", f"{'단속' if cam and cam[1].get('단속종류') != '신호' else '신호'} {fmt(cam[0])[0]} {fmt(cam[0])[1]}" if cam else "단속 없음"))
                bg = "data:image/png;base64," + base64.b64encode(img.read_bytes()).decode()
                pg.goto(f"file://{D}/tools/render.html")
                pg.evaluate("([o]) => go('Main', o)", [{"props": {"night": night}, "mapbg": bg, "mappos": "center 45%", "rep": rep}])
                pg.wait_for_timeout(200)
                f = out / f"{theme}_{'night' if night else 'day'}_{view}.png"; pg.screenshot(path=str(f)); print("ok", f.name, street, dn, un, cam and round(cam[0]))
    b.close()
