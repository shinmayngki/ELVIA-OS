#!/bin/bash
# 가상 기기(안드로이드 11)에서 ELVIA 내비를 가상 주행시키고 화면·로그를 모은다.
set -x
OUT=${OUT:-shots}; mkdir -p "$OUT"
adb shell wm size 1280x800
adb shell wm size
adb shell wm density 160
adb shell settings put system screen_off_timeout 1800000
adb install -r -g app.apk || exit 1
PKG=kr.elvia.navi
adb shell am start -W -n $PKG/.MainActivity; sleep 4; adb shell am force-stop $PKG   # 앱 폴더 만들기
# 지도 데이터 → 앱 내부 폴더 (/data/local/tmp 거쳐 run-as 로 복사)
for f in data/*; do adb push "$f" /data/local/tmp/ >/dev/null; done
adb shell run-as $PKG mkdir -p files
for f in data/*; do n=$(basename "$f"); adb shell chmod 644 /data/local/tmp/$n; adb shell run-as $PKG cp /data/local/tmp/$n files/$n; done
adb shell run-as $PKG ls -la files
run() {
  name=$1; shots=$2; gap=$3; shift 3
  adb logcat -c
  adb shell am start -S -W -n $PKG/.MainActivity "$@"
  sleep 8
  for i in $(seq 1 $shots); do adb exec-out screencap -p > "$OUT/${name}_$i.png"; sleep $gap; done
  adb logcat -d -v time ELVIA:I MapLibre:V Mbgl:V AndroidRuntime:E '*:S' > "$OUT/${name}.log"
  P=$(adb shell pidof $PKG | tr -d '\r'); [ -n "$P" ] && adb logcat -d -v time --pid=$P > "$OUT/${name}_full.log"
  adb shell dumpsys meminfo $PKG | grep -E "TOTAL|Native Heap|Graphics" > "$OUT/${name}_mem.txt" || true
  adb shell dumpsys gfxinfo $PKG | grep -E "Total frames|Janky|percentile" > "$OUT/${name}_gfx.txt" || true
  adb shell am force-stop $PKG
}
run static_day      2 8 --es sim city_cityhall_to_gangnam --es theme default --ez night false --ef speedup 0
run city_realtime   6 6 --es sim city_cityhall_to_gangnam --es theme default --ez night false --ef speedup 1
run home_idle       2 6 --es theme default --ez night false
run dest_route      4 6 --es theme default --ez night false --es dest 37.4979,127.0276 --es destName 강남역 --ez simdrive true --ef speedup 3
run detour_city     8 5 --es sim city_cityhall_to_gangnam --es theme default --ez night false --ef speedup 2 --ef detour 600
run city_day        6 5 --es sim city_cityhall_to_gangnam --es theme default --ez night false --ef speedup 5 --ez verbose true
run city_night      4 5 --es sim city_cityhall_to_gangnam --es theme default --ez night true  --ef speedup 5
run residential_day 5 5 --es sim residential_suwon_school_to_station --es theme default --ez night false --ef speedup 5
run highway_3d      5 5 --es sim highway_pangyo_to_yeongtong --es theme default --ez night false --es mode 3d --ef speedup 6 --ef over 1.15
run oem_night       3 5 --es sim city_cityhall_to_gangnam --es theme oem --ez night true --ef speedup 5
# FYT 14인치 7870 (1920×1080)
adb shell wm size 1920x1080; adb shell wm density 160
run fyt14_1920x1080 3 6 --es sim city_cityhall_to_gangnam --es theme default --ez night false --ef speedup 1
run fyt14_night     2 6 --es sim highway_pangyo_to_yeongtong --es theme default --ez night true --ef speedup 1
# FYT 12.3인치처럼 긴 가로 화면 (1920×720) 과 세로 화면 (1200×1920)
adb shell wm size 1920x720; adb shell wm density 160
run fyt12_1920x720  3 6 --es sim city_cityhall_to_gangnam --es theme default --ez night false --ef speedup 1
adb shell wm size 1200x1920; adb shell wm density 240
run portrait_1200   3 6 --es sim city_cityhall_to_gangnam --es theme default --ez night false --ef speedup 1
adb shell wm size 1280x800; adb shell wm density 160
ls -la "$OUT"
