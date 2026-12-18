// ELVIA 지도 스타일 미리보기 렌더러 (헤드리스 Chromium + MapLibre GL + PMTiles)
// 사용: node render.mjs <서버 주소> <출력 폴더>
import { chromium } from 'playwright';
import fs from 'node:fs';

const [, , BASE, OUT] = process.argv;
fs.mkdirSync(OUT, { recursive: true });

// 차량용 태블릿 가로 화면 기준 1280x720
const VIEWS = [
  ['01_korea', 128.0, 36.0, 6.7, 0, 0],
  ['02_seoul_city', 126.9850, 37.5560, 12.4, 0, 0],
  ['03_gwanghwamun', 126.9770, 37.5715, 15.6, 0, 0],
  ['04_gangnam_drive', 127.0276, 37.4979, 16.4, 58, 25, 'arrow-glow'],
  ['05_hangang_olympic_rd', 127.0050, 37.5180, 14.2, 0, 0],
  ['06_pangyo_jc', 127.1060, 37.4030, 13.2, 0, 0],
  ['07_gyeongbu_drive', 127.1035, 37.3960, 15.8, 60, 200, 'arrow-beam'],
  ['08_busan_haeundae', 129.1590, 35.1630, 14.6, 0, 0],
  ['09_incheon_airport', 126.4450, 37.4600, 12.2, 0, 0],
  ['10_suwon_school_zone', 127.0258, 37.2401, 16.2, 45, 0, 'suv'],
  ['11_yangjae_rest_area', 127.0420, 37.4600, 15.6, 0, 0],
  ['12_sejong_daero_cameras', 126.9768, 37.5660, 15.2, 0, 0],
  // 실제 주행 화면 거리감: 내 차를 화면 아래쪽에 두고 앞쪽을 넓게 (padding)
  ['13_drive_close_city', 126.97585, 37.56165, 17.4, 62, 8, 'sedan', 1],
  ['14_drive_close_highway', 127.1035, 37.3960, 16.6, 62, 200, 'mpv', 1],
  // 차량 아이콘 시안 합성용 (차 없이)
  ['15_bg_city', 126.97585, 37.56165, 17.4, 62, 8, '', 1],
  ['16_bg_highway', 127.1035, 37.3960, 16.6, 62, 200, '', 1],
  // 2D 진행 방향 모드 (위에서 내려다봄, 평면 건물, 내 차 화면 아래쪽)
  ['17_2d_city', 126.97585, 37.56165, 17.3, 0, 8, 'arrow-glow', 1, '2d'],
  ['18_2d_residential', 127.02650, 37.23975, 17.0, 0, 298, 'sedan', 1, '2d'],
  ['19_2d_bg_city', 126.97585, 37.56165, 17.3, 0, 8, '', 1, '2d'],
  // 길안내 화면: 실제 경로 + 다음 회전 전 지점 (navi-guidance-sample)
  ['20_guide_city', 126.978066, 37.568186, 17.0, 60, 94, 'arrow-glow', 1, '3d', 'route=city_cityhall_to_gangnam&s=267&man=7'],
  ['21_guide_residential', 127.031485, 37.244963, 16.8, 0, 24, 'sedan', 1, '2d', 'route=residential_suwon_school_to_station&s=815&man=8'],
  ['22_guide_highway', 127.112974, 37.389757, 15.6, 60, 180, 'arrow-glow', 1, '3d', 'route=highway_pangyo_to_yeongtong&s=600&man=19'],
];

const browser = await chromium.launch({
  args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist'],
});
const page = await browser.newPage({ viewport: { width: 1280, height: 720 }, deviceScaleFactor: 1 });
page.on('console', m => { if (m.type() === 'error') console.log('page error:', m.text()); });

// 블루 테마는 전체, 확정 디자인 기본 테마는 길안내·2D·주행 화면, 나머지 4개 테마는 도심 길안내 한 장씩 (시간 절약)
const THEMES = ['day', 'night', 'default-day', 'default-night', ...['contrast', 'simple', 'warm', 'oem'].flatMap(t => [t + '-day', t + '-night'])];
for (const theme of THEMES) {
  for (const [name, lon, lat, zoom, pitch, bearing, car, pad, mode, extra] of VIEWS) {
    if (theme.startsWith('default') && !/guide|2d|drive/.test(name)) continue;
    if (!['day', 'night'].includes(theme) && !theme.startsWith('default') && name !== '20_guide_city') continue;
    await page.goto(`${BASE}/view.html?style=elvia-${theme}${mode === '2d' ? '-2d' : ''}.json&lon=${lon}&lat=${lat}&z=${zoom}&p=${pitch}&b=${bearing}${car ? '&car=' + car : ''}${pad ? '&pad=1' : ''}${extra ? '&' + extra : ''}`);
    await page.waitForFunction('window.__done === true', null, { timeout: 180000 });
    const file = `${OUT}/${theme}_${name}.png`;
    await page.screenshot({ path: file });
    console.log('saved', file);
  }
}
await browser.close();
