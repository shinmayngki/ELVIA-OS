package kr.elvia.navi.ui

import androidx.compose.ui.graphics.Color

/** 확정 디자인(Main·TopBar·Dock .dc.html)의 색 값 그대로. 예외: 주간 at·r은 회색 카드 위 글자 대비 4.5:1을 넘도록 조금 진하게(08805A→077250, D93036→C02329, 0.2.14) */
data class Palette(
    val bg: Color, val p: Color, val s: Color, val tx: Color, val sb: Color, val ln: Color, val ch: Color,
    val a: Color, val at: Color, val asoft: Color, val shadow: Color, val r: Color,
    val bar: Color, val barLn: Color,
) {
    companion object {
        val Day = Palette(
            bg = Color(0xFFEEF3F8), p = Color(0xF5FFFFFF), s = Color(0xFFFFFFFF), tx = Color(0xFF14202B), sb = Color(0xFF556675),
            ln = Color(0xFFDCE4EC), ch = Color(0xFFE3EAF1), a = Color(0xFF19D195), at = Color(0xFF077250), asoft = Color(0xFFDDF7EC),
            shadow = Color(0x241E3246), r = Color(0xFFC02329), bar = Color(0xFFF7FAFC), barLn = Color(0xFFDCE4EC),
        )
        val Night = Palette(
            bg = Color(0xFF0B1117), p = Color(0xF2151D25), s = Color(0xFF151D25), tx = Color(0xFFEAF1F6), sb = Color(0xFF9AABB9),
            ln = Color(0xFF28343F), ch = Color(0xFF1D2731), a = Color(0xFF2EE6A6), at = Color(0xFF3EEBB0), asoft = Color(0x292EE6A6),
            shadow = Color(0x73000000), r = Color(0xFFFF5A5F), bar = Color(0xFF0E151C), barLn = Color(0xFF1F2A34),
        )
    }
}
