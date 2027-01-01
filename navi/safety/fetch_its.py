"""국가교통정보센터(its.go.kr) 공개 자료 '취약구간'(안개·결빙)을 사람이 누르듯 내려받는다. 화면 글·주소도 함께 남긴다.
사용: python fetch_its.py OUT_DIR
"""
import re
import sys
from pathlib import Path
from playwright.sync_api import sync_playwright
OUT = Path(sys.argv[1]); OUT.mkdir(parents=True, exist_ok=True)
with sync_playwright() as p:
    b = p.chromium.launch(); page = b.new_page(accept_downloads=True, locale="ko-KR", ignore_https_errors=False)
    page.on("dialog", lambda d: (print("알림창:", d.message[:200]), d.accept()))
    for n, u in enumerate(["https://www.its.go.kr/opendata/opendataList?service=weakSection", "https://its.go.kr/opendata/opendataList?service=weakSection"]):
        try: page.goto(u, wait_until="domcontentloaded", timeout=60_000); break
        except Exception as e: print("열기 실패", u, str(e)[:200])
    else: raise SystemExit(1)
    page.wait_for_timeout(4000)
    (OUT / "its.html").write_text(page.content(), encoding="utf-8"); (OUT / "its.txt").write_text(page.url + "\n" + page.locator("body").inner_text(), encoding="utf-8")
    got = 0
    els = page.locator("a, button, input[type=button]")
    for i in range(min(els.count(), 600)):
        e = els.nth(i)
        try: s = " ".join([(e.inner_text(timeout=500) or ""), e.get_attribute("title") or "", e.get_attribute("onclick") or "", e.get_attribute("href") or ""])
        except Exception: continue
        if not re.search(r"다운로드|download|xlsx|csv|\.zip", s, re.I) or got >= 6: continue
        print("누름:", s.strip().replace("\n", " ")[:160])
        try:
            with page.expect_download(timeout=40_000) as dl: e.click(timeout=5000)
            f = OUT / f"its{got}__{(dl.value.suggested_filename or 'data').replace('/', '_')}"; dl.value.save_as(f); print("받음", f.name, f.stat().st_size); got += 1
        except Exception as x: print("  안 됨:", str(x)[:120])
    page.screenshot(path=str(OUT / "its.png"), full_page=True); b.close()
