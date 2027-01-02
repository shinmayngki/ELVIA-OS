package kr.elvia.navi.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface

/** 지도 위에 얹는 그림들(시간 말풍선, 출발·도착 핀, 방향 표시, 회전 화살촉). 코드로 그림 */
class MapArt(private val dp: Float, private val dpi: Int) {
    private fun bmp(w: Float, h: Float) = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888).apply { density = dpi }
    private fun paint() = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }

    /** 경로의 시간: 윗줄 이름, 가운데 시간, 아랫줄 지나는 길(알 때만). 고른 경로는 초록, 나머지는 흰색 */
    fun bubble(name: String, time: String, on: Boolean, road: String = ""): Bitmap {
        val a = paint().apply { textSize = 14 * dp; typeface = Typeface.DEFAULT_BOLD }; val b = paint().apply { textSize = 20 * dp; typeface = Typeface.DEFAULT_BOLD }
        val w = maxOf(a.measureText(name), b.measureText(time), a.measureText(road)) + 24 * dp; val h = (if (road.isBlank()) 54 else 72) * dp; val x = 5 * dp; val y = 3 * dp; val r = 9 * dp; val m = x + w / 2
        val out = bmp(w + 10 * dp, h + 16 * dp); val c = Canvas(out); val p = paint()
        val path = Path().apply { addRoundRect(x, y, x + w, y + h, r, r, Path.Direction.CW); moveTo(m - 8 * dp, y + h - dp); lineTo(m, y + h + 10 * dp); lineTo(m + 8 * dp, y + h - dp); close() }
        p.color = 0x40000000; c.save(); c.translate(0f, 2 * dp); c.drawPath(path, p); c.restore()
        p.color = if (on) 0xFF077250.toInt() else Color.WHITE; c.drawPath(path, p)
        a.color = if (on) 0xFFD5F5E8.toInt() else 0xFF5C6672.toInt(); b.color = if (on) Color.WHITE else 0xFF14202B.toInt()
        c.drawText(name, x + 12 * dp, y + 20 * dp, a); c.drawText(time, x + 12 * dp, y + 44 * dp, b); if (road.isNotBlank()) c.drawText(road, x + 12 * dp, y + 63 * dp, a)
        return out
    }
    /** 검색 결과 번호 핀. 첫 번째는 진한 색 */
    fun mark(n: Int, first: Boolean): Bitmap {
        val out = bmp(40 * dp, 48 * dp); val c = Canvas(out); val p = paint().apply { typeface = Typeface.DEFAULT_BOLD; textSize = 17 * dp }; val main = 0xFF077250.toInt()
        val path = Path().apply { addCircle(20 * dp, 19 * dp, 15 * dp, Path.Direction.CW); moveTo(11 * dp, 30 * dp); lineTo(20 * dp, 44 * dp); lineTo(29 * dp, 30 * dp); close() }
        p.style = Paint.Style.FILL_AND_STROKE; p.strokeWidth = 4 * dp; p.color = if (first) Color.WHITE else main; c.drawPath(path, p); p.style = Paint.Style.FILL; p.color = if (first) main else Color.WHITE; c.drawPath(path, p)
        p.color = if (first) Color.WHITE else main; val t = "$n"; c.drawText(t, 20 * dp - p.measureText(t) / 2, 19 * dp - (p.ascent() + p.descent()) / 2, p); return out
    }
    /** 경로 위 길 이름표 */
    fun tag(text: String): Bitmap {
        val p = paint().apply { typeface = Typeface.DEFAULT_BOLD; textSize = 14 * dp }; val w = p.measureText(text) + 18 * dp; val h = 26 * dp; val out = bmp(w + 4 * dp, h + 4 * dp); val c = Canvas(out)
        p.color = Color.WHITE; c.drawRoundRect(0f, 0f, w + 4 * dp, h + 4 * dp, 9 * dp, 9 * dp, p); p.color = 0xFF2B3A48.toInt(); c.drawRoundRect(2 * dp, 2 * dp, w + 2 * dp, h + 2 * dp, 7 * dp, 7 * dp, p)
        p.color = Color.WHITE; c.drawText(text, 11 * dp, 2 * dp + h / 2 - (p.ascent() + p.descent()) / 2, p); return out
    }
    /** 경로 위 주의 지점: 방지턱(bump)·철길 건널목(rail) */
    fun spot(kind: String): Bitmap {
        val out = bmp(34 * dp, 34 * dp); val c = Canvas(out); val p = paint(); val k = 0xFF1B2733.toInt()
        p.color = Color.WHITE; c.drawRoundRect(1 * dp, 1 * dp, 33 * dp, 33 * dp, 10 * dp, 10 * dp, p); p.color = 0xFFFFC53D.toInt(); c.drawRoundRect(3 * dp, 3 * dp, 31 * dp, 31 * dp, 8 * dp, 8 * dp, p)
        p.color = k; p.strokeWidth = 2.4f * dp; p.style = Paint.Style.STROKE
        if (kind == "bump") { c.drawLine(7 * dp, 22 * dp, 27 * dp, 22 * dp, p); p.style = Paint.Style.FILL; c.drawPath(Path().apply { moveTo(10 * dp, 21 * dp); cubicTo(13 * dp, 9 * dp, 21 * dp, 9 * dp, 24 * dp, 21 * dp); close() }, p) }
        else { c.drawLine(12 * dp, 8 * dp, 12 * dp, 26 * dp, p); c.drawLine(22 * dp, 8 * dp, 22 * dp, 26 * dp, p); for (y in listOf(11, 17, 23)) c.drawLine(8.5f * dp, y * dp, 25.5f * dp, y * dp, p) }
        return out
    }
    /** 글자가 든 핀 (출발·도착) */
    fun pin(text: String, color: Int): Bitmap {
        val out = bmp(52 * dp, 46 * dp); val c = Canvas(out); val p = paint().apply { typeface = Typeface.DEFAULT_BOLD; textSize = 15 * dp }
        val path = Path().apply { addRoundRect(3 * dp, 3 * dp, 49 * dp, 33 * dp, 15 * dp, 15 * dp, Path.Direction.CW); moveTo(19 * dp, 32 * dp); lineTo(26 * dp, 43 * dp); lineTo(33 * dp, 32 * dp); close() }
        p.color = Color.WHITE; p.style = Paint.Style.FILL_AND_STROKE; p.strokeWidth = 3 * dp; c.drawPath(path, p); p.style = Paint.Style.FILL; p.color = color; c.drawPath(path, p)
        p.color = Color.WHITE; c.drawText(text, 26 * dp - p.measureText(text) / 2, 18 * dp - (p.ascent() + p.descent()) / 2, p); return out
    }
    /** 경로 위 진행 방향 표시. 선을 따라 놓이는 그림은 오른쪽이 앞 */
    fun chev(): Bitmap { val out = bmp(12 * dp, 12 * dp)
        Canvas(out).drawPath(Path().apply { moveTo(4 * dp, 2.5f * dp); lineTo(8 * dp, 6 * dp); lineTo(4 * dp, 9.5f * dp) }, paint().apply { style = Paint.Style.STROKE; strokeWidth = 2 * dp; color = Color.WHITE }); return out }
    /** 회전 화살촉 (위쪽이 진행 방향) */
    fun turnTip(): Bitmap { val n = 44 * dp; val out = bmp(n, n); val c = Canvas(out)
        val path = Path().apply { moveTo(n / 2, 5 * dp); lineTo(n / 2 + 15 * dp, 25 * dp); lineTo(n / 2 - 15 * dp, 25 * dp); close() }
        val p = paint().apply { style = Paint.Style.FILL_AND_STROKE; strokeWidth = 5 * dp; color = 0xFF1B2733.toInt() }
        c.drawPath(path, p); p.strokeWidth = 1.5f * dp; p.color = Color.WHITE; c.drawPath(path, p); return out }
}
