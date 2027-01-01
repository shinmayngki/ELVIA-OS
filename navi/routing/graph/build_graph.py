"""ELVIA 기기 안 경로 계산용 한국 도로망 파일(.elvg) 만들기

입력: 도로 + 회전 제한(relation type=restriction)만 남긴 OSM PBF
출력: kr-roads.elvg (작은 이진 파일, 앱이 그대로 메모리에 올려 A* 로 경로 계산)

- 교차로(도로 2개 이상이 만나는 점)와 도로 끝만 '노드'로, 그 사이 점들은 모양(shape)으로 보관
- 일방통행, 제한속도(없으면 도로 종류별 기본값), 도로 이름(ref 포함), 터널·다리·유료도로 표시
- 회전 제한: no_* / only_* (via 노드 방식)
- 빠른 위치 찾기용 격자 색인 (0.01도 칸 → 지나가는 도로 목록)

형식 (리틀엔디언):
  "ELVG" u32 버전, u32 노드수, u32 간선수, u32 모양점수, u32 이름수, u32 회전제한수, u32 격자칸수, u32 격자항목수
  노드:  i32 위도e7, i32 경도e7                         × 노드수
  firstOut: i32 × (노드수+1)                           (CSR, 방향 간선)
  간선:  i32 도착노드, i32 길이(cm), u8 속도km/h, u8 도로등급, u8 플래그, u8 예비, i32 이름번호, i32 모양시작, i32 모양개수(음수면 역방향), i32 원래길번호  × 간선수
  모양:  i32 위도e7, i32 경도e7                         × 모양점수
  이름:  i32 오프셋 × (이름수+1), 그다음 UTF-8 바이트
  회전제한: i32 from간선, i32 to간선, i32 via노드, i32 종류(0=금지,1=only)   × 회전제한수
  격자:  i64 칸키 × 칸수, i32 시작 × (칸수+1), i32 간선번호 × 항목수   (칸키 = (위도*100 내림)<<32 | (경도*100 내림))
  (버전 2) 출발노드: i32 × 간선수, 처음방향: i16 × 간선수, 마지막방향: i16 × 간선수   ← 느린 기기에서 시작할 때 계산하지 않게
  플래그: 1 터널, 2 다리, 4 유료, 8 회전교차로, 16 제한속도가 OSM 에 실제로 적힘,
          32 단지·주차장 안 길(주차 통로, 거주자만 다니는 길): 출발지나 목적지 가까이에서만 쓰고 지름길로는 쓰지 않음 (0.2.49)
"""
import math, struct, sys, time
from array import array
import osmium

CLS = {"motorway": 1, "motorway_link": 2, "trunk": 3, "trunk_link": 4, "primary": 5, "primary_link": 6, "secondary": 7,
       "secondary_link": 8, "tertiary": 9, "tertiary_link": 10, "unclassified": 11, "residential": 12, "living_street": 13,
       "service": 14, "road": 15}
DEFAULT_KMH = {1: 100, 2: 60, 3: 80, 4: 50, 5: 60, 6: 40, 7: 50, 8: 40, 9: 40, 10: 30, 11: 30, 12: 30, 13: 20, 14: 20, 15: 30}
SKIP_SERVICE = {"drive-through", "emergency_access"}
LOT = 32; LOT_KMH = 10
NOACCESS = {"no", "private", "agricultural", "forestry", "delivery", "destination_only"}


def tagged_speed(tags):
    v = tags.get("maxspeed", "")
    try:
        v = float(v.split()[0].replace("km/h", "")) if v else 0
    except ValueError:
        return False
    return 5 <= v <= 130


def speed_of(tags, cls):
    v = tags.get("maxspeed", "")
    try:
        v = float(v.split()[0].replace("km/h", "")) if v else 0
    except ValueError:
        v = 0
    v = v if 5 <= v <= 130 else DEFAULT_KMH[cls]
    return int(v)


