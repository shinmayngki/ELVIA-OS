package kr.elvia.navi.ui

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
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
import kotlin.math.roundToInt

/** 확정 디자인 '01 주행 안내'. 지도 위 UI는 DesignFrame(1280×640 고정 틀)이 창에 맞춰 통째로 확대·축소한다. */
@Composable
fun NaviScreen(st: NaviState, mapView: View, actions: NaviActions) = NaviContent(st, mapView, actions)

@Composable
private fun NaviContent(st: NaviState, mapView: View, actions: NaviActions) {
    val t = if (st.night) Palette.Night else Palette.Day
    // 상단 상태바·하단 독은 ELVIA OS(시스템)가 그린다 → 앱은 지도 화면만 (디자인 좌표에서 위 56, 아래 80 을 뺀 위치)
    CompositionLocalProvider(LocalPanelAlpha provides st.panelAlpha) {
    Box(Modifier.fillMaxSize().background(t.bg).systemBarsPadding()) {
        val gap = dockGap(st, st.dockGap)   // 지도는 끝까지 채우고 버튼·막대만 독 위로 올림
        AndroidView({ mapView }, Modifier.fillMaxSize())
        // 0.2.8: 지도 저작자 표시(OpenStreetMap ODbL 필수). 지도 기본 표시를 꺼 두었으므로 직접 작게 보여 줌
        Text("© OpenStreetMap contributors", color = Color(0x99888888), fontSize = 9.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 2.dp + gap))
        Box(Modifier.fillMaxSize().padding(bottom = gap)) { DesignFrame(st.uiScale) {
        val frame = LocalFrame.current
        // 0.2.12: 세로 화면은 기준 폭 720dp 로 키우고(전에는 가로 기준 1280dp 로 줄여 글자가 아주 작았음), 아래 줄을 위아래로 쌓는다
        val port = LocalPortrait.current
        val bottomY = if (port) (-118).dp else (-4).dp        // 세로: 아래 막대 위 한 줄 (빠른 메뉴·지도 버튼)
        // 0.2.17 아래 가운데 막대: 왼쪽 빠른 메뉴(안전운전이면 마이크)와 오른쪽 지도 버튼 사이에 꼭 맞춤
        val barL = if (st.guiding) 452f else 116f; val room = frame.width - barL - 104f
        val barAt = if (port) Modifier.align(Alignment.BottomCenter).offset(y = (-20).dp).width(minOf(620f, frame.width - 40f).dp)
            else Modifier.align(Alignment.BottomStart).offset((barL + (room - minOf(620f, room)) / 2).dp, 0.dp).width(minOf(620f, room).dp)
        val low = frame.height < (if (port) 1060f else 625f)                 // 낮은 화면: 속도 표시를 가로로 눕힘(마이크와 겹치지 않게)
        val chipX = if (low) 196.dp else 112.dp
        if (st.guiding) {
            // 0.2.11: 속도·단속카메라·보호구역은 회전 카드 바로 아래에 붙여 둔다 (차선 줄이 생겨 카드가 길어지면 함께 내려감 — 전에는 카드 아랫줄을 가렸음)
            Column(Modifier.offset(24.dp, 20.dp)) {
                TurnCard(st, t, Modifier)
                Spacer(Modifier.height(8.dp))
                // 속도: 세로 알약(현재 속도 위, 제한속도 아래). 단속카메라 알림은 그 오른쪽
                Box {
                    SpeedCard(st, t, Modifier, low)
                    CameraChip(st, t, actions, Modifier.offset(chipX, 0.dp))
                    ZoneChip(st, t, Modifier.offset(chipX, 52.dp))
                }
            }
            // 아래 가운데: 도착 시각 · 남은 거리 · 남은 시간 · 진행 막대, 왼쪽 경로 변경 버튼 (경로 선택·주변 찾기 창이 뜨면 그 창에 자리를 내줌 — 창 밖으로 막대 끝이 삐져나오지 않게)
            if (st.routeOptions.isEmpty() && st.nearbyTitle.isBlank()) TripBar(st, t, actions, barAt)
            QuickBar(st, t, actions, Modifier.align(Alignment.BottomStart).offset(24.dp, if (port) bottomY else 0.dp))
        }
        // 안내 중엔 왼쪽 위 회전 카드(최대 584dp)를 피해 오른쪽으로
        // 세로 화면: 회전 카드·속도 아래 가운데 (bannerY)
        val panelNow = st.panelOpen || st.searching || (st.preview.isNotBlank() && !st.guiding)
        val bannerY = if (!port) 20.dp else if (st.guiding) 500.dp else 140.dp
        // 창이 열려 있으면: 안내 중에는 알림 줄을 잠깐 숨기고, 아니면 창 오른쪽(보호구역 표시 아래)에
        val covered = panelNow && st.guiding && !port
        if (st.rerouting && !covered) Row((if (panelNow && !port) Modifier.offset(568.dp, 132.dp) else if (st.guiding && !port) Modifier.offset(596.dp, bannerY) else Modifier.align(Alignment.TopCenter).offset(y = bannerY)).card(t, RoundedCornerShape(20.dp)).padding(horizontal = 22.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Ico(Ic.route, 24.dp, t.a); Spacer(Modifier.width(10.dp)); Text(if (st.guiding) "경로를 다시 찾는 중…" else "경로를 찾는 중…", color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        // 목적지 입력 창: 돋보기 버튼(또는 음성·집/회사)으로 열리고, 오른쪽 위 X로 닫힘
        val search = st.panelOpen || st.searching
        val pv = st.preview.isNotBlank() && !st.guiding && !search
        val panel = search || pv
        // 0.2.25 속도·제한속도는 창이 열리거나 마이크가 듣는 동안에도 늘 왼쪽 위. 창이 그 옆(세로 화면은 아래)으로 비킨다
        val at = if (port) Modifier.offset(24.dp, if (st.guiding) 20.dp else PORT_PANEL_Y.dp)
            else Modifier.offset(if (st.guiding) 596.dp else 136.dp, 20.dp)
        val fitW = Modifier.widthIn(max = (frame.width - if (port) 24f else if (st.guiding) 692f else 232f).coerceAtLeast(280f).dp)   // 오른쪽 지도 버튼 앞까지
        Fade(search, at) { HomePanel(st, t, actions, fitW) }
        // 0.2.17 출발 전 경로 보기
        Fade(pv, at) { PreviewPanel(st, t, actions, fitW) }
        // 경로가 없으면 항상 안전운전 모드: 속도·제한속도·단속카메라 + 아래 현재 위치 막대
        if (!st.guiding) {
            if (st.gpsFix || st.cameraChip != null) {
                val chips = if (panel && !port) 568.dp else 136.dp
                SpeedCard(st, t, Modifier.offset(24.dp, 20.dp))
                CameraChip(st, t, actions, Modifier.offset(chips, 20.dp))
                ZoneChip(st, t, Modifier.offset(chips, 76.dp))
            }
            if (!panel && st.voice == 0 && st.routeOptions.isEmpty() && st.nearbyTitle.isBlank()) SafeBar(st, t, actions, barAt)
        }
        // 세로: 주변 찾기·경로 선택 창은 왼쪽 아래 마이크 위, 오른쪽 지도 버튼 줄 앞까지 (폭 596dp)
        val portPanel = Modifier.align(Alignment.BottomStart).offset(24.dp, if (st.guiding) (-290).dp else (-202).dp)
        // 듣는 동안(voice 1)이나 검색 창이 열린 동안에는 잠깐 숨겼다가 다시 보여 줌 → 창끼리 겹치지 않음
        val low3 = !panel && st.voice != 1
        Fade(st.nearbyTitle.isNotBlank() && low3, if (port) portPanel else Modifier.align(Alignment.BottomStart).offset(452.dp, (-4).dp)) { NearbyPanel(st, t, actions, Modifier) }
        // 0.2.17: 경로 선택 창은 빠른 메뉴 오른쪽 ~ 지도 버튼 왼쪽 사이 (전에는 좁은 화면에서 카메라·보호구역 표시를 덮었음). 넘치는 카드는 옆으로 넘김
        Fade(st.routeOptions.isNotEmpty() && low3, if (port) portPanel else Modifier.align(Alignment.BottomStart).offset(barL.dp, (-4).dp)) { RouteOptionsPanel(st, t, actions, Modifier, if (port) minOf(596f, frame.width - 124f).dp else minOf(900f, room).dp) }
        if (!st.guiding && !st.gpsFix && st.locationOk && st.onboardStep < 0 && !st.rerouting) Row((if (panel && !port) Modifier.offset(568.dp, 132.dp) else Modifier.align(Alignment.TopCenter).offset(y = bannerY)).card(t, RoundedCornerShape(20.dp)).padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) { Ico(Ic.gps, 20.dp, t.at); Spacer(Modifier.width(8.dp))
            Text(if (st.approx) "GPS 찾는 중 · 대략 위치 표시" else "GPS 신호를 찾는 중", color = t.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        if (st.gpsWaiting && st.guiding && !covered) Row((if (port) Modifier.align(Alignment.TopCenter) else Modifier.offset(x = 596.dp)).offset(y = bannerY + if (st.rerouting) 64.dp else 0.dp).card(t, RoundedCornerShape(20.dp)).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) { Ico(Ic.gps, 22.dp, t.at); Spacer(Modifier.width(8.dp)); Text("GPS 신호를 찾는 중 · 잡히면 안내를 시작해요", color = t.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        if (st.gpsLost && st.guiding && !st.gpsWaiting && !covered) Row((if (port) Modifier.align(Alignment.TopCenter) else Modifier.offset(x = 596.dp)).offset(y = bannerY + if (st.rerouting) 64.dp else 0.dp).card(t, RoundedCornerShape(20.dp)).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) { Ico(Ic.gps, 22.dp, t.r); Spacer(Modifier.width(8.dp)); Text("GPS 신호 약함 · 예상 위치로 안내 중", color = t.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        if (st.resume.isNotBlank() && !st.guiding && !panel && !st.rerouting) Column(Modifier.align(Alignment.TopCenter).offset(y = if (port) 210.dp else 84.dp).card(t, RoundedCornerShape(20.dp)).padding(horizontal = 22.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${st.resume}까지 이어서 안내할까요?", color = t.tx, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 460.dp))
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("아니요", color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(t.ch).clickable { actions.resumeTrip(false) }.padding(horizontal = 30.dp, vertical = 14.dp))
                Text("이어서 안내", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(t.at).clickable { actions.resumeTrip(true) }.padding(horizontal = 30.dp, vertical = 14.dp))
            }
        }
        // 0.2.45 다른 앱을 보고 돌아왔을 때 한 번: 작은 안내창을 쓸지
        if (st.floatAsk && st.guiding && !covered && !st.rerouting && !st.gpsWaiting && !st.gpsLost) Column((if (port) Modifier.align(Alignment.TopCenter) else Modifier.offset(x = 596.dp)).offset(y = bannerY)
            .then(if (port) Modifier else Modifier.widthIn(max = (frame.width - 692f).coerceAtLeast(260f).dp)).card(t, RoundedCornerShape(20.dp)).padding(horizontal = 22.dp, vertical = 14.dp)) {
            Text("다른 앱을 볼 때도 작은 안내창을 띄울까요?", color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("아니요", color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(t.ch).clickable { actions.floatAnswer(false) }.padding(horizontal = 26.dp, vertical = 14.dp))
                Text("켜기", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(t.at).clickable { actions.floatAnswer(true) }.padding(horizontal = 30.dp, vertical = 14.dp))
            }
        }
        // 0.2.46 갈림길 큰 그림: 가로는 오른쪽 위(지도 버튼 왼쪽), 세로는 회전 카드 아래 오른쪽. 알림 줄이나 창이 떠 있으면 비켜 줌
        val busyTop = covered || panelNow || st.routeOptions.isNotEmpty() || st.nearbyTitle.isNotBlank() || (!port && (st.rerouting || st.gpsWaiting || st.gpsLost || st.floatAsk))
        // 0.2.48 더 빠른 길·CCTV 는 알림 줄 자리(회전 카드 오른쪽, 세로는 아래 가운데)를 쓰고, 그동안 갈림길 그림과 고속도로 목록은 비켜 줌
        val alertNow = st.rerouting || st.gpsWaiting || st.gpsLost || st.floatAsk
        val sideAt = (if (port) Modifier.align(Alignment.TopCenter).offset(y = bannerY) else if (st.guiding) Modifier.offset(x = 596.dp, y = 20.dp) else Modifier.align(Alignment.TopEnd).offset((-104).dp, 20.dp))
        val sideW = if (port) minOf(frame.width - 196f, 460f) else if (st.guiding) (frame.width - 692f).coerceIn(260f, 440f) else minOf(440f, frame.width - 700f).coerceAtLeast(300f)
        val offer = st.faster?.takeIf { st.guiding && !covered && !panelNow && !alertNow }
        val cam = st.cctv?.takeIf { offer == null && !panelNow && !alertNow && st.routeOptions.isEmpty() && st.nearbyTitle.isBlank() }
        offer?.let { FasterCard(it, t, actions, sideAt.width(sideW.dp)) }
        cam?.let { CctvCard(it, t, actions, sideAt.width(sideW.dp)) }
        val sideFree = st.guiding && !busyTop && offer == null && cam == null && (port || frame.width >= 950f)
        val junc = st.junction?.takeIf { sideFree }
        junc?.let { JunctionCard(it, t, if (port) Modifier.align(Alignment.TopEnd).offset((-20).dp, 268.dp).size(214.dp) else Modifier.align(Alignment.TopEnd).offset((-104).dp, 20.dp).size(236.dp)) }
        if (junc == null && sideFree && st.stops.isNotEmpty()) RoadStopsCard(st, t, actions, if (port && st.hasIts) 3 else 4, if (port) Modifier.align(Alignment.TopEnd).offset((-20).dp, 312.dp).width(270.dp) else Modifier.align(Alignment.TopEnd).offset((-104).dp, 20.dp).width(290.dp))
        // 오른쪽 버튼 줄(N·+·−·3D·설정·현위치)은 오른쪽 아래에 한 덩어리로
        MapButtons(st, t, actions, Modifier.align(Alignment.BottomEnd).offset((-20).dp, bottomY))
        // COCO 마이크(72dp)는 왼쪽 아래. 안내 중에는 아래 빠른 메뉴 바로 위에 둔다. 대화 창은 마이크 오른쪽에 뜬다. (세로: 아래 막대 위, 안내 중엔 빠른 메뉴 위)
        val micY = if (port) (if (st.guiding) (-206).dp else (-118).dp) else if (st.guiding) (-92).dp else (-4).dp
        Fade(st.voice == 1 || (st.voice != 0 && (panel || (st.routeOptions.isEmpty() && st.nearbyTitle.isBlank()))), Modifier.align(Alignment.BottomStart).offset(if (low && !port && st.guiding) barL.dp else 108.dp, micY)) { VoiceBubble(st, t, actions, Modifier) }
        MicButton(st, t, actions, Modifier.align(Alignment.BottomStart).offset(24.dp, micY))
        // 설정·키·지도 받기 창은 버튼·마이크보다 위에(덮개 밖에 버튼이 떠서 눌리지 않게)
        Fade(st.showSettings, Modifier.fillMaxSize()) { SettingsPanel(st, t, actions) }
        if (st.showKeys && st.onboardStep < 0) KeyDialog(st, t, actions)
        if (st.needData.isNotBlank() && st.onboardStep < 0) DataPanel(st, t, actions)
        if (st.onboardStep >= 0) { Onboarding(st, t, actions); if (st.showKeys) KeyDialog(st, t, actions) }
        } }
        androidx.compose.animation.AnimatedVisibility(st.boot, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(450))) { BootScreen(st) }
    }
    }
}

/** 세로 화면에서 검색·경로 창이 속도 표시 아래에서 시작하는 높이 */
private const val PORT_PANEL_Y = 226f

/** 0.2.25 앱 위에 떠서 아래를 덮는 독을 피할 높이. 창 위치가 바뀌면(분할↔전체) 다시 잰다 */
@Composable
private fun dockGap(st: NaviState, setting: String): androidx.compose.ui.unit.Dp {
    val view = androidx.compose.ui.platform.LocalView.current
    val d = androidx.compose.ui.platform.LocalDensity.current
    var win by remember { mutableStateOf(android.graphics.Rect()) }
    DisposableEffect(view) {
        val root = view.rootView
        val l = android.view.ViewTreeObserver.OnGlobalLayoutListener {
            val at = IntArray(2); root.getLocationOnScreen(at)
            val now = android.graphics.Rect(at[0], at[1], at[0] + root.width, at[1] + root.height)
            if (now != win) win = now
        }
        root.viewTreeObserver.addOnGlobalLayoutListener(l); l.onGlobalLayout()
        onDispose { if (root.viewTreeObserver.isAlive) root.viewTreeObserver.removeOnGlobalLayoutListener(l) }
    }
    val real = remember(win) { android.graphics.Point().also { @Suppress("DEPRECATION") view.display?.getRealSize(it) } }
    val bars = WindowInsets.systemBars
    return with(d) { elvia.navi.ai.DockGap.px(setting, real.y, win.bottom, bars.getBottom(d)).also { st.dockPx = it }.toDp() }
}

/** 창이 갑자기 뜨고 사라지지 않게: 짧은 페이드 + 살짝 커지며 등장 */
@Composable
private fun Fade(visible: Boolean, m: Modifier, content: @Composable () -> Unit) =
    androidx.compose.animation.AnimatedVisibility(visible, m,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)) + androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(180), initialScale = 0.97f),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140))) { content() }

/** 기준 화면(1280×640dp, 2:1)으로 크기를 맞춘다: 짧은 쪽이 기준에 꼭 맞도록 통째로 확대·축소하고(해상도·dpi·글꼴 크기 무관),
 *  각 요소는 창 가장자리에 붙는다. 그래서 어떤 화면에서도 가장자리로부터의 자리·크기 비율이 같고,
 *  1920×720 같은 넓은 화면에서는 가운데 빈 곳만 넓어진다(PIP·분할 화면도 동일). 지도는 창 전체. */
const val DESIGN_W = 1280f
const val DESIGN_H = 640f
/** 0.2.12 세로 화면(세로가 가로보다 1.1배 넘게 긴 창) 기준: 폭 720dp, 높이 최소 1100dp */
const val DESIGN_PW = 720f
const val DESIGN_PH = 1100f
val LocalPortrait = androidx.compose.runtime.compositionLocalOf { false }
@Composable
private fun DesignFrame(u: Float, content: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val port = maxHeight.value > maxWidth.value * 1.1f
        // 0.2.17 u: 글자·버튼 크기 설정(1.0~1.25). 틀을 그만큼 좁게 잡아 모든 요소가 함께 커진다
        // 가로로 길고 낮은 화면은 1.15배까지만: 더 키우면 마이크 버튼이 속도 표시를 가림
        val k0 = u * if (port) minOf(maxWidth.value / DESIGN_PW, maxHeight.value / DESIGN_PH) else minOf(maxWidth.value / DESIGN_W, maxHeight.value / DESIGN_H)
        val k = if (port) k0 else minOf(k0, 1.15f * maxHeight.value / DESIGN_H)
        val d = androidx.compose.ui.platform.LocalDensity.current
        CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density * k, 1f), LocalPortrait provides port,
            LocalFrame provides androidx.compose.ui.geometry.Size(maxWidth.value / k, maxHeight.value / k)) {
            Box(Modifier.fillMaxSize(), content = content)
        }
    }
}
/** 지금 틀의 가로·세로(디자인 dp) */
val LocalFrame = androidx.compose.runtime.compositionLocalOf { androidx.compose.ui.geometry.Size(DESIGN_W, DESIGN_H) }

