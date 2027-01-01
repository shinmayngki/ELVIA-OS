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

    /** 경로의 시간: 윗줄 이름, 아랫줄 시간. 고른 경로는 초록, 나머지는 흰색 */
    fun bubble(name: String, time: String, on: Boolean): Bitmap {
        val a = paint().apply { textSize = 14 * dp; typeface = Typeface.DEFAULT_BOLD }; val b = paint().apply { textSize = 20 * dp; typeface = Typeface.DEFAULT_BOLD }
        val w = maxOf(a.measureText(name), b.measureText(time)) + 24 * dp; val h = 54 * dp; val x = 5 * dp; val y = 3 * dp; val r = 9 * dp; val m = x + w / 2
        val out = bmp(w + 10 * dp, h + 16 * dp); val c = Canvas(out); val p = paint()
        val path = Path().apply { addRoundRect(x, y, x + w, y + h, r, r, Path.Direction.CW); moveTo(m - 8 * dp, y + h - dp); lineTo(m, y + h + 10 * dp); lineTo(m + 8 * dp, y + h - dp); close() }
        p.color = 0x40000000; c.save(); c.translate(0f, 2 * dp); c.drawPath(path, p); c.restore()
        p.color = if (on) 0xFF077250.toInt() else Color.WHITE; c.drawPath(path, p)
        a.color = if (on) 0xFFD5F5E8.toInt() else 0xFF5C6672.toInt(); b.color = if (on) Color.WHITE else 0xFF14202B.toInt()
        c.drawText(name, x + 12 * dp, y + 20 * dp, a); c.drawText(time, x + 12 * dp, y + 44 * dp, b)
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
