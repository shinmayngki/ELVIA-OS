"""ELVIA 내 차 아이콘 v2 — 화살표 4종 + 자동차 4종 (위에서 본 모습, 위쪽이 진행 방향).

모두 96x96. 지면 그림자·반사광·그라데이션으로 입체감을 주고, 지도 위에서 한눈에 띄도록
테두리 대비를 확보했다. 이름은 스프라이트 키로 그대로 쓴다.
"""

SIZE = 96


def _wrap(defs, body, size=SIZE):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="0 0 96 96">'
            f'<defs>{defs}'
            '<filter id="soft" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="3.2"/></filter>'
            '<filter id="soft2" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="1.6"/></filter>'
            f'</defs>{body}</svg>')


# ---------------- 화살표 ----------------
def puck_glow():
    """A. 호수 글로우: 블루 원반 + 흰 테두리 + 흰 화살표, 바깥 은은한 빛 (ELVIA 기본 추천)"""
    d = ('<radialGradient id="halo" cx=".5" cy=".5" r=".5"><stop offset=".45" stop-color="#4F86E8" stop-opacity=".38"/>'
         '<stop offset="1" stop-color="#4F86E8" stop-opacity="0"/></radialGradient>'
         '<linearGradient id="disc" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#6E9CF0"/><stop offset="1" stop-color="#2553B3"/></linearGradient>'
         '<linearGradient id="arw" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FFFFFF"/><stop offset="1" stop-color="#DCE7FB"/></linearGradient>')
    b = ('<circle cx="48" cy="48" r="46" fill="url(#halo)"/>'
         '<ellipse cx="48" cy="54" rx="22" ry="9" fill="#0A1A3A" opacity=".35" filter="url(#soft)"/>'
         '<circle cx="48" cy="48" r="23" fill="#FFFFFF"/>'
         '<circle cx="48" cy="48" r="19.5" fill="url(#disc)"/>'
         '<path d="M38 37 Q48 30 58 37" stroke="#FFFFFF" stroke-opacity=".35" stroke-width="2" fill="none" stroke-linecap="round"/>'
         '<path d="M48 33 59 60 48 54.5 37 60z" fill="url(#arw)" stroke="#1C4699" stroke-width=".8" stroke-linejoin="round"/>')
    return _wrap(d, b)


def puck_crystal():
    """B. 크리스탈: 좌우 면이 나뉜 입체 화살표 (순정 3D 내비 느낌)"""
    d = ('<linearGradient id="L" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#FFFFFF"/><stop offset="1" stop-color="#C9DAF8"/></linearGradient>'
         '<linearGradient id="R" x1="1" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#5D8FEA"/><stop offset="1" stop-color="#1E4BA6"/></linearGradient>'
         '<radialGradient id="ring" cx=".5" cy=".5" r=".5"><stop offset=".6" stop-color="#5C8FE6" stop-opacity="0"/>'
         '<stop offset=".8" stop-color="#5C8FE6" stop-opacity=".35"/><stop offset="1" stop-color="#5C8FE6" stop-opacity="0"/></radialGradient>')
    b = ('<circle cx="48" cy="52" r="38" fill="url(#ring)"/>'
         '<path d="M48 22 70 74 48 64 26 74z" fill="#06142E" opacity=".45" filter="url(#soft)" transform="translate(0 5)"/>'
         '<path d="M48 18 26 72 48 62z" fill="url(#L)"/>'
         '<path d="M48 18 70 72 48 62z" fill="url(#R)"/>'
         '<path d="M48 18 70 72 48 62 26 72z" fill="none" stroke="#173E8C" stroke-width="1.6" stroke-linejoin="round"/>'
         '<path d="M48 24 L48 58" stroke="#FFFFFF" stroke-opacity=".7" stroke-width="1.2"/>')
    return _wrap(d, b)


def puck_ring():
    """C. 링: 흰 원 + 선명한 블루 화살표 + 위치 정확도 원 (깔끔한 모바일 지도식)"""
    d = ('<linearGradient id="a" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#4C82EA"/><stop offset="1" stop-color="#2350B0"/></linearGradient>')
    b = ('<circle cx="48" cy="48" r="44" fill="#3F78E0" opacity=".14"/>'
         '<circle cx="48" cy="48" r="44" fill="none" stroke="#3F78E0" stroke-opacity=".35" stroke-width="1.5"/>'
         '<circle cx="48" cy="51" r="21" fill="#0A1A3A" opacity=".3" filter="url(#soft)"/>'
         '<circle cx="48" cy="48" r="20" fill="#FFFFFF"/>'
         '<circle cx="48" cy="48" r="20" fill="none" stroke="#D5DEEC" stroke-width="1"/>'
         '<path d="M48 33.5 58 58 48 52.5 38 58z" fill="url(#a)" stroke-linejoin="round"/>')
    return _wrap(d, b)