interface NaviActions {
    fun zoomIn(); fun zoomOut(); fun north(); fun recenter(); fun toggle3d(); fun endGuidance(); fun mic(); fun voiceCancel()
    fun search(q: String); fun pick(r: kr.elvia.navi.data.SearchResult); fun openSearch(open: Boolean); fun openPanel(); fun closePanel()
    fun saveKeys(id: String, secret: String, searchId: String, searchSecret: String); fun showKeys(show: Boolean); fun downloadData()
    /** 빠른 메뉴: fuel / parking / route / via */
    fun quick(kind: String); fun closePanels(); fun pickNearby(r: kr.elvia.navi.data.SearchResult); fun pickRouteOption(i: Int)
    /** 홈 패널 버튼: home / work / fav. 길게 누르면 장소를 다시 정함 */
    fun placeButton(kind: String, change: Boolean)
    fun showSettings(show: Boolean); fun setting(key: String, value: String); fun settingValue(key: String): String
    /** 처음 실행 안내: next / permissions / keys / finish */
    fun onboard(action: String)
    /** 이어서 안내할까요? 예/아니요 */
    fun resumeTrip(yes: Boolean)
    /** 0.2.45 다른 앱 위 작은 안내창 켜기: 예/아니요 */
    fun floatAnswer(yes: Boolean)
    /** 카메라 표시를 누르면 그 카메라 음성만 끔 */
    fun muteCamera()
    /** 0.2.17 출발 전 경로 보기: 다른 경로 고르기 / 안내 시작 / 취소 */
    fun previewPick(i: Int); fun startPreview(); fun cancelPreview()
    /** 0.2.48 더 빠른 길로 갈지 · 도로 CCTV (0 닫기, 1 열기, 2 다음, 3 이전) */
    fun fasterAnswer(yes: Boolean); fun cctv(op: Int)
    /** 안내 종료 버튼: 두 번 눌러야 끝남 */
    fun askEnd()
}

