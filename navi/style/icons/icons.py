"""ELVIA 내비 아이콘 정의 (SVG). 낮/밤 테마별로 색만 바뀐다.

모든 글리프는 24x24 격자 기준으로 그리고 배지 크기에 맞춰 축소·확대한다.
디자인 원칙: 순정 내비처럼 단순한 원형 배지 + 흰 글리프, 카테고리별 차분한 색.
살구색·과한 민트는 쓰지 않는다.
"""

# ---------- 24x24 글리프 (흰색으로 그림) ----------
G = {
    "fuel": '<path d="M5 4h8a1 1 0 0 1 1 1v15H4V5a1 1 0 0 1 1-1z"/><rect x="6" y="6.5" width="6" height="4" rx=".6" fill="var(--bg)"/>'
            '<path d="M14 9h2.2a1.8 1.8 0 0 1 1.8 1.8V17a1 1 0 0 0 2 0V8.5L17.6 6" fill="none" stroke="#fff" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/>',
    "charging": '<path d="M13.5 2 5 13.5h6L9.8 22 19 9.8h-6.2z"/>',
    "parking": '<path d="M7 3.5h6.2a5 5 0 0 1 0 10H10.4V20.5H7zM10.4 6.5v4h2.6a2 2 0 0 0 0-4z"/>',
    "hospital": '<path d="M9.5 4h5v5.5H20v5h-5.5V20h-5v-5.5H4v-5h5.5z"/>',
    "rest": '<path d="M4 9h12v4.5A5.5 5.5 0 0 1 10.5 19h-1A5.5 5.5 0 0 1 4 13.5z"/>'
            '<path d="M16 10.5h1.5a2.5 2.5 0 0 1 0 5H16" fill="none" stroke="#fff" stroke-width="1.8"/>'
            '<path d="M7.5 3.5c0 1.5 1.5 1.5 1.5 3M11 3.5c0 1.5 1.5 1.5 1.5 3" fill="none" stroke="#fff" stroke-width="1.4" stroke-linecap="round"/>',
    "train": '<path d="M7 3h10a3 3 0 0 1 3 3v9a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3V6a3 3 0 0 1 3-3z"/>'
             '<rect x="6.5" y="6" width="11" height="5" rx="1" fill="var(--bg)"/><circle cx="8.5" cy="14.5" r="1.3" fill="var(--bg)"/>'
             '<circle cx="15.5" cy="14.5" r="1.3" fill="var(--bg)"/><path d="M7.5 18 5.5 21.5M16.5 18l2 3.5" stroke="#fff" stroke-width="1.8" stroke-linecap="round"/>',
    "bus": '<rect x="4.5" y="3" width="15" height="15" rx="3"/><rect x="6.5" y="5.5" width="11" height="6" rx="1" fill="var(--bg)"/>'
           '<circle cx="8.3" cy="14.6" r="1.2" fill="var(--bg)"/><circle cx="15.7" cy="14.6" r="1.2" fill="var(--bg)"/>'
           '<rect x="6" y="17" width="3" height="3.5" rx="1"/><rect x="15" y="17" width="3" height="3.5" rx="1"/>',
    "cafe": '<path d="M4 8h12v5a6 6 0 0 1-6 6 6 6 0 0 1-6-6z"/><path d="M16 9.5h1.3a2.6 2.6 0 0 1 0 5.2H15.6" fill="none" stroke="#fff" stroke-width="1.8"/>'
            '<rect x="3" y="20" width="14" height="1.6" rx=".8"/>',
    "food": '<path d="M6 3v6a2 2 0 0 0 1.5 1.9V21h2V10.9A2 2 0 0 0 11 9V3h-1.2v5H9V3H8v5h-.8V3z"/>'
            '<path d="M16.5 3C14.6 3 13.5 6 13.5 9.5c0 1.7.9 2.8 2 3.1V21h2V3z"/>',
    "shop": '<path d="M5 8h14l-1 12.5a1 1 0 0 1-1 .9H7a1 1 0 0 1-1-.9z"/><path d="M8.5 10V6.5a3.5 3.5 0 0 1 7 0V10" fill="none" stroke="#fff" stroke-width="1.8" stroke-linecap="round"/>',
    "bank": '<path d="M12 2.5 3 7v2h18V7zM5 10.5h2.5v7H5zm5.75 0h2.5v7h-2.5zm5.75 0H19v7h-2.5zM3 19h18v2.5H3z"/>',
    "lodging": '<path d="M3 6h2v7h6V9h7a3 3 0 0 1 3 3v8h-2v-2.5H5V20H3z"/><circle cx="8" cy="10.3" r="2"/>',
    "school": '<path d="M12 3.5 1.5 9 12 14.5 20 10.3V16h1.8V9z"/><path d="M6 12.5v4c1.6 1.6 3.8 2.4 6 2.4s4.4-.8 6-2.4v-4L12 15.6z"/>',
    "police": '<path d="M12 2 4 5v6c0 5 3.4 9.4 8 11 4.6-1.6 8-6 8-11V5z"/><path d="m12 7 1.4 2.9 3.1.4-2.3 2.2.6 3.1L12 14.1l-2.8 1.5.6-3.1-2.3-2.2 3.1-.4z" fill="var(--bg)"/>',
    "toilet": '<circle cx="7.5" cy="4.5" r="2"/><circle cx="16.5" cy="4.5" r="2"/><path d="M5.5 7.5h4l.8 7H9v6.5H6v-6.5H4.7zM14.6 7.5h3.8l2.4 8h-2V21h-4.6v-5.5h-2z"/>',
    "attraction": '<path d="m12 2.5 2.9 6 6.6.8-4.9 4.5 1.3 6.5L12 17l-5.9 3.3 1.3-6.5-4.9-4.5 6.6-.8z"/>',
    "camera": '<path d="M8.5 5h7l1.5 2.5H20a1.5 1.5 0 0 1 1.5 1.5v9A1.5 1.5 0 0 1 20 19.5H4A1.5 1.5 0 0 1 2.5 18V9A1.5 1.5 0 0 1 4 7.5h3z"/>'
              '<circle cx="12" cy="13.2" r="4" fill="var(--bg)"/><circle cx="12" cy="13.2" r="2.2"/>',
    "signal": '<rect x="8" y="2.5" width="8" height="19" rx="3"/><circle cx="12" cy="7" r="1.9" fill="var(--bg)"/>'
              '<circle cx="12" cy="12" r="1.9" fill="var(--bg)"/><circle cx="12" cy="17" r="1.9" fill="var(--bg)"/>',
}

