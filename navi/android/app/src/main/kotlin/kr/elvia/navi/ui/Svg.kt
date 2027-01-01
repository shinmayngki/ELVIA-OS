package kr.elvia.navi.ui

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** 디자인 SVG path 값을 그대로 아이콘으로 (선 또는 채움) */
fun svg(vararg d: String, vb: Float = 24f, stroke: Float = 0f): ImageVector =
    ImageVector.Builder(defaultWidth = vb.dp, defaultHeight = vb.dp, viewportWidth = vb, viewportHeight = vb).apply {
        for (p in d) addPath(
            PathParser().parsePathString(p).toNodes(),
            fill = if (stroke == 0f) SolidColor(Color.Black) else null,
            stroke = if (stroke > 0f) SolidColor(Color.Black) else null,
            strokeLineWidth = stroke, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        )
    }.build()

object Ic {
    // 회전 화살표 (64 기준, 디자인 우회전 아이콘에서 시작)
    private const val RIGHT = "M18 58V32a10 10 0 0 1 10-10h14V12l16 16-16 16V34H30v24z"
    private const val KEEP = "M20 58V38c0-8 4-13 10-17l8-5-4-6h20v20l-6-4-8 5c-4 3-8 6-8 10v17z"
    private const val STRAIGHT = "M26 58V26H14L32 6l18 20H38v32z"
    private const val UTURN = "M40 58V24a10 10 0 0 0-20 0v14h8L16 54 4 38h8V24a18 18 0 0 1 36 0v34z"
    private const val ARRIVE = "M32 4a16 16 0 0 1 16 16c0 12-16 30-16 30S16 32 16 20A16 16 0 0 1 32 4zm0 9a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM14 56h36v4H14z"
    fun turn(sign: Int): Pair<ImageVector, Boolean> = when (sign) {   // (아이콘, 좌우 뒤집기)
        2, 3 -> svg(RIGHT, vb = 64f) to false
        -2, -3 -> svg(RIGHT, vb = 64f) to true
        1, 7 -> svg(KEEP, vb = 64f) to false
        -1, -7 -> svg(KEEP, vb = 64f) to true
        -98, -8 -> svg(UTURN, vb = 64f) to false
        8 -> svg(UTURN, vb = 64f) to true
        4, 5 -> svg(ARRIVE, vb = 64f) to false
        else -> svg(STRAIGHT, vb = 64f) to false
    }
    /** 작은 안내창(FloatTurn)용: 위와 같은 그림의 선 값 */
    fun turnPath(sign: Int): Pair<String, Boolean> = when (sign) { 2, 3 -> RIGHT to false; -2, -3 -> RIGHT to true; 1, 7 -> KEEP to false; -1, -7 -> KEEP to true; -98, -8 -> UTURN to false; 8 -> UTURN to true; 4, 5 -> ARRIVE to false; else -> STRAIGHT to false }
    val then = svg("M6 20v-8a4 4 0 0 1 4-4h8M14 4l4 4-4 4", stroke = 2.4f)
    val pin = svg("M12 2a7 7 0 0 1 7 7c0 5-7 13-7 13S5 14 5 9a7 7 0 0 1 7-7zm0 4.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z")
    val north = svg("M8 0l6 14-6-4-6 4z", vb = 16f)
    val plus = svg("M12 5v14M5 12h14", stroke = 2.4f)
    val minus = svg("M5 12h14", stroke = 2.4f)
    val gear = svg("M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z", "M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z", stroke = 1.8f)
    val camera = svg("M6 7h12a3 3 0 0 1 3 3v7a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3v-7a3 3 0 0 1 3-3z", "M12 10a3.5 3.5 0 1 1 0 7 3.5 3.5 0 0 1 0-7z", "M8 7l2-3h4l2 3", stroke = 2f)
    val fuel = svg("M4 21V5a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v16M3 21h12M14 9h2a2 2 0 0 1 2 2v5a2 2 0 0 0 4 0V8l-3-3", stroke = 2f)
    val parking = svg("M12 3a9 9 0 1 1 0 18 9 9 0 0 1 0-18z", "M10 17V7h3a3 3 0 0 1 0 6h-3", stroke = 2f)
    val route = svg("M4 8h14l-3-3M20 16H6l3 3", stroke = 2f)
    val via = svg("M4 12h16M12 4v16", stroke = 2f)
    val menu = svg("M4 6h16M4 12h16M4 18h16", stroke = 2.6f)
    val back = svg("M15 5l-7 7 7 7", stroke = 2.6f)
    val work = svg("M5 21V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2v16M3 21h18M9 8h6M9 12h6M9 16h6", stroke = 2f)
    val map = svg("M3 6l6-2 6 2 6-2v14l-6 2-6-2-6 2zM9 4v14M15 6v14", stroke = 2f)
    val close = svg("M6 6l12 12M18 6L6 18", stroke = 2.2f)
    val mic = svg("M12 3a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0V6a3 3 0 0 1 3-3z", "M5 11a7 7 0 0 0 14 0M12 18v3", stroke = 2f)
    // 상단바
    val logo = svg("M8 2h24l-3 5H11l-1.2 3H26l-2.5 5H7.8L6.6 18H25l-3 6H0z", vb = 34f)
    val locate = svg("M12 4v3M12 17v3M4 12h3M17 12h3", "M12 8a4 4 0 1 1 0 8 4 4 0 0 1 0-8z", stroke = 2.2f)
    val gps = svg("M3 11l18-8-8 18-2-8z", stroke = 2.2f)
    val bt = svg("M7 7l10 10-5 4V3l5 4L7 17", stroke = 2f)
    val wifi = svg("M2 9a15 15 0 0 1 20 0M5 13a10 10 0 0 1 14 0M8.5 16.5a5 5 0 0 1 7 0", "M12 19a1 1 0 1 1 0 2 1 1 0 0 1 0-2z", stroke = 2f)
    val lte = svg("M3 15h2.5v6H3zM8.5 11H11v10H8.5zM14 7h2.5v14H14zM19.5 3H22v18h-2.5z")
    val cloud = svg("M9 5a4 4 0 0 1 4 3", "M8 19h10a4 4 0 0 0 0-8 6 6 0 0 0-11 2 3 3 0 0 0 1 6z", stroke = 2f)
    // 독
    val home = svg("M3 11l9-7 9 7v9H3z", stroke = 1.8f)
    val search = svg("M11 4a7 7 0 1 1 0 14 7 7 0 0 1 0-14zM16 16l5 5", stroke = 2f)
    val star = svg("M12 3l2.8 5.8 6.2.9-4.5 4.4 1 6.2L12 17.4 6.5 20.3l1-6.2L3 9.7l6.2-.9z", stroke = 2f)
    val grid = svg("M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z", stroke = 2f)
    val nav = svg("M3 11l18-8-8 18-2-8z")
    val music = svg("M9 18V5l11-2v13", "M6 15a3 3 0 1 1 0 6 3 3 0 0 1 0-6zM17 13a3 3 0 1 1 0 6 3 3 0 0 1 0-6z", stroke = 2f)
    val phone = svg("M5 3h4l2 5-3 2a12 12 0 0 0 6 6l2-3 5 2v4a2 2 0 0 1-2 2A17 17 0 0 1 3 5a2 2 0 0 1 2-2", stroke = 2f)
    val apps = svg("M6 4a2 2 0 1 1 0 4 2 2 0 0 1 0-4zM12 4a2 2 0 1 1 0 4 2 2 0 0 1 0-4zM18 4a2 2 0 1 1 0 4 2 2 0 0 1 0-4zM6 10a2 2 0 1 1 0 4 2 2 0 0 1 0-4zM12 10a2 2 0 1 1 0 4 2 2 0 0 1 0-4zM18 10a2 2 0 1 1 0 4 2 2 0 0 1 0-4zM6 16a2 2 0 1 1 0 4 2 2 0 0 1 0-4zM12 16a2 2 0 1 1 0 4 2 2 0 0 1 0-4zM18 16a2 2 0 1 1 0 4 2 2 0 0 1 0-4z")
}
