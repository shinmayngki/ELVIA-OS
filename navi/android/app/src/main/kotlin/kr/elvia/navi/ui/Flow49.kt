package kr.elvia.navi.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 창 높이(디자인 dp). 세로 화면의 마이크·지도 버튼, 대화 창, 단속 표시가 이 값만큼 비켜 놓임 */
const val CARD_SHEET_H = 190f; const val ROUTE_SHEET_PH = 240f; const val HEAD_H = 158f; const val HEAD_VIA_H = 206f

/** 0.2.49 검색 → 지도에서 장소 확인 → 경로 비교 → 안내 */

@Composable
private fun Round(icon: ImageVector, label: String, t: Palette, tint: Color = t.sb, onClick: () -> Unit) =
    Box(Modifier.size(46.dp).clip(CircleShape).background(t.ch).clickable(onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) { Ico(icon, 22.dp, tint) }

@Composable
private fun RowScope.Big(text: String, t: Palette, main: Boolean, weight: Float, onClick: () -> Unit) =
    Box(Modifier.weight(weight).height(58.dp).clip(RoundedCornerShape(16.dp)).background(if (main) t.at else t.ch).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, color = if (main) onMain(t) else t.tx, fontSize = 19.sp, fontWeight = if (main) FontWeight.ExtraBold else FontWeight.Bold, maxLines = 1) }
/** 밤 화면의 밝은 강조색 위에는 어두운 글자 */
private fun onMain(t: Palette) = if (t.at.red + t.at.green + t.at.blue > 1.4f) Color(0xFF0B1117) else Color.White

