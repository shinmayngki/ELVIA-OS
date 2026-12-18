// ELVIA 지도 스타일 미리보기 렌더러 (헤드리스 Chromium + MapLibre GL + PMTiles)
// 사용: node render.mjs <서버 주소> <출력 폴더>
import { chromium } from 'playwright';
import fs from 'node:fs';

const [, , BASE, OUT] = process.argv;
fs.mkdirSync(OUT, { recursive: true });

// 차량용 태블릿 가로 화면 기준 1280x720
const VIEWS = [
  ['01_korea', 127.8, 36.2, 6.3, 0, 0],
  ['02_seoul_city', 126.9850, 37.5560, 12.4, 0, 0],
  ['03_gwanghwamun', 126.9770, 37.5715, 15.6, 0, 0],
  ['04_gangnam_drive', 127.0276, 37.4979, 16.4, 58, 25],
  ['05_hangang_olympic_rd', 127.0050, 37.5180, 14.2, 0, 0],
  ['06_pangyo_jc', 127.1060, 37.4030, 13.2, 0, 0],
  ['07_gyeongbu_drive', 127.1035, 37.3960, 15.8, 60, 200],
  ['08_busan_haeundae', 129.1590, 35.1630, 14.6, 0, 0],
  ['09_incheon_airport', 126.4450, 37.4600, 12.2, 0, 0],
  ['10_suwon_school_zone', 127.0258, 37.2401, 16.2, 45, 0],
];

const browser = await chromium.launch({
  args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist'],
});
const page = await browser.newPage({ viewport: { width: 1280, height: 720 }, deviceScaleFactor: 1 });
page.on('console', m => { if (m.type() === 'error') console.log('page error:', m.text()); });

for (const theme of ['day', 'night']) {
  for (const [name, lon, lat, zoom, pitch, bearing] of VIEWS) {
    await page.goto(`${BASE}/view.html?style=elvia-${theme}.json&lon=${lon}&lat=${lat}&z=${zoom}&p=${pitch}&b=${bearing}`);
    await page.waitForFunction('window.__done === true', null, { timeout: 180000 });
    const file = `${OUT}/${theme}_${name}.png`;
    await page.screenshot({ path: file });
    console.log('saved', file);
  }
}
await browser.close();
