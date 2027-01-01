"""0.2.48 지하차도(비가 많이 올 때만 안내)와 고속도로 나들목·분기점.
지도 정보(OSM)의 이름에 '지하차도'가 든 길과, 공공 자료의 지하차도 자리에서 80m 안(차단기는 길목에 있어 가장 가까운 하나는 200m까지)에 있는 지하 구간을 쓴다.
공공 자료: 15176848 충청남도 침수대응시설(차단기), 15110485 대전광역시 지하차도 현황
사용: python build_under.py roads.osm.pbf RAW_DIR OUT_DIR  → kr-under.tsv(flood 위도 경도 번호), kr-ic.tsv(위도 경도 이름)
"""
import csv, glob, io, math, re, sys
import osmium
ROADS, RAW, OUT = sys.argv[1:4]
ic, ways, used = [], [], set()
class H(osmium.SimpleHandler):
    def node(self, n):
        if n.tags.get('highway') == 'motorway_junction':
            nm = (n.tags.get('name') or n.tags.get('name:ko') or '').strip()
            if re.search('[가-힣]', nm): ic.append((n.location.lat, n.location.lon, re.split('[;/]', nm)[0].strip()))
    def way(self, w):
        t = w.tags; nm = (t.get('tunnel:name') or '') + '|' + (t.get('name') or '')
        if 'tunnel' not in t and '지하차도' not in nm: return
        if t.get('highway') in (None, 'footway', 'path', 'steps', 'cycleway', 'pedestrian', 'construction', 'proposed') or t.get('tunnel') == 'building_passage': return
        ways.append((w.id, '지하차도' in nm and '옆' not in nm, [(n.lat, n.lon) for n in w.nodes if n.location.valid()]))
H().apply_file(ROADS, locations=True)
def xy(p, o): return (p[1] - o[1]) * 111320 * math.cos(math.radians(o[0])), (p[0] - o[0]) * 111320
def off(p, l):
    b = 1e9
    for a, c in zip(l, l[1:]):
        ax, ay = xy(a, p); cx, cy = xy(c, p); dx, dy = cx - ax, cy - ay; k = max(0, min(1, -(ax * dx + ay * dy) / max(1e-9, dx * dx + dy * dy))); b = min(b, math.hypot(ax + dx * k, ay + dy * k))
    return b
def length(l): return sum(math.hypot(*xy(b, a)) for a, b in zip(l, l[1:]))
def rows(num):
    for f in glob.glob(f'{RAW}/{num}__*.csv'):
        b = open(f, 'rb').read()
        try: t = b.decode('utf-8-sig')
        except UnicodeDecodeError: t = b.decode('cp949')
        yield from csv.DictReader(io.StringIO(t))
off_pts = [(float(r['위도']), float(r['경도'])) for r in rows('15176848') if r['위도'].strip()]
try:
    from pyproj import Transformer
    tr = Transformer.from_crs(5186, 4326, always_xy=True)
    for r in rows('15110485'):
        n = [float(x) for x in re.findall(r'-?\d+\.\d+|-?\d+', r['지리정보(WKT)'])]; x = n[0::2]; y = n[1::2]; lon, lat = tr.transform(sum(x) / len(x), sum(y) / len(y)); off_pts.append((lat, lon))
except ImportError: print('pyproj 없음: 대전 자료 건너뜀')
pick = {w[0] for w in ways if w[1] and len(w[2]) > 1}; named = len(pick); miss = 0
for p in off_pts:
    near = sorted((off(p, w[2]), w[0]) for w in ways if len(w[2]) > 1 and abs(w[2][0][0] - p[0]) < .01 and abs(w[2][0][1] - p[1]) < .012)
    near = [x for x in near if x[0] < 80] or [x for x in near[:1] if x[0] < 200]
    if not near: miss += 1
    elif not any(i in pick for _, i in near): pick |= {i for _, i in near}
print('이름으로', named, '공공 자료로 더함', len(pick) - named, '공공 자료 자리', len(off_pts), '지도에 지하 구간이 없음', miss)
n = 0
with open(f'{OUT}/kr-under.tsv', 'w', encoding='utf-8') as f:
    for i, _, l in ways:
        L = length(l)
        if i not in pick or L < 8: continue
        def ext(a, b, m):   # a 에서 b 반대쪽으로 m 더
            x, y = xy(b, a); d = math.hypot(x, y) or 1; return a[0] - y / d * m / 111320, a[1] - x / d * m / (111320 * math.cos(math.radians(a[0])))
        q = [ext(l[0], l[1], 12)] + l + [ext(l[-1], l[-2], 12)]; s = 0; nxt = 0; total = length(q)
        for a, b in zip(q, q[1:]):
            d = math.hypot(*xy(b, a))
            while nxt <= s + d and d > 0: k = (nxt - s) / d; f.write(f'flood\t{a[0] + (b[0] - a[0]) * k:.5f}\t{a[1] + (b[1] - a[1]) * k:.5f}\tu{i}\n'); n += 1; nxt += 20
            s += d
with open(f'{OUT}/kr-ic.tsv', 'w', encoding='utf-8') as f:
    for a, b, c in sorted(set(ic)): f.write(f'{a:.5f}\t{b:.5f}\t{c}\n')
print('지하차도 길', len(pick), '점', n, '· 나들목·분기점', len(set(ic)))