# ---------- POI 카테고리 (글리프, 낮 색, 밤 색) ----------
POI = {  # v2: 선명하지만 형광은 아닌 요즘 앱 톤 (살구·민트 제외)
    "fuel": ("fuel", "#2F74E8", "#2A68D2"),
    "charging": ("charging", "#1597C4", "#1388B0"),
    "parking": ("parking", "#4A5BE6", "#4352CF"),
    "hospital": ("hospital", "#E8455A", "#CF3E51"),
    "rest": ("rest", "#2B8FE0", "#2781CA"),
    "train": ("train", "#46546F", "#414E68"),
    "bus": ("bus", "#2E9B66", "#298B5B"),
    "cafe": ("cafe", "#9A6A3C", "#8A5F36"),
    "food": ("food", "#E5762A", "#CE6A26"),
    "shop": ("shop", "#8656E8", "#784DD1"),
    "bank": ("bank", "#3567B4", "#305DA2"),
    "lodging": ("lodging", "#6E4FD6", "#6347C0"),
    "school": ("school", "#3B9254", "#35834B"),
    "police": ("police", "#2E4885", "#2E4885"),
    "toilet": ("toilet", "#5F6E86", "#566479"),
    "attraction": ("attraction", "#D94F8E", "#C34780"),
}


from brands import BRANDS, is_light  # noqa: E402


