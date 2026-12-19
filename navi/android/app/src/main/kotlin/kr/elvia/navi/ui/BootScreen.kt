package kr.elvia.navi.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

/** 부팅 화면 단계 (st.bootDone 비트) */
val BOOT_STEPS = listOf("시스템 초기화", "GPS 수신", "지도 로딩", "경로 엔진", "준비 완료")

/**
 * 앱 켤 때 "내비게이션을 준비하고 있습니다" 화면.
 * 배경(도로·빛나는 경로·물결)은 그림 파일 없이 직접 그리고, 단계와 진행률은 실제 준비 상태(MainActivity.bootTick)를 따른다.
 */
@Composable
fun BootScreen(st: NaviState) {
    val night = st.night
    val inf = rememberInfiniteTransition(label = "boot")
    val phase by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = LinearEasing)), label = "wave")
    val pulse by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing)), label = "pulse")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "spin")
    val progress by animateFloatAsState(st.bootProgress, tween(500), label = "progress")

    val ink = if (night) Color(0xFFEAF6F4) else Color(0xFF14202B)
    val sub = if (night) Color(0xFFA9C2C4) else Color(0xFF4E6470)
    val mint = Color(0xFF2EE6A6)
    val track = if (night) Color(0x33FFFFFF) else Color(0x2614202B)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { backdrop(night, phase, pulse) }
        Column(Modifier.widthIn(max = 720.dp).fillMaxWidth(0.9f), horizontalAlignment = Alignment.CenterHorizontally) {
            Pin(pulse, night)
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Logo(Modifier.size(56.dp, 40.dp))
                Spacer(Modifier.width(12.dp))
                Text("ELVIA Navigation", color = ink, fontSize = 34.sp, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)
            }
            Spacer(Modifier.height(16.dp))
            Text("내비게이션을 준비하고 있습니다.", color = ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(st.bootMsg.ifBlank { "지도와 위치 정보를 불러오는 중…" }, color = sub, fontSize = 17.sp)
            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(track)) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).fillMaxHeight().clip(RoundedCornerShape(5.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xFF5CF2C0), mint, Color(0xFF22C7E8)))))
                }
                Spacer(Modifier.width(14.dp))
                Text("${(progress * 100).toInt()}%", color = ink, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(52.dp))
            }
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                BOOT_STEPS.forEachIndexed { i, label ->
                    val done = st.bootDone and (1 shl i) != 0
                    val current = !done && (0 until i).all { st.bootDone and (1 shl it) != 0 }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                        Canvas(Modifier.size(28.dp)) { stepMark(done, current, spin, mint, track) }
                        Spacer(Modifier.height(8.dp))
                        Text(label, color = if (done || current) ink else sub, fontSize = 14.sp, fontWeight = if (current) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}

private val LOGO = PathParser().parsePathString("M8 2h24l-3 5H11l-1.2 3H26l-2.5 5H7.8L6.6 18H25l-3 6H0z").toPath()

@Composable
private fun Logo(m: Modifier) = Canvas(m) {
    val s = minOf(size.width / 32f, size.height / 22f)
    translate((size.width - 32f * s) / 2f, (size.height - 22f * s) / 2f - 2f * s) {
        scale(s, s, Offset.Zero) {
            drawPath(LOGO, Brush.linearGradient(listOf(Color(0xFF5CF2C0), Color(0xFF22C7E8), Color(0xFF3D7BFF)), Offset(2f, 4f), Offset(30f, 24f)))
        }
    }
}

/** 빛나는 위치 핀과 화살표, 바닥의 퍼지는 고리 */
@Composable
private fun Pin(pulse: Float, night: Boolean) = Canvas(Modifier.size(120.dp, 132.dp)) {
    val w = size.width; val cx = w / 2f
    val base = Offset(cx, size.height - 14.dp.toPx())
    for (k in 0..1) {
        val p = (pulse + k * 0.5f) % 1f
        drawOval(Color(0xFF2EE6A6).copy(alpha = 0.45f * (1f - p)), topLeft = Offset(cx - 18.dp.toPx() - 34.dp.toPx() * p, base.y - 6.dp.toPx() - 6.dp.toPx() * p),
            size = Size((36.dp.toPx() + 68.dp.toPx() * p), (12.dp.toPx() + 12.dp.toPx() * p)), style = Stroke(2.dp.toPx()))
    }
    val r = 32.dp.toPx(); val c = Offset(cx, r + 8.dp.toPx())
    val pin = Path().apply {
        moveTo(base.x, base.y)
        cubicTo(c.x - r * 0.55f, c.y + r * 1.05f, c.x - r, c.y + r * 0.55f, c.x - r, c.y)
        arcTo(androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r), 180f, 180f, false)
        cubicTo(c.x + r, c.y + r * 0.55f, c.x + r * 0.55f, c.y + r * 1.05f, base.x, base.y)
        close()
    }
    drawCircle(Color(0xFF2EE6A6).copy(alpha = 0.18f + 0.12f * pulse), r * 1.55f, c)
    if (night) drawPath(pin, Color(0xFF0B3A36).copy(alpha = 0.55f))
    else drawPath(pin, Brush.verticalGradient(listOf(Color(0xFF5CF2C0), Color(0xFF19D195))))   // 낮: 밝은 민트 핀
    drawPath(pin, Brush.verticalGradient(listOf(Color(0xFF7CF7CF), Color(0xFF2EE6A6))), style = Stroke(3.dp.toPx()))
    val a = Path().apply { moveTo(c.x, c.y - r * 0.55f); lineTo(c.x + r * 0.42f, c.y + r * 0.45f); lineTo(c.x, c.y + r * 0.22f); lineTo(c.x - r * 0.42f, c.y + r * 0.45f); close() }
    drawPath(a, Color.White)
}