def puck_comet():
    """D. 코멧: 진행 방향으로 빛이 뻗는 화살표 (주행감 강조)"""
    d = ('<linearGradient id="beam" x1="0" y1="1" x2="0" y2="0"><stop offset="0" stop-color="#7FB0FF" stop-opacity=".55"/>'
         '<stop offset="1" stop-color="#7FB0FF" stop-opacity="0"/></linearGradient>'
         '<linearGradient id="body" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FFFFFF"/><stop offset=".55" stop-color="#9CC0FF"/><stop offset="1" stop-color="#2F64C4"/></linearGradient>'
         '<radialGradient id="base" cx=".5" cy=".5" r=".5"><stop offset="0" stop-color="#5C8FE6" stop-opacity=".5"/><stop offset="1" stop-color="#5C8FE6" stop-opacity="0"/></radialGradient>')
    b = ('<path d="M38 40 30 2 66 2 58 40z" fill="url(#beam)"/>'
         '<ellipse cx="48" cy="64" rx="26" ry="14" fill="url(#base)"/>'
         '<path d="M48 30 64 72 48 63 32 72z" fill="#06142E" opacity=".4" filter="url(#soft2)" transform="translate(0 3)"/>'
         '<path d="M48 26 64 70 48 61 32 70z" fill="url(#body)" stroke="#FFFFFF" stroke-width="2" stroke-linejoin="round"/>'
         '<circle cx="48" cy="44" r="2.4" fill="#FFFFFF"/>')
    return _wrap(d, b)


# ---------------- 자동차 ----------------
def _car(paint_mid, paint_edge, glass="#162033", roof=None, extra="", light="#BFE0FF", tail="#FF4A55",
         w=38, h=74, nose=10, tail_r=8, mirrors=True, hood_line=True):
    x0, y0 = 48 - w / 2, 48 - h / 2
    x1, y1 = 48 + w / 2, 48 + h / 2
    body = (f"M{x0+nose*.55} {y0} H{x1-nose*.55} Q{x1} {y0} {x1} {y0+nose} "
            f"V{y1-tail_r} Q{x1} {y1} {x1-tail_r} {y1} H{x0+tail_r} Q{x0} {y1} {x0} {y1-tail_r} V{y0+nose} Q{x0} {y0} {x0+nose*.55} {y0} Z")
    d = (f'<linearGradient id="paint" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="{paint_edge}"/>'
         f'<stop offset=".22" stop-color="{paint_mid}"/><stop offset=".5" stop-color="{paint_mid}"/><stop offset=".78" stop-color="{paint_mid}"/>'
         f'<stop offset="1" stop-color="{paint_edge}"/></linearGradient>'
         '<linearGradient id="spec" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FFFFFF" stop-opacity=".55"/>'
         '<stop offset=".35" stop-color="#FFFFFF" stop-opacity="0"/><stop offset=".7" stop-color="#FFFFFF" stop-opacity="0"/>'
         '<stop offset="1" stop-color="#FFFFFF" stop-opacity=".25"/></linearGradient>'
         f'<linearGradient id="glass" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#3A4C6E"/><stop offset="1" stop-color="{glass}"/></linearGradient>'
         f'<radialGradient id="hl" cx=".5" cy=".5" r=".5"><stop offset="0" stop-color="{light}"/><stop offset="1" stop-color="{light}" stop-opacity="0"/></radialGradient>')
    ws_top, ws_bot = y0 + h * .26, y0 + h * .40     # 앞유리
    rw_top, rw_bot = y0 + h * .78, y0 + h * .86     # 뒷유리
    inset = w * .14
    b = (f'<path d="{body}" fill="#000" opacity=".45" filter="url(#soft)" transform="translate(0 4)"/>'
         + (f'<rect x="{x0-4.5}" y="{ws_top-1}" width="6" height="4.5" rx="2" fill="{paint_edge}"/>'
            f'<rect x="{x1-1.5}" y="{ws_top-1}" width="6" height="4.5" rx="2" fill="{paint_edge}"/>' if mirrors else "")
         + f'<path d="{body}" fill="url(#paint)" stroke="#0B1222" stroke-opacity=".55" stroke-width="1"/>'
         + f'<path d="{body}" fill="url(#spec)"/>'
         + (f'<path d="M{48-w*.28} {y0+3} Q48 {y0+h*.2} {48+w*.28} {y0+3}" stroke="#FFFFFF" stroke-opacity=".35" stroke-width="1" fill="none"/>' if hood_line else "")
         + f'<path d="M{x0+inset} {ws_bot} Q48 {ws_bot-2.5} {x1-inset} {ws_bot} L{x1-inset*.55} {ws_top} Q48 {ws_top-4} {x0+inset*.55} {ws_top} Z" fill="url(#glass)"/>'
         + f'<path d="M{x0+inset*1.3} {ws_top+2} L{x0+inset*2.4} {ws_bot-2}" stroke="#FFFFFF" stroke-opacity=".35" stroke-width="2.2" stroke-linecap="round"/>'
         + (roof if roof is not None else f'<rect x="{x0+inset*.9}" y="{ws_bot+1}" width="{w-inset*1.8}" height="{rw_top-ws_bot-2}" rx="5" fill="{paint_mid}" opacity=".55"/>')
         + f'<path d="M{x0+inset*.9} {rw_top} Q48 {rw_top-1.5} {x1-inset*.9} {rw_top} L{x1-inset*1.3} {rw_bot} Q48 {rw_bot+2} {x0+inset*1.3} {rw_bot} Z" fill="url(#glass)"/>'
         + extra
         + f'<ellipse cx="{x0+w*.2}" cy="{y0+2}" rx="7" ry="5" fill="url(#hl)"/><ellipse cx="{x1-w*.2}" cy="{y0+2}" rx="7" ry="5" fill="url(#hl)"/>'
         + f'<rect x="{x0+w*.1}" y="{y0+1.3}" width="{w*.22}" height="2.4" rx="1.2" fill="#FFFFFF"/>'
         + f'<rect x="{x1-w*.32}" y="{y0+1.3}" width="{w*.22}" height="2.4" rx="1.2" fill="#FFFFFF"/>'
         + f'<rect x="{x0+w*.1}" y="{y1-3.4}" width="{w*.24}" height="2.2" rx="1.1" fill="{tail}"/>'
         + f'<rect x="{x1-w*.34}" y="{y1-3.4}" width="{w*.24}" height="2.2" rx="1.1" fill="{tail}"/>')
    return d, b