def _shade(hexc, f):
    """f>0 밝게, f<0 어둡게"""
    r, g, b = (int(hexc[i:i + 2], 16) for i in (1, 3, 5))
    t = 255 if f > 0 else 0
    f = abs(f)
    return "#%02X%02X%02X" % tuple(round(c + (t - c) * f) for c in (r, g, b))


def poi_svg(name, theme, size=30, spec=None):
    """v2: 둥근 사각(스퀘어클) + 위아래 그라데이션 + 윗면 광택 + 바닥 그림자 + 흰 테두리"""
    glyph, day, night = spec or POI[name]
    base = day if theme == "day" else night
    ink = "#3A2C00" if is_light(base) else "#fff"      # 노란 바탕(이마트24 등)은 글리프를 진하게
    top, bot = _shade(base, .16), _shade(base, -.10)
    rim = "#FFFFFF" if theme == "day" else "#E3EAF5"
    uid = f"{name}-{theme}"
    sq = "M15 2.2c6.6 0 9.2.4 10.6 1.8S27.4 8.4 27.4 15s-.4 9.2-1.8 10.6S21.6 27.4 15 27.4s-9.2-.4-10.6-1.8S2.6 21.6 2.6 15s.4-9.2 1.8-10.6S8.4 2.2 15 2.2z"
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="0 0 30 30" style="--bg:{bot}">'
            f'<defs><linearGradient id="g{uid}" x1=".2" y1="0" x2=".8" y2="1"><stop offset="0" stop-color="{top}"/><stop offset="1" stop-color="{bot}"/></linearGradient>'
            f'<linearGradient id="h{uid}" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff" stop-opacity=".42"/><stop offset="1" stop-color="#fff" stop-opacity="0"/></linearGradient>'
            f'<filter id="s{uid}" x="-30%" y="-30%" width="160%" height="160%"><feGaussianBlur stdDeviation="1.1"/></filter></defs>'
            f'<path d="{sq}" fill="#0A1428" opacity="{.22 if theme == "day" else .55}" filter="url(#s{uid})" transform="translate(0 1.2)"/>'
            f'<path d="{sq}" fill="url(#g{uid})" stroke="{rim}" stroke-width="1.4"/>'
            f'<g transform="translate(6.6 6.6) scale(.7)" fill="{ink}" style="filter:drop-shadow(0 .6px .4px rgba(0,0,0,{.35 if ink == "#fff" else .1}))">{G[glyph].replace('"#fff"', f'"{ink}"')}</g></svg>')


def speed_ring_svg(theme, size=30):
    """과속카메라: 제한속도 숫자를 가운데 얹는 규제표지풍 빨간 원 (숫자는 지도 글자로 표시)"""
    face = "#FFFFFF" if theme == "day" else "#F2F4F8"
    halo = "rgba(0,0,0,.18)" if theme == "day" else "rgba(0,0,0,.45)"
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="0 0 30 30">'
            f'<circle cx="15" cy="15.6" r="14" fill="{halo}"/><circle cx="15" cy="15" r="14" fill="#D7434C"/>'
            f'<circle cx="15" cy="15" r="10.6" fill="{face}"/></svg>')


def cam_badge_svg(kind, theme, size=24):
    """신호·기타 단속카메라: 어두운 사각 배지 + 글리프, 빨간 점으로 단속 표시"""
    bg = "#2C3A55" if theme == "day" else "#2A3756"
    edge = "#FFFFFF" if theme == "day" else "#0E1424"
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="0 0 24 24" style="--bg:{bg}">'
            f'<rect x=".8" y=".8" width="22.4" height="22.4" rx="6" fill="{edge}"/><rect x="2" y="2" width="20" height="20" rx="5" fill="{bg}"/>'
            f'<g transform="translate(5 5) scale(.583)" fill="#fff">{G[kind]}</g>'
            f'<circle cx="19.2" cy="4.8" r="3.4" fill="#D7434C" stroke="{edge}" stroke-width="1.2"/></svg>')


