"""3D 세단·화살표를 주행 시점(뒤쪽 위)과 탑뷰로 렌더링해 투명 PNG를 만든다.
사용: python render.py OUT_DIR [RASTER_BIN]
셰이딩: 확산광 + 하이라이트 + 하늘 반사(프레넬) + 스튜디오 반사띠 → 자동차 도장 느낌
"""
import os, struct, subprocess, sys
import numpy as np
from PIL import Image, ImageFilter

sys.path.insert(0, os.path.dirname(__file__))
import model  # noqa: E402

OUT = sys.argv[1] if len(sys.argv) > 1 else "out"
RASTER = sys.argv[2] if len(sys.argv) > 2 else "/tmp/raster"
os.makedirs(OUT, exist_ok=True)

PAINTS = {  # 이름: (도장색 RGB 0~1, 금속감)
    "pearl": ((0.93, 0.94, 0.96), 0.0),
    "silver": ((0.70, 0.73, 0.78), 0.5),
    "graphite": ((0.22, 0.24, 0.28), 0.4),
    "blue": ((0.12, 0.30, 0.72), 0.45),
    "black": ((0.05, 0.055, 0.065), 0.2),
}


def sky(r, night=False):
    z = r[..., 2]
    hor = np.array([0.80, 0.84, 0.90]) if not night else np.array([0.30, 0.38, 0.58])
    zen = np.array([0.52, 0.66, 0.92]) if not night else np.array([0.10, 0.14, 0.28])
    gnd = np.array([0.22, 0.23, 0.26]) if not night else np.array([0.05, 0.06, 0.09])
    up = np.clip(z, 0, 1)[..., None] ** 0.6
    col = np.where(z[..., None] >= 0, hor * (1 - up) + zen * up, gnd + (hor - gnd) * np.clip(1 + z * 4, 0, 1)[..., None])
    # 스튜디오 소프트박스 반사띠 (차 윗면 광택 라인)
    band = np.exp(-((z - 0.55) / 0.12) ** 2) * (1.5 if not night else 0.9)
    side = np.exp(-((r[..., 0]) / 0.5) ** 2)
    return col + (band * (0.4 + 0.6 * side))[..., None]


