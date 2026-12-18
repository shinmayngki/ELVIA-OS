package kr.elvia.navi.ui

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 확정 디자인 '01 주행 안내' (1280×800 기준, 1dp = 디자인 1px) */
@Composable
fun NaviScreen(st: NaviState, mapView: View, actions: NaviActions) {
    val t = if (st.night) Palette.Night else Palette.Day
    Box(Modifier.fillMaxSize().background(t.bg)) {
        // 지도 (상단바 56 아래, 독 80 위)
        AndroidView({ mapView }, Modifier.padding(top = 56.dp, bottom = 80.dp).fillMaxSize())
        TopBar(t, Modifier.align(Alignment.TopStart))
        if (st.guiding) {
            TurnCard(st, t, Modifier.offset(24.dp, 76.dp))
            SpeedCard(st, t, Modifier.offset(24.dp, 274.dp))
            CameraChip(st, t, Modifier.offset(24.dp, 366.dp))      // 사용자 요청: 속도 카드 아래 따로
            EtaCard(st, t, Modifier.align(Alignment.TopEnd).offset((-24).dp, 76.dp))
            QuickBar(t, actions, Modifier.align(Alignment.BottomStart).offset(24.dp, (-100).dp))   // 사용자 요청: 왼쪽 끝 (확정 디자인은 가운데 left 470)
        }
        if (st.rerouting) Row(Modifier.align(Alignment.TopCenter).offset(y = 76.dp).card(t, RoundedCornerShape(20.dp)).padding(horizontal = 22.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Ico(Ic.route, 24.dp, t.a); Spacer(Modifier.width(10.dp)); Text("경로를 다시 찾는 중…", color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        MapButtons(st, t, actions, Modifier.align(Alignment.TopEnd).offset((-24).dp, 196.dp))
        MicButton(t, actions, Modifier.align(Alignment.BottomEnd).offset((-24).dp, (-100).dp))
        Dock(t, Modifier.align(Alignment.BottomStart))
    }
}

interface NaviActions { fun zoomIn(); fun zoomOut(); fun north(); fun toggle3d(); fun endGuidance(); fun mic() }

private fun Modifier.card(t: Palette, shape: Shape) =
    this.shadow(16.dp, shape, ambientColor = t.shadow, spotColor = t.shadow).clip(shape).background(t.p).border(1.dp, t.ln, shape)

@Composable private fun Ico(v: ImageVector, size: Dp, tint: Color, flip: Boolean = false) =
    Icon(v, null, Modifier.size(size).graphicsLayer { if (flip) scaleX = -1f }, tint = tint)

@Composable
fun TopBar(t: Palette, m: Modifier) {
    var now by remember { mutableStateOf(clock()) }
    LaunchedEffect(Unit) { while (true) { now = clock(); kotlinx.coroutines.delay(10_000) } }
    Row(m.fillMaxWidth().height(56.dp).background(t.bar).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Ic.logo, null, Modifier.size(34.dp, 26.dp), tint = t.a)
        Spacer(Modifier.width(10.dp))
        Text("ELVIA Navigation", color = t.tx, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic)
        Spacer(Modifier.width(10.dp))
        Text("Signature", color = t.at, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.border(1.5.dp, t.a, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 2.dp))
        Spacer(Modifier.weight(1f))
        Ico(Ic.gps, 20.dp, t.at); Spacer(Modifier.width(18.dp))
        Ico(Ic.bt, 20.dp, t.tx); Spacer(Modifier.width(18.dp))
        Ico(Ic.wifi, 21.dp, t.tx); Spacer(Modifier.width(18.dp))
        Ico(Ic.lte, 21.dp, t.tx); Spacer(Modifier.width(18.dp))
        Ico(Ic.cloud, 21.dp, t.tx); Spacer(Modifier.width(6.dp))
        Text("24°C", color = t.tx, fontSize = 16.sp, fontWeight = FontWeight.Medium); Spacer(Modifier.width(18.dp))
        Text(now, color = t.tx, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
    Box(m.padding(top = 55.dp).fillMaxWidth().height(1.dp).background(t.barLn))
}

private fun clock(): String {
    val d = Date(); val h = SimpleDateFormat("H", Locale.KOREA).format(d).toInt()
    return "${if (h < 12) "오전" else "오후"} ${if (h % 12 == 0) 12 else h % 12}:${SimpleDateFormat("mm", Locale.KOREA).format(d)}"
}

@Composable
fun TurnCard(st: NaviState, t: Palette, m: Modifier) {
    val shape = RoundedCornerShape(22.dp)
    // 글자 길이에 맞춰 늘고 줄어듦 (최소 240, 최대 560)
    Column(m.widthIn(min = 240.dp, max = 560.dp).width(IntrinsicSize.Max).card(t, shape).padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val (ic, flip) = Ic.turn(st.sign)
            Ico(ic, 76.dp, t.a, flip)
            Spacer(Modifier.width(20.dp))
            Column {
                Text(buildAnnotatedString {
                    append(st.distText); withStyle(SpanStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold)) { append(" " + st.distUnit) }
                }, color = t.tx, fontSize = 46.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 48.sp)
                Text(st.street, color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(14.dp)); Box(Modifier.fillMaxWidth().height(1.dp).background(t.ln)); Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ico(Ic.then, 24.dp, t.tx); Spacer(Modifier.width(12.dp))
            if (st.thenSign != null) {
                Text(st.thenDist, color = t.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.width(12.dp))
                Text("이어서", color = t.sb, fontSize = 17.sp); Spacer(Modifier.width(12.dp))
                Text(st.thenStreet, color = t.tx, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else Text(st.remain.let { "이어서 목적지" }, color = t.sb, fontSize = 17.sp)
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(t.ch)) {
            Box(Modifier.fillMaxWidth(st.progress.coerceIn(0.03f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(t.a))
        }
    }
}

@Composable
fun SpeedCard(st: NaviState, t: Palette, m: Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Row(m.card(t, shape).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        val over = st.limit != null && st.speed > st.limit!!
        Text(buildAnnotatedString {
            append("${st.speed}"); withStyle(SpanStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, color = t.sb)) { append(" km/h") }
        }, color = if (over) t.r else t.tx, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold)
        st.limit?.let {
            Spacer(Modifier.width(14.dp))
            Box(Modifier.size(56.dp).clip(CircleShape).background(Color.White).border(6.dp, t.r, CircleShape), contentAlignment = Alignment.Center) {
                Text("$it", color = Color(0xFF14202B), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
fun CameraChip(st: NaviState, t: Palette, m: Modifier) {
    val text = st.cameraChip ?: return
    val shape = RoundedCornerShape(16.dp)
    val c = if (st.cameraAlert) Color.White else t.tx
    Row(m.shadow(16.dp, shape, ambientColor = t.shadow, spotColor = t.shadow).clip(shape)
        .background(if (st.cameraAlert) t.r else t.p).border(1.dp, if (st.cameraAlert) t.r else t.ln, shape)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Ico(Ic.camera, 22.dp, c); Spacer(Modifier.width(8.dp)); Text(text, color = c, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun EtaCard(st: NaviState, t: Palette, m: Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Row(m.card(t, shape).padding(horizontal = 22.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Ico(Ic.pin, 30.dp, t.a); Spacer(Modifier.width(16.dp))
        Column {
            Text(buildAnnotatedString {
                append("도착 "); withStyle(SpanStyle(fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = t.tx)) { append(st.eta) }
            }, color = t.sb, fontSize = 15.sp)
            Text(st.remain, color = t.tx, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun MapButtons(st: NaviState, t: Palette, a: NaviActions, m: Modifier) {
    Column(m, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        @Composable fun B(onClick: () -> Unit, content: @Composable () -> Unit) =
            Box(Modifier.size(56.dp).shadow(12.dp, CircleShape, ambientColor = t.shadow, spotColor = t.shadow).clip(CircleShape).background(t.s)
                .border(1.dp, t.ln, CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) { content() }
        B(a::north) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Ico(Ic.north, 15.dp, t.r); Text("N", color = t.tx, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold) } }
        B(a::zoomIn) { Ico(Ic.plus, 26.dp, t.tx) }
        B(a::zoomOut) { Ico(Ic.minus, 26.dp, t.tx) }
        B(a::toggle3d) { Text(if (st.mode3d) "2D" else "3D", color = t.tx, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold) }
    }
}

@Composable
fun QuickBar(t: Palette, a: NaviActions, m: Modifier) {
    val shape = RoundedCornerShape(22.dp)
    Row(m.card(t, shape).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        @Composable fun Q(icon: ImageVector, label: String, c: Color = t.tx, onClick: () -> Unit = {}) =
            Column(Modifier.size(72.dp, 60.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Ico(icon, 22.dp, c); Spacer(Modifier.height(2.dp)); Text(label, color = c, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        Q(Ic.fuel, "주유소"); Q(Ic.parking, "주차장"); Q(Ic.route, "경로"); Q(Ic.via, "경유지"); Q(Ic.close, "안내 종료", t.r, a::endGuidance)
    }
}

@Composable
fun MicButton(t: Palette, a: NaviActions, m: Modifier) {
    Box(m.size(84.dp).shadow(16.dp, CircleShape, ambientColor = t.shadow, spotColor = t.shadow).clip(CircleShape)
        .background(Brush.sweepGradient(listOf(Color(0xFF22D3C5), Color(0xFF8B5CF6), Color(0xFF22D3C5)))).clickable(onClick = a::mic),
        contentAlignment = Alignment.Center) {
        Box(Modifier.size(70.dp).clip(CircleShape).background(t.s), contentAlignment = Alignment.Center) { Ico(Ic.mic, 30.dp, t.tx) }
    }
}

@Composable
fun Dock(t: Palette, m: Modifier) {
    Column(m.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(t.barLn))
        Row(Modifier.fillMaxWidth().height(79.dp).background(t.bar).padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            @Composable fun D(icon: ImageVector, label: String?, size: Dp = 24.dp) =
                Column(Modifier.widthIn(min = 76.dp).height(60.dp).padding(horizontal = 3.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Ico(icon, size, t.tx); if (label != null) { Spacer(Modifier.height(3.dp)); Text(label, color = t.tx, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                }
            D(Ic.home, null, 28.dp); D(Ic.search, "검색"); D(Ic.route, "경로"); D(Ic.star, "즐겨찾기"); D(Ic.grid, "더보기")
            Box(Modifier.padding(horizontal = 10.dp).width(1.dp).height(40.dp).background(t.barLn))
            Row(Modifier.width(200.dp).height(60.dp).clip(RoundedCornerShape(16.dp)).background(t.asoft).border(1.5.dp, t.a, RoundedCornerShape(16.dp)),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Ico(Ic.nav, 24.dp, t.a); Spacer(Modifier.width(10.dp)); Text("내비게이션", color = t.at, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            @Composable fun R(icon: @Composable () -> Unit, label: String, w: Dp) =
                Row(Modifier.width(w).height(60.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    icon(); Spacer(Modifier.width(8.dp)); Text(label, color = t.tx, fontSize = 16.sp)
                }
            R({ Ico(Ic.music, 24.dp, t.tx) }, "미디어", 110.dp)
            R({ Ico(Ic.phone, 24.dp, t.tx) }, "전화", 100.dp)
            R({
                Box(Modifier.size(26.dp).clip(CircleShape).background(Brush.sweepGradient(listOf(Color(0xFF22D3C5), Color(0xFF8B5CF6), Color(0xFF22D3C5)))),
                    contentAlignment = Alignment.Center) { Box(Modifier.size(16.dp).clip(CircleShape).background(t.bar)) }
            }, "ELVIA AI", 130.dp)
            R({ Ico(Ic.apps, 24.dp, t.tx) }, "앱", 90.dp)
        }
    }
}
