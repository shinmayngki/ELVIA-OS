#!/usr/bin/env bash
# ELVIA 내비 - 한국 OSM 데이터 확보 + 1차 가공
# 필요: curl, osmium-tool (apt/pip 허용 시 설치), python3
# 아직 실행 검증 전 (네트워크 차단으로 테스트 불가)
set -euo pipefail

OUT=${1:-./osm}
mkdir -p "$OUT"
cd "$OUT"

URL=https://download.geofabrik.de/asia/south-korea-latest.osm.pbf

# 1) 다운로드 (이어받기 지원) + MD5 확인
curl -fL -C - -o south-korea-latest.osm.pbf "$URL"
curl -fL -o south-korea-latest.osm.pbf.md5 "$URL.md5"
md5sum -c south-korea-latest.osm.pbf.md5

# 2) 도구 준비
if ! command -v osmium >/dev/null; then
  sudo apt-get update -qq && sudo apt-get install -y -qq osmium-tool
fi

osmium fileinfo -e south-korea-latest.osm.pbf > fileinfo.txt

# 3) 길안내용 도로망 (차량 통행 도로만)
osmium tags-filter -O -o kr-roads.osm.pbf south-korea-latest.osm.pbf \
  w/highway=motorway,motorway_link,trunk,trunk_link,primary,primary_link,secondary,secondary_link,tertiary,tertiary_link,unclassified,residential,living_street,service,road \
  r/type=restriction

# 4) 검색용 POI (주유소·충전소·주차장·휴게소·음식점·병원 등)
osmium tags-filter -O -o kr-poi.osm.pbf south-korea-latest.osm.pbf \
  nwr/amenity nwr/shop nwr/tourism nwr/leisure \
  nwr/highway=services,rest_area nwr/building=train_station \
  nwr/railway=station nwr/public_transport=station

# 5) 주소 검색용 (주소 태그가 있는 건물·지점)
osmium tags-filter -O -o kr-address.osm.pbf south-korea-latest.osm.pbf \
  nwr/addr:street nwr/addr:housenumber nwr/addr:city

# 6) 과속카메라·단속 지점 (내비 경고용)
osmium tags-filter -O -o kr-enforcement.osm.pbf south-korea-latest.osm.pbf \
  n/highway=speed_camera r/type=enforcement

ls -lh
echo "완료: $OUT"
