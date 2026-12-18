"""상가(상권)정보 CSV(시도별 파일 여러 개)를 내비용 가게 목록으로 정리한다.

출력: stores.geojsonl (한 줄에 한 곳, tippecanoe 입력), report.txt
 - 운전자에게 의미 있는 업종만: 카페, 음식점, 편의점·마트, 병원·약국, 숙박, 주유
 - 업종 → ELVIA 아이콘 분류(icon), 표시 우선순위(rank: 작을수록 먼저 보임)
 - 좌표 검증(한국 범위), 같은 이름·같은 자리 중복 제거
사용: python build_stores.py IN_ZIP OUT_DIR
"""
import csv, io, json, sys, zipfile, collections
from pathlib import Path

zpath, out = Path(sys.argv[1]), Path(sys.argv[2]); out.mkdir(parents=True, exist_ok=True)

# 프랜차이즈는 운전 중 랜드마크 역할이 커서 우선순위를 높인다
BRANDS = ["스타벅스", "투썸", "이디야", "메가", "빽다방", "컴포즈", "폴바셋", "할리스", "파스쿠찌", "커피빈",
          "맥도날드", "롯데리아", "버거킹", "KFC", "맘스터치", "파리바게뜨", "뚜레쥬르", "배스킨", "던킨",
          "GS25", "CU", "씨유", "세븐일레븐", "이마트24", "미니스톱", "이마트", "홈플러스", "롯데마트", "코스트코", "다이소", "올리브영"]


def classify(big, mid, small, name):
    """(icon, rank) 또는 None"""
    b, m, s = big or "", mid or "", small or ""
    if "주유" in s or "연료" in m or "충전소" in s:
        return ("poi-charging", 2) if "충전" in s else ("poi-fuel", 2)
    if b.startswith("음식"):
        if "비알코올" in m or "카페" in s or "커피" in s:
            return "poi-cafe", 5
        if "주점" in m:
            return None                       # 술집은 운전 중 안내 대상 아님
        return "poi-food", 6
    if b.startswith("소매"):
        if any(k in s for k in ("편의점", "슈퍼", "대형", "백화점", "할인점", "생활용품")) or "종합 소매" in m:
            return "poi-shop", 5
        return None
    if b.startswith("보건"):
        if any(k in s for k in ("약국", "병원", "의원")) or "의원" in m or "병원" in m:
            return "poi-hospital", 6
        return None
    if b.startswith("숙박"):
        return "poi-lodging", 7
    return None


def pick(header, *keys):
    for k in keys:
        for i, h in enumerate(header):
            if h.strip() == k:
                return i
    for k in keys:
        for i, h in enumerate(header):
            if k in h:
                return i
    return None


stats = collections.Counter(); by_icon = collections.Counter(); by_sido = collections.Counter()
seen = set(); n_out = 0
with zipfile.ZipFile(zpath) as z, open(out / "stores.geojsonl", "w", encoding="utf-8") as fo:
    names = [n for n in z.namelist() if n.lower().endswith(".csv")]
    print("csv files:", len(names))
    for n in names:
        raw = z.read(n)
        for enc in ("utf-8-sig", "cp949"):
            try:
                text = raw.decode(enc); break
            except UnicodeDecodeError:
                continue
        rd = csv.reader(io.StringIO(text))
        header = next(rd)
        ix = dict(name=pick(header, "상호명"), branch=pick(header, "지점명"),
                  big=pick(header, "상권업종대분류명"), mid=pick(header, "상권업종중분류명"), small=pick(header, "상권업종소분류명"),
                  lon=pick(header, "경도"), lat=pick(header, "위도"), sido=pick(header, "시도명"), id=pick(header, "상가업소번호"))
        if stats["header_printed"] == 0:
            print("columns:", header); stats["header_printed"] = 1
        for r in rd:
            stats["rows"] += 1
            try:
                lon, lat = float(r[ix["lon"]]), float(r[ix["lat"]])
            except (ValueError, IndexError, TypeError):
                stats["bad_coord"] += 1; continue
            if not (33 <= lat <= 38.7 and 124.5 <= lon <= 132):
                stats["bad_coord"] += 1; continue
            name = r[ix["name"]].strip()                      # 지도에는 상호명만 (짧게)
            full = name
            if ix["branch"] is not None and r[ix["branch"]].strip():
                full = f'{name} {r[ix["branch"]].strip()}'        # 검색·상세용
            c = classify(r[ix["big"]], r[ix["mid"]], r[ix["small"]], name)
            if not c:
                stats["skipped_category"] += 1; continue
            icon, rank = c
            if any(b in name for b in BRANDS):
                rank -= 2
            key = (full, round(lat, 4), round(lon, 4))
            if key in seen:
                stats["dup"] += 1; continue
            seen.add(key)
            fo.write(json.dumps({"type": "Feature", "geometry": {"type": "Point", "coordinates": [round(lon, 6), round(lat, 6)]},
                                 "properties": {"name": name, "full": full, "icon": icon, "rank": rank,
                                                "kind": r[ix["small"]] if ix["small"] is not None else ""}},
                                ensure_ascii=False) + "\n")
            n_out += 1; by_icon[icon] += 1
            if ix["sido"] is not None: by_sido[r[ix["sido"]]] += 1

lines = [f"원본 {stats['rows']:,}곳 → 내비용 {n_out:,}곳",
         f"제외: 업종 {stats['skipped_category']:,} / 좌표 {stats['bad_coord']:,} / 중복 {stats['dup']:,}", "", "[분류별]"]
lines += [f"  {k}: {v:,}" for k, v in by_icon.most_common()]
lines += ["", "[시도별]"] + [f"  {k}: {v:,}" for k, v in by_sido.most_common()]
(out / "report.txt").write_text("\n".join(lines), encoding="utf-8")
print("\n".join(lines[:12]))
