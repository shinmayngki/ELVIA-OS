package kr.elvia.navi

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import elvia.navi.camera.Camera
import elvia.navi.camera.CameraAlertEngine
import elvia.navi.camera.Fix
import elvia.navi.guidance.GuidanceEngine
import elvia.navi.guidance.LatLon
import elvia.navi.guidance.Route
import elvia.navi.guidance.RouteJson
import kr.elvia.navi.data.Cameras
import kr.elvia.navi.map.NaviMap
import kr.elvia.navi.sim.Simulator
import kr.elvia.navi.ui.NaviActions
import kr.elvia.navi.ui.NaviScreen
import kr.elvia.navi.ui.NaviState
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.MapView
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

/**
 * ELVIA 내비게이션.
 * 가상 주행 테스트: adb shell am start -n kr.elvia.navi/.MainActivity --es sim city_cityhall_to_gangnam --es theme default --ez night false
 */
class MainActivity : ComponentActivity(), NaviActions {
    private val st = NaviState()
    private lateinit var mapView: MapView
    private lateinit var navi: NaviMap
    private var tts: TextToSpeech? = null
    private lateinit var fx: SoundFx
    private var tileServer: kr.elvia.navi.data.LocalTileServer? = null
    private var rerouter: Rerouter? = null
    private val supervisor = elvia.navi.ai.Supervisor()
    private var dest: LatLon? = null
    private var detourAt = 0.0
    private var detourDone = false
    private var lastOtherCheck = 0L
    private var lastOther = false
    private var lastSpeedWarn = 0L
    private val ui = Handler(Looper.getMainLooper())
    private var route: Route? = null
    private var guidance: GuidanceEngine? = null
    private var camEngine: CameraAlertEngine? = null
    private var sim: Simulator? = null
    private var activeCam: Camera? = null
    private var activeCamDist = Double.MAX_VALUE
    private var themeName = "default"
    private var lastRouteDraw = 0L
    private var lastLog = 0L

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        MapLibre.getInstance(this)
        org.maplibre.android.log.Logger.setVerbosity(if (intent.getBooleanExtra("verbose", false)) org.maplibre.android.log.Logger.VERBOSE else org.maplibre.android.log.Logger.WARN)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars()); systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        themeName = intent.getStringExtra("theme") ?: "default"
        st.night = if (intent.hasExtra("night")) intent.getBooleanExtra("night", false) else Calendar.getInstance().get(Calendar.HOUR_OF_DAY).let { it < 7 || it >= 19 }
        st.mode3d = intent.getStringExtra("mode") == "3d"
        // 지도 데이터 위치: 앱 내부 폴더 우선, 없으면 외부 앱 폴더
        val dataDir = listOfNotNull(filesDir, getExternalFilesDir(null)).firstOrNull { java.io.File(it, "korea.pmtiles").exists() } ?: filesDir
        Log.i("ELVIA", "start theme=$themeName night=${st.night} data=$dataDir files=${dataDir.list()?.joinToString()}")

        mapView = MapView(this); mapView.onCreate(b)
        tileServer = if (intent.getStringExtra("tiles") == "file") null else kr.elvia.navi.data.LocalTileServer(dataDir).start()
        navi = NaviMap(this, mapView, dataDir, tileServer)
        setContent { NaviScreen(st, mapView, this) }
        fx = SoundFx(this)
        tts = TextToSpeech(this) { ok -> if (ok == TextToSpeech.SUCCESS) {
            tts?.language = Locale.KOREAN
            tts?.setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
        } }

        Thread {
            val cams = Cameras.load(java.io.File(dataDir, "kr-cameras.geojson"))
            // 기기 안 경로 계산용 도로망 (전국 파일 우선, 없으면 수도권 파일)
            listOf("kr-roads.elvg", "capital.elvg").map { java.io.File(dataDir, it) }.firstOrNull { it.exists() }?.let { gf ->
                runCatching { val t = System.currentTimeMillis(); rerouter = Rerouter(elvia.navi.routing.Router(elvia.navi.routing.RoadGraph(gf)))
                    Log.i("ELVIA", "road graph ${gf.name} loaded in ${System.currentTimeMillis() - t} ms") }.onFailure { Log.e("ELVIA", "graph load failed: $it") }
            } ?: Log.w("ELVIA", "no road graph — reroute disabled")
            val simName = intent.getStringExtra("sim")
            val r = simName?.let { runCatching { RouteJson.parse(assets.open("routes/$it.json").bufferedReader().readText()) }.getOrNull() }
            ui.post {
                camEngine = CameraAlertEngine(cams)
                applyMode()
                navi.load(styleKey()) {
                    if (r != null) startGuidance(r, intent.getFloatExtra("speedup", 4f).toDouble())
                }
            }
        }.start()
    }

    private fun styleKey() = "$themeName-${if (st.night) "night" else "day"}${if (st.mode3d) "" else "-2d"}"
    private fun applyMode() { navi.tilt = if (st.mode3d) 55.0 else 0.0; navi.zoom = if (st.mode3d) 16.8 else 16.4 }

    private fun startGuidance(r: Route, speedup: Double) {
        dest = r.coords.last(); detourAt = intent.getFloatExtra("detour", 0f).toDouble()
        route = r; guidance = GuidanceEngine(r); sim = Simulator(r, speedup, intent.getFloatExtra("over", 0.93f).toDouble()); st.guiding = true
        Log.i("ELVIA", "guidance start: ${r.length.roundToInt()} m, ${r.instructions.size} instructions")
        navi.setRoute(emptyList(), r.coords)
        ui.post(object : Runnable {
            var last = System.nanoTime()
            override fun run() {
                val now = System.nanoTime(); val dt = (now - last) / 1e9; last = now
                val s = sim ?: return
                tick(s.step(dt.coerceAtMost(0.25)))
                if (!st.arrived) ui.postDelayed(this, 66) else Log.i("ELVIA", "ARRIVED")
            }
        })
    }

    private fun tick(f: Simulator.SimFix) {
        val r = route ?: return; val g = guidance ?: return
        val (gs, anns) = g.update(f.pos, f.speedKmh)
        anns.forEach { a ->
            if (a.stageM == 0 && a.instruction.sign != 4) { fx.play("turn_soon"); ui.postDelayed({ speak(a.text) }, 450) } else speak(a.text)
        }
        camEngine?.onFix(Fix(f.pos.lat, f.pos.lon, f.speedKmh, f.headingDeg, f.timeMs))?.forEach { a ->
            val first = activeCam?.id != a.camera.id
            fx.play(if (first && a.camera.schoolZone) "school_zone" else "cam_approach")      // 띵동 → 음성
            ui.postDelayed({ speak(a.speech) }, if (first && a.camera.schoolZone) 1000 else 700)
            activeCam = a.camera; activeCamDist = a.actualMeters.toDouble()
        }
        activeCam?.let { c ->
            val d = Route.dist(f.pos, LatLon(c.lat, c.lon))
            if (d > activeCamDist + 20 || d < 8) { activeCam = null; activeCamDist = Double.MAX_VALUE } else activeCamDist = minOf(activeCamDist, d)
        }
        // 화면 값
        st.speed = f.speedKmh.roundToInt(); st.limit = gs.speedLimit
        gs.next?.let { n ->
            st.sign = n.sign
            val (dt, du) = fmt(gs.distanceToNextM.toDouble()); st.distText = dt; st.distUnit = du
            st.street = n.street.ifBlank { n.action }
            val prevStart = r.instructions.lastOrNull { it.fromIdx < n.fromIdx && it.sign != 0 }?.let { r.cum[it.fromIdx] } ?: 0.0
            val seg = (r.cum[n.fromIdx.coerceIn(0, r.coords.size - 1)] - prevStart).coerceAtLeast(1.0)
            st.progress = (1 - gs.distanceToNextM / seg).toFloat()
            val nextAfter = r.instructions.firstOrNull { it.fromIdx > n.fromIdx && it.sign != 0 }
            if (nextAfter != null && nextAfter.sign != 4) {
                st.thenSign = nextAfter.sign
                st.thenDist = fmt(r.cum[nextAfter.fromIdx.coerceIn(0, r.coords.size - 1)] - r.cum[n.fromIdx.coerceIn(0, r.coords.size - 1)]).let { "${it.first} ${it.second}" }
                st.thenStreet = nextAfter.street.ifBlank { nextAfter.action }
            } else st.thenSign = null
        }
        val mins = (gs.remainingS / 60.0).roundToInt()
        val cal = Calendar.getInstance().apply { add(Calendar.SECOND, gs.remainingS) }
        val h = cal.get(Calendar.HOUR_OF_DAY)
        st.eta = "${if (h < 12) "오전" else "오후"} ${if (h % 12 == 0) 12 else h % 12}:${"%02d".format(cal.get(Calendar.MINUTE))}"
        st.remain = "${if (mins >= 60) "${mins / 60}시간 ${mins % 60}분" else "${mins}분"} · ${"%.1f".format(gs.remainingM / 1000.0)} km"
        st.cameraChip = activeCam?.let { "${if (it.limitKmh > 0) "단속" else "신호"} ${fmt(activeCamDist).let { p -> p.first + " " + p.second }}" }
        st.cameraAlert = activeCam != null
        if (gs.arrived && !st.arrived) fx.play("arrive")
        st.arrived = gs.arrived
        // 과속 경고음: 제한속도를 넘으면 반복, 많이 넘을수록 자주·높게
        val lim = activeCam?.limitKmh?.takeIf { it > 0 } ?: gs.speedLimit
        if (lim != null && f.speedKmh > lim + 1) {
            val over = (f.speedKmh - lim) / lim
            val gap = (1800 - over * 6000).toLong().coerceIn(500, 1800)
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastSpeedWarn > gap) { lastSpeedWarn = nowMs; fx.play(if (over > 0.2) "speed_warn_hi" else "speed_warn") }
        }
        checkOffRoute(f, gs)
        navi.follow(if (gs.offRouteM > 25) f.pos else gs.snapped, f.headingDeg)
        val t = System.currentTimeMillis()
        if (t - lastRouteDraw > 400) {
            lastRouteDraw = t
            val i = idxOf(r, gs.progressM)
            navi.setRoute(r.coords.subList(0, i + 1) + gs.snapped, listOf(gs.snapped) + r.coords.subList(i + 1, r.coords.size))
        }
        if (t - lastLog > 2000) { lastLog = t
            Log.i("ELVIA", "STATE s=${gs.progressM.roundToInt()} v=${st.speed} next=${st.sign}/${st.distText}${st.distUnit} ${st.street} cam=${st.cameraChip} eta=${st.eta} ${st.remain}") }
    }

    private fun idxOf(r: Route, d: Double): Int {
        var lo = 0; var hi = r.cum.size - 1
        while (lo < hi) { val m = (lo + hi + 1) / 2; if (r.cum[m] <= d) lo = m else hi = m - 1 }
        return lo.coerceIn(0, r.coords.size - 2)
    }

    /** 경로 이탈 판단 → 재탐색 (Supervisor 규칙: 다른 도로 1초, 25m 2초, 터널 대기) */
    private fun checkOffRoute(f: Simulator.SimFix, gs: elvia.navi.guidance.GuidanceState) {
        val r = route ?: return; val rr = rerouter ?: return
        // 가상 주행 테스트: 정해진 지점에서 일부러 다른 길로 빠짐
        if (detourAt > 0 && !detourDone && gs.progressM >= detourAt) {
            detourDone = true
            rr.detour(f.pos, f.headingDeg, r, idxOf(r, gs.progressM))?.let { d -> sim?.follow(d); Log.i("ELVIA", "DETOUR start at ${gs.progressM.roundToInt()} m, ${d.length.roundToInt()} m off-route path") }
                ?: Log.w("ELVIA", "DETOUR not possible here")
        }
        val now = System.currentTimeMillis()
        if (gs.offRouteM > 8 && now - lastOtherCheck > 250) { lastOtherCheck = now; lastOther = rr.onOtherRoad(f.pos, f.headingDeg, r, idxOf(r, gs.progressM)) }
        else if (gs.offRouteM <= 8) lastOther = false
        val ds = supervisor.on(elvia.navi.ai.NaviEvent.Tick(now, f.speedKmh, gs.offRouteM, st.guiding, onOtherRoad = lastOther))
        if (ds.any { it is elvia.navi.ai.Decision.DoReroute } && !st.rerouting) {
            st.rerouting = true; val pos = f.pos; val hd = f.headingDeg; val d = dest ?: return
            Log.i("ELVIA", "REROUTE trigger off=${gs.offRouteM.roundToInt()} m otherRoad=$lastOther")
            fx.play("reroute")
            Thread {
                val t = System.currentTimeMillis(); val nr = runCatching { rr.reroute(pos, hd, d) }.getOrNull()
                val ms = System.currentTimeMillis() - t
                ui.post {
                    st.rerouting = false
                    if (nr == null) { Log.w("ELVIA", "REROUTE failed ($ms ms)"); speak("새 경로를 찾지 못했어요. 잠시 후 다시 찾을게요."); return@post }
                    Log.i("ELVIA", "REROUTE done in $ms ms: ${nr.length.roundToInt()} m, ${nr.instructions.size} instructions")
                    route = nr; guidance = GuidanceEngine(nr); sim?.follow(nr)
                    navi.setRoute(emptyList(), nr.coords)
                    speak("경로를 다시 찾았습니다.")
                }
            }.start()
        }
    }

    private fun fmt(d: Double): Pair<String, String> =
        if (d >= 1000) "%.1f".format(d / 1000) to "km" else ((d / 10).roundToInt() * 10).toString() to "m"

    private fun speak(text: String) {
        Log.i("ELVIA", "SPEAK $text"); st.lastSpeech = text
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, text.hashCode().toString())
    }

    // 버튼
    override fun zoomIn() { navi.zoom = (navi.zoom + 0.5).coerceAtMost(19.0) }
    override fun zoomOut() { navi.zoom = (navi.zoom - 0.5).coerceAtLeast(10.0) }
    override fun north() {}
    override fun toggle3d() { st.mode3d = !st.mode3d; applyMode(); navi.load(styleKey()) { route?.let { navi.setRoute(emptyList(), it.coords) } } }
    override fun endGuidance() { st.guiding = false; sim = null; tts?.stop() }
    override fun mic() { fx.play("mic_open") }

    override fun onStart() { super.onStart(); mapView.onStart() }
    override fun onResume() { super.onResume(); mapView.onResume() }
    override fun onPause() { mapView.onPause(); super.onPause() }
    override fun onStop() { mapView.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); mapView.onLowMemory() }
    override fun onDestroy() { tts?.shutdown(); fx.release(); tileServer?.stop(); mapView.onDestroy(); super.onDestroy() }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); mapView.onSaveInstanceState(o) }
}
