"""단속카메라 표준데이터 CSV를 ELVIA 내비용으로 정리한다.

입력: cameras_raw.csv (CP949 또는 UTF-8)
출력:
  kr-cameras.csv      UTF-8, 내비에 필요한 열만, 좌표 검증·중복 제거
  kr-cameras.geojson  지도 표시·검증용
  report.txt          건수, 시도별·단속구분별 통계, 제외 사유

사용: python build_cameras.py IN_DIR
"""
import csv, json, sys, collections
from pathlib import Path

d = Path(sys.argv[1] if len(sys.argv) > 1 else "out")
raw = (d / "cameras_raw.csv").read_bytes()
for enc in ("utf-8-sig", "cp949", "euc-kr"):
    try:
        text = raw.decode(enc); break
    except UnicodeDecodeError:
        continue
rows = list(csv.DictReader(text.splitlines()))

KEEP = ["무인교통단속카메라관리번호", "시도명", "시군구명", "도로종류", "도로노선명",
        "도로노선방향", "설치장소", "위도", "경도", "단속구분", "제한속도",
        "단속구간위치구분", "과속단속구간길이", "보호구역구분", "설치연도", "데이터기준일자"]

# 코드 설명은 포털 데이터카드에도 없음("코드값 해석 불가"). 아래는 표준의 제공범위 순서
# (속도·신호·통행위반·불법주정차·기타)와 실제 분포로 추정한 값:
#  4·3은 제한속도 0이 대부분, 2는 대부분 제한속도가 있음(다기능 신호+과속), 99에 구간단속 다수.
TYPE = {"1": "속도", "2": "신호", "3": "통행위반", "4": "불법주정차", "99": "기타"}
ZONE = {"2": "어린이보호구역", "1": "보호구역(기타)", "99": ""}   # 2=어린이: 30km/h 집중으로 확인

def norm(c):
    """'01'과 '1', '01+02'와 '1+2'처럼 기관마다 다른 표기를 통일."""
    c = c.strip()
    if c and all(p.isdigit() for p in c.split("+")):
        return "+".join(str(int(p)) for p in c.split("+"))
    return c

def f(x):
    try: return float(str(x).strip())
    except ValueError: return None

out, seen, drop = [], set(), collections.Counter()
for r in rows:
    lat, lon = f(r.get("위도")), f(r.get("경도"))
    if lat is None or lon is None:
        drop["좌표 없음"] += 1; continue
    if lat > lon:                      # 위도·경도 뒤바뀐 입력 보정
        lat, lon = lon, lat
    if not (33.0 <= lat <= 38.7 and 124.5 <= lon <= 132.0):
        drop["한국 범위 밖 좌표"] += 1; continue
    key = (r.get("무인교통단속카메라관리번호", "").strip(), round(lat, 5), round(lon, 5))
    if key in seen:
        drop["중복"] += 1; continue
    seen.add(key)
    rec = {k: (r.get(k) or "").strip() for k in KEEP}
    rec["위도"], rec["경도"] = f"{lat:.7f}", f"{lon:.7f}"
    for k in ("단속구분", "보호구역구분", "단속구간위치구분", "도로노선방향"):
        rec[k] = norm(rec[k])
    rec["단속종류"] = "+".join(TYPE.get(c, "기타") for c in rec["단속구분"].split("+")) if rec["단속구분"] else ""
    rec["보호구역"] = ZONE.get(rec["보호구역구분"], "")
    sp = f(rec["제한속도"])
    rec["과속경고"] = "1" if sp and sp > 0 else "0"   # 제한속도가 있으면 속도 안내 대상
    out.append(rec)

COLS = KEEP + ["단속종류", "보호구역", "과속경고"]
with open(d / "kr-cameras.csv", "w", newline="", encoding="utf-8") as fp:
    w = csv.DictWriter(fp, fieldnames=COLS); w.writeheader(); w.writerows(out)

feats = [{"type": "Feature",
          "geometry": {"type": "Point", "coordinates": [float(r["경도"]), float(r["위도"])]},
          "properties": {k: v for k, v in r.items() if k not in ("위도", "경도")}} for r in out]
(d / "kr-cameras.geojson").write_text(
    json.dumps({"type": "FeatureCollection", "features": feats}, ensure_ascii=False),
    encoding="utf-8")

def count(col):
    return collections.Counter(r[col] or "(빈값)" for r in out).most_common()

lines = [f"원본 {len(rows)}건 -> 사용 {len(out)}건",
         "제외: " + ", ".join(f"{k} {v}" for k, v in drop.items()) if drop else "제외: 없음",
         "", "[시도별]"] + [f"  {k}: {v}" for k, v in count("시도명")]
for col in ("단속구분", "보호구역구분", "단속구간위치구분", "제한속도"):
    lines += ["", f"[{col}]"] + [f"  {k}: {v}" for k, v in count(col)]
if len(rows) >= 50000:
    lines += ["", "경고: 원본이 5만 건이라 포털 다운로드 상한에 걸렸을 수 있음 (오픈 API 필요)"]
(d / "report.txt").write_text("\n".join(lines), encoding="utf-8")
print("\n".join(lines[:3]))