/** 지도에서 고른 장소를 확인하는 카드 */
@Composable
fun PlaceCard(p: PlaceView, t: Palette, a: NaviActions, m: Modifier) {
    Column(m.card(t, sheetShape(), solid = true).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.r.name, color = t.tx, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (p.kind.isNotBlank()) { Spacer(Modifier.width(10.dp)); Text(p.kind, color = t.sb, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                }
                Row(Modifier.padding(top = 4.dp)) { if (p.dist.isNotBlank()) { Text(p.dist, color = t.at, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1); Spacer(Modifier.width(8.dp)); Text("여기서부터", color = t.sb, fontSize = 17.sp, maxLines = 1) } else Text("지도에서 위치를 확인해 주세요", color = t.sb, fontSize = 17.sp, maxLines = 1) }
                Text(p.addr.ifBlank { " " }, color = t.sb, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(46.dp).clip(CircleShape).background(if (p.fav) t.at else t.ch).clickable { a.placeStar() }.semantics { contentDescription = if (p.fav) "즐겨찾기에서 빼기" else "즐겨찾기에 넣기" }, contentAlignment = Alignment.Center) { Ico(Ic.star, 22.dp, if (p.fav) onMain(t) else t.sb) }
            Spacer(Modifier.width(8.dp))
            Round(Ic.close, "닫기", t) { a.placeClose(false) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (p.back) Big("목록으로", t, false, 1f) { a.placeClose(true) }
            Big("주차장", t, false, 1f) { a.placePark() }
            Big("도착지로", t, true, if (p.back) 1.6f else 2.2f) { a.placeGo() }
        }
    }
}

/** 지도를 움직여 목적지 고르기 */
@Composable
fun MapPickCard(st: NaviState, t: Palette, a: NaviActions, m: Modifier) {
    Column(m.card(t, sheetShape(), solid = true).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Column {
            Text(st.mapPickName.ifBlank { "지도에서 고른 곳" }, color = t.tx, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("지도를 움직여 핀 끝을 원하는 곳에 맞춰 주세요", color = t.sb, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Big("취소", t, false, 1f) { a.mapPick(0) }; Big("이 위치로", t, true, 2.2f) { a.mapPick(2) } }
    }
}

/** 경로 비교 위쪽: 출발 → (들를 곳) → 목적지, 그 아래 도착 시각과 날씨 */
@Composable
fun RouteHeader(st: NaviState, t: Palette, a: NaviActions, m: Modifier) {
    Column(m) {
        Column(Modifier.fillMaxWidth().weight(1f).padding(start = 18.dp, end = 10.dp), verticalArrangement = Arrangement.Center) {
            @Composable fun Line(dot: Color, text: String, strong: Boolean, end: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(14.dp).clip(CircleShape).border(4.dp, dot, CircleShape)); Spacer(Modifier.width(12.dp))
                Text(text, color = if (strong) t.tx else t.sb, fontSize = if (strong) 20.sp else 18.sp, fontWeight = if (strong) FontWeight.ExtraBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); end() }
            @Composable fun Rule() = Box(Modifier.padding(start = 26.dp, end = 60.dp).fillMaxWidth().height(1.dp).background(t.ln))
            Line(Color(0xFF8A97A8), "내 위치", false) { Flat(Ic.close, "경로 보기 닫기", t) { a.cancelPreview() } }; Rule()
            if (st.previewVia.isNotBlank()) { Line(Color(0xFFF59E0B), st.previewVia, true) { Flat(Ic.minus, "들를 곳 빼기", t) { a.previewVia(false) } }; Rule() }
            Line(Color(0xFFE5484D), st.preview, true) { if (st.previewVia.isBlank()) Flat(Ic.plus, "들를 곳 넣기", t) { a.previewVia(true) } }
        }
        Row(Modifier.fillMaxWidth().height(44.dp).background(t.ch).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${st.previewEta} 도착 예상" + if (st.previewSky.isNotBlank()) " · ${st.previewSky}" else "", color = t.at, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}
@Composable
private fun Flat(icon: ImageVector, label: String, t: Palette, onClick: () -> Unit) =
    Box(Modifier.size(46.dp).clip(CircleShape).then(if (icon === Ic.close) Modifier else Modifier.padding(5.dp).border(1.5.dp, t.sb.copy(alpha = 0.6f), CircleShape)).clickable(onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) { Ico(icon, if (icon === Ic.close) 26.dp else 20.dp, t.tx) }

/** 경로 카드 하나: 이름 · 시간(크게) · 거리와 연료비 · 꼬리표(첫 카드) 또는 첫 경로와 비교 */
@Composable
fun RouteCard(c: RouteChoice, first: Boolean, on: Boolean, t: Palette, m: Modifier, onClick: () -> Unit) {
    val part = c.detail.split(" · "); val money = part.drop(1).filter { !it.startsWith("연료비") && it != "무료" }; val line = listOfNotNull(part.firstOrNull(), part.firstOrNull { it.startsWith("연료비") }).joinToString(" · ")
    Column(m.height(CARD_H.dp).clip(RoundedCornerShape(14.dp)).background(t.s).background(if (on) t.a.copy(alpha = 0.10f) else Color.Transparent)
        .border(if (on) 2.5.dp else 1.dp, if (on) t.a else t.sb.copy(alpha = 0.4f), RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {   // 이름과 지나는 길
            Text(c.label.removeSuffix("(기기)") + if (c.live && "실시간" !in c.label) " · 실시간" else "", color = if (on) t.at else t.tx, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            if (c.road.isNotBlank()) Text(c.road, color = t.sb, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f).padding(start = 8.dp)) }
        if (c.time.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(androidx.compose.ui.text.buildAnnotatedString { for (ch in c.time) { if (ch.isDigit()) append(ch) else { pushStyle(androidx.compose.ui.text.SpanStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold)); append(ch); pop() } } },
                color = if (on) t.tx else t.sb, fontSize = 31.sp, lineHeight = 35.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            if (c.eta.isNotBlank()) Text(c.eta, color = t.sb, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f).padding(start = 6.dp)) }
        Text(line, color = if (on) t.tx else t.sb, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            @Composable fun Chip(w: String, good: Boolean) = Text(w, color = if (good) t.at else t.sb, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (good) t.a.copy(alpha = 0.16f) else t.ch).padding(horizontal = 7.dp, vertical = 3.dp))
            if (first) (money + c.tags).take(2).forEach { Chip(it, true) }
            else { val diff = c.compare.split(" · ").filter { it.isNotBlank() && it != "+0분" && it != "+0.0km" && it != "-0.0km" }
                if (money.isNotEmpty()) money.take(1).forEach { Chip(it, false) }; if (c.compare.isNotBlank()) (if (diff.isEmpty()) listOf("추천 경로와 비슷") else diff).take(if (money.isEmpty()) 2 else 1).forEach { Chip(it, false) } }
        }
        if (c.note.isNotBlank()) Text(c.note, color = t.sb, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** 두 줄로 늘어놓은 경로 카드 (위아래로 넘김) */
@Composable
fun RouteGrid(list: List<RouteChoice>, sel: Int, t: Palette, m: Modifier, busy: Boolean = false, onPick: (Int) -> Unit) {
    val scroll = rememberScrollState(); val d = androidx.compose.ui.platform.LocalDensity.current
    LaunchedEffect(sel, list.size) { scroll.animateScrollTo(with(d) { ((sel / 2) * (CARD_H + 10) - 20).coerceAtLeast(0).dp.roundToPx() }) }   // 지도에서 고른 경로의 카드가 보이게
    Column(m.fillMaxWidth().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (i in 0 until list.size + (if (busy) 1 else 0) step 2) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (k in i..i + 1) if (k < list.size) RouteCard(list[k], k == 0, k == sel, t, Modifier.weight(1f)) { onPick(k) } else if (busy && k == list.size) BusyCard(t, Modifier.weight(1f)) else Spacer(Modifier.weight(1f)) }
        Spacer(Modifier.height(4.dp))
    }
}
@Composable
private fun BusyCard(t: Palette, m: Modifier) = Box(m.height(CARD_H.dp).clip(RoundedCornerShape(14.dp)).background(t.ch), contentAlignment = Alignment.Center) { Text("다른 경로를\n찾는 중…", color = t.sb, fontSize = 16.sp) }

/** 맨 아래 안내 시작. 남은 초는 동그라미 안에 */
@Composable
private fun GoBar(st: NaviState, t: Palette, a: NaviActions, m: Modifier) = Row(m.height(66.dp).background(t.at).clickable { a.startPreview() }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
    val c = onMain(t); Ico(Ic.nav, 24.dp, c); Spacer(Modifier.width(10.dp)); Text("안내 시작", color = c, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    if (st.previewLeft > 0) { Spacer(Modifier.width(12.dp)); Box(Modifier.size(32.dp).border(2.dp, c, CircleShape), contentAlignment = Alignment.Center) { Text("${st.previewLeft}", color = c, fontSize = 16.sp, fontWeight = FontWeight.Bold) } }
}

/** 가로: 왼쪽 긴 창 하나에 머리 · 카드 · 안내 시작 */
@Composable
fun RoutePanel(st: NaviState, t: Palette, a: NaviActions, m: Modifier) = Column(m.card(t, sheetShape(), solid = true)) {
    RouteHeader(st, t, a, Modifier.padding(12.dp).fillMaxWidth().height((if (st.previewVia.isBlank()) HEAD_H else HEAD_VIA_H).dp).clip(RoundedCornerShape(16.dp)).border(1.dp, t.sb.copy(alpha = 0.25f), RoundedCornerShape(16.dp)))
    RouteGrid(st.previewOptions, st.previewSel, t, Modifier.weight(1f).padding(horizontal = 12.dp), st.previewBusy) { a.previewPick(it) }
    GoBar(st, t, a, Modifier.fillMaxWidth())
}

/** 세로: 지도 위에 옆으로 넘기는 카드, 그 아래 안내 시작 */
@Composable
fun RouteSheet(st: NaviState, t: Palette, a: NaviActions, m: Modifier) {
    val scroll = rememberScrollState(); val d = androidx.compose.ui.platform.LocalDensity.current
    LaunchedEffect(st.previewSel, st.previewOptions.size) { scroll.animateScrollTo(with(d) { (st.previewSel * (CARD_W + 10) - 20).coerceAtLeast(0).dp.roundToPx() }) }
    Column(m, verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth().horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            st.previewOptions.forEachIndexed { i, c -> RouteCard(c, i == 0, i == st.previewSel, t, Modifier.width(CARD_W.dp)) { a.previewPick(i) } }
            if (st.previewBusy) BusyCard(t, Modifier.width(150.dp)) }
        GoBar(st, t, a, Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)))
    }
}
private const val CARD_W = 222; private const val CARD_H = 160

@Composable
internal fun sheetShape() = if (LocalPortrait.current) RoundedCornerShape(22.dp) else RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)

/** 남은 길의 막히는 곳을 한눈에: 아래가 출발, 위가 목적지. 지나온 길은 회색 */
@Composable
fun TrafficBar(st: NaviState, t: Palette, m: Modifier) {
    Canvas(m.semantics { contentDescription = "경로 정체 막대" }) {
        val w = 10.dp.toPx(); val x = (size.width - w) / 2; val r = CornerRadius(w / 2); val h = size.height
        fun y(f: Float) = h * (1 - f.coerceIn(0f, 1f))
        drawRoundRect(t.s, Offset(x - 2.dp.toPx(), -2.dp.toPx()), Size(w + 4.dp.toPx(), h + 4.dp.toPx()), CornerRadius(w))
        drawRoundRect(t.a, Offset(x, 0f), Size(w, h), r)
        for (b in st.bar) { val a = y(b.to); drawRect(if (b.level >= 3) Color(0xFFE5484D) else Color(0xFFF59E0B), Offset(x, a), Size(w, (y(b.from) - a).coerceAtLeast(3.dp.toPx()))) }
        val me = y(st.tripProgress); if (h - me > 1f) drawRoundRect(Color(0xFF9AA8B5), Offset(x, me), Size(w, h - me), r)
        // 내 자리: 위를 보는 삼각 표시
        val c = Offset(size.width / 2, me.coerceIn(9.dp.toPx(), h - 9.dp.toPx())); val k = 9.dp.toPx()
        drawCircle(Color.White, k, c); drawCircle(Color(0xFF2F7BFF), k, c, style = Stroke(2.dp.toPx()))
        drawPath(Path().apply { moveTo(c.x, c.y - k * 0.55f); lineTo(c.x + k * 0.5f, c.y + k * 0.45f); lineTo(c.x - k * 0.5f, c.y + k * 0.45f); close() }, Color(0xFF2F7BFF))
    }
}

/** 지도에 경로를 맞출 때 가리지 않게, 창이 차지한 자리를 화면 픽셀로 알려 줌 */
fun Modifier.tell(save: (androidx.compose.ui.geometry.Rect) -> Unit) = onGloballyPositioned { save(it.boundsInWindow()) }

/** 최근 검색 한 줄: 장소는 핀, 검색어는 돋보기. 날짜와 지우기 */
@Composable
fun HistoryRow(h: HistRow, t: Palette, a: NaviActions, onWord: (String) -> Unit) {
    val p = h.place
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { if (p != null) a.openPlace(p) else onWord(h.word) }.padding(start = 20.dp, end = 10.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(t.ch), contentAlignment = Alignment.Center) { Ico(if (p != null) Ic.pin else Ic.search, 20.dp, t.sb) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p?.name ?: h.word, color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (p != null && p.address.isNotBlank()) Text(p.address, color = t.sb, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (h.date.isNotBlank()) Text(h.date, color = t.sb, fontSize = 15.sp, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
        Box(Modifier.size(44.dp).clip(CircleShape).clickable { a.forget(h) }.semantics { contentDescription = "${p?.name ?: h.word} 기록 지우기" }, contentAlignment = Alignment.Center) { Ico(Ic.close, 18.dp, t.sb) }
    }
}