class Ways(osmium.SimpleHandler):
    def __init__(self):
        super().__init__()
        self.ways = []      # (way_id, node_ids, cls, kmh, oneway(+1/-1/0), name, flags)
        self.restr = []     # (from_way, via_node, to_way, kind)

    def way(self, w):
        t = w.tags; hw = t.get("highway")
        if hw not in CLS: return
        if hw == "service" and t.get("service") in SKIP_SERVICE: return
        if t.get("area") == "yes": return
        cls = CLS[hw]
        # 아파트 단지 안: 주차 통로와 '거주자만' 길은 표시를 달아 넣음(지하 주차장은 GPS 가 안 되므로 뺌)
        aisle = hw == "service" and t.get("service") == "parking_aisle"
        if aisle and (t.get("tunnel") == "yes" or t.get("layer", "0").startswith("-") or t.get("indoor") == "yes" or t.get("location") == "underground" or t.get("level", "0").startswith("-")): return
        acc = [t.get(k) for k in ("access", "motor_vehicle", "motorcar")]
        if any(a in NOACCESS and not (a == "private" and cls >= 11) for a in acc): return
        lot = aisle or "private" in acc
        ow = t.get("oneway", "")
        one = 1 if ow in ("yes", "1", "true") or (cls in (1, 2) and ow != "no") or t.get("junction") in ("roundabout", "circular") else (-1 if ow == "-1" else 0)
        name = t.get("name:ko") or t.get("name") or ""
        ref = t.get("ref", "")
        if ref and cls <= 4: name = f"{name}|{ref}" if name else f"|{ref}"
        flags = (1 if t.get("tunnel") in ("yes", "building_passage") else 0) | (2 if t.get("bridge") == "yes" else 0) | (4 if t.get("toll") == "yes" else 0) \
            | (8 if t.get("junction") in ("roundabout", "circular") else 0) | (16 if tagged_speed(t) else 0) | (LOT if lot else 0)
        self.ways.append((w.id, [n.ref for n in w.nodes], cls, min(LOT_KMH, speed_of(t, cls)) if lot else speed_of(t, cls), one, name, flags))

    def relation(self, r):
        t = r.tags
        if t.get("type") != "restriction": return
        rv = t.get("restriction") or t.get("restriction:motorcar") or ""
        if not (rv.startswith("no_") or rv.startswith("only_")): return
        fr = to = via = None
        for m in r.members:
            if m.role == "from" and m.type == "w": fr = m.ref
            elif m.role == "to" and m.type == "w": to = m.ref
            elif m.role == "via" and m.type == "n": via = m.ref
        if fr and to and via: self.restr.append((fr, via, to, 0 if rv.startswith("no_") else 1))


class Coords(osmium.SimpleHandler):
    def __init__(self, need):
        super().__init__(); self.need = need; self.c = {}

    def node(self, n):
        if n.id in self.need: self.c[n.id] = (int(round(n.location.lat * 1e7)), int(round(n.location.lon * 1e7)))


def drop_islands(h):
    """보통 도로와 이어지지 않는 단지 길은 뺌 (목적지가 그 길에 붙으면 경로를 못 찾음)"""
    up = {}
    def root(a):
        while up.setdefault(a, a) != a: up[a] = up[up[a]]; a = up[a]
        return a
    lots = [w for w in h.ways if w[6] & LOT]; inside = {n for w in lots for n in w[1]}
    for w in lots:
        for n in w[1][1:]: up[root(n)] = root(w[1][0])
    ok = {root(n) for w in h.ways if not w[6] & LOT for n in w[1] if n in inside}
    keep = [w for w in h.ways if not w[6] & LOT or root(w[1][0]) in ok]
    print(f"lot ways {len(lots)}  not connected {len(h.ways) - len(keep)}", flush=True)
    h.ways = keep


