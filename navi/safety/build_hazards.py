"""공공자료 → 주의 구간 표   (0.2.47)
  1단계  python build_hazards.py clean RAW_DIR WORK_DIR   : 원본 정리 → WORK/ice_in.tsv, WORK/acc.tsv
  (가운데) 결빙 구간의 시작·끝을 도로를 따라 잇기: app/routing 의 IceSectionsBuild (도로망 kr-roads.elvg 필요) → WORK/ice.tsv
  2단계  python build_hazards.py merge WORK_DIR OUT.tsv
줄 형식: 종류 \t 위도 \t 경도 [\t 구간 번호]   같은 구간 번호의 점들이 한 구간(약 120m 간격)

자료: 행정안전부 결빙취약구간(상습결빙구간) 15170620, 한국도로교통공단 전국교통사고다발지역표준데이터 15029185 (공공데이터포털, 이용 제한 없음)
사고 다발 자료는 '보행자·자전거' 사고가 잦은 곳이다. 차끼리 난 사고는 들어 있지 않다. 스쿨존 사고는 보호구역 안내와 겹쳐 뺐다.
"""
import collections, csv, glob, io, math, sys
C = collections.Counter()
def rows(f, enc): return list(csv.DictReader(io.StringIO(open(f, 'rb').read().decode(enc, 'replace'))))
def km(a, b, c, d): return math.hypot((c-a)*110.57, (d-b)*111.32*math.cos(math.radians((a+c)/2)))
def korea(a, b): return 33 < a < 38.7 and 124.5 < b < 131.9
def clean(raw, work):
    csv.field_size_limit(10**9); out = []; seen = set()
    for r in rows(glob.glob(raw+'/15170620*.csv')[0], 'utf-8-sig'):
        if r['삭제여부'] != 'N': C['ice 삭제됨'] += 1; continue
        try: a, b, c, d = (float(r[k]) for k in ('시점 위도', '시점 경도', '종점 위도', '종점 경도')); L = float(r['총길이'])
        except ValueError: C['ice 숫자 아님'] += 1; continue
        if not (korea(a, b) and korea(c, d)): C['ice 좌표 잘못'] += 1; continue
        D = km(a, b, c, d)
        if D < .03: C['ice 시작=끝'] += 1; continue
        if D > 25: C['ice 너무 김'] += 1; continue
        k = tuple(sorted([(round(a, 4), round(b, 4)), (round(c, 4), round(d, 4))]))
        if k in seen: C['ice 중복'] += 1; continue
        seen.add(k); C['ice 사용'] += 1; out.append(f"{r['일련번호']}\t{a}\t{b}\t{c}\t{d}\t{L}\t{r['도로분류명']}\t{r['도로(노선)명'].strip()}")
    open(work+'/ice_in.tsv', 'w').write('\n'.join(out)+'\n')
    A = [(int(r['사고건수']), float(r['위도']), float(r['경도'])) for r in rows(raw+'/15029185__accident.csv', 'cp949') if r['사고연도'] >= '2022' and '스쿨존' not in r['사고유형구분']]
    A = sorted((x for x in A if korea(x[1], x[2])), reverse=True); keep = []; grid = collections.defaultdict(list)
    for n, a, b in A:   # 150m 안에 겹치면 건수가 많은 것 하나만
        c = (int(a*200), int(b*200))
        if any(km(a, b, p, q) < .15 for y in (-1, 0, 1) for x in (-1, 0, 1) for p, q in grid[c[0]+y, c[1]+x]): C['acc 겹침'] += 1; continue
        grid[c].append((a, b)); keep.append((a, b)); C['acc 사용'] += 1
    open(work+'/acc.tsv', 'w').write(''.join(f'acc\t{a:.5f}\t{b:.5f}\n' for a, b in sorted(keep)))
def merge(work, dst):
    t = open(work+'/acc.tsv').read() + open(work+'/ice.tsv').read(); open(dst, 'w').write(t)
    for l in t.splitlines(): C[l.split('\t')[0]+' 점'] += 1
{'clean': clean, 'merge': merge}[sys.argv[1]](*sys.argv[2:4])
for x in C.most_common(): print(*x)
