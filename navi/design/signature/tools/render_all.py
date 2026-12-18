"""확정 디자인 123장을 PNG로 렌더 (낮/밤/해상도/상태/세부 화면)"""
import json, sys, re
from pathlib import Path
from playwright.sync_api import sync_playwright
D = Path(__file__).resolve().parent.parent
out = Path(sys.argv[1] if len(sys.argv) > 1 else D / "png"); out.mkdir(parents=True, exist_ok=True)
canvas = json.loads((D / "canvas.json").read_text(encoding="utf-8"))
only = sys.argv[2:] or None
with sync_playwright() as p:
    b = p.chromium.launch(executable_path="/usr/bin/google-chrome", args=["--no-sandbox", "--allow-file-access-from-files"])
    for f, bd in canvas["boards"].items():
        name = f.replace(".dc.html", "")
        if only and name not in only: continue
        pg = b.new_page(viewport={"width": bd["w"], "height": bd["h"]})
        pg.goto(f"file://{D}/tools/render.html")
        try:
            pg.evaluate(f"go('{name}')"); pg.wait_for_timeout(150)
            safe = re.sub(r"[^\w가-힣 .·()×-]", "_", bd["title"]).replace("·", "-")
            pg.screenshot(path=str(out / f"{bd['page']}__{name}.png"))
            print("ok", name, bd["title"])
        except Exception as e:
            print("FAIL", name, str(e)[:200])
        pg.close()
    b.close()