def render(V, T, M, elev_deg, size, paint, night=False, ss=3, pad=0.12):
    e = np.radians(elev_deg)
    d = np.array([0, np.cos(e), -np.sin(e)])      # 카메라가 바라보는 방향 (앞쪽 아래)
    upv = np.array([0, np.sin(e), np.cos(e)])
    right = np.array([1.0, 0, 0])
    vn, _ = model.normals(V, T)
    sx, sy, dep = V @ right, -(V @ upv), V @ d
    span = max(sx.max() - sx.min(), sy.max() - sy.min()) * (1 + 2 * pad)
    S = size * ss
    k = S / span
    cx, cy = (sx.max() + sx.min()) / 2, (sy.max() + sy.min()) / 2
    px, py = (sx - cx) * k + S / 2, (sy - cy) * k + S / 2
    A = 3 + 6
    rec = np.zeros((len(T), 1 + 3 * A), np.float32)
    for vi in range(3):
        idx = T[:, vi]
        rec[:, 1 + vi * A:1 + (vi + 1) * A] = np.column_stack([px[idx], py[idx], dep[idx], vn[idx], V[idx]])
    with open("/tmp/car_in.bin", "wb") as f:
        f.write(struct.pack("ii", len(T), A))
        out = np.empty((len(T), 1 + 3 * A), np.float32)
        out[:] = rec
        mi = M.astype(np.int32).view(np.float32)
        out[:, 0] = mi
        f.write(out.tobytes())
    subprocess.run([RASTER, "/tmp/car_in.bin", "/tmp/car_out.bin", str(S), str(S)], check=True)
    raw = np.fromfile("/tmp/car_out.bin", np.uint8)
    n = S * S
    mat = raw[n * 4:n * 8].view(np.int32).reshape(S, S)
    att = raw[n * 8:].view(np.float32).reshape(S, S, 6)
    N = att[..., :3]; N /= np.linalg.norm(N, axis=-1, keepdims=True) + 1e-9
    P = att[..., 3:]
    v = -d
    ndv = np.clip((N * v).sum(-1), 0, 1)
    r = 2 * ndv[..., None] * N - v
    Ld = np.array([-0.45, -0.35, 1.0]); Ld /= np.linalg.norm(Ld)
    H = Ld + v; H /= np.linalg.norm(H)
    ndl = np.clip((N * Ld).sum(-1), 0, 1)
    ndh = np.clip((N * H).sum(-1), 0, 1)
    env = sky(r, night)
    ao = (0.55 + 0.45 * np.clip((P[..., 2] - 0.18) / 0.5, 0, 1))[..., None]
    img = np.zeros((S, S, 3))
    base, metal = PAINTS[paint]
    base = np.array(base)
    # 0 도장
    F = 0.04 + 0.96 * (1 - ndv) ** 5
    diff = base * (0.28 + 0.72 * ndl[..., None]) * ao
    paint_c = diff * (1 - metal * 0.5) + (F * (0.55 + 0.35 * metal))[..., None] * env * (base * metal + (1 - metal)) \
        + (ndh ** 80 * 0.9)[..., None]
    # 1 유리
    Fg = 0.06 + 0.94 * (1 - ndv) ** 4
    glass_c = np.array([0.02, 0.03, 0.05]) + Fg[..., None] * env * 0.95 + (ndh ** 120 * 1.2)[..., None]
    tire_c = np.array([0.04, 0.04, 0.045]) * (0.5 + ndl[..., None])
    tail_c = np.array([1.0, 0.12, 0.18]) * (0.85 + 0.3 * ndv[..., None])
    head_c = np.array([0.95, 0.98, 1.0]) * (0.8 + 0.3 * ndv[..., None])
    a_light = np.array([0.94, 0.96, 1.0]) * (0.55 + 0.45 * ndl[..., None]) + (F * 0.5)[..., None] * env
    a_dark = np.array([0.20, 0.44, 0.92]) * (0.45 + 0.55 * ndl[..., None]) + (F * 0.5)[..., None] * env
    a_side = np.array([0.10, 0.24, 0.58]) * (0.6 + 0.4 * ndl[..., None])
    # 차체(0): 위치로 유리·후미등·전조등·필러를 픽셀 단위로 판단 → 경계가 매끈
    body = mat == 0
    if body.any():
        sp = np.clip(P[..., 1] / model.L + 0.5, 0, 1)
        hb, hr, hw = model.belt(sp), model.roof(sp), model.half_width(sp)
        z, ax = P[..., 2], np.abs(P[..., 0])
        is_green = (hr > hb + 0.02) & (z > hb + 0.035)
        pillar = is_green & (ax > 0.62 * hw * 0.97) & (z > hr - 0.06)          # 지붕 옆 레일(도장색)
        cpillar = is_green & (sp < 0.2)                                         # 뒷유리 아래 테두리
        m2 = np.where(body, 0, mat)
        m2 = np.where(body & is_green & ~pillar & ~cpillar, 1, m2)
        m2 = np.where(body & (sp < 0.03) & (z > 0.83) & (z < 0.9), 3, m2)     # 가로 일자 후미등
        m2 = np.where(body & (sp > 0.955) & (z > 0.64) & (z < 0.73) & (ax > 0.25), 4, m2)
        mat = m2
    mat = np.where(mat == 8, 0, mat)
    for mi, c in enumerate([paint_c, glass_c, tire_c, tail_c, head_c, a_light, a_dark, a_side]):
        sel = mat == mi
        img[sel] = c[sel]
    alpha = (mat >= 0).astype(np.float64)
    img = np.clip(img, 0, 1)
    rgba = np.dstack([img * 255, alpha * 255]).astype(np.uint8)
    im = Image.fromarray(rgba, "RGBA")
    # 바닥 그림자 (차 실루엣을 아래로 눌러 흐리게)
    sh_a = Image.fromarray((alpha * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(S * 0.02))
    shadow = Image.new("RGBA", (S, S), (5, 10, 25, 0))
    shadow.putalpha(sh_a.point(lambda x: int(x * (0.55 if not night else 0.7))))
    offset = int(S * 0.025)
    base_im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    base_im.alpha_composite(shadow, (0, offset))
    # 지도와 분리되는 얇은 테두리
    edge = Image.fromarray((alpha * 255).astype(np.uint8)).filter(ImageFilter.MaxFilter(ss * 2 + 1))
    rim = Image.new("RGBA", (S, S), (255, 255, 255, 0) if night else (20, 30, 50, 0))
    rim.putalpha(edge.point(lambda x: int(x * (0.35 if night else 0.28))))
    base_im.alpha_composite(rim)
    base_im.alpha_composite(im)
    return base_im.resize((size, size), Image.LANCZOS)


def glow_disc(img, color=(80, 140, 240), strength=0.55, rad=0.42):
    """화살표 아래 바닥 빛"""
    W = img.width
    yy, xx = np.mgrid[0:W, 0:W]
    cx, cy = W / 2, W * 0.56
    dd = np.sqrt(((xx - cx) / (W * rad)) ** 2 + ((yy - cy) / (W * rad * 0.55)) ** 2)
    a = np.clip(1 - dd, 0, 1) ** 1.8 * strength
    g = Image.fromarray(np.dstack([np.full((W, W), c, np.uint8) for c in color] + [(a * 255).astype(np.uint8)]), "RGBA")
    g.alpha_composite(img)
    return g


if __name__ == "__main__":
    import time
    t0 = time.time()
    V, T, M = model.sedan()
    Va, Ta, Ma = model.arrow()
    print("sedan tris", len(T), "arrow tris", len(Ta))
    for night in (False, True):
        tag = "night" if night else "day"
        for paint in PAINTS:
            render(V, T, M, 38, 220, paint, night).save(f"{OUT}/sedan3d_{paint}_drive_{tag}.png")
            render(V, T, M, 90, 220, paint, night).save(f"{OUT}/sedan3d_{paint}_top_{tag}.png")
        a = render(Va, Ta, Ma, 38, 220, "pearl", night, pad=0.25)
        glow_disc(a).save(f"{OUT}/arrow3d_drive_{tag}.png")
        a = render(Va, Ta, Ma, 90, 220, "pearl", night, pad=0.25)
        glow_disc(a, rad=0.45).save(f"{OUT}/arrow3d_top_{tag}.png")
    colors = {0: ((0.93, 0.94, 0.96), 0.0, 0.35, False), 1: ((0.02, 0.03, 0.05), 0.0, 0.05, False),
              2: ((0.04, 0.04, 0.045), 0.0, 0.9, False), 3: ((1.0, 0.12, 0.18), 0.0, 0.4, True),
              4: ((0.95, 0.98, 1.0), 0.0, 0.3, True)}
    colors[8] = colors[0]  # 미러 = 차체색
    model.export_gltf(f"{OUT}/elvia_sedan.gltf", V, T, M, colors)
    print("done %.1fs" % (time.time() - t0))