/** 안내 목소리 폴더 → 이름 (앱에 들어 있는 것만 보임) */
private val STUDIO_NAMES = mapOf("w" to "여자 1 · 차분", "x" to "여자 2 · 맑음", "y" to "여자 3 · 단정", "m" to "남자 1 · 정중", "n" to "남자 2 · 묵직")

/** 지도 위 창의 불투명도(설정 → 창 투명도). 설정·키 입력·지도 받기 같은 대화상자는 solid=true로 늘 불투명. */
private val LocalPanelAlpha = androidx.compose.runtime.compositionLocalOf { 1f }

/** 0.2.30 가로 화면의 아래 막대는 화면 맨 아래에 붙으므로 위쪽 모서리만 둥글게 */
@Composable
private fun bottomShape(): Shape = if (LocalPortrait.current) RoundedCornerShape(22.dp) else RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)

@Composable
internal fun Modifier.card(t: Palette, shape: Shape, solid: Boolean = false): Modifier {
    val k = if (solid) 1f else LocalPanelAlpha.current
    // 비치는 창에는 그림자를 줄인다(그림자가 비쳐 얼룩처 보이지 않도록)
    val sh = if (k >= 0.99f) 16.dp else (16f * (k - 0.4f) / 0.6f * 0.5f).coerceAtLeast(0f).dp
    return this.shadow(sh, shape, ambientColor = t.shadow, spotColor = t.shadow).clip(shape)
        .background(if (solid) t.s else t.p.copy(alpha = t.p.alpha * k)).border(1.dp, t.ln, shape)   // 대화상자는 완전 불투명
}

