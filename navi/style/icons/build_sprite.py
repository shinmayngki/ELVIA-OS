"""아이콘 SVG를 헤드리스 Chrome으로 그려 MapLibre 스프라이트(1x, 2x)와 아이콘 카탈로그를 만든다.
사용: python build_sprite.py OUT_DIR [CHROME_PATH]
출력: OUT_DIR/sprite-day{,@2x}.{png,json}, sprite-night..., catalog-day.png, catalog-night.png
"""
import json, re, sys
from io import BytesIO
from pathlib import Path
from PIL import Image
from playwright.sync_api import sync_playwright

sys.path.insert(0, str(Path(__file__).parent))
from icons import all_icons, POI  # noqa: E402

OUT = Path(sys.argv[1]); OUT.mkdir(parents=True, exist_ok=True)
CHROME = sys.argv[2] if len(sys.argv) > 2 else None
LABEL = {"poi-fuel": "주유소", "poi-charging": "충전소", "poi-parking": "주차장", "poi-hospital": "병원",
         "poi-rest": "휴게소", "poi-train": "기차역", "poi-bus": "버스", "poi-cafe": "카페", "poi-food": "음식점",
         "poi-shop": "편의점·상점", "poi-bank": "은행", "poi-lodging": "숙박", "poi-school": "학교",
         "poi-police": "경찰", "poi-toilet": "화장실", "poi-attraction": "명소", "cam-speed": "과속카메라",
         "cam-signal": "신호단속", "cam-other": "기타단속", "shield-mw-2": "고속도로", "shield-mw-3": "고속도로(3자리)",
         "shield-nr-2": "국도", "shield-nr-3": "국도(3자리)", }
from vehicles import VEHICLES as _V  # noqa: E402
LABEL.update({k: lab for k, (lab, _) in _V.items()})


def sample(n):
    """카탈로그에서 지도에 얹힐 숫자를 미리 보여 줌 (방패 번호, 제한속도)"""
    txt = {"shield-mw-2": "1", "shield-mw-3": "100", "shield-nr-2": "3", "shield-nr-3": "77",
           "cam-speed": "50"}.get(n)
    if not txt:
        return ""
    col = "#1A2233" if n == "cam-speed" else "#fff"
    top = "52%" if n.startswith("shield-mw") else "50%"
    return (f'<span style="position:absolute;left:50%;top:{top};transform:translate(-50%,-45%);'
            f'font:700 {9 if len(txt) == 3 else 10}px sans-serif;color:{col}">{txt}</span>')


def size_of(svg):
    w = float(re.search(r'width="([\d.]+)"', svg).group(1))
    h = float(re.search(r'height="([\d.]+)"', svg).group(1))
    return int(w), int(h)


def render(page, svg, ratio):
    w, h = size_of(svg)
    page.set_viewport_size({"width": w, "height": h})
    page.set_content(f'<html><body style="margin:0;background:transparent">{svg}</body></html>')
    return Image.open(BytesIO(page.screenshot(omit_background=True, clip={"x": 0, "y": 0, "width": w, "height": h})))


with sync_playwright() as p:
    browser = p.chromium.launch(**({"executable_path": CHROME} if CHROME else {}))
    for theme in ("day", "night"):
        icons = all_icons(theme)
        for ratio in (1, 2):
            page = browser.new_page(device_scale_factor=ratio)
            imgs = [(n, render(page, s, ratio)) for n, s in icons]
            page.close()
            # 한 줄에 최대 512px(1x)로 채워 넣기
            maxw, x, y, rowh, pos = 512 * ratio, 0, 0, 0, {}
            for n, im in imgs:
                if x + im.width > maxw:
                    x, y, rowh = 0, y + rowh + 2 * ratio, 0
                pos[n] = (x, y); x += im.width + 2 * ratio; rowh = max(rowh, im.height)
            sheet = Image.new("RGBA", (maxw, y + rowh), (0, 0, 0, 0))
            meta = {}
            for n, im in imgs:
                sheet.paste(im, pos[n])
                meta[n] = {"x": pos[n][0], "y": pos[n][1], "width": im.width, "height": im.height, "pixelRatio": ratio}
            sfx = "" if ratio == 1 else "@2x"
            sheet.save(OUT / f"sprite-{theme}{sfx}.png")
            (OUT / f"sprite-{theme}{sfx}.json").write_text(json.dumps(meta, indent=1), encoding="utf-8")

        # 카탈로그: 3배 크기로 이름과 함께 보여 주기
        bg, fg = ("#E9EDF2", "#334055") if theme == "day" else ("#0E1424", "#C3D0E6")
        cells = "".join(
            f'<div class="c"><div class="i" style="zoom:{1.15 if n.startswith("car") else 3}">'
            f'<div style="position:relative;display:inline-block">{s}{sample(n)}</div></div><div class="t">{LABEL[n]}</div></div>'
            for n, s in icons)
        html = (f'<html><body style="margin:0;background:{bg};font-family:\'Noto Sans CJK KR\',sans-serif">'
                f'<div style="padding:28px 32px 8px;color:{fg};font-size:26px;font-weight:700">ELVIA 내비 아이콘 · {"낮" if theme == "day" else "밤"}</div>'
                f'<style>.g{{display:grid;grid-template-columns:repeat(6,200px);gap:8px;padding:16px 32px 32px}}'
                f'.c{{height:170px;display:flex;flex-direction:column;align-items:center;justify-content:center}}'
                f'.i{{height:112px;display:flex;align-items:center}}.t{{color:{fg};font-size:17px;margin-top:6px}}</style>'
                f'<div class="g">{cells}</div></body></html>')
        page = browser.new_page(viewport={"width": 1300, "height": 900}, device_scale_factor=1)
        page.set_content(html)
        page.screenshot(path=str(OUT / f"catalog-{theme}.png"), full_page=True)
        page.close()
    browser.close()
print("sprites:", sorted(f.name for f in OUT.glob("sprite-*")))
