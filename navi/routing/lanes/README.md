# 차선 정보 (kr-lanes.tsv)

OpenStreetMap 의 `turn:lanes` 태그에서 뽑은 차선 정보. `build_lanes.py kr-roads.osm.pbf kr-lanes.tsv` 로 다시 만든다.

- 열: OSM 도로 id · 회전 지점(도로 끝) 위도 · 경도 · 차선(`|` 로 차선 구분, `;` 로 한 차선의 여러 방향)
- 데이터 © OpenStreetMap contributors, ODbL 1.0 (https://www.openstreetmap.org/copyright). 앱 지도 위와 설정 '데이터 출처'에 표기.
- 국내 OSM 에 차선이 적힌 도로가 아직 적어(약 1,500곳) 일부 회전에서만 차선이 보인다. 정보가 없으면 아무것도 표시하지 않는다.
