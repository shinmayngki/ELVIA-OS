"""공공데이터포털 '표준데이터'를 이름으로 찾아 전국 통합 CSV를 헤드리스 브라우저로 내려받는다.
(포털이 직접 내려받기 주소를 주지 않아, 검색 → 데이터 페이지 → '다운로드' 버튼을 누른다. 단속카메라와 같은 방식)

사용: python fetch_standard.py "전국어린이보호구역표준데이터" OUT.csv
"""
import sys
import time
from pathlib import Path
from urllib.parse import quote
from playwright.sync_api import sync_playwright

NAME, OUT = sys.argv[1], Path(sys.argv[2])
OUT.parent.mkdir(parents=True, exist_ok=True)


def run():
    with sync_playwright() as p:
        browser = p.chromium.launch()
        page = browser.new_page(accept_downloads=True, locale="ko-KR")
        page.on("dialog", lambda d: d.dismiss())
        page.goto(f"https://www.data.go.kr/tcs/dss/selectDataSetList.do?keyword={quote(NAME)}", wait_until="domcontentloaded", timeout=180_000)
        link = page.get_by_role("link", name=NAME).first
        link.wait_for(timeout=120_000)
        link.click()
        page.wait_for_load_state("domcontentloaded", timeout=180_000)
        page.get_by_role("button", name="다운로드").first.wait_for(timeout=180_000)
        print("page:", page.url)
        item = page.locator("li", has_text=f"{NAME}.csv").last
        if item.count() == 0:
            item = page.locator("li", has_text=".csv").last
        with page.expect_download(timeout=600_000) as dl:
            item.get_by_role("button", name="다운로드").click()
        dl.value.save_as(OUT)
        size = OUT.stat().st_size
        print("csv saved:", size, "bytes")
        browser.close()
        if size < 20_000:
            raise RuntimeError("CSV가 너무 작음 - 오류 페이지를 받은 것으로 보임")


for attempt in range(1, 4):
    try:
        run()
        break
    except Exception as e:
        print(f"attempt {attempt} failed: {e}")
        if attempt == 3:
            raise
        time.sleep(60)
