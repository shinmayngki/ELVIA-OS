"""ELVIA 내 차 3D 모델을 코드로 생성한다 (패스트백 세단 + 입체 화살표).

좌표: x 오른쪽, y 앞쪽, z 위 (단위 m). 차 길이 4.8m, 폭 1.86m, 높이 1.44m.
재질 번호: 0 차체(렌더 시 픽셀 단위로 도장/유리/등 분류), 8 미러, 1 유리, 2 타이어, 3 후미등, 4 전조등, 5 화살표 밝은 면, 6 화살표 어두운 면, 7 화살표 옆면
glTF로도 내보내 앱(Filament 등)에서 실제 3D로 쓸 수 있게 한다.
"""
import json, struct, base64
import numpy as np

L, HALF_W, Z0 = 4.8, 0.93, 0.18


def _interp(s, pts):
    xs, ys = zip(*pts)
    return np.interp(s, xs, ys)


def _catmull(points, n_out):
    """제어점을 부드러운 곡선으로 (Catmull-Rom)"""
    P = np.array(points, float)
    P = np.vstack([P[0], P, P[-1]])
    seg = len(P) - 3
    out = []
    for i in range(seg):
        p0, p1, p2, p3 = P[i:i + 4]
        for t in np.linspace(0, 1, max(2, n_out // seg), endpoint=(i == seg - 1)):
            t2, t3 = t * t, t * t * t
            out.append(0.5 * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3))
    return np.array(out)


# 길이 방향 단면 프로필 (s: 뒤 0 → 앞 1). 렌더러도 같은 함수로 유리·등 경계를 픽셀 단위로 판단한다.
HB_PTS = [(0, .78), (.03, .95), (.08, 1.02), (.16, 1.03), (.5, 1.0), (.71, .98), (.85, .92), (.96, .80), (1, .62)]
HR_PTS = [(0, 0), (.15, 0), (.165, 1.04), (.30, 1.30), (.43, 1.43), (.55, 1.44), (.64, 1.28), (.715, .99), (1, 0)]


def half_width(s):
    return HALF_W * (1 - 0.05 * s) * np.clip(1 - np.abs(2 * s - 1) ** 7, 0, 1) ** (1 / 7)


def belt(s):
    return _interp(s, HB_PTS)


def roof(s):
    hb, hr = belt(s), _interp(s, HR_PTS)
    return np.where(hr > hb + 0.02, hr, hb)


def sedan(n_st=170, n_half=30):
    u = np.linspace(0, 1, n_st)
    s = 0.5 - 0.5 * np.cos(np.pi * u)
    s = 0.5 * s + 0.5 * u
    W, Hb, Hr = half_width(s), belt(s), roof(s)
    green = Hr > Hb + 0.02
    secs, mats_v = [], []
    for i in range(n_st):
        w, hb, hr = max(W[i], 1e-3), Hb[i], Hr[i]
        g = hr - hb
        wr = 0.62 * w
        half = [(0.86 * w, Z0), (0.99 * w, 0.36), (w, 0.58), (0.955 * w, hb)]
        if g > 0.02:
            half += [(wr + (0.93 * w - wr) * 0.45, hb + g * 0.45), (wr, hb + g * 0.88), (wr * 0.6, hr - 0.01), (0, hr)]
        else:
            half += [(0.8 * w, hb + 0.03), (0.55 * w, hb + 0.05), (0.25 * w, hb + 0.058), (0, hb + 0.06)]
        c = _catmull(half, n_half)
        full = np.vstack([c, (c[::-1] * [-1, 1])[1:]])
        y = (s[i] - 0.5) * L
        secs.append(np.column_stack([full[:, 0], np.full(len(full), y), full[:, 1]]))
        mats_v.append((hb, green[i], s[i]))
    V = np.array(secs)  # (n_st, n_pts, 3)
    n_pts = V.shape[1]
    verts = V.reshape(-1, 3)
    tris, mats = [], []
    for i in range(n_st - 1):
        hb, gr, si = mats_v[i]
        for j in range(n_pts - 1):
            a, b = i * n_pts + j, i * n_pts + j + 1
            c, d = a + n_pts, b + n_pts
            m = 0
            tris += [(a, c, b), (b, c, d)]
            mats += [m, m]
    verts = list(map(tuple, verts))
    tris = list(tris)
    # 바퀴 (살짝만 보이게), 사이드미러
    for (sx, sy) in [(-1, -1.42), (1, -1.42), (-1, 1.45), (1, 1.45)]:
        _cyl(verts, tris, mats, cx=sx * 0.83, cy=sy, cz=0.34, r=0.34, w=0.25, m=2)
    for sx in (-1, 1):
        _box(verts, tris, mats, cx=sx * 0.98, cy=0.98, cz=1.05, dx=0.09, dy=0.06, dz=0.05, m=8)
    return np.array(verts, float), np.array(tris, int), np.array(mats, int)


def _cyl(verts, tris, mats, cx, cy, cz, r, w, m, n=24):
    base = len(verts)
    for side in (-w / 2, w / 2):
        for k in range(n):
            a = 2 * np.pi * k / n
            verts.append((cx + side, cy + r * np.cos(a), cz + r * np.sin(a)))
    for k in range(n):
        k2 = (k + 1) % n
        a, b, c, d = base + k, base + k2, base + n + k, base + n + k2
        tris += [(a, c, b), (b, c, d)]; mats += [m, m]
    for off in (0, n):  # 옆면 뚜껑
        ctr = len(verts); verts.append((cx + (-w / 2 if off == 0 else w / 2), cy, cz))
        for k in range(n):
            tris.append((ctr, base + off + k, base + off + (k + 1) % n)); mats.append(m)


def _box(verts, tris, mats, cx, cy, cz, dx, dy, dz, m):
    base = len(verts)
    for x in (-dx, dx):
        for y in (-dy, dy):
            for z in (-dz, dz):
                verts.append((cx + x, cy + y, cz + z))
    faces = [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)]
    for a, b, c, d in faces:
        tris += [(base + a, base + b, base + c), (base + a, base + c, base + d)]; mats += [m, m]


