"""공공데이터포털 '전국무인교통단속카메라표준데이터'(15028200) CSV와 데이터카드를
헤드리스 브라우저로 내려받는다. (포털이 직접 URL을 제공하지 않아 버튼을 눌러 받음)

사용: python fetch_cameras.py OUT_DIR
"""
import sys
import time
from pathlib import Path
from playwright.sync_api import sync_playwright

URL = "https://www.data.go.kr/data/15028200/standard.do"
out = Path(sys.argv[1] if len(sys.argv) > 1 else "out")
out.mkdir(parents=True, exist_ok=True)


def run():
    with sync_playwright() as p:
        browser = p.chromium.launch()
        page = browser.new_page(accept_downloads=True, locale="ko-KR")
        page.on("dialog", lambda d: d.dismiss())  # 포털의 안내 팝업 자동 닫기
        page.goto(URL, wait_until="domcontentloaded", timeout=180_000)
        page.get_by_role("button", name="다운로드").first.wait_for(timeout=180_000)

        # 1) 데이터카드(코드값 정의 문서) - 없어도 계속
        try:
            with page.expect_download(timeout=120_000) as dl:
                page.get_by_text("데이터카드_전국무인교통단속카메라표준데이터", exact=False).first.click()
            dl.value.save_as(out / "datacard.md")
            print("datacard saved")
        except Exception as e:
            print("datacard skipped:", e)

        # 2) 전국 통합 CSV
        item = page.locator("li", has_text="전국무인교통단속카메라표준데이터.csv").last
        with page.expect_download(timeout=600_000) as dl:
            item.get_by_role("button", name="다운로드").click()
        dl.value.save_as(out / "cameras_raw.csv")
        size = (out / "cameras_raw.csv").stat().st_size
        print("csv saved:", size, "bytes")
        browser.close()
        if size < 1_000_000:
            raise RuntimeError("CSV가 너무 작음 - 오류 페이지를 받은 것으로 보임")


for attempt in range(1, 4):  # 포털 응답이 불안정해 최대 3번 시도
    try:
        run()
        break
    except Exception as e:
        print(f"attempt {attempt} failed: {e}")
        if attempt == 3:
            raise
        time.sleep(60)
