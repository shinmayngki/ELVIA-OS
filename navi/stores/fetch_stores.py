"""공공데이터포털 '소상공인시장진흥공단_상가(상권)정보'(15083033) 최신 ZIP을 헤드리스 브라우저로 받는다.
포털이 직접 URL을 주지 않아 파일 다운로드 버튼을 누른다. 사용: python fetch_stores.py OUT_DIR
"""
import sys, time
from pathlib import Path
from playwright.sync_api import sync_playwright

URL = "https://www.data.go.kr/data/15083033/fileData.do"
out = Path(sys.argv[1] if len(sys.argv) > 1 else "out"); out.mkdir(parents=True, exist_ok=True)


def run():
    with sync_playwright() as p:
        b = p.chromium.launch()
        page = b.new_page(accept_downloads=True, locale="ko-KR")
        page.on("dialog", lambda d: d.dismiss())
        page.goto(URL, wait_until="domcontentloaded", timeout=180_000)
        page.get_by_role("button", name="다운로드").first.wait_for(timeout=180_000)
        title = page.locator("h1, .data-title, .tit").first.inner_text(timeout=20_000)
        print("page:", title.strip()[:80])
        # 파일데이터 정보 영역의 '다운로드' 버튼 (첫 번째 = 최신 원문 파일)
        btn = page.get_by_role("button", name="다운로드").first
        if btn.count() == 0:
            btn = page.get_by_text("다운로드", exact=True).first
        with page.expect_download(timeout=1_800_000) as dl:
            btn.click()
        d = dl.value
        name = d.suggested_filename or "stores.zip"
        d.save_as(out / "stores_raw.zip")
        (out / "source_name.txt").write_text(f"{title.strip()}\n{name}\n", encoding="utf-8")
        print("saved", name, (out / "stores_raw.zip").stat().st_size, "bytes")
        b.close()
        if (out / "stores_raw.zip").stat().st_size < 10_000_000:
            raise RuntimeError("파일이 너무 작음 - 오류 페이지로 보임")


for attempt in range(1, 4):
    try:
        run(); break
    except Exception as e:
        print(f"attempt {attempt} failed: {e}")
        if attempt == 3: raise
        time.sleep(60)