def shield_mw_svg(digits, theme):
    """고속도로 번호: ELVIA식 방패 (짙은 블루 몸체 + 상단 띠, 흰 테두리)"""
    w = 26 if digits <= 2 else 33
    h = 26
    body = "#2E5BA3" if theme == "day" else "#2F5DA8"
    band = "#C9424B"
    edge = "#FFFFFF" if theme == "day" else "#C9D5EA"
    p = (f"M2 4.5 Q2 2 4.5 2 H{w/2-2} Q{w/2} 3.2 {w/2+2} 2 H{w-4.5} Q{w-2} 2 {w-2} 4.5 "
         f"V14 Q{w-2} 20.5 {w/2} 24 Q2 20.5 2 14 Z")
    band_p = (f"M3.4 4.6 Q3.4 3.4 4.6 3.4 H{w/2-2.2} Q{w/2} 4.5 {w/2+2.2} 3.4 H{w-4.6} Q{w-3.4} 3.4 {w-3.4} 4.6 V7.4 H3.4 Z")
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}">'
            f'<path d="{p}" fill="{edge}" stroke="{edge}" stroke-width="2.4" stroke-linejoin="round"/>'
            f'<path d="{p}" fill="{body}"/><path d="{band_p}" fill="{band}"/></svg>')


def shield_nr_svg(digits, theme):
    """국도 번호: 둥근 사각 (밝은 블루), 고속도로 방패와 한눈에 구분"""
    w = 24 if digits <= 2 else 31
    h = 20
    body = "#3C74C2" if theme == "day" else "#3A6AB0"
    edge = "#FFFFFF" if theme == "day" else "#C9D5EA"
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}">'
            f'<rect x="1" y="1" width="{w-2}" height="{h-2}" rx="5.5" fill="{body}" stroke="{edge}" stroke-width="1.8"/></svg>')


# ---------- 내 차 아이콘 (위에서 본 모습, 위쪽이 진행 방향) ----------
def car_svg(kind, size=96):
    glow = ('<defs><radialGradient id="g" cx=".5" cy=".5" r=".5"><stop offset="0" stop-color="#5C9BFF" stop-opacity=".55"/>'
            '<stop offset="1" stop-color="#5C9BFF" stop-opacity="0"/></radialGradient>'
            '<linearGradient id="b" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#FFFFFF"/><stop offset="1" stop-color="#C9D6EC"/></linearGradient></defs>'
            '<circle cx="28" cy="28" r="27" fill="url(#g)"/>')
    if kind == "chevron":  # ELVIA 기본: 호수 위 빛나는 화살표
        body = ('<path d="M28 7 44 46 28 38 12 46z" fill="#1E4E9E" opacity=".35" transform="translate(0 2)"/>'
                '<path d="M28 6 44 45 28 37 12 45z" fill="url(#b)" stroke="#2D63C8" stroke-width="2.6" stroke-linejoin="round"/>'
                '<path d="M28 13 37 37 28 32.5z" fill="#3B7BEA"/>')
    elif kind == "sedan":  # 실버 세단
        body = ('<rect x="17" y="9" width="22" height="40" rx="9" fill="#1F2A3D" opacity=".3" transform="translate(0 1.5)"/>'
                '<rect x="17" y="8" width="22" height="40" rx="9" fill="#DDE3EC" stroke="#8C9BB2" stroke-width="1.2"/>'
                '<path d="M20 19.5q8-3.5 16 0l-1.6 6.5q-6.4-1.8-12.8 0z" fill="#253247"/>'
                '<path d="M21.2 38.5q6.8 1.8 13.6 0l-1 4.2q-5.8 1.2-11.6 0z" fill="#253247"/>'
                '<rect x="21.5" y="27" width="13" height="10.5" rx="2.5" fill="#C7CFDB"/>'
                '<rect x="19" y="9.5" width="5" height="2.2" rx="1.1" fill="#7FB2FF"/><rect x="32" y="9.5" width="5" height="2.2" rx="1.1" fill="#7FB2FF"/>'
                '<rect x="19" y="45" width="5" height="1.8" rx=".9" fill="#E2545C"/><rect x="32" y="45" width="5" height="1.8" rx=".9" fill="#E2545C"/>')
    else:  # suv: 다크 그레이 SUV
        body = ('<rect x="16" y="8.5" width="24" height="41" rx="7" fill="#0B1220" opacity=".35" transform="translate(0 1.5)"/>'
                '<rect x="16" y="7.5" width="24" height="41" rx="7" fill="#3A4558" stroke="#1F2736" stroke-width="1.2"/>'
                '<path d="M19 17.5q9-3 18 0l-1.3 6q-7.7-1.6-15.4 0z" fill="#121A28"/>'
                '<rect x="20" y="25" width="16" height="15" rx="2" fill="#4A566B"/>'
                '<path d="M20.5 26.5h15M20.5 30h15M20.5 33.5h15M20.5 37h15" stroke="#3A4558" stroke-width="1"/>'
                '<path d="M20 42q8 1.6 16 0l-.8 3.6q-7.2 1-14.4 0z" fill="#121A28"/>'
                '<rect x="18" y="8.6" width="5.5" height="2.2" rx="1.1" fill="#7FB2FF"/><rect x="32.5" y="8.6" width="5.5" height="2.2" rx="1.1" fill="#7FB2FF"/>'
                '<rect x="18" y="45.6" width="5.5" height="1.8" rx=".9" fill="#E2545C"/><rect x="32.5" y="45.6" width="5.5" height="1.8" rx=".9" fill="#E2545C"/>')
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="0 0 56 56">{glow}{body}</svg>'