def main(src, out):
    t0 = time.time()
    h = Ways(); h.apply_file(src, locations=False)
    drop_islands(h)
    print(f"ways {len(h.ways)}  restrictions {len(h.restr)}  {time.time() - t0:.0f}s", flush=True)
    use = {}
    for _, nodes, *_ in h.ways:
        for i, n in enumerate(nodes):
            use[n] = use.get(n, 0) + (2 if i in (0, len(nodes) - 1) else 1)
    cs = Coords(use); cs.apply_file(src)
    coords = cs.c
    print(f"nodes referenced {len(use)}  coords {len(coords)}  {time.time() - t0:.0f}s", flush=True)
    restr_vias = {v for _, v, _, _ in h.restr}
    # 그래프 노드: 2번 이상 쓰인 점(교차로) 또는 길 끝, 회전제한 via
    nid = {}
    def gid(osm):
        if osm not in nid: nid[osm] = len(nid)
        return nid[osm]
    segs = []   # (a, b, length_cm, kmh, cls, one, name_idx, flags, shape_list, way_id)
    names = {"": 0}; name_list = [""]
    def name_idx(s):
        if s not in names: names[s] = len(name_list); name_list.append(s)
        return names[s]
    for wid, nodes, cls, kmh, one, name, flags in h.ways:
        nodes = [n for n in nodes if n in coords]
        if len(nodes) < 2: continue
        start = 0; ni = name_idx(name)
        for i in range(1, len(nodes)):
            n = nodes[i]
            if i == len(nodes) - 1 or use.get(n, 0) >= 2 or n in restr_vias:
                part = nodes[start:i + 1]
                L = 0.0
                for a, b in zip(part, part[1:]):
                    la, lo = coords[a]; lb, lob = coords[b]
                    dy = (lb - la) * 1e-7 * 111320.0; dx = (lob - lo) * 1e-7 * 111320.0 * math.cos(math.radians(la * 1e-7))
                    L += math.hypot(dx, dy)
                if part[0] != part[-1] or len(part) > 2:
                    segs.append((gid(part[0]), gid(part[-1]), max(1, int(L * 100)), kmh, cls, one, ni, flags, part[1:-1], wid))
                start = i
    N = len(nid)
    print(f"graph nodes {N}  segments {len(segs)}  names {len(name_list)}  {time.time() - t0:.0f}s", flush=True)
    inv0 = [None] * N
    for osm, g in nid.items(): inv0[g] = coords[osm]
    inv_pt = lambda g: inv0[g]
    # 방향 간선 만들기
    out_lists = [[] for _ in range(N)]
    shape = array("i"); seg_shape = []
    for si, (a, b, L, kmh, cls, one, ni, fl, part, wid) in enumerate(segs):
        st = len(shape) // 2
        for n in part: shape.extend(coords[n])
        seg_shape.append((st, len(part)))
        if one >= 0: out_lists[a].append((b, si, False))
        if one <= 0: out_lists[b].append((a, si, True))
    first = array("i", [0] * (N + 1)); E = 0
    for i in range(N): first[i] = E; E += len(out_lists[i])
    first[N] = E
    srcs = array("i"); b_in = array("h"); b_out = array("h")
    def brg(p, q):
        la, lo = p; lb, lob = q
        return int(round(math.degrees(math.atan2((lob - lo) * math.cos(math.radians(la * 1e-7)), lb - la)))) % 360
    tgt = array("i"); ln = array("i"); spd = bytearray(); cl = bytearray(); fg = bytearray(); nm = array("i"); shs = array("i"); shn = array("i"); wids = array("i")
    edge_of = {}   # (way_id, from_node, to_node) → 방향 간선 번호 (회전제한 연결용)
    by_way_at = {}  # (way_id, via_node, 'in'/'out') → 간선들
    e = 0
    for u in range(N):
        for (v, si, rev) in out_lists[u]:
            a, b, L, kmh, cls, one, ni, fl, part, wid = segs[si]
            st, cnt = seg_shape[si]
            tgt.append(v); ln.append(L); spd.append(min(255, kmh)); cl.append(cls); fg.append(fl); nm.append(ni)
            shs.append(st); shn.append(-cnt if rev else cnt); wids.append(wid & 0x7FFFFFFF)
            pts = [coords[n] for n in part]
            if rev: pts = pts[::-1]
            seq = [inv_pt(u)] + pts + [inv_pt(v)]
            srcs.append(u); b_out.append(brg(seq[0], seq[1])); b_in.append(brg(seq[-2], seq[-1]))
            by_way_at.setdefault((wid, v, "in"), []).append(e)
            by_way_at.setdefault((wid, u, "out"), []).append(e)
            e += 1
    # 회전 제한 → 방향 간선 쌍
    rr = array("i")
    for fr, via, to, kind in h.restr:
        if via not in nid: continue
        vv = nid[via]
        for ein in by_way_at.get((fr, vv, "in"), []):
            for eout in by_way_at.get((to, vv, "out"), []):
                rr.extend((ein, eout, vv, kind))
    nR = len(rr) // 4
    # 격자 색인 (0.01도)
    cells = {}
    lat = array("i"); lon = array("i")
    inv = [None] * N
    for osm, g in nid.items(): inv[g] = coords[osm]
    for g in range(N): lat.append(inv[g][0]); lon.append(inv[g][1])
    for si, (a, b, L, kmh, cls, one, ni, fl, part, wid) in enumerate(segs):
        pts = [inv[a]] + [coords[n] for n in part] + [inv[b]]
        ks = {((p[0] // 100000) << 32) | ((p[1] // 100000) & 0xFFFFFFFF) for p in pts}
        # 긴 선분 사이 칸도 채움
        for p, q in zip(pts, pts[1:]):
            steps = int(max(abs(q[0] - p[0]), abs(q[1] - p[1])) // 50000)
            for k in range(1, steps):
                y = p[0] + (q[0] - p[0]) * k // steps; x = p[1] + (q[1] - p[1]) * k // steps
                ks.add(((y // 100000) << 32) | ((x // 100000) & 0xFFFFFFFF))
        # 세그먼트를 대표하는 방향 간선 하나 (앞방향 있으면 앞방향)
        for k in ks: cells.setdefault(k, []).append(si)
    # 세그먼트 → 대표 방향 간선
    seg_edge = [-1] * len(segs)
    for u in range(N):
        for j, (v, si, rev) in enumerate(out_lists[u]):
            if seg_edge[si] < 0 or not rev: seg_edge[si] = first[u] + j
    keys = sorted(cells); cstart = array("i"); items = array("i")
    for k in keys: cstart.append(len(items)); items.extend(seg_edge[si] for si in cells[k])
    cstart.append(len(items))
    nb = [s.encode("utf-8") for s in name_list]; noff = array("i"); o = 0
    for x in nb: noff.append(o); o += len(x)
    noff.append(o)
    with open(out, "wb") as f:
        f.write(b"ELVG"); f.write(struct.pack("<8I", 2, N, E, len(shape) // 2, len(name_list), nR, len(keys), len(items)))
        node = array("i"); [node.extend((lat[g], lon[g])) for g in range(N)]
        for arr in (node, first): f.write(arr.tobytes())
        rec = bytearray()
        for i in range(E):
            rec += struct.pack("<iiBBBBiiii", tgt[i], ln[i], spd[i], cl[i], fg[i], 0, nm[i], shs[i], shn[i], wids[i])
            if len(rec) > 1 << 22: f.write(rec); rec = bytearray()
        f.write(rec)
        f.write(shape.tobytes()); f.write(noff.tobytes()); f.write(b"".join(nb))
        f.write(rr.tobytes())
        f.write(array("q", keys).tobytes()); f.write(cstart.tobytes()); f.write(items.tobytes())
        f.write(srcs.tobytes()); f.write(b_out.tobytes()); f.write(b_in.tobytes())
    import os
    print(f"wrote {out}: {os.path.getsize(out) / 1e6:.1f} MB  nodes {N} edges {E} shape {len(shape) // 2} restrictions {nR} cells {len(keys)}  {time.time() - t0:.0f}s")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
