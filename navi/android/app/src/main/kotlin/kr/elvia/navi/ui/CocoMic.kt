package kr.elvia.navi.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * COCO 마이크: ELVIA 비서 마이크와 같은 짜임(남색 원판 · 청록→보라 네온 고리 · 흰 마이크 · 양옆 음파 막대 · 아래 이름 COCO)을
 * 코드로 그린다(비서의 그림 파일은 쓰지 않는다). 대기 중에는 흑백, 듣는 중에는 고리가 돌며 목소리 크기에 맞춰 숨 쉬고 막대가 춤춘다.
 */
private val CYAN = Color(0xFF3FE6FF)
private val BLUE = Color(0xFF4B7CFF)
private val VIOLET = Color(0xFF8E52FF)
private val MAGENTA = Color(0xFFE052FF)
private val GREY = ColorMatrix().apply { setToSaturation(0f) }

@Composable
fun MicButton(st: NaviState, t: Palette, a: NaviActions, m: Modifier) {
    val listening = st.voice == 1
    val lit = st.voice == 1 || st.voice == 2           // 찾는 중에도 불빛은 유지(천천히)
    // 대기 중에는 애니메이션을 만들지 않음(매 프레임 다시 그려 약한 GPU에서 지도·버튼이 굼떠지던 문제)
    if (!lit) { Canvas(m.size(72.dp).clip(CircleShape).clickable(onClick = a::mic)
            .semantics { contentDescription = "COCO 음성 목적지 검색" }
            .drawWithContent { drawIntoCanvas { c ->
                c.saveLayer(Rect(Offset.Zero, size), Paint().apply { colorFilter = ColorFilter.colorMatrix(GREY); alpha = 0.92f })
                drawContent(); c.restore() } }) { coco(false, false, 0f, 0f, 0f) }
        return }
    val clock = rememberInfiniteTransition(label = "coco")
    val spin by clock.animateFloat(0f, 360f, infiniteRepeatable(tween(if (listening) 2600 else 6000, easing = LinearEasing)), label = "spin")
    val phase by clock.animateFloat(0f, 1f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "phase")
    val level = if (listening) st.voiceLevel else 0f
    Canvas(
        m.size(72.dp).clip(CircleShape).clickable(onClick = a::mic)
            .semantics { contentDescription = if (listening) "COCO 듣는 중 · 눌러서 취소" else "COCO 음성 목적지 검색" }
            .drawWithContent {
                if (lit) drawContent()
                else drawIntoCanvas { c ->        // 대기: 비서처럼 흑백
                    c.saveLayer(Rect(Offset.Zero, size), Paint().apply { colorFilter = ColorFilter.colorMatrix(GREY); alpha = 0.92f })
                    drawContent(); c.restore()
                }
            }
    ) { coco(lit, listening, if (lit) spin else 0f, phase, level) }
}

private fun DrawScope.coco(lit: Boolean, listening: Boolean, spin: Float, phase: Float, level: Float) {
    val r = size.minDimension / 2f
    val c = center
    val breathe = if (listening) 1f + 0.05f * level + 0.015f * sin(phase * 2 * PI).toFloat() else 1f
    // 바깥 그림자와 원판
    drawCircle(Brush.radialGradient(listOf(Color(0xCC050818), Color(0x00050818)), c, r), r, c)
    val disc = r * 0.80f
    drawCircle(Brush.radialGradient(listOf(Color(0xFF141B46), Color(0xFF0A1031), Color(0xFF060A20)), c, disc), disc, c)
    // 네온 고리: 겹친 선으로 번짐, 듣는 중엔 돌아간다
    val ring = disc * breathe
    val sweep = Brush.sweepGradient(listOf(CYAN, BLUE, VIOLET, MAGENTA, VIOLET, BLUE, CYAN), c)
    rotate(spin, c) {
        val glow = if (lit) 1f else 0.55f
        listOf(10f to 0.10f, 6f to 0.22f, 3.2f to 0.55f, 1.6f to 1f).forEach { (w, al) ->
            drawCircle(sweep, ring, c, alpha = al * glow, style = Stroke(width = r * 0.045f * w / 1.6f))
        }
    }
    // 흰 마이크 (은은한 청록 번짐)
    val u = r / 50f
    val white = Color(0xFFF4F7FF)
    fun mic(color: Color, wid: Float, al: Float) {
        drawRoundRect(color, Offset(c.x - 6.5f * u, c.y - 25f * u), Size(13f * u, 25f * u), CornerRadius(6.5f * u), alpha = al, style = Stroke(wid))
        drawArc(color, 0f, 180f, false, Offset(c.x - 12f * u, c.y - 16f * u), Size(24f * u, 24f * u), alpha = al, style = Stroke(wid, cap = StrokeCap.Round))
        drawLine(color, Offset(c.x, c.y + 8f * u), Offset(c.x, c.y + 14f * u), wid, StrokeCap.Round, alpha = al)
    }
    mic(CYAN, 6f * u, if (lit) 0.25f else 0.12f)
    mic(white, 2.4f * u, 1f)
    // 양옆 음파 막대
    val base = floatArrayOf(0.30f, 0.55f, 0.95f, 0.62f, 0.38f)
    for (side in listOf(-1, 1)) for (i in base.indices) {
        val k = if (side < 0) base.size - 1 - i else i
        val wave = if (listening) 0.55f + 0.45f * sin((phase + i * 0.17f) * 2 * PI).toFloat() * (0.4f + level) else 1f
        val h = (5f + 13f * base[k] * wave.coerceIn(0.25f, 1.4f)) * u
        val x = c.x + side * (18f + i * 4.2f) * u
        val col = if (side < 0) lerp(CYAN, BLUE, i / 4f) else lerp(VIOLET, MAGENTA, i / 4f)
        drawLine(col, Offset(x, c.y - 9f * u - h / 2), Offset(x, c.y - 9f * u + h / 2), 2.2f * u, StrokeCap.Round)
    }
    // 이름: COCO
    drawIntoCanvas { cv ->
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE; textSize = 13.5f * u; letterSpacing = 0.18f
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            textAlign = android.graphics.Paint.Align.CENTER
            setShadowLayer(4f * u, 0f, 0f, if (lit) 0xFF3FE6FF.toInt() else 0x00000000)
        }
        cv.nativeCanvas.drawText("COCO", c.x + 1.2f * u, c.y + 30f * u, p)
    }
}

private fun lerp(a: Color, b: Color, f: Float) = Color(
    a.red + (b.red - a.red) * f, a.green + (b.green - a.green) * f, a.blue + (b.blue - a.blue) * f, 1f)