def arrow():
    """땅에 누운 입체 화살표: 가운데 능선이 솟은 크리스탈형 (좌 밝은 면 / 우 어두운 면)"""
    tip, wr, notch, wl = (0, 2.3), (1.5, -1.7), (0, -0.85), (-1.5, -1.7)
    top_ridge, top_edge = 0.42, 0.14
    verts = [(tip[0], tip[1], top_ridge), (wr[0], wr[1], top_edge), (notch[0], notch[1], top_ridge * 0.8),
             (wl[0], wl[1], top_edge)]
    # 바닥
    verts += [(tip[0], tip[1], 0), (wr[0], wr[1], 0), (notch[0], notch[1], 0), (wl[0], wl[1], 0)]
    tris = [(0, 2, 1), (0, 3, 2)]
    mats = [6, 5]
    outline = [0, 1, 2, 3]
    for k in range(4):
        a, b = outline[k], outline[(k + 1) % 4]
        tris += [(a, b, b + 4), (a, b + 4, a + 4)]; mats += [7, 7]
    return np.array(verts, float), np.array(tris, int), np.array(mats, int)


def normals(V, T):
    fn = np.cross(V[T[:, 1]] - V[T[:, 0]], V[T[:, 2]] - V[T[:, 0]])
    vn = np.zeros_like(V)
    for k in range(3):
        np.add.at(vn, T[:, k], fn)
    vn /= np.linalg.norm(vn, axis=1, keepdims=True) + 1e-12
    return vn, fn / (np.linalg.norm(fn, axis=1, keepdims=True) + 1e-12)


def export_gltf(path, V, T, M, colors):
    """재질별 primitive로 나눈 단일 메쉬 glTF (임베디드 버퍼)"""
    vn, _ = normals(V, T)
    buf, views, accs, prims = b"", [], [], []
    pos = V.astype(np.float32).tobytes(); nor = vn.astype(np.float32).tobytes()
    for data, target in ((pos, 34962), (nor, 34962)):
        views.append({"buffer": 0, "byteOffset": len(buf), "byteLength": len(data), "target": target}); buf += data
    accs.append({"bufferView": 0, "componentType": 5126, "count": len(V), "type": "VEC3",
                 "min": V.min(0).tolist(), "max": V.max(0).tolist()})
    accs.append({"bufferView": 1, "componentType": 5126, "count": len(V), "type": "VEC3"})
    mats_json = []
    for mi in sorted(set(M.tolist())):
        idx = T[M == mi].astype(np.uint32).tobytes()
        while len(buf) % 4: buf += b"\0"
        views.append({"buffer": 0, "byteOffset": len(buf), "byteLength": len(idx), "target": 34963}); buf += idx
        accs.append({"bufferView": len(views) - 1, "componentType": 5125, "count": int((M == mi).sum() * 3), "type": "SCALAR"})
        c, metal, rough, emis = colors[mi]
        mat = {"name": f"m{mi}", "pbrMetallicRoughness": {"baseColorFactor": list(c) + [1], "metallicFactor": metal, "roughnessFactor": rough}}
        if emis: mat["emissiveFactor"] = list(c)
        mats_json.append(mat)
        prims.append({"attributes": {"POSITION": 0, "NORMAL": 1}, "indices": len(accs) - 1, "material": len(mats_json) - 1})
    g = {"asset": {"version": "2.0", "generator": "ELVIA car3d"}, "scene": 0, "scenes": [{"nodes": [0]}],
         "nodes": [{"mesh": 0, "rotation": [-0.7071068, 0, 0, 0.7071068]}],  # z-up → glTF y-up
         "meshes": [{"primitives": prims}], "materials": mats_json, "accessors": accs, "bufferViews": views,
         "buffers": [{"byteLength": len(buf), "uri": "data:application/octet-stream;base64," + base64.b64encode(buf).decode()}]}
    open(path, "w").write(json.dumps(g))