@Composable internal fun Ico(v: ImageVector, size: Dp, tint: Color, flip: Boolean = false) =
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
        Text("Signature", color = t.at, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.border(1.5.dp, t.a, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 2.dp))
        Spacer(Modifier.weight(1f))
        Ico(Ic.gps, 20.dp, t.at); Spacer(Modifier.width(18.dp))
        Ico(Ic.bt, 20.dp, t.tx); Spacer(Modifier.width(18.dp))
        Ico(Ic.wifi, 21.dp, t.tx); Spacer(Modifier.width(18.dp))
        Ico(Ic.lte, 21.dp, t.tx); Spacer(Modifier.width(18.dp))
        Ico(Ic.cloud, 21.dp, t.tx); Spacer(Modifier.width(6.dp))
        Text("24°C", color = t.tx, fontSize = 17.sp, fontWeight = FontWeight.Medium); Spacer(Modifier.width(18.dp))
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
        if (st.lanes.isNotEmpty()) LaneRow(st.lanes, t)
        Spacer(Modifier.height(14.dp)); Box(Modifier.fillMaxWidth().height(1.dp).background(t.ln)); Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ico(Ic.then, 24.dp, t.tx); Spacer(Modifier.width(12.dp))
            if (st.thenSign != null) {
                Text(st.thenDist, color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.width(12.dp))
                Text("이어서", color = t.sb, fontSize = 18.sp); Spacer(Modifier.width(12.dp))
                Text(st.thenStreet, color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else Text(st.remain.let { "이어서 목적지" }, color = t.sb, fontSize = 18.sp)
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(t.ch)) {
            Box(Modifier.fillMaxWidth(st.progress.coerceIn(0.03f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(t.a))
        }
    }
}

/** 차선 안내 줄: 갈 차선은 강조색, 나머지는 흐리게 (OSM turn:lanes) */
/** 0.2.46 갈림길 큰 그림: 실제 도로 모양 위에 갈 길을 화살표로. 들어가는 방향이 위 */
@Composable
fun JunctionCard(j: elvia.navi.routing.Junction, t: Palette, m: Modifier) {
    val dark = t === Palette.Night; val road = Color(if (dark) 0xFF55677A else 0xFFB4C0CA); val casing = Color(if (dark) 0xFF2A3845 else 0xFF8896A3); val edge = Color.White; val go = Color(0xFF00A97F)   // 겹쳐도 얼룩지지 않게 불투명한 색
    androidx.compose.foundation.Canvas(m.card(t, RoundedCornerShape(22.dp), solid = true).semantics { contentDescription = "갈림길 그림" }) {
        val k = size.width / 2 / j.radius; val cx = size.width / 2; val cy = size.height * 0.6f
        fun at(p: FloatArray) = androidx.compose.ui.geometry.Offset(cx + p[0] * k, cy + p[1] * k)
        fun path(l: List<FloatArray>) = androidx.compose.ui.graphics.Path().apply { l.forEachIndexed { i, p -> val o = at(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
        fun line(w: Float) = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        j.roads.forEach { drawPath(path(it.pts), casing, style = line((it.widthM + 2.5f) * k)) }; j.roads.forEach { drawPath(path(it.pts), road, style = line(it.widthM * k)) }
        val (mine, dir) = j.arrow(62f); val p = path(mine); drawPath(p, edge, style = line(13f * k)); drawPath(p, go, style = line(9f * k))
        val e = mine.last(); val (dx, dy) = dir
        fun head(s: Float) = androidx.compose.ui.graphics.Path().apply { val a = at(floatArrayOf(e[0] + dx * s * 1.5f, e[1] + dy * s * 1.5f)); val b = at(floatArrayOf(e[0] - dy * s, e[1] + dx * s)); val c = at(floatArrayOf(e[0] + dy * s, e[1] - dx * s)); moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); close() }
        drawPath(head(14f), edge); drawPath(head(11f), go)
    }
}

@Composable
fun LaneRow(lanes: List<elvia.navi.routing.Lane>, t: Palette) {
    fun glyph(d: String) = when (d) {
        "left", "sharp_left" -> "↰"; "slight_left", "merge_to_left" -> "↖"; "right", "sharp_right" -> "↱"
        "slight_right", "merge_to_right" -> "↗"; "reverse" -> "↶"; else -> "↑"
    }
    Spacer(Modifier.height(12.dp))
    Row(Modifier.semantics { contentDescription = "차선 안내" }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        lanes.forEach { l ->
            val txt = l.dirs.ifEmpty { listOf("none") }.map { glyph(it) }.distinct().joinToString("")
            Box(Modifier.height(40.dp).widthIn(min = 34.dp).clip(RoundedCornerShape(8.dp))
                .background(if (l.on) t.a else t.ch).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                Text(txt, color = if (l.on) Color.White else t.sb, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun SpeedCard(st: NaviState, t: Palette, m: Modifier, flat: Boolean = false) {
    // 알약: 현재 속도(흰 테두리 원, 과속이면 빨강)와 제한속도 표지. 보통은 세로, 낮은 화면(flat)에서는 가로
    val over = st.limit != null && st.speed > st.limit!!
    @Composable fun Now() = Box(Modifier.size(72.dp).clip(CircleShape).background(Color(0xE60B1117)).border(4.dp, if (over) Color(0xFFFF4D4F) else Color.White, CircleShape),
        contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${st.speed}", color = if (over) Color(0xFFFF6B6B) else Color.White, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 32.sp)
            Text("km/h", color = Color(0xFFB8C4CE), fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 13.sp)
        }
    }
    @Composable fun Limit() { st.limit?.takeIf { st.showLimit }?.let {
        Box(Modifier.size(72.dp).clip(CircleShape).background(Color.White).border(7.dp, Color(0xFFE53935), CircleShape), contentAlignment = Alignment.Center) {
            Text("$it", color = Color(0xFF14202B), fontSize = if (it >= 100) 25.sp else 29.sp, fontWeight = FontWeight.ExtraBold)
        }
    } }
    val box = m.card(t, RoundedCornerShape(48.dp)).padding(12.dp)
    if (flat) Row(box, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Now(); Limit() }
    else Column(box, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) { Now(); Limit() }
}

@Composable
fun CameraChip(st: NaviState, t: Palette, a: NaviActions, m: Modifier) {
    val text = st.cameraChip ?: return
    val shape = RoundedCornerShape(16.dp)
    val c = if (st.cameraAlert) Color.White else t.tx
    Row(m.shadow(16.dp, shape, ambientColor = t.shadow, spotColor = t.shadow).clip(shape)
        .background(if (st.cameraAlert) t.r else t.p).border(1.dp, if (st.cameraAlert) t.r else t.ln, shape).clickable { a.muteCamera() }
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Ico(Ic.camera, 22.dp, c); Spacer(Modifier.width(8.dp)); Text(if (st.camMuted) "$text · 음성 끔" else text, color = c, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

/** 보호구역 안에 있는 동안: 노란 바탕 + 빨간 테두리 (표지판 느낌) */
@Composable
fun ZoneChip(st: NaviState, t: Palette, m: Modifier) {
    val jam = st.warnChip == null && st.zoneChip == null; val text = st.warnChip ?: st.zoneChip ?: st.jamChip ?: return   // 0.2.45 가까운 주의 구간을 먼저 (자리는 하나)
    val shape = RoundedCornerShape(16.dp)
    Row(m.shadow(16.dp, shape, ambientColor = t.shadow, spotColor = t.shadow).clip(shape).background(if (jam) Color(0xFFD9363E) else Color(0xFFFFD84D)).border(if (jam) 1.dp else 3.dp, Color(0xFFE5484D), shape)
        .padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = if (jam) Color.White else Color(0xFF1A1A1A), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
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
            }, color = t.sb, fontSize = 16.sp)
            Text(st.remain, color = t.tx, fontSize = 17.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun TripBar(st: NaviState, t: Palette, a: NaviActions, m: Modifier) {
    BoxWithConstraints(m) { val slim = maxWidth < 540.dp      // 좁으면 현재 시각은 빼고 도착·남은 거리를 크게
    Row(Modifier.fillMaxWidth().card(t, bottomShape()).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        // 경로 변경: 다른 경로 카드 열기
        Column(Modifier.size(74.dp, 66.dp).clip(RoundedCornerShape(16.dp)).background(t.ch).clickable { a.quick("route") }.semantics { contentDescription = "경로 변경" },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Ico(Ic.route, 26.dp, t.at); Text("경로 변경", color = t.tx, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(buildAnnotatedString {
                val ap = st.eta.substringBefore(" "); val hm = st.eta.substringAfter(" ")
                withStyle(SpanStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold)) { append("$ap ") }
                withStyle(SpanStyle(fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)) { append(hm) }
                withStyle(SpanStyle(fontSize = 17.sp, color = t.sb)) { append(" 도착  ") }
                withStyle(SpanStyle(fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)) { append(st.remainDist) }
            }, color = t.tx, maxLines = 1)
            Text(st.remainMin, color = t.at, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(6.dp))
            // 진행 막대: 지나온 만큼 경로 색으로 채움
            Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(t.sb.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxWidth(st.tripProgress.coerceIn(0.02f, 1f)).height(8.dp).clip(RoundedCornerShape(4.dp)).background(t.a))
            }
        }
        if (slim) return@Row
        Spacer(Modifier.width(14.dp))
        // 오른쪽: 지금 시각 (20초마다 갱신)
        var now by remember { mutableStateOf("") }
        LaunchedEffect(Unit) { while (true) { now = SimpleDateFormat("a h:mm", Locale.KOREAN).format(Date()); kotlinx.coroutines.delay(20_000) } }
        Column(Modifier.width(if (st.destSky.isBlank()) 76.dp else 92.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (st.destSky.isBlank()) "현재" else now, color = t.sb, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            if (st.destSky.isBlank()) {
                Text(now.substringAfter(" "), color = t.tx, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text(now.substringBefore(" "), color = t.sb, fontSize = 15.sp)
            } else { Text("도착 무렵", color = t.sb, fontSize = 15.sp, maxLines = 1); Text(st.destSky, color = t.tx, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1) }
        }
    } }
}

/** 안전운전 모드 아래 막대: 표시 · 현재 위치 · 목적지 검색 버튼 */
@Composable
fun SafeBar(st: NaviState, t: Palette, a: NaviActions, m: Modifier) {
    Row(m.height(76.dp).card(t, bottomShape()).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.clip(RoundedCornerShape(12.dp)).background(t.a).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Ico(Ic.gps, 18.dp, t.p); Spacer(Modifier.width(6.dp)); Text("안전운전", color = t.p, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(st.currentAddr.ifBlank { if (st.gpsFix) "현재 위치" else "위치를 찾는 중" }, color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("단속카메라·과속을 알려 드려요", color = t.sb, fontSize = 15.sp, maxLines = 1)
        }
        Spacer(Modifier.width(12.dp))
        Row(Modifier.height(52.dp).clip(RoundedCornerShape(14.dp)).background(t.ch).border(1.dp, t.sb.copy(alpha = 0.3f), RoundedCornerShape(14.dp)).clickable { a.openPanel() }.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically) { Ico(Ic.search, 22.dp, t.at); Spacer(Modifier.width(8.dp)); Text("목적지 검색", color = t.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
fun MapButtons(st: NaviState, t: Palette, a: NaviActions, m: Modifier) {
    Column(m.width(64.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        @Composable fun B(onClick: () -> Unit, content: @Composable () -> Unit) =
            Box(Modifier.size(56.dp).shadow(12.dp, CircleShape, ambientColor = t.shadow, spotColor = t.shadow).clip(CircleShape).background(t.s)
                .border(1.dp, t.ln, CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) { content() }
        // 돋보기: 목적지·경유지 검색 (안내 중에도 검색 창이 열림)
        B({ if (st.panelOpen || st.searching) a.closePanel() else a.openPanel() }) { Ico(if (st.panelOpen || st.searching) Ic.close else Ic.search, 26.dp, t.at) }
        // N: 정북 고정 켜고 끄기 (켜져 있으면 테두리 강조)
        Box(Modifier.size(56.dp).shadow(12.dp, CircleShape, ambientColor = t.shadow, spotColor = t.shadow).clip(CircleShape).background(t.s)
            .border(if (st.northUp) 3.dp else 1.dp, if (st.northUp) t.a else t.ln, CircleShape).clickable(onClick = a::north), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) { Ico(Ic.north, 15.dp, t.r); Text("N", color = t.tx, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold) }
        }
        B(a::zoomIn) { Ico(Ic.plus, 26.dp, t.tx) }
        B(a::zoomOut) { Ico(Ic.minus, 26.dp, t.tx) }
        B(a::toggle3d) { Text(if (st.mode3d) "2D" else "3D", color = t.tx, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold) }
        B({ a.showSettings(true) }) { Ico(Ic.gear, 24.dp, t.tx) }
        // 현위치: 줄 맨 아래
        LocateButton(st, t, a, Modifier)
    }
}

/** 현위치: 오른쪽 버튼 줄 맨 아래. 굵은 강조 테두리로 늘 잘 보이고, 지도를 손으로 움직였으면
 *  강조색으로 채워지며 은은히 깜빡여 "눌러서 내 차로 돌아가기"를 알린다. */
@Composable
fun LocateButton(st: NaviState, t: Palette, a: NaviActions, m: Modifier) {
    val off = !st.following
    val blink = if (off) androidx.compose.animation.core.rememberInfiniteTransition(label = "loc").animateFloat(0.35f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(900), androidx.compose.animation.core.RepeatMode.Reverse), label = "ring").value else 0f
    Box(m.size(64.dp), contentAlignment = Alignment.Center) {
        if (off) Box(Modifier.size(64.dp).border(3.dp, t.a.copy(alpha = blink), CircleShape))
        Box(Modifier.size(56.dp).shadow(14.dp, CircleShape, ambientColor = t.shadow, spotColor = t.shadow).clip(CircleShape)
            .background(if (off) t.a else t.s).border(2.5.dp, t.a, CircleShape).clickable(onClick = a::recenter)
            .semantics { contentDescription = if (off) "현위치로 돌아가기" else "현위치" },
            contentAlignment = Alignment.Center) { Ico(Ic.locate, 30.dp, if (off) t.p else t.a) }
    }
}

@Composable
fun QuickBar(st: NaviState, t: Palette, a: NaviActions, m: Modifier) {
    val shape = bottomShape()
    Row(m.card(t, shape).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        @Composable fun Q(icon: ImageVector, label: String, c: Color = t.tx, onClick: () -> Unit = {}) =
            Column(Modifier.size(72.dp, 60.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Ico(icon, 22.dp, c); Spacer(Modifier.height(2.dp)); Text(label, color = c, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        Q(Ic.fuel, "주유소") { a.quick("fuel") }; Q(Ic.parking, "주차장") { a.quick("parking") }
        Q(Ic.route, "경로") { a.quick("route") }; Q(Ic.via, "경유지") { a.quick("via") }; Q(Ic.close, if (st.endAsk) "한 번 더" else "안내 종료", t.r, a::askEnd)
    }
}

/** 마이크 바로 위 대화 창: "무엇을 도와드릴까요?" → 들은 말 → "○○으로 경로 안내해 드릴게요" */
@Composable
fun VoiceBubble(st: NaviState, t: Palette, a: NaviActions, m: Modifier) {
    Column(m.widthIn(min = 260.dp, max = 420.dp).card(t, RoundedCornerShape(22.dp)).padding(horizontal = 20.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("COCO", color = t.at, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Spacer(Modifier.weight(1f))
            Text(if (st.voice == 1) "취소" else "닫기", color = t.sb, fontSize = 15.sp, modifier = Modifier.clickable { a.voiceCancel() }.padding(6.dp))
        }
        // 0.2.13: 한국어가 단어 중간에서 줄이 바뀌지 않게("1시 / 간" → "1시간") · 넘치면 말줄임
        Text(keepWords(st.voiceText), color = t.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (st.voiceSub.isNotBlank()) Text(keepWords(st.voiceSub), color = t.sb, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

/**
 * 0.2.13 한국어 줄바꿈을 띄어쓰기 자리에서만: 글자 사이에 보이지 않는 '붙임 문자'(U+2060 WORD JOINER)를 넣는다.
 * 안드로이드 10~12 는 한글을 글자마다 끊을 수 있어 "1시간"이 "1시 / 간"으로 갈렸음. 한 단어가 줄보다 길면 그때만 끊긴다.
 */
fun keepWords(s: String): String {
    if (s.length < 2) return s
    val b = StringBuilder(s.length * 2)
    for (i in s.indices) {
        b.append(s[i])
        if (i + 1 < s.length && !s[i].isWhitespace() && !s[i + 1].isWhitespace() && !s[i].isHighSurrogate()) b.append('\u2060')
    }
    return b.toString()
}

@Composable
fun Dock(t: Palette, m: Modifier) {
    Column(m.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(t.barLn))
        Row(Modifier.fillMaxWidth().height(79.dp).background(t.bar).padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            @Composable fun D(icon: ImageVector, label: String?, size: Dp = 24.dp) =
                Column(Modifier.widthIn(min = 76.dp).height(60.dp).padding(horizontal = 3.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Ico(icon, size, t.tx); if (label != null) { Spacer(Modifier.height(3.dp)); Text(label, color = t.tx, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
                }
            D(Ic.home, null, 28.dp); D(Ic.search, "검색"); D(Ic.route, "경로"); D(Ic.star, "즐겨찾기"); D(Ic.grid, "더보기")
            Box(Modifier.padding(horizontal = 10.dp).width(1.dp).height(40.dp).background(t.barLn))
            Row(Modifier.width(200.dp).height(60.dp).clip(RoundedCornerShape(16.dp)).background(t.asoft).border(1.5.dp, t.a, RoundedCornerShape(16.dp)),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Ico(Ic.nav, 24.dp, t.a); Spacer(Modifier.width(10.dp)); Text("내비게이션", color = t.at, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            @Composable fun R(icon: @Composable () -> Unit, label: String, w: Dp) =
                Row(Modifier.width(w).height(60.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    icon(); Spacer(Modifier.width(8.dp)); Text(label, color = t.tx, fontSize = 17.sp)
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


/** 확정 디자인 '02 홈' : 검색창 + 집·회사·즐겨찾기 + 최근 목적지 / 검색 중이면 결과 목록 */
@Composable
fun HomePanel(st: NaviState, t: Palette, a: NaviActions, m: Modifier) {
    var q by remember { mutableStateOf("") }
    LaunchedEffect(st.voiceQuery) { if (st.voiceQuery.isNotBlank()) q = st.voiceQuery }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(st.searchFocus) { if (st.searchFocus > 0) { runCatching { focus.requestFocus() }; st.searchFocus = 0 } }   // 한 번 쓰면 지움 → 다시 그릴 때 키보드가 또 뜨지 않게
    // 높이 상한: 아래 마이크·음성 말풍선 위에서 멈춤(안내 중엔 마이크가 더 위) → 겹치지 않고, 넘치는 목록은 안에서 스크롤
    Column(m.width(420.dp).heightIn(max = panelMax(st)), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth().height(64.dp).card(t, RoundedCornerShape(22.dp), solid = true).padding(start = 20.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Ico(Ic.search, 24.dp, t.tx); Spacer(Modifier.width(14.dp))
            androidx.compose.foundation.text.BasicTextField(q, { q = it; if (!st.searching) a.openSearch(true) }, Modifier.weight(1f).focusRequester(focus),
                singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(color = t.tx, fontSize = 19.sp),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { a.search(q) }),
                decorationBox = { inner -> Box { if (q.isEmpty()) Text("어디로 갈까요? (주소)", color = t.sb, fontSize = 19.sp); inner() } })
            Box(Modifier.size(46.dp).clip(CircleShape).background(t.asoft).clickable { if (q.isNotBlank()) a.search(q) else a.mic() }, contentAlignment = Alignment.Center) {
                Ico(if (q.isNotBlank()) Ic.search else Ic.mic, 22.dp, t.at)
            }
            Spacer(Modifier.width(6.dp))
            // 오른쪽 위 구석 X: 입력 창 닫기 (경로가 없으면 안전운전 모드로)
            Box(Modifier.size(46.dp).clip(CircleShape).background(t.ch).clickable { q = ""; a.closePanel() }.semantics { contentDescription = "검색 창 닫기" }, contentAlignment = Alignment.Center) {
                Ico(Ic.close, 22.dp, t.sb)
            }
        }
        if (st.currentAddr.isNotBlank() && !st.searching)
            Text("현재 위치 · ${st.currentAddr}", color = t.sb, fontSize = 15.sp, modifier = Modifier.card(t, RoundedCornerShape(14.dp), solid = true).padding(horizontal = 16.dp, vertical = 8.dp))
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).card(t, RoundedCornerShape(22.dp), solid = true).verticalScroll(rememberScrollState()).padding(14.dp)) {
            if (st.searching) {
                if (st.savePlace.isNotBlank()) Text(when (st.savePlace) { "home" -> "집으로 저장할 장소를 검색해 골라 주세요"; "work" -> "회사로 저장할 장소를 검색해 골라 주세요"; else -> "즐겨찾기에 넣을 장소를 검색해 골라 주세요" },
                    color = t.at, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(8.dp))
                if (st.searchBusy) Text("찾는 중…", color = t.sb, fontSize = 17.sp, modifier = Modifier.padding(8.dp))
                if (st.searchMsg.isNotBlank()) Text(st.searchMsg, color = t.sb, fontSize = 16.sp, modifier = Modifier.padding(8.dp))
                st.results.take(6).forEachIndexed { i, r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}", color = t.at, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(30.dp))
                        Box(Modifier.weight(1f)) { PlaceRow(r, t, Ic.pin) { a.pick(r) } }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(Triple(Ic.home, "집", "home"), Triple(Ic.route, "회사", "work"), Triple(Ic.star, "즐겨찾기", "fav")).forEach { (ic, label, kind) ->
                        Row(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(14.dp)).background(t.ch)
                            .pointerInput(kind) { detectTapGestures(onTap = { a.placeButton(kind, false) }, onLongPress = { a.placeButton(kind, true) }) }
                            .semantics { contentDescription = "$label · 길게 누르면 장소 변경" },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            Ico(ic, 20.dp, t.tx); Spacer(Modifier.width(8.dp)); Text(label, color = t.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp)); Box(Modifier.fillMaxWidth().height(1.dp).background(t.ln)); Spacer(Modifier.height(8.dp))
                st.usual?.let { u -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(t.a.copy(alpha = 0.12f))) { PlaceRow(u, t, Ic.star) { a.pick(u) } }; Spacer(Modifier.height(8.dp)) }
                Text("최근 목적지", color = t.sb, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp, bottom = 4.dp))
                if (st.recents.isEmpty()) Text("아직 없어요. 위 검색창에 주소나 장소 이름을 넣어 보세요.", color = t.sb, fontSize = 16.sp, modifier = Modifier.padding(6.dp))
                st.recents.forEach { r -> PlaceRow(r, t, Ic.then) { a.pick(r) } }
            }
            if (st.ttsWarn.isNotBlank()) Text(st.ttsWarn, color = t.r, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 6.dp))
        }
    }
}

@Composable
private fun PlaceRow(r: kr.elvia.navi.data.SearchResult, t: Palette, icon: ImageVector, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(t.ch), contentAlignment = Alignment.Center) { Ico(icon, 20.dp, t.sb) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(r.name, color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (r.address.isNotBlank()) Text(r.address, color = t.sb, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        r.distanceM?.let { Text(if (it >= 1000) "%.1f km".format(it / 1000) else "${it.toInt()} m", color = t.sb, fontSize = 16.sp) }
    }
}

/** 네이버 클라우드 Maps 키 입력 (기기 안에만 암호화 저장) */
@Composable
fun KeyDialog(st: NaviState, t: Palette, a: NaviActions) {
    var id by remember { mutableStateOf("") }; var sec by remember { mutableStateOf("") }
    var sid by remember { mutableStateOf("") }; var ssec by remember { mutableStateOf("") }
    Box(Modifier.fillMaxSize().background(Color(0x66000000)).clickable { a.showKeys(false) }, contentAlignment = Alignment.Center) {
        Column(Modifier.width(520.dp).card(t, RoundedCornerShape(24.dp), solid = true).clickable(enabled = false) {}.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("네이버 지도 키", color = t.tx, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            if (st.hasKeys) Text("✓ 이미 저장돼 있어요. 바꿀 때만 새로 넣고, 아니면 닫아 주세요.", color = t.at, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("네이버 클라우드 콘솔 > Maps > Application 의 Client ID와 Client Secret을 넣어 주세요. 주소 검색·현재 위치 주소에만 쓰고, 이 기기 안에만 암호화해서 저장해요.", color = t.sb, fontSize = 15.sp)
            @Composable fun F(v: String, on: (String) -> Unit, hint: String, secret: Boolean) =
                androidx.compose.foundation.text.BasicTextField(v, on, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(t.ch).padding(14.dp),
                    singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(color = t.tx, fontSize = 18.sp),
                    visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                    decorationBox = { inner -> Box { if (v.isEmpty()) Text(hint, color = t.sb, fontSize = 18.sp); inner() } })
            F(id, { id = it }, if (st.hasKeys) "Client ID 저장됨 · 끝자리 ${st.keyTail}" else "Client ID", false)
            F(sec, { sec = it }, if (st.hasKeys) "Client Secret 저장됨" else "Client Secret", true)
            Text("장소 이름 검색 (선택) · 네이버 개발자센터 > 애플리케이션 등록 > 검색 API의 Client ID·Secret. 비워 두면 기기 기본 검색으로 찾아요. 이미 넣은 키는 빈칸으로 두면 그대로 유지돼요.",
                color = t.sb, fontSize = 15.sp)
            F(sid, { sid = it }, if (st.searchKeys) "검색 API Client ID 저장됨" else "검색 API Client ID (선택)", false)
            F(ssec, { ssec = it }, if (st.searchKeys) "검색 API Client Secret 저장됨" else "검색 API Client Secret (선택)", true)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (st.hasKeys) "닫기" else "취소", color = t.tx, fontSize = 18.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(t.ch).clickable { a.showKeys(false) }.padding(horizontal = 22.dp, vertical = 12.dp))
                Text("저장", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(t.a).clickable { if ((id.isNotBlank() && sec.isNotBlank()) || (sid.isNotBlank() && ssec.isNotBlank())) a.saveKeys(id, sec, sid, ssec) }.padding(horizontal = 22.dp, vertical = 12.dp))
            }
        }
    }
}


/** 첫 실행: 지도 데이터 받기 (약 650MB, 와이파이 권장, 끊기면 이어받기) */
@Composable
fun DataPanel(st: NaviState, t: Palette, a: NaviActions) {
    Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(enabled = false) {}, contentAlignment = Alignment.Center) {
        Column(Modifier.width(560.dp).card(t, RoundedCornerShape(24.dp), solid = true).padding(28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("지도 데이터 받기", color = t.tx, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text("인터넷 없이도 길안내가 되도록 지도·가게·단속카메라·도로망을 이 기기에 저장해요. 약 650MB라 와이파이에서 받는 걸 추천해요. 중간에 끊겨도 받은 부분부터 이어받아요.",
                color = t.sb, fontSize = 16.sp)
            Text("필요한 것: ${st.needData}", color = t.tx, fontSize = 16.sp)
            if (st.dlBusy || st.dlText.isNotBlank()) {
                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(t.ch)) {
                    Box(Modifier.fillMaxWidth(st.dlProgress.coerceIn(0.02f, 1f)).height(10.dp).clip(RoundedCornerShape(5.dp)).background(t.a))
                }
                Text(st.dlText, color = t.sb, fontSize = 15.sp)
            }
            Text(if (st.dlBusy) "받는 중…" else "받기 시작", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(if (st.dlBusy) t.sb else t.a).clickable { a.downloadData() }.padding(horizontal = 28.dp, vertical = 14.dp))
            if (!st.dlBusy && !st.needData.contains("지도 ·") && st.needData != "지도") Text("나중에", color = t.sb, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable { st.needData = "" }.padding(horizontal = 16.dp, vertical = 10.dp))
        }
    }
}


@Composable
private fun PanelBox(t: Palette, title: String, a: NaviActions, m: Modifier, w: Dp = 460.dp, body: @Composable () -> Unit) {
    Column(m.width(minOf(w.value, LocalFrame.current.width - 124f).dp).heightIn(max = minOf(420f, LocalFrame.current.height - if (LocalPortrait.current) 670f else 270f).dp).card(t, RoundedCornerShape(22.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = t.tx, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            Box(Modifier.size(40.dp).clip(CircleShape).clickable { a.closePanels() }, contentAlignment = Alignment.Center) { Ico(Ic.close, 22.dp, t.sb) }
        }
        body()
    }
}

/** 왼쪽 창 높이 상한: 아래 마이크 위에서 멈춤 */
@Composable
private fun panelMax(st: NaviState): Dp = if (LocalPortrait.current) (if (st.guiding) 370.dp else 466.dp) else (LocalFrame.current.height - if (st.guiding) 270f else 174f).dp

/** 0.2.17 출발 전 경로 보기: 목적지 · 도착 시각 · 고를 수 있는 경로 · 취소/안내 시작(자동 출발 초읽기) */
@Composable
fun PreviewPanel(st: NaviState, t: Palette, a: NaviActions, m: Modifier) {
    Column(m.width(420.dp).heightIn(max = panelMax(st)).card(t, RoundedCornerShape(22.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column {
            Text(st.preview, color = t.tx, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${st.previewEta} 도착 예상", color = t.at, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (st.previewSky.isNotBlank()) Text(st.previewSky, color = t.sb, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            st.previewOptions.forEachIndexed { i, c -> val on = i == st.previewSel
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) t.a.copy(alpha = 0.14f) else t.ch)
                    .border(if (on) 2.5.dp else 1.dp, if (on) t.a else t.sb.copy(alpha = 0.35f), RoundedCornerShape(16.dp)).clickable { a.previewPick(i) }
                    .padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.label + if (c.live && "실시간" !in c.label) " · 실시간" else "", color = if (on) t.at else t.tx, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(c.detail, color = t.sb, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (c.note.isNotBlank()) Text(c.note, color = t.sb, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(c.time, color = t.tx, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }
            }
            if (st.previewBusy) Text("다른 경로를 찾는 중…", color = t.sb, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 6.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f).height(58.dp).clip(RoundedCornerShape(16.dp)).background(t.ch).clickable { a.cancelPreview() }, contentAlignment = Alignment.Center) {
                Text("취소", color = t.tx, fontSize = 19.sp, fontWeight = FontWeight.Bold) }
            Box(Modifier.weight(2f).height(58.dp).clip(RoundedCornerShape(16.dp)).background(t.at).clickable { a.startPreview() }, contentAlignment = Alignment.Center) {
                Text(if (st.previewLeft > 0) "안내 시작 (${st.previewLeft})" else "안내 시작", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold) }
        }
    }
}

/** 주변 주유소·주차장 (경로 앞쪽 우선) — 누르면 경유지로 들름 */
@Composable
fun NearbyPanel(st: NaviState, t: Palette, a: NaviActions, m: Modifier) = PanelBox(t, if (st.nearbyTitle.startsWith("목적지")) st.nearbyTitle else "경로 주변 ${st.nearbyTitle}", a, m) {
    if (st.nearby.isEmpty()) Text("가까운 ${elvia.navi.ai.Say.eul(st.nearbyTitle)} 찾지 못했어요.", color = t.sb, fontSize = 17.sp)
    androidx.compose.foundation.lazy.LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(st.nearby.size) { i -> val r = st.nearby[i]
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(t.ch).clickable { a.pickNearby(r) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(r.name, color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis); if (r.address.isNotBlank()) Text(r.address, color = t.sb, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Text(if (st.nearbyTitle.startsWith("목적지")) "여기로" else "들르기", modifier = Modifier.padding(start = 12.dp), color = t.at, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun RouteOptionsPanel(st: NaviState, t: Palette, a: NaviActions, m: Modifier, w: Dp) = PanelBox(t, "경로 선택", a, m, w = w) {
    if (st.rerouting && st.routeOptions.isEmpty()) Text("경로를 여러 가지로 계산하는 중…", color = t.sb, fontSize = 17.sp)
    // 네이버 지도처럼 가로로 넘기는 카드: 이름 · 시간(크게) · 거리 · 첫 경로와 비교
    Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        st.routeOptions.forEachIndexed { i, c ->
            Column(Modifier.width(220.dp).clip(RoundedCornerShape(16.dp)).background(t.ch)
                .border(if (i == 0) 2.5.dp else 1.dp, if (i == 0) t.a else t.sb.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                .clickable { a.pickRouteOption(i) }.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(c.label + if (c.live && "실시간" !in c.label) " · 실시간" else "", color = if (i == 0) t.at else t.tx, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (c.time.isNotBlank()) Text(c.time, color = t.tx, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                Text(c.detail, color = t.sb, fontSize = 16.sp, maxLines = 2)
                if (c.note.isNotBlank()) Text(c.note, color = t.sb, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (c.compare.isNotBlank()) Text(c.compare, color = if (i == 0) t.at else t.tx, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(t.sb.copy(alpha = 0.15f)).padding(horizontal = 8.dp, vertical = 4.dp))
            }
        }
    }
}

/** 설정: 지도 화면 · 안내 음성 · 안전 알림 · 키 */
@Composable
fun SettingsPanel(st: NaviState, t: Palette, a: NaviActions) {
    @Suppress("UNUSED_VARIABLE") val rev = st.settingsRev
    // 기존 ELVIA 색 + 네이버식 묶음 카드·막대 + 카카오식 상자 버튼을 한 화면에: 왼쪽 분류, 오른쪽 내용
    var tab by remember { mutableStateOf(st.settingsTab) }; SideEffect { st.settingsTab = 0 }
    val tabs = listOf("음성", "단속카메라", "지도", "길 안내", "차량·계정")
    Box(Modifier.fillMaxSize().background(Color(0x66000000)).clickable { a.showSettings(false) }, contentAlignment = Alignment.Center) {
      Row(Modifier.width(if (LocalPortrait.current) 680.dp else 1040.dp).fillMaxHeight(if (LocalPortrait.current) 0.8f else 0.92f).card(t, RoundedCornerShape(24.dp), solid = true).clickable(enabled = false) {}) {
        Column(Modifier.width(if (LocalPortrait.current) 150.dp else 220.dp).fillMaxHeight().background(t.ch).padding(horizontal = 14.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("설정", color = t.tx, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 10.dp, bottom = 12.dp))
            tabs.forEachIndexed { i, name -> val on = i == tab
                Row(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(12.dp)).background(if (on) t.a.copy(alpha = 0.16f) else Color.Transparent).clickable { tab = i },
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(4.dp).height(26.dp).clip(RoundedCornerShape(2.dp)).background(if (on) t.a else Color.Transparent))
                    Spacer(Modifier.width(12.dp))
                    Text(name, color = if (on) t.at else t.tx, fontSize = 18.sp, fontWeight = if (on) FontWeight.ExtraBold else FontWeight.Medium)
                }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(12.dp)).border(1.5.dp, t.sb.copy(alpha = 0.4f), RoundedCornerShape(12.dp)).clickable { a.showSettings(false) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) { Ico(Ic.close, 20.dp, t.sb); Spacer(Modifier.width(6.dp)); Text("닫기", color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        }
        key(tab) { Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            @Composable fun H(s: String) = Text(s, color = t.at, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 6.dp))
            // 묶음 카드: 제목은 카드 밖 위에, 항목들은 한 카드 안에
            @Composable fun Group(title: String, body: @Composable ColumnScope.() -> Unit) {
                Text(title, color = t.sb, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(t.ch).border(1.dp, t.sb.copy(alpha = 0.18f), RoundedCornerShape(18.dp)).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp), content = body)
            }
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            @Composable fun Choice(label: String, key: String, opts: List<Pair<String, String>>, wrap: Boolean = false) {   // wrap: 옆으로 밀지 않고 여러 줄로 모두 보임
                val cur = a.settingValue(key)
                Text(label, color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                @Composable fun Line(c: @Composable () -> Unit) = if (wrap) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { c() }
                    else Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { c() }
                Line {
                    opts.forEach { (v, name) -> val on = v == cur
                        Text(name, color = if (on) t.p else t.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) t.a else t.ch).border(1.5.dp, if (on) t.a else t.sb.copy(alpha = 0.45f), RoundedCornerShape(50)).clickable { a.setting(key, v) }.padding(horizontal = 16.dp, vertical = 10.dp))
                    }
                }
            }
            // 큰 상자 버튼으로 고르기(3D/2D/정북 고정, 켜기/끄기 등): 고른 상자는 색으로 채우고, 나머지는 테두리만
            @Composable fun Seg(label: String, key: String, opts: List<Pair<String, String>>, sub: String = "") {
                val cur = a.settingValue(key)
                Text(label, color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (sub.isNotBlank()) Text(sub, color = t.sb, fontSize = 15.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    opts.forEach { (v, name) -> val on = v == cur
                        Box(Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(10.dp)).background(if (on) t.a else t.s)
                            .border(1.5.dp, if (on) t.a else t.sb.copy(alpha = 0.4f), RoundedCornerShape(10.dp)).clickable { a.setting(key, v) }, contentAlignment = Alignment.Center) {
                            Text(name, color = if (on) t.p else t.tx, fontSize = 18.sp, fontWeight = if (on) FontWeight.ExtraBold else FontWeight.Medium, maxLines = 1)
                        }
                    }
                }
            }
            val onOff = listOf("true" to "켜기", "false" to "끄기")
            // 막대(슬라이더): 끌면 숫자만 바뀌고, 손을 떼면 적용(소리 들려주기·지도 다시 그리기)
            @Composable fun Bar(label: String, key: String, min: Float, max: Float, left: String, right: String, show: (Float) -> String) {
                var v by remember(st.settingsRev) { mutableStateOf(a.settingValue(key).toFloatOrNull() ?: max) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(show(v), color = t.at, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(left, color = t.sb, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 44.dp))
                    androidx.compose.material3.Slider(value = v, onValueChange = { v = it }, valueRange = min..max,
                        onValueChangeFinished = { a.setting(key, "%.2f".format(java.util.Locale.US, v)) }, modifier = Modifier.weight(1f),
                        colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = t.a, inactiveTrackColor = t.sb.copy(alpha = 0.35f)))
                    Text(right, color = t.sb, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 44.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)   // 0.2.11: '빠르게'가 두 줄로 깨지던 것
                }
            }
            @Composable fun Toggle(label: String, key: String, sub: String = "") {
                val on = a.settingValue(key) == "true"
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { a.setting(key, (!on).toString()) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(label, color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold); if (sub.isNotBlank()) Text(sub, color = t.sb, fontSize = 15.sp) }
                    Box(Modifier.size(54.dp, 32.dp).clip(RoundedCornerShape(50)).background(if (on) t.a else t.sb.copy(alpha = 0.35f)).border(1.5.dp, if (on) t.a else t.sb.copy(alpha = 0.5f), RoundedCornerShape(50)), contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
                        Box(Modifier.padding(4.dp).size(24.dp).clip(CircleShape).background(Color.White))
                    }
                }
            }
            val pct: (Float) -> String = { "${(it * 100).roundToInt()}%" }
            when (tab) {
              0 -> {
                Group("안내 음성") {
                    val kind = a.settingValue("voiceKind")
                    Choice("목소리 종류", "voiceKind", listOf("studio" to "내비 안내 목소리", "google" to "구글 목소리", "elvia" to "엘비아 목소리"))
                    if (kind == "studio") {
                        Text("내비에 들어 있는 목소리예요. 음성 엔진이나 인터넷이 없어도 나와요. 질문에 대한 대답처럼 미리 만들 수 없는 말은 기기 음성이 읽어요.", color = t.sb, fontSize = 15.sp)
                        Choice("안내하는 사람", "studioWho", a.settingValue("studioList").split(",").mapNotNull { k -> STUDIO_NAMES[k]?.let { k to it } })
                        Toggle("도로·장소 이름도 듣기", "studioNames", "켜면 이름이 든 안내는 기기 음성이 이름까지 읽어서 중간에 목소리가 바뀌어요. 끄면 이름은 화면으로만 보여 줘요")
                    } else {
                    val own = st.elviaVoice == "ready" && a.settingValue("elviaVoice") == "true"
                    Text(if (a.settingValue("elviaVoice") != "true") "기기에 깔린 구글 음성이에요. 구글 음성이 없으면 기기의 기본 음성으로 안내해요" else when (st.elviaVoice) {
                        "ready" -> "비서와 같은 목소리예요. 느낌마다 다른 사람 목소리이고 인터넷 없이 말해요"
                        "wait" -> "비서가 목소리를 준비하고 있어요. 끝나면 저절로 바뀌어요"
                        "slow" -> "이 기기에서는 말이 늦어져서 기기 음성으로 안내해요"
                        "failed" -> "비서가 목소리를 준비하지 못했어요. 지금은 기기 음성으로 안내해요"
                        else -> "ELVIA 비서를 최신 버전으로 설치하면 쓸 수 있어요. 지금은 기기 음성으로 안내해요" }, color = t.sb, fontSize = 15.sp)
                    if (!own) { if (st.voices.size > 2) Choice("안내 음성 선택", "voiceName", st.voices)
                    else Text("안내 음성 선택: 기기에 한국어 목소리가 하나뿐이에요. 안드로이드 설정 › 텍스트 음성 변환에서 목소리를 더 받을 수 있어요.", color = t.sb, fontSize = 15.sp)
                    if (st.onlineVoice) Toggle("더 자연스러운 온라인 음성", "onlineVoice", "기계음이 덜해요. 켜면 도로·목적지 이름이 든 안내 글을 음성 엔진(구글 등) 서버로 보내 음성으로 바꿔요. 늦거나 끊기면 바로 기기 음성으로 말해요")
                    else Text("온라인 음성: 지금 음성 엔진에는 없어요. ‘Google 음성 인식 및 합성’을 기본 엔진으로 고르면 쓸 수 있어요.", color = t.sb, fontSize = 15.sp)
                    }
                    Seg("안내 말투", "talkStyle", listOf("friendly" to "편하게", "plain" to "예전처럼"), "거리와 방향은 같고 말투만 달라요")
                    Choice("목소리 느낌", "voiceFeel", if (own) elvia.navi.ai.VoiceMood.elviaChoices else elvia.navi.ai.VoiceMood.choices)
                    Text("누르면 바로 들려줘요. 곧 회전할 때와 속도를 줄여야 할 때는 어떤 느낌이든 느려지지 않아요.", color = t.sb, fontSize = 15.sp)
                    }
                    Bar("말 빠르기", "speechRate", 0.7f, 1.5f, "느리게", "빠르게") { "%.1f배".format(it) }
                    Bar("안내 음성 크기", "guideVolume", 0.1f, 1f, "작게", "크게", pct)
                    Bar("경고음 크기", "warnVolume", 0.1f, 1f, "작게", "크게", pct)
                }
                Group("소리") {
                    Toggle("안내할 때 음악 줄이기", "guideDuck", "안내가 끝나면 원래 소리로 돌아와요. 끄면 음악 소리를 그대로 둬요")
                    Seg("소리 종류", "soundSet", listOf("soft" to "부드러운 소리", "classic" to "예전 소리"), "누르면 카메라 알림음을 들려줘요")
                    Choice("마이크 시작음", "micSound", listOf("mic_a" to "맑은 두 음", "mic_b" to "따뜻한 화음", "mic_c" to "물방울", "mic_open" to "예전"))
                    Toggle("효과음", "effects", "끄면 모든 알림 소리가 나지 않아요. 말은 그대로 나와요")
                    Toggle("말 대신 알림음", "chimeOnly", "카메라는 말하지 않고 알림음만")
                }
                Group("상황별 알림") {
                    Text("말로 들을지, 소리로 들을지 골라요. ‘말만’이어도 안내 음성이 꺼져 있으면 소리로 대신 알려요.", color = t.sb, fontSize = 15.sp)
                    elvia.navi.ai.Cue.entries.forEach { c -> Choice(c.label, "cue_${c.key}", c.options.map { it to elvia.navi.ai.SoundPlan.name(it) }) }
                }
                Group("‘코코’") {
                    Toggle("‘코코’로 부르기", "naviWake", "켜면 내비 화면에서 ‘코코’로 불러 목적지를 말할 수 있어요. ELVIA 비서가 켜져 있어야 하고, 비서가 대신 듣고 내비를 깨워요. 지금: ${a.settingValue("cocoStatus")}")
                    Toggle("비서 없이 ‘코코’ 듣기", "cocoSelf", "비서가 꺼져 있을 때 내비가 직접 들어요. 몇 초마다 마이크를 껐다 켜는 소리가 날 수 있어 평소엔 꺼 둬요")
                }
              }
              1 -> {
                Group("과속 단속") {
                    Seg("과속 단속 음성 안내", "camSpeedVoice", onOff)
                    Text("카메라 제한속도별 첫 안내 거리 (목적지 없이 달릴 때도 안내)", color = t.sb, fontSize = 15.sp)
                    Seg("80km/h 이상", "camHigh", kr.elvia.navi.Settings.CAM_HIGH)
                    Seg("50km/h 이상 ~ 80km/h 미만", "camMid", kr.elvia.navi.Settings.CAM_MID)
                    Seg("50km/h 미만", "camLow", kr.elvia.navi.Settings.CAM_LOW)
                }
                Group("과속 경고음") {
                    Toggle("과속 경고음", "speedBeep", "제한속도를 넘으면 반복, 많이 넘을수록 자주")
                    Toggle("차선 안내", "laneGuide", "회전 앞 차선 정보가 있는 도로에서 갈 차선 표시 (OSM 정보, 일부 도로만)")
                    Toggle("차로를 말로도 안내", "laneVoice", "“2차로로 주행하세요”처럼 회전 500~300m 앞에서 말해요. 차선 정보가 있는 도로만")
                    Choice("경고음 발생 기준", "speedOver", kr.elvia.navi.Settings.SPEED_OVER)
                    Text("어린이보호구역은 기준과 상관없이 제한속도를 넘는 즉시 경고음이 울려요.", color = t.r, fontSize = 15.sp)
                }
                Group("주의 안내 (공공 데이터·지도 정보)") {
                    Toggle("어린이 보호구역", "zoneChild", "들어가면 알리고 30을 표시. 경고음은 실제 제한속도를 아는 도로에서만")
                    Toggle("노인·장애인 보호구역", "zoneSenior")
                    Toggle("과속방지턱", "warnBump", "지도에 등록된 방지턱만 알려요. 실제로는 더 많으니 없다고 안심하지 마세요")
                    Toggle("급커브", "warnCurve", "안내 중인 길의 모양을 보고, 그 커브를 돌기에 빠를 때만 알려요")
                    Toggle("철길 건널목", "warnRail")
                    Toggle("결빙 주의 구간", "warnIce", "상습 결빙 구간이라도 그곳이 3도 이하이고 눈·비로 젖어 얼 수 있을 때만 알려요. 날씨를 모르면 화면에만 보여요")
                    Toggle("지하차도 침수 주의", "warnFlood", "그 지역에 비가 아주 많이 올 때만 지하차도 앞에서 알려요 (한 시간 15mm 이상 등). 실제로 물이 찼는지는 알 수 없어요")
                    Toggle("사고 다발 구간", "warnAcc", "보행자·자전거 사고가 잦았던 곳이에요 (최근 3년 자료)")
                    Toggle("고속도로 휴게소 안내", "restServices", "시속 60km 넘게 달릴 때 2km 앞에서 알림")
                    Toggle("졸음쉼터 안내", "restShelter")
                    Toggle("운전 휴식 알림", "restAlarm", "두 시간 넘게 쉬지 않고 달리면 쉬어 가라고 알려요")
                    Text("방지턱·건널목·휴게소·쉼터: OpenStreetMap, 보호구역·결빙·사고 다발: 공공데이터포털.", color = t.sb, fontSize = 15.sp)
                }
                Group("안내할 단속 종류") {
                    Toggle("신호위반 단속", "camSignal")
                    Toggle("버스전용차로·갓길 등 통행위반 단속", "camLane")
                    Toggle("주정차 단속 구간", "camParking", "주행 중엔 대개 필요 없어 기본은 꺼져 있어요")
                    Toggle("어린이 보호구역", "camSchool")
                }
              }
              2 -> {
                Group("지도 보기") {
                    Seg("지도 뷰", "viewMode", listOf("3d" to "3D", "2d" to "2D", "north" to "정북 고정"))
                    Seg("3D 건물 보기", "buildings3d", onOff)
                    Seg("가게 이름 표시", "storeLevel", elvia.navi.ai.StoreLabels.LEVELS, "빨리 달릴 때는 길이 가려지지 않게 유명한 가게만 남겨요")
                    Seg("야간 모드", "dayNight", listOf("auto" to "자동", "night" to "항상 켜기", "day" to "끄기"))
                    Seg("지도 확대 비율", "zoomLevel", listOf("near" to "가깝게", "mid" to "중간", "far" to "멀리"))
                    Bar("지도 글자 크기", "textScale", 0.8f, 1.6f, "A", "A") { "${(it * 100).roundToInt()}%" }
                }
                Group("색과 표시") {
                    Choice("지도 테마", "theme", kr.elvia.navi.Settings.THEMES)
                    Choice("경로 색", "routeColor", kr.elvia.navi.Settings.ROUTE_COLORS)
                    Seg("화면 글자와 버튼 크기", "uiScale", listOf("1.0" to "보통", "1.15" to "크게", "1.25" to "아주 크게"), "지도 위 글자·버튼·창을 함께 키워요. 가로로 긴 화면에서는 ‘크게’까지만 커져요")
                    Toggle("차량 속도 함께 쓰기", "carSpeed", st.carSpeed)
                    Toggle("상단바 숨기기", "hideBar", "전체화면에서 시계·배터리 줄을 감춰요. 위에서 쓸어내리면 잠깐 보여요")
                    Seg("화면 아래 여백", "dockGap", listOf("auto" to "없음", "0.08" to "조금", "0.1" to "보통", "0.13" to "많이"), "전체화면에서 아래 막대가 마이크나 버튼을 가리면 늘려 주세요. 분할 화면에는 적용하지 않아요")
                    Bar("창 투명도", "panelAlpha", 0.4f, 1f, "비침", "불투명", pct)
                    Toggle("경로선에 교통정보 색상 표시", "showTraffic", "서행 주황 · 정체 빨강 (네이버 지도 키가 있을 때)")
                    Toggle("속도에 맞춰 지도 배율 조절", "autoZoom", "빠르면 넓게, 회전 앞에서는 가깝게")
                    Toggle("도로 제한속도 표시", "showLimit", "속도 아래 제한속도 표지")
                }
              }
              3 -> {
                Group("안내 항목") {
                    Seg("안내 항목", "guideItems", listOf("cam" to "단속 정보만", "basic" to "기본 안내"), "단속 정보만: 회전 안내는 화면에만 보이고 말은 단속·도착만")
                }
                Group("교통·주행") {
                    Toggle("다른 앱 위에 작은 안내창", "floatTurn", if (a.settingValue("floatOk") == "true") "안내 중에 음악 같은 다른 앱을 보면 회전 방향과 거리를 작은 창으로 보여 줘요. 끌어서 옮길 수 있어요" else "쓰려면 기기 설정에서 ‘다른 앱 위에 표시’를 허용해야 해요. 켜면 그 화면을 열어요")
                    Toggle("출발 전에 경로 먼저 보기", "routePreview", "다른 경로와 비교하고, 10초 뒤 자동으로 출발해요")
                    Toggle("도착 전에 목적지 주변 주차장 보기", "parkSuggest", "1.5km쯤 남았을 때 가까운 주차장을 보여 주고, 고르면 그리로 안내해요")
                    Toggle("목적지와 가는 길 날씨", "routeSky", "도착할 무렵의 날씨와, 눈·많은 비·안개·강풍 구간을 알려요. 위치는 약 10km 단위로 뭉뚱그려 물어봐요")
                    Toggle("목적지 도착하면 안내 자동 종료", "autoEnd", "목적지에 도착하고 5초 뒤 안내를 끝냄")
                }
                Group("실시간 교통 (네이버 지도 키)") {
                    if (!st.hasKeys) Text("네이버 지도 키를 넣으면 쓸 수 있어요. 지금은 키가 없어요", color = t.sb, fontSize = 15.sp)
                    Toggle("앞쪽 정체 미리 안내", "jamGuide", "“3킬로미터 앞 정체 구간이 있습니다”처럼 빠른 길은 3km, 시내는 1km 앞에서 말해요")
                    Seg("더 빠른 길이 생기면", "fasterMode", listOf("ask" to "비교해서 묻기", "auto" to "바로 바꾸기", "off" to "쓰지 않음"), "5분마다 확인해 3분 넘게 빠를 때만. 묻기: 20초 안에 고르지 않으면 지금 길 그대로 가요")
                }
                Group("갈림길과 요금소") {
                    Toggle("고속도로에서 앞으로 나올 곳", "roadStops", "나들목·분기점·휴게소·요금소를 가까운 순서로 보여 줘요")
                    Toggle("복잡한 갈림길 큰 그림", "junctionView", "나란히 갈라지는 길이나 회전교차로 앞에서 실제 도로 모양을 크게 보여 줘요")
                    Toggle("요금소 안내", "tollGuide")
                }
                Group("하이패스와 내 차 통행료") {
                    Seg("하이패스 단말기", "hipass", listOf("any" to "정하지 않음", "yes" to "있음", "no" to "없음"), "있음: 하이패스 차로로 안내. 없음: 일반 차로로 안내하고 하이패스 전용 요금소를 피해요")
                    Choice("내 차 종류 (통행료 차종)", "carType", elvia.navi.guidance.TollCar.kinds, wrap = true)
                    Text(if (!st.hasKeys) "경로마다 차종에 맞는 통행료를 보려면 네이버 지도 키가 필요해요. 지금은 키가 없어요" else "고른 차종에 맞는 통행료를 경로 카드에 보여 줘요. 등록하지 않으면 1종 요금이에요", color = t.sb, fontSize = 15.sp)
                    Toggle("전기차·수소차", "carEco", "하이패스 단말기가 ‘있음’이면 전기·수소차 할인을 어림해 보여 줘요. 실제 할인은 단말기에 할인 코드를 등록해야 받아요")
                }
                Group("이전에 간 길") {
                    Toggle("지나간 길 기억", "keepTrips", "도착할 때까지 달린 길을 이 기기에만 저장해, 같은 곳에 갈 때 ‘이전에 간 길’을 고를 수 있어요. 최근 40번까지")
                    val n = a.settingValue("tripCount").toIntOrNull() ?: 0
                    Row(verticalAlignment = Alignment.CenterVertically) { Text("저장된 길 ${n}개", color = t.sb, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        if (n > 0) Text("모두 지우기", color = t.at, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(12.dp)).border(1.5.dp, t.a, RoundedCornerShape(12.dp)).clickable { a.setting("tripClear", "1") }.padding(horizontal = 18.dp, vertical = 12.dp)) }
                }
              }
              else -> {
                Group("계정") {
                    Text("네이버 지도 키", color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    val (head, mood) = st.keyHead
                    Text((if (mood > 0) "✓ " else if (mood < 0) "! " else "") + head, color = if (mood < 0) t.r else if (mood > 0) t.at else t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    st.keyLines.forEach { Text("· $it", color = t.sb, fontSize = 15.sp) }
                    if (st.hasKeys && !st.searchKeys) Text("· 장소 이름 검색: 키 없음(선택). 기기 기본 검색으로 찾아요", color = t.sb, fontSize = 15.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        @Composable fun B(s: String, go: () -> Unit) = Text(s, color = t.at, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(12.dp)).border(1.5.dp, t.a, RoundedCornerShape(12.dp)).clickable(onClick = go).padding(horizontal = 18.dp, vertical = 12.dp))
                        B(if (st.hasKeys) "키 바꾸기" else "키 넣기") { a.showSettings(false); a.showKeys(true) }
                        if ((st.hasKeys || st.searchKeys) && !st.keyBusy) B("작동 확인") { a.setting("keyCheck", "1") }
                    }
                }
                Group("도로 상황 키 (선택)") {
                    Text("국가교통정보센터(its.go.kr)에서 무료로 받은 인증키를 넣으면 앞쪽 사고·공사를 알리고 도로 CCTV를 볼 수 있어요. 키는 이 기기에만 암호화해 저장해요.", color = t.sb, fontSize = 15.sp)
                    var k by remember { mutableStateOf("") }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        androidx.compose.foundation.text.BasicTextField(k, { k = it }, Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(t.s).border(1.dp, t.sb.copy(alpha = 0.4f), RoundedCornerShape(12.dp)).padding(14.dp), singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(color = t.tx, fontSize = 17.sp), visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            decorationBox = { inner -> Box { if (k.isEmpty()) Text(if (st.hasIts) "키 저장됨" else "인증키", color = t.sb, fontSize = 17.sp); inner() } })
                        Text("저장", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (k.isBlank()) t.sb.copy(alpha = 0.4f) else t.at).clickable(enabled = k.isNotBlank()) { a.setting("itsKey", k.trim()); k = "" }.padding(horizontal = 22.dp, vertical = 13.dp))
                    }
                    if (st.itsState.isNotBlank()) Text(st.itsState, color = if (st.itsState.startsWith("!")) t.r else t.at, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    if (st.hasIts) { Toggle("앞쪽 사고·공사 안내", "itsGuide", "인증키로 받은 정보를 5분마다 새로 확인해요. CCTV는 고속도로 목록의 버튼이나 “CCTV 보여 줘”로 열어요")
                        Text("키 지우기", color = t.at, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { a.setting("itsKey", "") }.padding(vertical = 6.dp)) }
                }
                Group("주행 기록") {
                    Toggle("주행 기록 남기기", "driveLog", "달린 시각·거리·속도와 안내로 도착한 곳을 이 기기에만 저장해요. 자주 가는 곳을 검색 창에 먼저 보여 줄 때도 써요")
                    if (st.driveSum.isNotBlank()) Text(st.driveSum, color = t.at, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    st.drives.forEach { d -> Column { Text(d.title, color = t.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(d.sub, color = t.sb, fontSize = 15.sp) } }
                    if (st.drives.isEmpty()) Text("아직 기록이 없어요. 500m 넘게 달리면 남아요", color = t.sb, fontSize = 15.sp)
                    else Text("모두 지우기", color = t.at, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { a.setting("driveClear", "1") }.padding(vertical = 6.dp))
                }
                Group("내 차량") {
                    Choice("내 차 아이콘", "carIcon", kr.elvia.navi.Settings.CAR_ICONS)
                    Bar("차 아이콘 크기", "carIconSize", 0.6f, 1.6f, "작게", "크게", pct)
                }
                Group("데이터 출처·오픈소스") {
                    Text("지도·도로·휴게소 데이터: © OpenStreetMap contributors (ODbL 1.0, openstreetmap.org/copyright)", color = t.sb, fontSize = 15.sp)
                    Text("실시간 경로·교통·장소 검색: NAVER Cloud Platform 지도 API (네이버 키를 넣었을 때)", color = t.sb, fontSize = 15.sp)
                    Text("단속카메라·보호구역: 경찰청 표준데이터·공공데이터포털 / 결빙 구간: 행정안전부 · 지하차도: OpenStreetMap·충청남도·대전광역시 · 날씨: Open-Meteo.com · 사고·공사·CCTV: 국가교통정보센터(키를 넣었을 때) · 사고 다발: 한국도로교통공단(공공데이터포털) / 상가 정보: 소상공인시장진흥공단", color = t.sb, fontSize = 15.sp)
                    if (st.dataInfo.isNotBlank()) Text(st.dataInfo, color = t.tx, fontSize = 15.sp)
                    Text("데이터 업데이트 확인", color = t.at, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { a.setting("dataCheck", "1") }.padding(vertical = 6.dp))
                    Text("지도 표시: MapLibre Native (BSD-2-Clause). 경로 이탈·안내 시점은 MapLibre Navigation(MIT), Organic Maps(Apache-2.0), Ferrostar(BSD-3-Clause)의 공개된 방식을 참고해 직접 구현했어요(코드 복사 없음).", color = t.sb, fontSize = 15.sp)
                    if (st.deviceInfo.isNotBlank()) Text(st.deviceInfo, color = t.sb, fontSize = 15.sp)
                }
                Text("설정 초기화", color = t.at, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(1.5.dp, t.a, RoundedCornerShape(10.dp)).clickable { a.setting("reset", "1") }.padding(vertical = 14.dp))
                Text("화면·음성·알림 설정만 처음 상태로 돌아가요. 네이버 키, 즐겨찾기, 최근 목적지는 그대로예요.", color = t.sb, fontSize = 15.sp)
              }
            }
        } }
      }
    }
}