private fun DrawScope.stepMark(done: Boolean, current: Boolean, spin: Float, mint: Color, track: Color) {
    val r = size.minDimension / 2f - 2.dp.toPx(); val c = center; val sw = 2.4.dp.toPx()
    when {
        done -> {
            drawCircle(mint, r, c, style = Stroke(sw))
            val p = Path().apply { moveTo(c.x - r * 0.45f, c.y + r * 0.02f); lineTo(c.x - r * 0.1f, c.y + r * 0.38f); lineTo(c.x + r * 0.48f, c.y - r * 0.32f) }
            drawPath(p, mint, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        current -> {
            drawCircle(track, r, c, style = Stroke(sw))
            rotate(spin, c) { drawArc(mint, 0f, 270f, false, Offset(c.x - r, c.y - r), Size(r * 2, r * 2), style = Stroke(sw, cap = StrokeCap.Round)) }
        }
        else -> drawCircle(track, r, c, style = Stroke(sw))
    }
}

/** 배경: 낮은 밝은 하늘빛, 밤은 짙은 남청록. 옅은 도로망 + 빛나는 경로선 + 점 물결 + 아래쪽 물결 */
private fun DrawScope.backdrop(night: Boolean, phase: Float, pulse: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(if (night) listOf(Color(0xFF041420), Color(0xFF07303A), Color(0xFF03111A)) else listOf(Color(0xFFF1F8FA), Color(0xFFDDF0F3), Color(0xFFCBE8EE))))
    val road = if (night) Color(0xFF0E3A44).copy(alpha = 0.7f) else Color(0xFFFFFFFF).copy(alpha = 0.85f)
    val roadEdge = if (night) Color(0xFF0A2D36).copy(alpha = 0.7f) else Color(0xFFB9D6DC).copy(alpha = 0.7f)
    // 옅은 도로망 (고정 무늬, 화면 크기에 맞춰 늘어남)
    val lines = listOf(
        floatArrayOf(-0.05f, 0.20f, 1.05f, 0.46f), floatArrayOf(-0.05f, 0.74f, 1.05f, 0.34f), floatArrayOf(0.16f, -0.05f, 0.30f, 1.05f),
        floatArrayOf(0.82f, -0.05f, 0.66f, 1.05f), floatArrayOf(-0.05f, 0.50f, 0.50f, -0.05f), floatArrayOf(0.52f, 1.05f, 1.05f, 0.60f))
    for (l in lines) {
        val a = Offset(l[0] * w, l[1] * h); val b = Offset(l[2] * w, l[3] * h)
        drawLine(roadEdge, a, b, 13.dp.toPx(), StrokeCap.Round); drawLine(road, a, b, 9.dp.toPx(), StrokeCap.Round)
    }
    // 점으로 된 물결 언덕 (왼쪽·오른쪽)
    val dot = if (night) Color(0xFF3FD8E8) else Color(0xFF1AA08A)
    for (side in 0..1) {
        for (row in 0 until 9) for (col in 0 until 34) {
            val u = col / 33f
            val x = if (side == 0) u * w * 0.42f else w - u * w * 0.42f
            val crest = h * (0.62f + 0.10f * (1f - sin((u * PI).toFloat() * 0.9f)))
            val y = crest + row * h * 0.018f + sin(((u * 3f + phase) * 2f * PI).toFloat()) * h * 0.008f
            val a = (0.55f - row * 0.055f) * (0.35f + 0.65f * (1f - u))
            if (a > 0f) drawCircle(dot.copy(alpha = a * (if (night) 0.7f else 0.45f)), 1.3.dp.toPx(), Offset(x, y))
        }
    }
    // 빛나는 경로선: 왼쪽 아래 → 가운데 위 → 오른쪽 위
    val route = Path().apply {
        moveTo(w * 0.04f, h * 1.02f); cubicTo(w * 0.22f, h * 0.70f, w * 0.36f, h * 0.30f, w * 0.50f, h * 0.20f)
        cubicTo(w * 0.64f, h * 0.10f, w * 0.80f, h * 0.18f, w * 1.04f, h * 0.04f)
    }
    val glow = Color(0xFF2EE6A6)
    drawPath(route, glow.copy(alpha = 0.08f + 0.06f * pulse), style = Stroke(30.dp.toPx(), cap = StrokeCap.Round))
    drawPath(route, glow.copy(alpha = 0.22f), style = Stroke(12.dp.toPx(), cap = StrokeCap.Round))
    drawPath(route, Color(0xFF8AF9D6), style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round))
    // 글씨가 잘 보이게 가운데를 살짝 덮음
    drawRect(Brush.radialGradient(listOf((if (night) Color(0xFF03121B) else Color(0xFFF6FBFC)).copy(alpha = 0.85f), Color.Transparent), Offset(w / 2f, h * 0.52f), maxOf(w * 0.42f, h * 0.6f)))
    // 아래쪽 물결 3줄
    val waves = listOf(Triple(0.90f, Color(0xFF2EE6A6), 0.60f), Triple(0.935f, Color(0xFF22C7E8), 0.45f), Triple(0.965f, Color(0xFF5CF2C0), 0.32f))
    waves.forEachIndexed { k, (yy, col, alpha) ->
        val p = Path(); val steps = 64
        for (s in 0..steps) {
            val x = w * s / steps
            val y = h * yy + sin((s.toFloat() / steps * 2.4f * PI + (phase + k * 0.33f) * 2f * PI).toFloat()) * h * 0.016f
            if (s == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        val fill = Path().apply { addPath(p); lineTo(w, h); lineTo(0f, h); close() }
        drawPath(fill, Brush.verticalGradient(listOf(col.copy(alpha = 0.12f), Color.Transparent), startY = h * (yy - 0.02f), endY = h))
        drawPath(p, col.copy(alpha = alpha), style = Stroke((2.2f - k * 0.4f).dp.toPx()))
    }
}
