package kr.elvia.navi

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.core.graphics.PathParser
import kotlin.math.abs
import kotlin.math.roundToInt

/** 작은 안내창에 보일 것. warn: 단속카메라·주의 구간(없으면 null), over: 지금 과속 중 */
data class FloatInfo(val sign: Int, val dist: String, val unit: String, val street: String, val eta: String, val warn: String?, val over: Boolean)

/**
 * 0.2.45 안내 중에 다른 앱을 볼 때 그 위에 띄우는 작은 회전 안내창. '다른 앱 위에 표시'를 허용했을 때만.
 * 누르면 내비로 돌아가고, 끌어서 옮기고(자리는 기억), X를 누르면 이번 안내 동안 닫힌다. 메인 스레드 전용.
 */
class FloatTurn(private val c: Context, private val prefs: Settings) {
    private val wm = c.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: TurnView? = null; private var lp: WindowManager.LayoutParams? = null
    private var closed = false
    val showing get() = view != null
    fun allowed() = android.provider.Settings.canDrawOverlays(c)
    /** 새 안내를 시작하면 닫아 둔 것을 잊음 */
    fun newTrip() { closed = false }

    fun show(i: FloatInfo) {
        view?.let { if (it.info != i) { it.info = i; it.invalidate() }; return }
        if (closed || !prefs.floatTurn || !allowed()) return
        val v = TurnView(c).also { it.info = i }; val (sw, sh) = screen()
        val p = WindowManager.LayoutParams(minOf(v.w, sw), v.h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT)
        p.gravity = Gravity.TOP or Gravity.START; p.title = "ELVIA 회전 안내"
        p.x = (prefs.floatX * (sw - p.width)).roundToInt(); p.y = (prefs.floatY * (sh - p.height)).roundToInt()
        touch(v, p)
        runCatching { wm.addView(v, p); view = v; lp = p }.onFailure { Log.w("ELVIA", "float turn: $it") }
    }
    fun hide() { view?.let { v -> runCatching { wm.removeViewImmediate(v) } }; view = null; lp = null }

    private fun screen(): Pair<Int, Int> = c.resources.displayMetrics.let { maxOf(it.widthPixels, 1) to maxOf(it.heightPixels, 1) }

    @SuppressLint("ClickableViewAccessibility")
    private fun touch(v: TurnView, p: WindowManager.LayoutParams) {
        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false; val slop = 10 * v.d
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = p.x; sy = p.y; moved = false }
                MotionEvent.ACTION_MOVE -> { if (!moved && abs(e.rawX - dx) + abs(e.rawY - dy) > slop) moved = true
                    if (moved) { val (sw, sh) = screen(); p.x = (sx + e.rawX - dx).roundToInt().coerceIn(0, maxOf(0, sw - p.width)); p.y = (sy + e.rawY - dy).roundToInt().coerceIn(0, maxOf(0, sh - p.height)); runCatching { wm.updateViewLayout(v, p) } } }
                MotionEvent.ACTION_UP -> if (moved) { val (sw, sh) = screen(); prefs.floatX = p.x / maxOf(1, sw - p.width).toFloat(); prefs.floatY = p.y / maxOf(1, sh - p.height).toFloat() }
                    else if (e.x > v.width - v.h * 0.5f && e.y < v.h * 0.55f) { closed = true; hide() } else open()
            }
            true
        }
    }
    private fun open() { val i = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        runCatching { c.startActivity(i) }.onFailure { runCatching { PendingIntent.getActivity(c, 7, i, PendingIntent.FLAG_IMMUTABLE).send() } } }

    /** 그리기만 하는 화면 조각 (Compose 는 앱이 뒤로 가면 멈추므로 쓰지 않음) */
    class TurnView(c: Context) : View(c) {
        val d = c.resources.displayMetrics.density.let { k -> k * (c.resources.displayMetrics.let { minOf(it.widthPixels, it.heightPixels) / k } / 600f).coerceIn(0.8f, 1.25f) }   // 작은 화면에서는 조금 작게
        val w = (344 * d).roundToInt(); val h = (104 * d).roundToInt()
        var info: FloatInfo? = null
        private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF(); private val m = Matrix(); private val path = Path()
        private val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        init { contentDescription = "회전 안내. 누르면 내비로 돌아가요" }
        override fun onMeasure(a: Int, b: Int) = setMeasuredDimension(resolveSize(w, a), resolveSize(h, b))
        private fun Canvas.text(s: String, x: Float, y: Float, size: Float, color: Int, max: Float): Float {
            p.style = Paint.Style.FILL; p.typeface = bold; p.textSize = size * d; p.color = color
            var t = s; if (p.measureText(t) > max) { while (t.length > 1 && p.measureText("$t…") > max) t = t.dropLast(1); t += "…" }
            drawText(t, x, y, p); return p.measureText(t)
        }
        override fun onDraw(c: Canvas) {
            val i = info ?: return; val w = width.toFloat(); val h = height.toFloat()
            r.set(d, d, w - d, h - d); p.style = Paint.Style.FILL; p.color = 0xF2101820.toInt(); c.drawRoundRect(r, 20 * d, 20 * d, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2 * d; p.color = if (i.over) 0xFFFF4D4F.toInt() else 0x5527D3C3; c.drawRoundRect(r, 20 * d, 20 * d, p)
            val (shape, flip) = kr.elvia.navi.ui.Ic.turnPath(i.sign); val s = 64 * d
            path.set(PathParser.createPathFromPathData(shape)); m.reset(); m.postScale(s / 64f * (if (flip) -1 else 1), s / 64f); m.postTranslate(18 * d + if (flip) s else 0f, (h - s) / 2); path.transform(m)
            p.style = Paint.Style.FILL; p.color = 0xFF27D3C3.toInt(); c.drawPath(path, p)
            val x = 98 * d; val max = w - x - 48 * d
            val dw = c.text(i.dist, x, 42 * d, 36f, Color.WHITE, max); c.text(i.unit, x + dw + 5 * d, 42 * d, 20f, 0xFFD5DEE6.toInt(), max - dw)
            c.text(i.street, x, 66 * d, 17f, Color.WHITE, max + 34 * d)
            c.text(i.warn ?: i.eta, x, 90 * d, 15f, if (i.warn != null) 0xFFFFC53D.toInt() else 0xFFA9B6C2.toInt(), max + 34 * d)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2.4f * d; p.strokeCap = Paint.Cap.ROUND; p.color = 0xFF8FA0AE.toInt()
            val cx = w - 26 * d; val cy = 26 * d; val k = 6 * d; c.drawLine(cx - k, cy - k, cx + k, cy + k, p); c.drawLine(cx + k, cy - k, cx - k, cy + k, p)
        }
    }
}
