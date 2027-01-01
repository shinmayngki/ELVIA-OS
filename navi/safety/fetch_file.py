"""공공데이터포털 '파일데이터' 하나를 번호로 받는다 (로그인·키 없이, 사람이 누르는 것과 같은 '다운로드' 버튼).
사용: python fetch_file.py 15170620 OUT_DIR   → OUT_DIR/번호__원래이름, OUT_DIR/번호.txt(제목·이용 조건·항목)
"""
import sys
import time
from pathlib import Path
from playwright.sync_api import sync_playwright

ID, OUT = sys.argv[1], Path(sys.argv[2])
OUT.mkdir(parents=True, exist_ok=True)


def run():
    with sync_playwright() as p:
        b = p.chromium.launch()
        page = b.new_page(accept_downloads=True, locale="ko-KR")
        page.on("dialog", lambda d: (print("알림창:", d.message[:200]), d.dismiss()))
        page.goto(f"https://www.data.go.kr/data/{ID}/fileData.do", wait_until="domcontentloaded", timeout=90_000)
        btn = page.get_by_role("button", name="다운로드").first
        try:
            btn.wait_for(timeout=45_000)
        finally:
            text = "\n".join(x.strip() for x in page.locator("body").inner_text().splitlines() if x.strip())
            (OUT / f"{ID}.txt").write_text(page.title() + "\n" + text, encoding="utf-8")
        with page.expect_download(timeout=240_000) as dl:
            btn.click()
        name = (dl.value.suggested_filename or "data").replace("/", "_")
        f = OUT / f"{ID}__{name}"
        dl.value.save_as(f)
        print(ID, page.title()[:60], "|", name, f.stat().st_size, "bytes")
        b.close()


for attempt in range(1, 3):
    try:
        run()
        break
    except Exception as e:
        print(f"{ID} attempt {attempt} failed: {str(e)[:300]}")
        if attempt == 2:
            raise SystemExit(1)
        time.sleep(20)
