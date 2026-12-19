"""보호구역 표준데이터(어린이 / 노인·장애인) CSV → kr-zones.tsv

줄 형식: 종류 \t 위도 \t 경도 \t 이름     (종류: child / senior / disabled)
열 이름은 기관·연도마다 조금씩 달라 '위도'·'경도'·'시설명'·'구분'이 들어간 열을 찾아 쓴다.
보호구역은 시설 출입문 중심 반경(보통 300m)이라 앱은 시설 좌표 근처를 보호구역으로 본다.

사용: python build_zones.py OUT_DIR child.csv [senior.csv]
"""
import csv, sys, collections
from pathlib import Path

out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)


def read(p):
    raw = Path(p).read_bytes()
    for enc in ("utf-8-sig", "cp949", "euc-kr"):
        try:
            return list(csv.DictReader(raw.decode(enc).splitlines()))
        except UnicodeDecodeError:
            continue
    return []


def col(row, *keys):
    for k in row:
        if all(x in k for x in keys):
            return k
    return None


rows, stat, bad = [], collections.Counter(), collections.Counter()
for i, p in enumerate(sys.argv[2:]):
    if not Path(p).exists():
        print("skip (없음):", p); continue
    data = read(p)
    if not data:
        print("skip (읽기 실패):", p); continue
    r0 = data[0]
    clat, clon = col(r0, "위도"), col(r0, "경도")
    cname = col(r0, "대상시설명") or col(r0, "시설명") or col(r0, "명")
    ckind = col(r0, "시설종류") or col(r0, "구분")
    print(p, "열:", clat, clon, cname, ckind, "행:", len(data))
    for r in data:
        try:
            lat, lon = float(r[clat]), float(r[clon])
        except (TypeError, ValueError, KeyError):
            bad["좌표 없음"] += 1; continue
        if not (33.0 < lat < 38.7 and 124.5 < lon < 132.0):
            bad["한국 밖 좌표"] += 1; continue
        kind_txt = (r.get(ckind) or "") if ckind else ""
        if i == 0:
            kind = "child"
        else:
            kind = "disabled" if "장애" in kind_txt else "senior"
        name = (r.get(cname) or "").replace("\t", " ").strip() if cname else ""
        rows.append((kind, round(lat, 6), round(lon, 6), name)); stat[kind] += 1

# 같은 종류·거의 같은 자리(약 30m)는 하나로
seen, uniq = set(), []
for k, la, lo, n in rows:
    key = (k, round(la * 3000), round(lo * 3000))
    if key in seen: bad["중복"] += 1; continue
    seen.add(key); uniq.append((k, la, lo, n))

with open(out / "kr-zones.tsv", "w", encoding="utf-8") as f:
    for k, la, lo, n in uniq:
        f.write(f"{k}\t{la:.6f}\t{lo:.6f}\t{n}\n")
rep = [f"보호구역 {len(uniq)}곳", *(f"  {k}: {v}" for k, v in stat.items()), "제외:", *(f"  {k}: {v}" for k, v in bad.items())]
(out / "zones-report.txt").write_text("\n".join(rep) + "\n", encoding="utf-8")
print("\n".join(rep))
if len(uniq) < 1000:
    sys.exit("보호구역이 너무 적음 - 원본 형식을 확인하세요")