def oneway_svg(theme):
    """일방통행 화살표: 길 방향(오른쪽)으로 눕혀 씀"""
    c = "#7C8BA3" if theme == "day" else "#8E9DBD"
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="20" height="10" viewBox="0 0 20 10">'
            f'<path d="M2 5h13M11.5 1.8L15.4 5l-3.9 3.2" fill="none" stroke="{c}" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"/></svg>')


def pin_svg(kind):
    """목적지(깃발)·들를 곳(점) 핀. 뾰족한 아래 끝이 그 자리"""
    body, glyph = (("#E5484D", '<path d="M14.2 11v15M14.2 11.6h10l-2.6 3.6 2.6 3.6h-10z" fill="#fff" stroke="#fff" stroke-width="1.8" stroke-linejoin="round" stroke-linecap="round"/>') if kind == "dest"
                   else ("#6D5BD0", '<circle cx="18.5" cy="18" r="6" fill="#fff"/>'))
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="37" height="48" viewBox="0 0 37 48"><ellipse cx="18.5" cy="45" rx="6.5" ry="2.4" fill="#000" opacity=".22"/>'
            f'<path d="M18.5 45C13.5 37 3.5 29.5 3.5 18a15 15 0 0 1 30 0c0 11.500-10 19-15 27z" fill="{body}" stroke="#fff" stroke-width="2.4"/>{glyph}</svg>')


def all_icons(theme):
    """스프라이트에 들어갈 (이름, svg) 목록"""
    out = [(f"poi-{n}", poi_svg(n, theme)) for n in POI]
    # 프랜차이즈: 같은 업종 아이콘에 브랜드 색 바탕 (로고 아님)
    out += [(bid, poi_svg(bid, theme, spec=(glyph, color, _shade(color, -.08)))) for bid, _, glyph, color, _, _ in BRANDS]
    out += [("cam-speed", speed_ring_svg(theme)),
            ("cam-signal", cam_badge_svg("signal", theme)),
            ("cam-other", cam_badge_svg("camera", theme))]
    out += [("shield-mw-2", shield_mw_svg(2, theme)), ("shield-mw-3", shield_mw_svg(3, theme)),
            ("shield-nr-2", shield_nr_svg(2, theme)), ("shield-nr-3", shield_nr_svg(3, theme))]
    out += [("oneway", oneway_svg(theme)), ("pin-dest", pin_svg("dest")), ("pin-via", pin_svg("via"))]
    # 내 차 아이콘은 raster/ 폴더의 PNG를 build_sprite.py가 따로 넣는다 (GPT 참고 디자인 원본)
    return out