def car_sedan():
    """E. 펄 실버 세단"""
    d, b = _car("#EEF2F7", "#8E9AAE")
    return _wrap(d, b)


def car_suv():
    """F. 그래파이트 SUV (루프랙)"""
    rails = ('<rect x="33.5" y="44" width="2.2" height="24" rx="1" fill="#1A212C"/>'
             '<rect x="60.3" y="44" width="2.2" height="24" rx="1" fill="#1A212C"/>')
    d, b = _car("#56627A", "#242C3A", w=42, h=76, nose=7, tail_r=6,
                roof='<rect x="36" y="42" width="24" height="27" rx="3" fill="#3E485C"/>', extra=rails)
    return _wrap(d, b)


def car_ev():
    """G. 화이트 EV (파노라마 글라스 루프 + 앞 라이트바)"""
    lightbar = '<rect x="33" y="11.3" width="30" height="2" rx="1" fill="#8FC3FF"/>'
    d, b = _car("#F7F9FC", "#B3BDCC", roof='<rect x="35.5" y="41" width="25" height="28" rx="6" fill="url(#glass)"/>',
                extra=lightbar, light="#CFE6FF", h=72, nose=12)
    return _wrap(d, b)


def car_coupe():
    """H. ELVIA 블루 쿠페 (긴 보닛, 짧은 캐빈)"""
    stripes = ('<path d="M45 12 V36 M51 12 V36" stroke="#FFFFFF" stroke-opacity=".25" stroke-width="1.6"/>')
    d, b = _car("#3B72D6", "#173B82", w=40, h=76, nose=13, tail_r=10,
                roof='<rect x="35" y="49" width="26" height="15" rx="6" fill="#2D5DB8"/>', extra=stripes)
    return _wrap(d, b)


import re as _re


def _unique(svg, prefix):
    """한 화면에 여러 아이콘을 그릴 때 그라데이션 id가 겹치지 않게 접두어를 붙인다"""
    ids = set(_re.findall(r'id="([^"]+)"', svg))
    for i in ids:
        svg = svg.replace(f'id="{i}"', f'id="{prefix}-{i}"').replace(f'url(#{i})', f'url(#{prefix}-{i})')
    return svg


_RAW = {
    "car-puck-glow": ("A. 호수 글로우 (추천)", puck_glow),
    "car-puck-crystal": ("B. 크리스탈 3D", puck_crystal),
    "car-puck-ring": ("C. 링", puck_ring),
    "car-puck-comet": ("D. 코멧", puck_comet),
    "car-sedan": ("E. 펄 실버 세단", car_sedan),
    "car-suv": ("F. 그래파이트 SUV", car_suv),
    "car-ev": ("G. 화이트 EV", car_ev),
    "car-coupe": ("H. ELVIA 블루 쿠페", car_coupe),
}
VEHICLES = {k: (lab, (lambda f=f, k=k: _unique(f(), k))) for k, (lab, f) in _RAW.items()}
