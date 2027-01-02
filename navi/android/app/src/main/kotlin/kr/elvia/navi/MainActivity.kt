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
/** ELVIA 비서가 목적지를 넘길 때 쓰는 동작 이름. extras: query(검색어), name·lat·lon(좌표를 이미 알 때). */
const val VOICE_DEST = "kr.elvia.navi.action.VOICE_DEST"

/** 0.2.17 경로를 보여 준 뒤 자동으로 출발하기까지(초) */
private const val PREVIEW_S = 10; private const val OFFER_S = 20; private const val PARK_TITLE = "목적지 주변 주차장"
private val NAVER_NAMES = mapOf("traoptimal" to "실시간 추천", "trafast" to "빠른 길", "tracomfort" to "편한 길", "traavoidtoll" to "무료 우선", "traavoidcaronly" to "자동차전용 회피")

private const val GOOGLE_TTS = "com.google.android.tts"

class MainActivity : ComponentActivity(), NaviActions {
    private val st = NaviState()
    private lateinit var mapView: MapView
    private lateinit var navi: NaviMap
    private var tts: TextToSpeech? = null; private var guideVoice: GuideVoice? = null
    /** 0.2.44 앱에 든 안내 목소리 */
    private val studio by lazy { StudioPlayer(this, prefs, fx) { choiceSpoken(it) } }
    private fun studioPlan(raw: String) = if (!prefs.studio) null else elvia.navi.ai.StudioVoice.plan(raw)?.takeIf { !it.named || !prefs.studioNames }
    private lateinit var fx: SoundFx
    private var tileServer: kr.elvia.navi.data.LocalTileServer? = null
    @Volatile private var rerouter: Rerouter? = null
    /** 0.2.45 방지턱·건널목(지도 데이터)과 급커브(경로 모양). hazards: 지금 경로 위 목록 */
    @Volatile private var hazardIndex: elvia.navi.guidance.HazardIndex? = null
    @Volatile private var hazards: List<elvia.navi.guidance.Hazard> = emptyList(); private var hazardRoute: Route? = null; private val hazardTalk = elvia.navi.guidance.HazardTalk()
    private val floatTurn by lazy { FloatTurn(applicationContext, prefs) }; private var away = false; private var laneSaid: Pair<Route, Int>? = null
    @Volatile private var laneIndex: elvia.navi.routing.LaneIndex? = null
    private var laneKey: Pair<Route, Int>? = null; private var laneCache: List<elvia.navi.routing.Lane>? = null
    @Volatile private var graphState = "loading"   // loading · ready · missing · failed
    private var pendingPick: kr.elvia.navi.data.SearchResult? = null   // 도로망을 불러오는 동안 고른 목적지
    private val supervisor = elvia.navi.ai.Supervisor()
    private var dest: LatLon? = null
    // 0.2.8: 재탐색·실시간 교통 재계산도 사용자가 고른 경로 종류와 남은 경유지를 그대로 씀(전에는 기본 경로로 바뀌고 경유지가 빠짐)
    private var naverOpt = "traoptimal"; private var viaPoint: LatLon? = null
    private fun optFor(m: elvia.navi.routing.RouteMode) = when (m) { elvia.navi.routing.RouteMode.FREE -> "traavoidtoll"; elvia.navi.routing.RouteMode.NO_HIGHWAY -> "traavoidcaronly"; else -> "traoptimal" }
    private var detourAt = 0.0
    private var detourDone = false
    private var lastOtherCheck = 0L
    private var lastOther = false
    private lateinit var keys: kr.elvia.navi.data.ApiKeys
    private lateinit var naver: kr.elvia.navi.data.NaverMaps
    private lateinit var places: elvia.navi.ai.PlaceStore
    /** 0.2.33 지난 시간을 재는 시계: 달리는 중에 기기 시각이 인터넷·GPS로 맞춰져도(앞뒤로 튐) 경고음·GPS 끊김 판단이 멈추지 않게 */
    private val clockBase = System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime()
    private fun mono() = clockBase + android.os.SystemClock.elapsedRealtime()
    private var lastFix: Simulator.SimFix? = null           // 실제 GPS 마지막 위치
    private var simulate = true                               // 가상 주행 여부 (GPS 없으면 가상)
    private var lastAddrAt = 0L
    private lateinit var directions: kr.elvia.navi.data.NaverDirections
    private lateinit var placeSearch: kr.elvia.navi.data.NaverPlaces
    private val speedCue = elvia.navi.ai.SpeedCue(); private var lastSlowSay = elvia.navi.ai.SpeedCue.FAR
    /** 지금 안내 말이 나올 수 있는가 */
    private fun canTalk() = prefs.guideVolume > 0f && (guideVoice != null || prefs.studio)
    /** 0.2.38 상황별로 정한 대로 소리와 말을 냄. 말이 막혀 있으면 소리로 대신함 */
    private fun cue(c: elvia.navi.ai.Cue, sound: String, delay: Long, talk: Boolean = true, force: String? = null, say: (() -> Unit)? = null) {
        val m = force ?: prefs.cue(c); val ok = talk && canTalk()
        val beep = elvia.navi.ai.SoundPlan.sounds(m, ok); if (beep) fx.play(sound)
        if (say != null && ok && elvia.navi.ai.SoundPlan.speaks(m)) { if (beep) ui.postDelayed({ say() }, delay) else say() }
    }
    private val ui = Handler(Looper.getMainLooper())
    private var route: Route? = null
    private var guidance: GuidanceEngine? = null
    @Volatile private var camEngine: CameraAlertEngine? = null
    @Volatile private var sections: elvia.navi.camera.SectionEngine? = null   // 구간단속 평균 속도
    private var sim: Simulator? = null
    private var activeCam: Camera? = null
    private var activeCamDist = Double.MAX_VALUE
    private var themeName = "default"
    private var lastRouteDraw = 0L
    private var lastLog = 0L
    private lateinit var prefs: Settings
    @Volatile private var poi: kr.elvia.navi.data.PoiIndex? = null
    @Volatile private var safety: kr.elvia.navi.data.SafetyIndex? = null
    @Volatile private var placeIdx: kr.elvia.navi.data.PlaceIndex? = null   // 오프라인 장소 이름 검색 (역·공항·터미널 등)
    private val spoken = HashMap<String, Long>()   // 주의 안내를 말한 시각 (같은 곳을 되풀이하지 않게)
    private var zoneKind: String? = null
    private var mapReady = false; private var dataReady = false
    private var pendingStart: (() -> Unit)? = null
    // 실제 GPS 처리
    private var lastGpsAt = 0L; private var lastGoodHeading = -1.0; private var drPos: Double? = null; private var drSpeed = 0.0; private var lastLocNanos = 0L; private var lastAcc = 0.0
    private var progressM = 0.0
    private var curPos: LatLon? = null       // 지금 안내 중인 위치 (가상 주행이면 가상 위치)
    private var lastNotifyAt = 0L
    private var mapDir: java.io.File? = null
    private var routeGen = 0   // 경로 요청 세대: 늦게 끝난 계산이 새 상태를 덮어쓰지 않게
    private var liveCheckAt = 0L
    private var lastNotify = ""

    override fun onCreate(b: Bundle?) {
        setTheme(android.R.style.Theme_Material_Light_NoActionBar)   // 시작 화면(NaviLaunch)이 끝나면 원래 테마로
        super.onCreate(b)
        intent = safeIntent(intent)
        runCatching {   // ELVIA 비서가 보내는 목적지(방송): 내비가 켜져 있으면 화면 전환 없이 바로 받음
            val f = android.content.IntentFilter("${VOICE_DEST}_BCAST")
            if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(voiceReceiver, f, RECEIVER_EXPORTED) else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(voiceReceiver, f)
            val f4 = android.content.IntentFilter("kr.elvia.navi.action.VOICE_ASK")
            if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(askReceiver, f4, RECEIVER_EXPORTED) else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(askReceiver, f4)
            val f2 = android.content.IntentFilter("kr.elvia.navi.action.ASSISTANT_MIC")
            if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(assistantMicReceiver, f2, RECEIVER_EXPORTED) else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(assistantMicReceiver, f2)
            val f3 = android.content.IntentFilter("kr.elvia.navi.action.ASSISTANT_WAKE").apply { addAction("kr.elvia.navi.action.COCO_WAKE") }
            if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(cocoReceiver, f3, RECEIVER_EXPORTED) else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(cocoReceiver, f3)
        }
        MapLibre.getInstance(this)
        org.maplibre.android.log.Logger.setVerbosity(if (intent.getBooleanExtra("verbose", false)) org.maplibre.android.log.Logger.VERBOSE else org.maplibre.android.log.Logger.WARN)
        // 상태바·내비게이션바(독)는 OS 것을 그대로 둔다 — 앱은 그 사이 지도 화면만
        WindowCompat.setDecorFitsSystemWindows(window, false)
        prefs = Settings(this); topBar()
        themeName = intent.getStringExtra("theme") ?: prefs.theme
        st.night = if (intent.hasExtra("night")) intent.getBooleanExtra("night", false) else autoNight()
        st.mode3d = if (intent.hasExtra("mode")) intent.getStringExtra("mode") == "3d" else prefs.mode3d
        // 지도 데이터 위치: 앱 내부 폴더 우선, 없으면 외부 앱 폴더
        val dataDir = listOfNotNull(filesDir, getExternalFilesDir(null)).firstOrNull { java.io.File(it, "korea.pmtiles").exists() } ?: filesDir
        mapDir = dataDir
        // 0.2.11: 지난번에 다 받아 둔 새 지도·도로망으로 바꿔 끼움 (아직 아무 파일도 열기 전)
        runCatching { kr.elvia.navi.data.MapData(dataDir).applyPending() }.onSuccess { if (it.isNotEmpty()) Log.i("ELVIA", "data applied: $it") }
        Log.i("ELVIA", "start theme=$themeName night=${st.night} data=$dataDir files=${dataDir.list()?.joinToString()}")

        simulate = !intent.getBooleanExtra("realgps", false)   // 테스트: 가상 주행 대신 GPS(에뮬레이터 NMEA)로 안내
        // 한글·한자는 기기 글꼴로 직접 그림 (글리프를 인터넷에서 받지 않음)
        mapView = MapView(this, org.maplibre.android.maps.MapLibreMapOptions.createFromAttributes(this).localIdeographFontFamilyEnabled(true).localIdeographFontFamily("sans-serif")); mapView.onCreate(b)
        tileServer = if (intent.getStringExtra("tiles") == "file") null else kr.elvia.navi.data.LocalTileServer(dataDir, assets).start()
        navi = NaviMap(this, mapView, dataDir, tileServer); navi.routeColor = prefs.routeColor
        navi.showStores(prefs.storeLevel); navi.northUp = prefs.northUp; navi.textScale = prefs.textScale(); navi.carIcon = carIconNow(); navi.carSize = prefs.carIconSize; navi.mapCheck = intent.getBooleanExtra("mapcheck", false); st.northUp = prefs.northUp; st.showLimit = prefs.showLimit
        st.panelAlpha = prefs.panelAlpha.toFloatOrNull()?.coerceIn(0.4f, 1f) ?: 0.92f
        navi.onUserMove = { st.following = false; st.menu = false }
        navi.onGesture = { if (st.preview.isNotBlank()) st.previewLeft = 0; viewTouched = true }   // 지도를 살펴보면 자동 출발을 멈춤
        navi.onPickRoute = { i -> if (st.preview.isNotBlank() && i != st.previewSel) previewPick(i) }
        navi.onHold = { p -> if (!st.guiding && st.preview.isBlank() && !st.mapPick && !st.boot && st.onboardStep < 0) spotAt(p) }
        navi.onIdle = { if (st.mapPick) pickName() }
        st.dockGap = prefs.dockGap; navi.bottomGap = { st.dockPx }
        st.uiScale = prefs.uiScale.toFloatOrNull()?.coerceIn(1f, 1.25f) ?: 1.15f
        keys = kr.elvia.navi.data.ApiKeys(this); naver = kr.elvia.navi.data.NaverMaps(keys); directions = kr.elvia.navi.data.NaverDirections(keys) { prefs.carType }
        navi.ends = { end -> if (st.preview.isNotBlank()) pvVia to end else viaPoint to (dest ?: end) }
        placeSearch = kr.elvia.navi.data.NaverPlaces(this, keys)
        // 태블릿 첫 실행: 지도 데이터가 없으면 받기 화면
        val md = kr.elvia.navi.data.MapData(dataDir)
        // 지도는 있어도 도로망·카메라 등이 덜 받아졌으면 다시 받을 수 있게 받기 화면을 띄움
        if (md.missing().isNotEmpty()) { st.needData = md.missing().joinToString(" · ") { it.label }; Log.i("ELVIA", "map data missing: ${st.needData}") }
        places = elvia.navi.ai.PlaceStore(java.io.File(filesDir, "places.txt"))
        // 처음 실행 안내: 기록이 없고 지도 데이터도 없는(새로 설치한) 기기에서만
        val firstRun = !onboardPrefs().getBoolean("done", false) && !java.io.File(dataDir, "korea.pmtiles").exists()
        if (firstRun) st.onboardStep = 0
        else if (st.needData.isBlank()) { st.boot = true; bootStarted = mono(); ui.post(bootTick) }   // 지도 데이터가 있을 때만 부팅 화면
        st.locationOk = checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        keyState(); historyShow()
        ui.postDelayed({ NaviNlu.warmUp(this) }, 8000)   // 0.2.34 화면이 뜬 뒤 한가할 때
        navi.onPickMark = { i -> if (!st.guiding) st.results.getOrNull(i)?.let { openPlace(it) } }
        setContent { NaviScreen(st, mapView, this)
            androidx.compose.runtime.LaunchedEffect(Unit) { androidx.compose.runtime.snapshotFlow { if (st.searching && !st.guiding && !st.mapPick && st.preview.isBlank()) st.results.take(6) else emptyList() }.collect { showMarks(it) } } }
        // 0.2.16 뒤로 가기: 열린 창을 닫고, 닫을 것이 없으면 앱을 끄지 않고 뒤로 보냄 (전에는 바로 꺼져 길안내가 끝났음)
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { when {
                st.showKeys -> st.showKeys = false
                st.showSettings -> st.showSettings = false
                st.voice != 0 -> voiceCancel()
                st.nearbyTitle.isNotBlank() || st.routeOptions.isNotEmpty() -> closePanels()
                st.menu -> st.menu = false
                st.mapPick -> mapPick(0)
                st.preview.isNotBlank() && st.searching -> closePanel()   // 들를 곳을 찾다 말면 경로 보기로
                st.preview.isNotBlank() -> cancelPreview()
                st.panelOpen || st.searching -> closePanel()
                st.place != null -> placeClose(st.place?.back == true)
                else -> moveTaskToBack(true)
            } }
        })
        if (!firstRun || st.locationOk) startGps()   // 처음이면 안내 화면에서 설명한 뒤에 묻는다
        fx = SoundFx(this); fx.kind = prefs.soundSet; fx.mic = prefs.micSound; fx.enabled = prefs.effects; fx.duck = prefs.guideDuck; fx.warnVolume = prefs.warnVolume
        // 위치 권한을 묻는 중이면 겹쳐 묻지 않음(두 번째 요청은 무시됨) → 위치 답을 받은 뒤 물음
        if (!firstRun && st.locationOk) askNotify()
        ui.postDelayed(gpsWatch, 1000); carStart()
        // 기기 정보 (FYT 헤드유닛 등 시험용): 해상도·밀도·안드로이드·칩셋
        resources.displayMetrics.let { dm ->
            val rm = android.util.DisplayMetrics().also { @Suppress("DEPRECATION") windowManager.defaultDisplay.getRealMetrics(it) }
            st.deviceInfo = "내비 ${runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrDefault("?")} · 기기 ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · ${rm.widthPixels}×${rm.heightPixels} · ${dm.densityDpi}dpi · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.HARDWARE}/${android.os.Build.BOARD}"
            Log.i("ELVIA", "DEVICE ${st.deviceInfo}")
            runCatching { java.io.File(filesDir, "device.txt").writeText(st.deviceInfo) }
        }
        ttsStart()

        // 1) 지도를 먼저 띄움 (느린 기기에서 화면이 빨리 나오게) 2) 카메라·도로망은 뒤에서 읽음
        val t0 = mono()
        applyMode()
        applyMode()
        navi.load(styleKey()) { mapReady = true; Log.i("ELVIA", "STARTUP map ready in ${mono() - t0} ms"); navi.showIdle(here()); maybeStart() }
        Thread {
            val cams = Cameras.load(java.io.File(dataDir, "kr-cameras.geojson"))
            val secs = elvia.navi.camera.SectionData.pair(cams); Log.i("ELVIA", "sections ${secs.size}")
            ui.post { camEngine = CameraAlertEngine(cams, prefs.cameraSettings()); sections = elvia.navi.camera.SectionEngine(secs) }
            // 0.2.10 차선 안내용 OSM 차선 정보 (작은 파일, 앱에 들어 있음)
            runCatching { tollLines = assets.open("kr-toll.tsv").bufferedReader().readLines() }
            runCatching { hazardIndex = elvia.navi.guidance.HazardIndex(assets.open("kr-warn.tsv").bufferedReader().readLines().asSequence() + runCatching { assets.open("kr-hazard.tsv").bufferedReader().readLines() }.getOrDefault(emptyList()).asSequence() + runCatching { assets.open("kr-under.tsv").bufferedReader().readLines() }.getOrDefault(emptyList()).asSequence() + tollLines.asSequence()); Log.i("ELVIA", "warn spots ${hazardIndex?.size}") }
            runCatching { roadStops = elvia.navi.guidance.RoadStops(assets.open("kr-ic.tsv").bufferedReader().readLines().asSequence()); Log.i("ELVIA", "interchanges ${roadStops?.size}") }
            runCatching { laneIndex = elvia.navi.routing.LaneIndex(assets.open("kr-lanes.tsv").bufferedReader().readLines().asSequence()); Log.i("ELVIA", "lanes ${laneIndex?.size}") }
            // 기기 안 경로 계산용 도로망 (전국 파일 우선, 없으면 수도권 파일)
            listOf("kr-roads.elvg", "capital.elvg").map { java.io.File(dataDir, it) }.firstOrNull { it.exists() }?.let { gf ->
                runCatching { val t = mono()
                    val mdg = kr.elvia.navi.data.MapData(dataDir)
                    fun openGraph() = Rerouter(elvia.navi.routing.Router(elvia.navi.routing.RoadGraph(gf)))
                    // 새로 받은 도로망을 못 읽으면 남겨 둔 앞 파일로 되돌림
                    rerouter = try { openGraph().also { mdg.dropPrev(gf.name) } }
                        catch (e: Exception) { if (!mdg.restorePrev(gf.name)) throw e; Log.w("ELVIA", "new graph unreadable ($e) → previous file"); openGraph() }
                    graphState = "ready"
                    Log.i("ELVIA", "road graph ${gf.name} loaded in ${mono() - t} ms") }.onFailure { graphState = "failed"; Log.e("ELVIA", "graph load failed: $it")
                    if (it is OutOfMemoryError) return@onFailure   // 메모리 부족은 파일 문제가 아님: 지우고 다시 받으면 무한 반복
                    // 깨진 파일은 치워 두고 받기 화면을 띄움 → 다시 받으면 해결
                    runCatching { gf.renameTo(java.io.File(gf.path + ".bad")) }
                    ui.post { kr.elvia.navi.data.MapData(dataDir).missing().takeIf { it.isNotEmpty() }?.let { m -> st.needData = m.joinToString(" · ") { it.label } } } }
            } ?: run { graphState = "missing"; Log.w("ELVIA", "no road graph — reroute disabled") }
            // 불러오는 동안 목적지를 골랐으면 이제 이어서 계산
            ui.post { pendingPick?.let { p -> pendingPick = null; if (rerouter != null) pick(p) else { st.searching = true; st.searchMsg = graphMsg(); speak("경로를 계산할 수 없어요.") } } }
            poi = kr.elvia.navi.data.PoiIndex(java.io.File(dataDir, "kr-poi.tsv")).also { Log.i("ELVIA", "poi loaded: ${it.all.size}") }
            safety = kr.elvia.navi.data.SafetyIndex(dataDir); roadMarks()
            placeIdx = kr.elvia.navi.data.PlaceIndex(java.io.File(dataDir, "kr-places.tsv")).also { Log.i("ELVIA", "places loaded: ${it.size}") }
            ui.post { showDataInfo(); checkDataUpdate(false) }
            // 주의 안내 데이터(휴게소·보호구역)가 아직 없으면 조용히 받아 둠 (작은 파일, 실패해도 그만)
            val md0 = kr.elvia.navi.data.MapData(dataDir)
            if (md0.missing().isEmpty() && md0.missingOptional().isNotEmpty())   // 따로 받음: 시작을 붙잡지 않게
                Thread { runCatching { if (md0.download { _, _, _ -> }) { safety = kr.elvia.navi.data.SafetyIndex(dataDir); roadMarks(); placeIdx = kr.elvia.navi.data.PlaceIndex(java.io.File(dataDir, "kr-places.tsv")) } } }.apply { isDaemon = true }.start()
            val simName = intent.getStringExtra("sim")
            if (intent.action == VOICE_DEST) pendingVoice = intent
            val r = simName?.let { runCatching { RouteJson.parse(assets.open("routes/$it.json").bufferedReader().readText()) }.getOrNull() }
            ui.post {
                dataReady = true
                Log.i("ELVIA", "STARTUP data ready in ${mono() - t0} ms")
                pendingStart = {
                    if (r != null) startGuidance(rerouter?.annotateLimits(r) ?: r, intent.getFloatExtra("speedup", 4f).toDouble())
                    else intent.getStringExtra("dest")?.split(",")?.mapNotNull { it.trim().toDoubleOrNull() }?.takeIf { it.size == 2 }?.let { d ->
                        // 테스트: --es dest "위도,경도" → 검색 결과를 고른 것처럼 경로 계산 후 안내
                        pick(kr.elvia.navi.data.SearchResult(intent.getStringExtra("destName") ?: "목적지", "", d[0], d[1]))
                    }
                    // 테스트: --es quick fuel/parking/route → 안내 시작 6초 뒤 빠른 메뉴 열기, --ez settings true → 설정 화면
                    intent.getStringExtra("quick")?.let { k -> ui.postDelayed({ quick(k) }, 6000) }
                    if (intent.getBooleanExtra("settings", false)) ui.postDelayed({ st.showSettings = true }, 3000)
                }
                maybeStart()
            }
        }.start()
    }

    private fun maybeStart() {
        if (!(mapReady && dataReady)) return
        pendingStart?.invoke(); pendingStart = null
        if (pendingVoice == null && !st.guiding && !st.rerouting) offerResume()
        pendingVoice?.let { pendingVoice = null; voiceOnce(it) }
        if (intent.action == VOICE_DEST) setIntent(android.content.Intent(this, MainActivity::class.java).setAction(android.content.Intent.ACTION_MAIN))   // 다시 만들어질 때 같은 목적지를 또 안내하지 않게
    }

    // ── ELVIA 비서가 보낸 목적지: "엘비아, 대전역 안내해 줘" → 비서가 kr.elvia.navi.action.VOICE_DEST로 넘겨준다 ──
    private var pendingVoice: android.content.Intent? = null
    /** 0.2.18 다른 앱이 이 화면을 열면서 목적지나 시험용 값(가상 주행 등)을 넣어도 쓰지 않음. 비서가 보낸 목적지와 에뮬레이터 자동 시험만 받음 */
    private fun safeIntent(i: android.content.Intent): android.content.Intent = when {
        android.os.Build.HARDWARE in setOf("ranchu", "goldfish") && i.action != VOICE_DEST -> i
        i.action == VOICE_DEST && Seal.fromAssistant(this, i) -> i
        else -> android.content.Intent(this, MainActivity::class.java).setAction(android.content.Intent.ACTION_MAIN)
    }
    override fun onNewIntent(i: android.content.Intent) {
        super.onNewIntent(i); val i = safeIntent(i); setIntent(i)
        if (i.action == VOICE_DEST) { if (mapReady && dataReady) { voiceOnce(i); setIntent(android.content.Intent(this, MainActivity::class.java).setAction(android.content.Intent.ACTION_MAIN)) } else pendingVoice = i }
    }
    /** query만 있으면 검색 후 "몇 번째 장소로 안내할까요?", 좌표까지 있으면 바로 안내, 아무것도 없으면 마이크를 연다. */
    // 비서는 같은 목적지를 방송과 화면 전환 두 길로 보낸다(전환이 막혀도 켜져 있는 내비엔 닿게). rid로 한 번만 처리.
    private var lastVoiceRid: String? = null
    private fun voiceOnce(i: android.content.Intent) {
        val rid = i.getStringExtra("rid")
        if (rid != null && rid == lastVoiceRid) return
        lastVoiceRid = rid
        voiceIntent(i)
    }
    // ELVIA 비서가 명령을 들을 때 보내는 신호 → 그동안 '코코' 호출을 쉬어 기기 음성 인식을 비서에게 양보(둘이 겹치면 오류 8)
    @Volatile private var assistantBusyUntil = 0L
    private val assistantMicReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: android.content.Intent) {
            if (!Seal.fromAssistant(c, i)) return
            val ms = i.getLongExtra("ms", 15_000L).coerceIn(0L, 30_000L)
            ui.post { assistantBusyUntil = android.os.SystemClock.elapsedRealtime() + ms; wakeStop(); if (wakeVisible && prefs.naviWake) wakeSchedule(ms + 300) }
        }
    }
    // 0.2.7: 비서가 켜져 있으면 마이크는 비서만 듣고 '코코'도 비서가 대신 알아들어 알려 줌(둘이 동시에 들으면 Android가 한쪽에 무음을 줘서
    // '엘비아'도 '코코'도 잘 안 들렸음). 비서 소식이 75초 넘게 없으면 내비가 다시 직접 듣는다.
    @Volatile private var assistantCocoUntil = 0L
    /** 비서가 '엘비아'를 듣고 있음(= 마이크를 쥐고 있음). '코코' 준비 여부와는 별개 */
    @Volatile private var assistantOnUntil = 0L
    private fun assistantOn() = android.os.SystemClock.elapsedRealtime() < assistantOnUntil
    private fun selfListen() = elvia.navi.ai.CocoPolicy.selfListen(prefs.naviWake, prefs.cocoSelf, assistantOn())
    private fun assistantCoco() = android.os.SystemClock.elapsedRealtime() < assistantCocoUntil
    private val cocoReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: android.content.Intent) {
            if (!Seal.fromAssistant(c, i)) return
            when (i.action) {
                "kr.elvia.navi.action.ASSISTANT_WAKE" -> ui.post {
                    val mic = i.getBooleanExtra("on", false); val on = mic && i.getBooleanExtra("coco", false)
                    assistantOnUntil = if (mic) android.os.SystemClock.elapsedRealtime() + 75_000L else 0L
                    assistantCocoUntil = if (on) android.os.SystemClock.elapsedRealtime() + 75_000L else 0L
                    if (mic) { if (st.voice == 0) wakeStop() } else if (wakeVisible && prefs.naviWake) wakeSchedule(500)
                }
                "kr.elvia.navi.action.COCO_WAKE" -> ui.post {
                    if (wakeVisible && prefs.naviWake && st.voice == 0 && voiceChoose == null) { Log.i("ELVIA", "WAKE 코코 (비서가 들음)"); wakeGo(i.getStringExtra("rest").orEmpty()) }
                }
            }
        }
    }
    /** 비서에게 '내비가 화면에 있고 코코를 켰다/껐다'를 알림. 화면에 있는 동안 60초마다 다시 알린다. */
    private val cocoBeat = Runnable { tellAssistant() }
    private fun tellAssistant() {
        ui.removeCallbacks(cocoBeat)
        val on = wakeVisible && prefs.naviWake
        if (assistantInstalled) runCatching { sendBroadcast(Seal.sign(this, android.content.Intent("com.k3.assistant.action.NAVI_COCO").setPackage("com.k3.assistant").putExtra("on", on))) }
        if (on) ui.postDelayed(cocoBeat, 60_000L)
    }
    private fun releaseAssistant() {   // 내비가 다 들었으면 비서가 바로 다시 듣게(전엔 12초를 다 기다렸음)
        if (assistantInstalled) runCatching { sendBroadcast(android.content.Intent("com.k3.assistant.action.NAVI_MIC_PAUSE").setPackage("com.k3.assistant").putExtra("ms", 0L).let { Seal.sign(this, it) }) }
    }
    private val voiceReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: android.content.Intent) {
            if (!Seal.fromAssistant(c, i)) return
            val copy = android.content.Intent(i).setAction(VOICE_DEST)
            if (mapReady && dataReady) voiceOnce(copy) else pendingVoice = copy
        }
    }
    private fun voiceIntent(i: android.content.Intent) {
        val q = i.getStringExtra("query")?.trim().orEmpty()
        val name = i.getStringExtra("name")?.trim().orEmpty()
        val lat = i.getDoubleExtra("lat", Double.NaN); val lon = i.getDoubleExtra("lon", Double.NaN)
        Log.i("ELVIA", "VOICE from assistant q='$q' name='$name' point=${!lat.isNaN() && !lon.isNaN()}")
        if (st.guiding && q.isEmpty() && lat.isNaN()) return
        voiceCancel(); wakeStop()
        // 0.2.33 들를 곳·집 저장 창을 열어 둔 채 비서에게 새 목적지를 말하면 들를 곳이나 집으로 들어가던 것
        if (st.viaMode || st.savePlace.isNotBlank()) { st.viaMode = false; pendingStop = ""; openSearch(false) }
        if (lat in -90.0..90.0 && lon in -180.0..180.0) {
            val r = kr.elvia.navi.data.SearchResult(name.ifBlank { q }.ifBlank { "목적지" }, "", lat, lon)
            voiceSay("${VoiceDest.towards(r.name)} 경로 안내해 드릴게요", "ELVIA 비서가 보낸 목적지", 7000)
            pick(r)
        } else if (q.isNotEmpty()) destHeard(q)
        else mic()
    }
    /** 자동: 0.2.16부터 지금 위치의 해 뜨는·지는 시각으로 (전에는 계절과 상관없이 7시·19시) */
    private fun autoNight() = when (prefs.dayNight) { "day" -> false; "night" -> true; else -> { val p = lastFix?.pos ?: approxPos; SunTimes.isNight(System.currentTimeMillis(), p?.lat ?: 37.0, p?.lon ?: 127.5) } }

    // ── 0.2.16 앱이 꺼졌다 켜져도 가던 길을 이어 가게: 안내 중인 목적지를 적어 두고, 정상으로 끝나면 지운다 ──
    private fun tripPrefs() = getSharedPreferences("elvia_trip", MODE_PRIVATE)
    private fun saveTrip() { val d = dest ?: return; if (simulate) return
        tripPrefs().edit().putString("name", destName).putString("dest", "${d.lat},${d.lon}").putString("via", viaPoint?.let { "${it.lat},${it.lon}" } ?: "").putLong("at", System.currentTimeMillis()).apply() }
    /** 0.2.32 '3시간 넘었으면 묻지 않음'은 출발이 아니라 마지막으로 안내하던 때부터: 먼 길을 가다 휴게소에서 시동을 꺼도 이어 갈 수 있게 */
    private var tripKeptAt = 0L
    private fun keepTrip() { if (simulate || st.arrived || dest == null) return
        val now = System.currentTimeMillis(); if (now - tripKeptAt in 0 until 60_000) return
        tripKeptAt = now; if (tripPrefs().contains("dest")) tripPrefs().edit().putLong("at", now).apply() }
    private fun clearTrip() { tripPrefs().edit().clear().apply(); st.resume = "" }
    private fun point(s: String?): LatLon? = s?.split(",")?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 2 }?.let { LatLon(it[0], it[1]) }
    private val hideResume = Runnable { st.resume = "" }
    private fun offerResume() {
        if (intent.hasExtra("sim") || intent.hasExtra("dest") || intent.action == VOICE_DEST) return
        val p = tripPrefs(); if (point(p.getString("dest", null)) == null) return
        if (System.currentTimeMillis() - p.getLong("at", 0) > 3 * 3600_000L) { clearTrip(); return }   // 3시간 넘었으면 묻지 않음
        if (st.guiding || st.rerouting) return
        if (lastFix == null && approxPos == null) { ui.postDelayed({ offerResume() }, 2000); return }   // 위치를 잡은 뒤에 물음 (출발점을 알아야 경로를 찾음)
        st.resume = p.getString("name", null) ?: "목적지"
        ui.postDelayed(hideResume, 60_000)
    }
    override fun resumeTrip(yes: Boolean) {
        ui.removeCallbacks(hideResume); val p = tripPrefs(); val name = p.getString("name", null) ?: "목적지"
        val d = point(p.getString("dest", null)); val via = point(p.getString("via", null)); st.resume = ""
        if (!yes || d == null) { clearTrip(); return }
        pick(kr.elvia.navi.data.SearchResult(name, "", d.lat, d.lon), via, preview = false)
    }

    // 항상 건물 입체가 들어 있는 스타일을 쓰고, 2D에서는 그 층만 숨긴다(3D/2D 전환 때 지도를 다시 불러오지 않게)
    private fun styleKey() = (if (themeName == "blue") "" else "$themeName-") + (if (st.night) "night" else "day")
    /** 지도 스타일을 다시 불러온 뒤 경로선·교통·차 위치를 되살림 */
    private fun reloadMapNow() = navi.load(styleKey()) {
        navi.changeCarIcon(carIconNow())   // 0.2.7: 지도 테마를 바꾼 뒤 안내 중 차 표시가 사라지던 것
        val r = route; turnKey = null; linkAt = null
        if (r != null && st.guiding) { navi.setRoute(emptyList(), r.coords); lastTraffic?.let { (tr, segs) -> if (tr === r) navi.setTraffic(tr, if (prefs.showTraffic) segs else emptyList()) } }
        else if (st.preview.isNotBlank()) pvOpts.getOrNull(st.previewSel)?.let { showPreviewRoute(it) }
        else if (st.place != null) showPlace()
        else navi.showIdle(lastFix?.pos ?: here())
    }
    private fun applyMode() { navi.zoom = prefs.driveZoom() + (if (st.mode3d) 0.3 else 0.0); navi.tilt = if (st.mode3d) 55.0 else 0.0; navi.showBuildings(st.mode3d && prefs.buildings3d) }   // 사용자가 맞춘 배율은 그대로

    private fun startGuidance(r: Route, speedup: Double) {
        floatTurn.newTrip(); laneSaid = null; st.warnChip = null; st.junction = null; if (!st.guiding) synchronized(tripLock) { trips.start() }
        endBackgroundWatch(); st.resume = ""; ui.removeCallbacks(hideResume); navi.recenter(); st.following = true   // 지도를 둘러보다 안내를 시작해도 내 차를 따라감
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (st.ttsWarn.isNotBlank()) voiceSay("음성 안내가 나오지 않아요", st.ttsWarn, 8000)
        val fx0 = lastFix?.takeIf { !simulate }; val off = fx0 != null && rerouter?.offRoad(fx0.pos, fx0.speedKmh) == true; val lane = fx0 != null && fx0.speedKmh < 15 && rerouter?.router?.inLot(fx0.pos.lat, fx0.pos.lon) == true
        lotFrom = if (off || lane) fx0?.pos else null; lotRoad = lane || (off && fx0 != null && Route.dist(fx0.pos, r.coords.first()) <= elvia.navi.guidance.RouteView.NEAR_M)   // 0.2.49 단지 안 길로 시작하는 경로
        dest = r.coords.last(); detourAt = intent.getFloatExtra("detour", 0f).toDouble()
        route = r; guidance = GuidanceEngine(r); progressM = 0.0; drPos = null; st.guiding = true; st.arrived = false; navi.changeCarIcon(carIconNow())
        sim = if (simulate) Simulator(r, speedup, intent.getFloatExtra("over", 0.93f).toDouble()) else null
        Log.i("ELVIA", "guidance start: ${r.length.roundToInt()} m, ${r.instructions.size} instructions")
        navi.setRoute(emptyList(), r.coords); saveTrip()
        NaviService.start(this, "${r.instructions.firstOrNull()?.text ?: "길안내"} · ${(r.length / 1000).let { "%.1f".format(it) }} km")
        if (sim == null) return          // 실제 GPS 로 안내 (onLocation 이 tick 호출)
        val mine = sim
        ui.post(object : Runnable {
            var last = System.nanoTime()
            override fun run() {
                val now = System.nanoTime(); val dt = (now - last) / 1e9; last = now
                val s = sim ?: return
                if (s !== mine) return   // 새 목적지로 새 가상 주행이 시작됨 → 이 반복은 끝냄 (두 배속 방지)
                tick(s.step(dt.coerceAtMost(0.25)))
                if (!st.arrived) ui.postDelayed(this, 66) else Log.i("ELVIA", "ARRIVED")
            }
        })
    }

    /** 단속카메라(속도별 첫 안내 거리): 길 안내 중이든 그냥 주행 중이든 GPS마다 확인한다.
     *  (전에는 길 안내 중에만 확인해서, 목적지 없이 달리면 카메라 안내가 전혀 나오지 않았음) */
    private fun camTick(f: Simulator.SimFix) {
        // 안내 중이고 경로 위에 있으면 '경로를 따라 남은 거리'로 (굽은 길·옆 도로)
        val g = guidance.takeIf { st.guiding && onRouteNow }
        val along: ((Camera, Double) -> Double?)? = g?.let { e -> { c, m -> e.pathDistance(LatLon(c.lat, c.lon), m) } }
        val fix = Fix(f.pos.lat, f.pos.lon, f.speedKmh, f.headingDeg, f.timeMs)
        val toCam: ((Camera) -> Double?)? = g?.let { e -> { c -> e.pathDistance(LatLon(c.lat, c.lon), 40_000.0, 70.0) } }
        val sec = sections
        sectionTick(sec?.onFix(fix, toCam, if (g != null) progressM else null, g).orEmpty())
        camEngine?.onFix(fix, along)?.forEach { a ->
            if (sec?.relevant(a.camera, fix, toCam) == false) return@forEach   // 반대 방향 구간단속의 시점·종점
            val first = activeCam?.id != a.camera.id
            if (first) { camSaid = false; if (sec?.active == null) st.camMuted = false }
            // 0.2.16 같은 카메라를 네 번까지 말하던 것: 처음 한 번 + 300m 안에서 한 번. 과속 중이면 단계마다 말함
            val say = first || a.speeding || (a.stageMeters <= 300 && !camSaid)
            if (a.stageMeters <= 300) camSaid = true
            val muteSpeed = !prefs.camSpeedVoice && a.camera.limitKmh > 0 && !a.camera.signalOnly && !a.camera.schoolZone
            // 0.2.38 말할 때만 알림(전에는 단계마다 소리만 따로 울렸음). '말 대신 알림음'이 켜져 있으면 소리만
            if (say && !st.camMuted) cue(if (a.camera.schoolZone) elvia.navi.ai.Cue.SCHOOL_CAMERA else elvia.navi.ai.Cue.CAMERA, if (first && a.camera.schoolZone) "school_zone" else "cam_approach",
                if (first && a.camera.schoolZone) 1000 else 700, talk = !muteSpeed, force = "sound".takeIf { prefs.chimeOnly }) { speak(a.speech) }
            activeCam = a.camera; activeCamDist = a.actualMeters.toDouble()
        }
        activeCam?.let { c ->
            val d = along?.invoke(c, 3000.0) ?: Route.dist(f.pos, LatLon(c.lat, c.lon))
            if (d > activeCamDist + 20 || d < 8) { activeCam = null; activeCamDist = Double.MAX_VALUE } else activeCamDist = minOf(activeCamDist, d)
        }
    }
    /** 구간단속: 시작·평균 속도 초과·끝을 말함. 평균은 GPS로 잰 추정값 */
    private fun sectionTick(events: List<elvia.navi.camera.SectionEvent>) {
        val voice = !prefs.chimeOnly && prefs.camSpeedVoice
        for (e in events) when (e) {
            is elvia.navi.camera.SectionEvent.Enter -> { st.camMuted = false
                val len = e.section.lengthM.takeIf { it >= 1000 }?.let { ", 약 ${(it / 1000).roundToInt()}킬로미터 구간입니다." } ?: ""
                Log.i("ELVIA", "SECTION enter ${e.section.start.id} ${e.section.limitKmh} ${e.section.lengthM.roundToInt()} m")
                cue(elvia.navi.ai.Cue.SECTION, "cam_approach", 700, talk = voice) { speak("구간단속을 시작합니다. 제한속도 ${e.section.limitKmh}킬로미터$len") } }
            is elvia.navi.camera.SectionEvent.Over -> if (!st.camMuted) {
                cue(elvia.navi.ai.Cue.SECTION_OVER, "section_warn", 700, talk = voice) { speak("구간 평균 속도가 약 ${e.avgKmh}킬로미터예요. 속도를 줄여 주세요.") } }
            is elvia.navi.camera.SectionEvent.Exit -> { Log.i("ELVIA", "SECTION exit avg=${e.avgKmh}/${e.limitKmh}")
                if (voice && !st.camMuted) speak("구간단속이 끝났어요. 평균 속도는 약 ${e.avgKmh}킬로미터예요."); st.camMuted = false }
            is elvia.navi.camera.SectionEvent.Left -> { Log.i("ELVIA", "SECTION left"); st.camMuted = false }
        }
    }
    private var camSaid = false; private var onRouteNow = false
    override fun muteCamera() { if (activeCam != null || sections?.active != null) { st.camMuted = !st.camMuted; if (st.camMuted) hush() } }
    private fun camChip() {
        st.cameraChip = activeCam?.let { "${if (it.signalOnly) "신호" else "단속"} ${fmt(activeCamDist).let { p -> p.first + " " + p.second }}" }
        st.cameraAlert = activeCam != null
        // 구간단속 안에서는 평균 속도와 남은 거리를 보여 줌 (빨간색은 평균이 제한속도를 넘었을 때)
        sections?.let { s -> s.active?.let { a -> st.cameraChip = "구간 평균 ${s.avgKmh}/${a.limitKmh} · ${fmt(s.remainingM).let { p -> p.first + " " + p.second }}"; st.cameraAlert = s.over } }
    }
    /** 카메라 → 구간단속 순으로 아는 제한속도 */
    private fun camLimit() = activeCam?.limitKmh?.takeIf { it > 0 } ?: sections?.active?.limitKmh
    /** 0.2.26 속도 숫자를 계기판처럼 이어서 바꿈 (GPS 는 1초에 한 번쯤만 알려 줌) */
    private val dial = elvia.navi.guidance.SpeedDial(); private var dialOn = false
    private fun showSpeed(kmh: Double) {
        val now = android.os.SystemClock.uptimeMillis(); val car = if (sim == null) carSpeed.now() else null
        dial.fix(car ?: kmh, now, direct = car != null)
        if (!dialOn) { dialOn = true; ui.post(dialStep) }
    }
    /** 0.2.26 순정 CAN 연결이 알려 주는 차량 속도. GPS 와 맞을 때만 씀 */
    private val carSpeed by lazy { elvia.navi.guidance.CarSpeed(prefs.carRatio.toDouble(), prefs.carLearned) }; private var carLink: CarLink? = null
    private var carSave = 0
    private fun carStart() {
        carLink?.stop(); carLink = null; carSpeed.lost(); carState()
        if (prefs.carSpeed) carLink = CarLink(this) { v -> ui.post { if (!isDestroyed && carLink != null) onCarSpeed(v) } }.also { it.start() }
    }
    private fun onCarSpeed(v: Int?) {
        val now = android.os.SystemClock.uptimeMillis()
        if (v == null) carSpeed.lost() else { carSpeed.car(v.toDouble(), now); carSpeed.now()?.let { if (sim == null) showSpeed(it) } }
        carState()
    }
    private fun carState() { val s = carSpeed.state()
        st.carSpeed = when { !prefs.carSpeed -> "꺼짐 · GPS 속도만 사용"; s == elvia.navi.guidance.CarSpeed.State.USING -> "차량 속도 사용 중" + (if (carSpeed.samples >= 5) " · GPS와 맞춰 ${"%+.1f".format((carSpeed.ratio - 1) * 100)}% 보정" else " · GPS와 오차를 재는 중")
            s == elvia.navi.guidance.CarSpeed.State.CHECKING -> "차량 신호 받음 · 달리면서 GPS와 맞는지 확인 중"; s == elvia.navi.guidance.CarSpeed.State.MISMATCH -> "차량 신호가 GPS와 달라 GPS 속도 사용"
            carLink?.connected == true -> "연결됨 · 아직 속도 신호 없음"; carLink?.found == true -> "차량 신호에 연결하는 중"; else -> "이 기기에서 차량 신호를 찾지 못해 GPS 속도 사용" } }
    /** 터널처럼 GPS 가 끊긴 동안의 속도: 차량 속도가 있으면 그 값 */
    private fun lostSpeed() = carSpeed.now() ?: drSpeed
    private val dialStep: Runnable = object : Runnable { override fun run() {
        val now = android.os.SystemClock.uptimeMillis(); st.speed = dial.step(now)
        if (dial.settled(now) || isDestroyed) dialOn = false else ui.postDelayed(this, 100)
    } }
    /** 0.2.25 경고음 기준 속도: 보호구역에서는 실제 속도 단속이 앞에 있을 때만 (카메라도 없는데 계속 울리던 것) */
    private fun warnLimit(road: Int?): Int? = elvia.navi.ai.SpeedWarn.limit(activeCam?.limitKmh, activeCam?.signalOnly == true, sections?.active?.limitKmh, road, zoneKind != null || activeCam?.schoolZone == true)
    /** 과속 경고음: 제한속도를 넘으면 반복, 많이 넘을수록 자주·높게 */
    private fun speedBeep(f: Simulator.SimFix, lim: Int?) {
        // 기준: 설정한 만큼 넘으면(즉시/3/5/10…). 어린이보호구역 카메라 구간은 항상 즉시
        val ov = prefs.speedOver
        val over0 = if (activeCam?.schoolZone == true || zoneKind == "child" || lim == null) 0.0 else if (ov < 0) lim * -ov / 100.0 else ov.toDouble()   // 음수는 퍼센트
        val over = if (prefs.speedBeep && lim != null && f.speedKmh > lim + over0 + 0.5) (f.speedKmh - lim) / lim else null
        when (speedCue.step(mono(), over, prefs.cue(elvia.navi.ai.Cue.SPEED), canTalk(), lastSlowSay)) {
            elvia.navi.ai.SpeedCue.Act.SAY -> speak("제한속도 ${lim}킬로미터. 속도를 줄이세요.")
            elvia.navi.ai.SpeedCue.Act.BEEP -> fx.play("speed_warn"); elvia.navi.ai.SpeedCue.Act.BEEP_HI -> fx.play("speed_warn_hi")
            elvia.navi.ai.SpeedCue.Act.NONE -> Unit
        }
    }
    /** 주의 안내: 보호구역 진입, 앞쪽 휴게소·졸음쉼터 (목적지가 있든 없든) */
    /** 앱에 들어 있는 안내 목소리 */
    private val studioList by lazy { listOf("w", "x", "y", "m", "n").filter { runCatching { assets.open("studio/$it/start.ogg").close() }.isSuccess } }
    private fun talking() = studio.busy || guideVoice?.speaking == true
    private fun hazardOff() = buildSet { if (!prefs.warnBump) add("bump"); if (!prefs.warnRail) add("rail"); if (!prefs.warnCurve) { add("curveL"); add("curveR") }
        if (!prefs.warnIce || java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) in 4..8) add("ice"); if (!prefs.warnAcc) add("acc"); if (!prefs.warnFlood) add("flood") }   // 여름에는 날씨를 물어볼 필요도 없음
    /** 0.2.45 경로 위 주의 구간. 경로가 바뀌면 목록은 뒤에서 다시 만든다 */
    // ── 0.2.46 보호구역 회피 · 이전에 간 길 · 요금소 · 갈림길 그림 ──
    private var tollLines: List<String> = emptyList(); private var tolls: List<elvia.navi.guidance.Hazard> = emptyList(); private val tollTalk = elvia.navi.guidance.TollTalk()
    private val tripFile by lazy { java.io.File(filesDir, "trips.txt") }
    private val trips by lazy { elvia.navi.guidance.Trips(runCatching { tripFile.readLines() }.getOrDefault(emptyList()).asSequence()) }
    /** 저장된 길을 다루는 것은 화면·계산 스레드가 함께 쓰므로 한 번에 하나만 */
    private val tripLock = Any()
    private fun saveTrips() { val l = trips.lines(); Thread { synchronized(tripFile) { runCatching { val t = java.io.File(tripFile.path + ".new"); t.writeText(l.joinToString("\n")); t.renameTo(tripFile) }.onFailure { Log.w("ELVIA", "trips save: $it") } } }.start() }
    @Volatile private var gates: elvia.navi.routing.HipassGates? = null
    /** 경로 계산에 쓰는 도로 표시 준비: 어린이 보호구역, 하이패스 전용 요금소(단말기가 없거나 3~5종일 때만) */
    private fun roadMarks() { val rt = rerouter?.router ?: return
        runCatching {
            val z = safety?.zones?.filter { it.kind == "child" }.orEmpty(); rt.schools = if (z.isEmpty()) null else elvia.navi.routing.SchoolZones(rt.g, DoubleArray(z.size) { z[it].lat }, DoubleArray(z.size) { z[it].lon })
            val h = if (prefs.hipass != "no" && !elvia.navi.guidance.TollCar.big(prefs.carType)) emptyList() else tollLines.map { it.split('\t') }.filter { it[0] == "hpgate" }
            gates = if (h.isEmpty()) null else elvia.navi.routing.HipassGates(rt.g, DoubleArray(h.size) { h[it][1].toDouble() }, DoubleArray(h.size) { h[it][2].toDouble() }); rt.noHipass = gates
        }.onFailure { Log.w("ELVIA", "road marks: $it") } }
    /** 이 목적지로 지나간 길이 있으면 준비 (뒤 스레드) */
    private fun remember(rr: Rerouter, from: LatLon, to: LatLon) { val l = if (!prefs.keepTrips) emptyList() else synchronized(tripLock) { trips.to(to, from) }
        rr.router.driven = if (l.isEmpty()) null else elvia.navi.routing.DrivenRoads(rr.router.g, l) }
    /** 경로 카드의 한 줄: 지나는 보호구역 수, 이전에 간 길인지 */
    private fun noteOf(r: Route): String { val rt = rerouter?.router ?: return ""; return runCatching { listOfNotNull(rt.schools?.count(r)?.let { if (it == 0) "어린이 보호구역 없음" else "어린이 보호구역 ${it}곳" }, rt.driven?.let { if (it.share(r) >= 0.9) "간 적 있는 길" else null }).joinToString(" · ") }.getOrDefault("") }
    /** 보호구역 회피·이전에 간 길을 쓰다가 다른 종류를 고르면 되돌림 */
    private fun pickedMode(m: elvia.navi.routing.RouteMode?) { val rr = rerouter
        if (m != null) { rr?.mode = m; if (m != elvia.navi.routing.RouteMode.FAMILIAR) prefs.routeMode = m.name }   // '이전에 간 길'은 그 목적지에만
        else if (rr?.mode?.own == true) { rr.mode = elvia.navi.routing.RouteMode.RECOMMEND; prefs.routeMode = rr.mode.name } }
    private var jKey: Pair<Route, Int>? = null; private var jPic: elvia.navi.routing.Junction? = null
    private fun junctionTick(r: Route, n: elvia.navi.guidance.Instruction?, d: Double, kmh: Double) {
        if (n == null || !prefs.junctionView || !onRouteNow || st.arrived) { st.junction = null; return }
        val key = r to n.fromIdx
        if (jKey != key && d < 900) { jKey = key; jPic = null; val rt = rerouter?.router; if (rt != null) roadExec.execute {
            val p = runCatching { if (elvia.navi.routing.Junction.worth(rt.g, rt, r, n.fromIdx, n.sign)) elvia.navi.routing.Junction.build(rt.g, r, n.fromIdx) else null }.onFailure { Log.w("ELVIA", "junction: $it") }.getOrNull()
            ui.post { if (jKey == key) jPic = p } } }
        st.junction = jPic.takeIf { jKey == key && d < (kmh / 3.6 * 14).coerceIn(250.0, 500.0) }
    }
    private fun hazardTick(r: Route, f: Simulator.SimFix, gs: elvia.navi.guidance.GuidanceState) {
        if (hazardRoute !== r) { hazardRoute = r; hazards = emptyList(); navi.setSpots(emptyList()); tolls = emptyList(); hazardTalk.reset(); tollTalk.reset(); val x = hazardIndex
            if (x == null) hazardRoute = null else roadExec.execute { val l = runCatching { x.along(r) }.getOrDefault(emptyList()); ui.post { if (hazardRoute === r) { val (a, b) = l.partition { it.kind in elvia.navi.guidance.HazardIndex.TOLL }; tolls = elvia.navi.guidance.TollTalk.merge(a); hazards = b; spotsShow(r); Log.i("ELVIA", "warn on route ${l.size}") } } } }
        if (!onRouteNow || st.arrived) { st.warnChip = null; return }
        val turnSoon = gs.next != null && gs.distanceToNextM < 120   // 회전 직전에는 화면으로만
        val sec = System.currentTimeMillis() / 1000; val off = hazardOff(); askSky(hazards.filter { it.kind !in off && it.end > gs.progressM && it.s < gs.progressM + 40_000 }.flatMap { it.at })
        val o = hazardTalk.step(hazards.filter { sky.say(it, sec) != elvia.navi.guidance.SpotWeather.Say.NO }, gs.progressM, f.speedKmh, mono(), turnSoon || talking() || !canTalk(), hazardOff()) { sky.say(it, sec) != elvia.navi.guidance.SpotWeather.Say.YES }
        o.say?.let { speak(it) }
        val q = if (prefs.tollGuide) tollTalk.step(tolls, gs.progressM, f.speedKmh, if (elvia.navi.guidance.TollCar.big(prefs.carType) && prefs.hipass == "yes") "any" else prefs.hipass, o.say != null || turnSoon || talking() || !canTalk() || prefs.guideItems == "cam") else null
        st.warnChip = q?.chip ?: o.chip; q?.say?.let { speak(it) }
    }
    /** 0.2.47 상습 결빙 구간의 지금 날씨. 15초마다 살펴 오래된 곳만 한꺼번에 묻고, 실패하면 5분 쉰다 */
    private val sky = elvia.navi.guidance.SpotWeather(); private var skyAt = -1_000_000L; @Volatile private var skyWait = 0L
    private fun askSky(route: List<LatLon>?, me: LatLon? = null) { val now = mono(); if (now - skyAt < 15_000 || now < skyWait) return; val off = hazardOff(); if ("ice" in off && "flood" in off) return; skyAt = now
        val x = hazardIndex ?: return; val keys = sky.stale(route ?: x.near(me ?: return, off), System.currentTimeMillis() / 1000); if (keys.isEmpty()) return
        skyWait = now + 60_000; Thread { val w = fetchSky(keys); if (w == null) skyWait = mono() + 300_000 else { sky.put(keys, w, System.currentTimeMillis() / 1000); skyWait = 0 } }.start() }
    private fun fetchSky(keys: List<String>): List<elvia.navi.guidance.RoadWeather>? = runCatching {
        val c = java.net.URL(elvia.navi.guidance.RoadWeather.url(keys)).openConnection() as java.net.HttpURLConnection; c.connectTimeout = 6000; c.readTimeout = 8000
        try { check(c.responseCode == 200) { "HTTP ${c.responseCode}" }; elvia.navi.guidance.RoadWeather.parse(c.inputStream.bufferedReader().readText()).also { check(it.size == keys.size) { "개수 ${it.size}" } } } finally { c.disconnect() }
    }.onFailure { Log.w("ELVIA", "sky: ${it.message}") }.getOrNull()

    // ── 0.2.48 앞쪽 정체 · 가는 길 날씨 · 고속도로 목록 · 목적지 주차장 · 사고와 공사 · 주행 기록 · 쉬어 가기 ──
    @Volatile private var roadStops: elvia.navi.guidance.RoadStops? = null
    private var jams: List<elvia.navi.guidance.Jam> = emptyList(); private val jamTalk = elvia.navi.guidance.JamTalk()
    private val wx = HashMap<String, Pair<elvia.navi.guidance.RoadWeather, Long>>()   // 지역 날씨 (화면 스레드에서만)
    private var skySpans: List<elvia.navi.guidance.RouteSky.Span> = emptyList(); private val skyTalk = elvia.navi.guidance.SkyTalk(); private var routeSkyAt = -1_000_000_000L; private var destSkySay: String? = null; private var destSkyFor: LatLon? = null
    private var xRoute: Route? = null; private var xFrom = 0L; private var stopsOf: List<elvia.navi.guidance.RoadStop> = emptyList(); private val stopView = elvia.navi.guidance.RoadStopView()
    private var parkFor: LatLon? = null
    private lateinit var its: kr.elvia.navi.data.ItsRoad; private var events: List<elvia.navi.guidance.RoadEvent> = emptyList(); private val eventTalk = elvia.navi.guidance.EventTalk(); private var eventAt = -1_000_000_000L

    /** 지금 자리부터 목적지까지의 날씨. 40분 안에 받은 것은 다시 묻지 않음 */
    private fun routeSky(r: Route, from: Double, remainS: Int, done: (List<elvia.navi.guidance.RouteSky.Stop>, Map<String, elvia.navi.guidance.RoadWeather>) -> Unit) {
        if (!prefs.routeSky) return
        val sec = System.currentTimeMillis() / 1000; val stops = elvia.navi.guidance.RouteSky.stops(r, from, remainS, sec); val need = stops.map { it.key }.distinct().filter { sec - (wx[it]?.second ?: 0L) > 2400 }
        fun give() = done(stops, stops.mapNotNull { t -> wx[t.key]?.let { t.key to it.first } }.toMap())
        if (need.isEmpty()) { give(); return }
        if (mono() < skyWait) return
        Thread { val w = fetchSky(need); ui.post { if (isDestroyed) return@post
            if (w == null) skyWait = mono() + 300_000 else { if (wx.size > 300) wx.clear(); need.zip(w).forEach { (k, v) -> wx[k] = v to sec }; give() } } }.start()
    }
    private fun shortSky(x: elvia.navi.guidance.RoadWeather.Sky) = "${x.temp}° " + when (x.kind) { "rain" -> "비"; "drizzle" -> "이슬비"; else -> x.word }

    private fun extrasTick(r: Route, f: Simulator.SimFix, gs: elvia.navi.guidance.GuidanceState) {
        val now = mono()
        if (xRoute !== r) { xRoute = r; xFrom = now; stopsOf = emptyList(); events = emptyList(); eventTalk.reset(); jamTalk.reset(); eventAt = -1_000_000_000L; routeSkyAt = -1_000_000_000L; skySpans = emptyList(); stopsBuild(r) }
        offer?.let { if (it.on !== r) dropOffer() }
        val turnSoon = gs.next != null && gs.distanceToNextM < 300; val busy = turnSoon || talking() || !canTalk() || st.arrived || !onRouteNow; val quiet = prefs.guideItems == "cam"
        var said = false; fun tell(s: String?) { if (s != null && !said) { said = true; speak(s) } }
        // 사고·공사(키가 있을 때) → 정체
        if (keys.hasIts && prefs.itsGuide && now - eventAt > 5 * 60_000) { eventAt = now; eventsLoad(r, gs.progressM) }
        val e = if (prefs.itsGuide) eventTalk.step(events, gs.progressM, f.speedKmh, busy) else null; tell(e?.say)
        val j = if (prefs.jamGuide && onRouteNow) jamTalk.step(jams, gs.progressM, f.speedKmh, now, busy || said || quiet) else null; tell(j?.say)
        st.jamChip = if (st.arrived) null else e?.chip ?: j?.chip
        // 날씨: 30분마다 새로. 못 받으면 5분 뒤에 다시
        if (prefs.routeSky && now - routeSkyAt > 30 * 60_000) { routeSkyAt = now - 25 * 60_000
            routeSky(r, gs.progressM, (gs.remainingS * etaK).roundToInt()) { stops, w -> if (route === r && w.isNotEmpty()) { routeSkyAt = mono(); skySpans = elvia.navi.guidance.RouteSky.spans(stops, w)
                st.destSky = stops.last().let { w[it.key]?.sky(it.at) }?.let { shortSky(it) } ?: ""; destSkySay = elvia.navi.guidance.RouteSky.destSay(stops, w) } } }
        if (!prefs.routeSky && st.destSky.isNotEmpty()) { st.destSky = ""; skySpans = emptyList() }
        if (prefs.routeSky && !quiet) { tell(skyTalk.step(skySpans, gs.progressM, now, busy || said))
            val d = dest; if (!busy && !said && destSkySay != null && d != null && destSkyFor?.let { Route.dist(it, d) < 500 } != true && now - xFrom > 20_000 && gs.remainingM > 2000) { destSkyFor = d; tell(destSkySay) } }
        // 고속도로에서 앞으로 나올 곳
        st.stops = if (!prefs.roadStops || st.arrived || !onRouteNow) emptyList() else stopView.step(stopsOf, gs.progressM, f.speedKmh, now).map { kr.elvia.navi.ui.StopRow(it.kind, it.name, fmt(it.s - gs.progressM).let { (a, b) -> "$a$b" }, it.exit) }
        // 도착 전 주차장
        val d = dest
        if (prefs.parkSuggest && !st.arrived && d != null && gs.remainingM in 250..1500 && parkFor?.let { Route.dist(it, d) < 100 } != true && viaPoint == null && "주차" !in destName && st.nearbyTitle.isBlank() && st.routeOptions.isEmpty() && st.voice == 0 && !st.searching && !st.panelOpen && st.faster == null && !turnSoon) { parkFor = d; parkShow(d) }
        restTick(busy || said)
    }
    private var restAt = 0L
    private fun restTick(busy: Boolean) { if (sim != null || mono() - restAt < 5000) return; restAt = mono(); if (prefs.restAlarm) restTalk.step(driveLog.sinceRest, busy || talking() || !canTalk())?.let { speak(it) } }
    private val restTalk = elvia.navi.guidance.RestTalk()

    private fun stopsBuild(r: Route) { val x = roadStops ?: return; val rest = safety?.rest.orEmpty(); val lines = tollLines
        roadExec.execute { val l = runCatching {
            val named = lines.map { it.split('\t') }.filter { it.size > 3 && it[3].isNotBlank() }.map { LatLon(it[1].toDouble(), it[2].toDouble()) to it[3].replace(Regex("\\s*TG$"), "").trim() }
            val t = elvia.navi.guidance.TollTalk.merge(hazardIndex?.along(r).orEmpty().filter { it.kind in elvia.navi.guidance.HazardIndex.TOLL }).map { h -> val p = r.coords[idxOf(r, h.s)]
                h.s to (named.minByOrNull { Route.dist(it.first, p) }?.takeIf { Route.dist(it.first, p) < 400 }?.second ?: "") }
            x.along(r, rest.map { elvia.navi.guidance.RoadStops.Spot(it.kind, LatLon(it.lat, it.lon), it.name.ifBlank { if (it.kind == "shelter") "졸음쉼터" else "휴게소" }) }, t) }.onFailure { Log.w("ELVIA", "stops: $it") }.getOrDefault(emptyList())
            ui.post { if (xRoute === r) { stopsOf = l; Log.i("ELVIA", "road stops ${l.size}") } } } }

    /** 목적지 둘레 600m 안의 주차장. 25초 동안 보여 주고 고르지 않으면 닫음 */
    private fun parkShow(d: LatLon) { val px = poi ?: return
        Thread { val l = px.around("parking", d, 600.0, 5); ui.post { if (l.isEmpty() || !st.guiding || st.arrived || st.nearbyTitle.isNotBlank() || st.routeOptions.isNotEmpty()) return@post
            st.nearby = l.map { (p, m) -> kr.elvia.navi.data.SearchResult(p.name.ifBlank { "주차장" }, "목적지까지 걸어서 ${fmt(m).let { it.first + it.second }}", p.lat, p.lon) }
            st.nearbyTitle = PARK_TITLE; speak("목적지 주변 주차장을 화면에 표시했습니다."); ui.removeCallbacks(parkHide); ui.postDelayed(parkHide, 25_000) } }.start() }
    private val parkHide = Runnable { if (st.nearbyTitle == PARK_TITLE) closePanels() }
    private fun parkAt(v: kr.elvia.navi.data.SearchResult) { val rr = rerouter ?: return
        val to = LatLon(v.lat, v.lon); val from = curPos ?: here(); val hd = if (sim != null) -1.0 else heading(); st.rerouting = true; val gen = ++routeGen
        Thread { val (r0, on) = findRoute(rr, from, to, null, hd, 6000); val nr = r0?.let { runCatching { rr.annotateLimits(it) }.getOrDefault(it) }
            ui.post { if (gen != routeGen) return@post; st.rerouting = false
                if (nr == null) { voiceSay("${v.name}까지 가는 길을 찾지 못했어요", "원래 목적지로 계속 안내해요.", 6000); return@post }
                parkFor = to; destAt = to; viaPoint = null; destName = v.name; speak("주차장 경로로 안내합니다."); startGuidanceKeepingDest(nr, to, on?.traffic ?: emptyList()) } }.start() }

    /** 앞쪽 40km 의 사고·공사 (국가교통정보센터 키) */
    private fun eventsLoad(r: Route, at: Double) { val (a, b) = boxOf(r, at, 40_000.0)
        Thread { val l = its.events(a, b) ?: return@Thread; val on = elvia.navi.guidance.ItsData.along(r, l, { it.at }, 40.0, true, at, at + 42_000).map { (e, s) -> e.copy(s = s) }
            ui.post { if (route === r) { events = on; Log.i("ELVIA", "road events ${on.size}/${l.size}") } } }.start() }
    private fun boxOf(r: Route, at: Double, m: Double): Pair<LatLon, LatLon> { val p = r.coords.subList(idxOf(r, at), (idxOf(r, at + m) + 2).coerceAtMost(r.coords.size)); return LatLon(p.minOf { it.lat } - 0.003, p.minOf { it.lon } - 0.003) to LatLon(p.maxOf { it.lat } + 0.003, p.maxOf { it.lon } + 0.003) }

    private var cctvs: List<Pair<elvia.navi.guidance.RoadCctv, Double>> = emptyList(); private var cctvI = 0; private var cctvGen = 0
    private val cctvOff = Runnable { cctv(0) }
    /** 0 닫기 · 1 열기 · 2 다음 · 3 이전. 1분 동안 만지지 않으면 저절로 닫힘 */
    override fun cctv(op: Int) { ui.removeCallbacks(cctvOff)
        if (op == 0) { cctvGen++; st.cctv = null; cctvs = emptyList(); return }
        ui.postDelayed(cctvOff, 60_000)
        if (op != 1) { if (cctvs.isNotEmpty()) { cctvI = (cctvI + (if (op == 2) 1 else cctvs.size - 1)) % cctvs.size; cctvShow() }; return }
        if (!keys.hasIts) { st.cctv = kr.elvia.navi.ui.CctvView("도로 CCTV", "", "", "설정 → 차량·계정에서 국가교통정보센터 키를 넣으면 볼 수 있어요"); return }
        val gen = ++cctvGen; val r = route.takeIf { st.guiding }; val at = progressM; val me = curPos ?: here(); st.cctv = kr.elvia.navi.ui.CctvView("도로 CCTV", "", "", "가까운 CCTV를 찾는 중…")
        Thread { val (a, b) = if (r != null) boxOf(r, at, 30_000.0) else LatLon(me.lat - 0.08, me.lon - 0.1) to LatLon(me.lat + 0.08, me.lon + 0.1)
            val l = its.cctv(a, b); val near = l?.let { if (r != null) elvia.navi.guidance.ItsData.along(r, it, { c -> c.at }, 80.0, false, at, at + 30_000).map { (c, s) -> c to s - at } else it.map { c -> c to Route.dist(me, c.at) }.sortedBy { c -> c.second } }?.take(20)
            ui.post { if (gen != cctvGen || isDestroyed) return@post
                if (near.isNullOrEmpty()) { st.cctv = kr.elvia.navi.ui.CctvView("도로 CCTV", "", "", if (l == null) "받지 못했어요 (${its.lastError ?: "인터넷 확인"})" else "앞쪽 가까운 곳에 CCTV가 없어요"); return@post }
                cctvs = near; cctvI = 0; cctvShow() } }.start() }
    private fun cctvShow() { val (c, m) = cctvs[cctvI]; st.cctv = kr.elvia.navi.ui.CctvView(c.name, fmt(m).let { it.first + it.second }, c.url, "", cctvs.size) }

    private val logFile by lazy { java.io.File(filesDir, "drives.txt") }
    private val driveLog by lazy { elvia.navi.guidance.DriveLog(runCatching { logFile.readLines() }.getOrDefault(emptyList()).asSequence()) }; private var logAt = 0L
    private fun logSave() { if (!prefs.driveLog) return; val l = driveLog.lines(); logAt = mono(); Thread { synchronized(logFile) { runCatching { val t = java.io.File(logFile.path + ".new"); t.writeText(l.joinToString("\n")); t.renameTo(logFile) }.onFailure { Log.w("ELVIA", "drive log: $it") } } }.start() }
    private fun logFix(p: LatLon, kmh: Double) { val end = driveLog.add(p, kmh, mono(), System.currentTimeMillis(), prefs.driveLog); if (end || (driveLog.now != null && mono() - logAt > 120_000)) logSave() }
    private fun drivesShow() { val now = driveLog.now.takeIf { prefs.driveLog }; val all = (driveLog.all + listOfNotNull(now?.takeIf { it.m >= 500 })).sortedByDescending { it.from }
        fun day(t: Long) = java.text.SimpleDateFormat("M월 d일(E) a h:mm", java.util.Locale.KOREAN).format(java.util.Date(t))
        fun km(m: Double) = "%.1fkm".format(m / 1000)
        st.drives = all.take(10).map { kr.elvia.navi.ui.DriveRow(day(it.from) + if (it === now) " · 달리는 중" else if (it.name.isNotBlank()) " · ${it.name}" else "", "${km(it.m)} · ${elvia.navi.ai.Say.duration((it.movingS / 60).toInt().coerceAtLeast(1))} 달림 · 평균 ${it.avg}km/h · 최고 ${it.top}km/h") }
        val c = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis; val m = all.filter { it.from >= c }
        st.driveSum = if (all.isEmpty()) "" else "이번 달 ${m.size}번 · ${km(m.sumOf { it.m })} · ${elvia.navi.ai.Say.duration((m.sumOf { it.movingS } / 60).toInt())}" }
    private fun usualShow() { fun c(t: Long) = Calendar.getInstance().apply { timeInMillis = t }
        st.usual = if (!prefs.driveLog) null else runCatching { driveLog.usual(System.currentTimeMillis(), lastFix?.pos, { c(it).get(Calendar.DAY_OF_WEEK) }, { c(it).let { x -> x.get(Calendar.HOUR_OF_DAY) * 60 + x.get(Calendar.MINUTE) } }) }.getOrNull()?.let { kr.elvia.navi.data.SearchResult(it.name, "이 시간에 자주 가는 곳", it.lat, it.lon) } }
    private fun hazardFree(f: Simulator.SimFix) {
        val sec = System.currentTimeMillis() / 1000; if (f.speedKmh > 10) askSky(null, f.pos)
        val o = hazardTalk.free(hazardIndex?.ahead(f.pos, if (lastGoodHeading >= 0) f.headingDeg else Double.NaN, (f.speedKmh / 3.6 * 8).coerceIn(80.0, 250.0))?.takeIf { sky.say(it, sec) != elvia.navi.guidance.SpotWeather.Say.NO }, f.speedKmh, mono(), talking() || !canTalk(), hazardOff()) { sky.say(it, sec) != elvia.navi.guidance.SpotWeather.Say.YES }
        st.warnChip = o.chip; o.say?.let { speak(it) }
    }
    /** 0.2.45 갈 차로를 말로: 회전 500~150m 앞에서 회전마다 한 번, 다른 말이 끝난 뒤에 */
    private fun sayLane(r: Route, n: elvia.navi.guidance.Instruction, d: Double) {
        val key = r to n.fromIdx
        if (!prefs.laneVoice || prefs.guideItems == "cam" || laneSaid == key || d > 500 || d < 150 || talking() || !canTalk()) return
        val l = laneCache ?: return; laneSaid = key; elvia.navi.routing.LaneIndex.say(l)?.let { speak(it) }
    }
    /** 0.2.45 다른 앱을 보는 동안의 작은 안내창 */
    private fun floatTick() {
        if (!away || !st.guiding || st.arrived || st.distText.isBlank()) { floatTurn.hide(); return }
        floatTurn.show(FloatInfo(st.sign, st.distText, st.distUnit, st.street, "${st.eta} 도착 · ${st.remainMin}", st.cameraChip?.takeIf { st.cameraAlert } ?: st.warnChip, st.limit?.let { st.speed > it } == true))
    }
    private val hideFloatAsk = Runnable { st.floatAsk = false }
    override fun floatAnswer(yes: Boolean) { st.floatAsk = false; prefs.floatAsked = 9; if (yes) setting("floatTurn", "true") else prefs.floatTurn = false; st.settingsRev++ }
    private fun safetyTick(f: Simulator.SimFix) {
        val sx = safety ?: return; val now = mono()
        val kinds = buildSet { if (prefs.zoneChild) add("child"); if (prefs.zoneSenior) { add("senior"); add("disabled") } }
        val z = if (kinds.isEmpty()) null else sx.zoneAt(f.pos, if (zoneKind != null) 360.0 else 300.0, kinds)   // 나갈 때는 조금 더 멀리서 (깜빡임 방지)
        val entered = zoneKind == null && z != null   // 보호구역이 이어지는 동안(학교가 여러 개)엔 다시 말하지 않음
        zoneKind = z?.first?.kind
        st.zoneChip = z?.let { kr.elvia.navi.data.SafetyIndex.zoneLabel(it.first.kind) }
        // 시속 80km 넘게 달리면(고속도로·고가) 근처 학교 때문에 말하지 않음
        if (z != null && entered && f.speedKmh in 10.0..80.0 && now - (spoken[z.first.id] ?: 0L) > 10 * 60_000) {
            spoken[z.first.id] = now
            cue(elvia.navi.ai.Cue.ZONE, "cam_approach", 500) { speak("${kr.elvia.navi.data.SafetyIndex.zoneLabel(z.first.kind)}입니다. 속도를 줄여 주세요.") }
        }
        if (f.speedKmh > 60) {
            val rk = buildSet { if (prefs.restServices) add("services"); if (prefs.restShelter) add("shelter") }
            sx.restAhead(f.pos, f.headingDeg, kinds = rk)?.let { (s, d) ->
                if (now - (spoken[s.id] ?: 0L) > 30 * 60_000) { spoken[s.id] = now
                    val km = if (d >= 1000) "${"%.0f".format(d / 1000)}킬로미터" else "${((d / 100).roundToInt() * 100)}미터"
                    speak("$km 앞에 ${elvia.navi.ai.Say.i(s.name + if (s.kind == "shelter" && !s.name.contains("쉼터")) " 쉼터" else "")} 있어요.") }
            }
        }
    }
    /** 보호구역 안에서 제한속도를 모르면 어린이 30km/h로 봄 */
    private fun zoneLimit(lim: Int?): Int? = lim ?: if (zoneKind == "child" && (lastFix?.speedKmh ?: 0.0) < 70) 30 else null   // 빠른 도로가 학교 옆을 지날 때 30km/h 경고가 울리지 않게

    /** 진행 방향: 실제로 달리면서 얻은 방향이 있을 때만 (없으면 -1 = 어느 쪽으로든 출발 가능) */
    private fun heading(): Double = if (lastGoodHeading >= 0) lastFix?.headingDeg ?: -1.0 else -1.0
    private fun graphMsg() = when (graphState) {
        "loading" -> "도로망을 불러오는 중이에요(처음엔 몇 초 걸려요). 다 되면 바로 경로를 계산해요."
        "failed" -> "도로망 파일을 읽지 못했어요. 받기 화면에서 도로망을 다시 받아 주세요."
        else -> "도로망 데이터가 아직 없어요. 지도 데이터를 다 받은 뒤에 경로를 계산할 수 있어요."
    }

    /** 0.2.25 경로가 없거나 벗어났을 때: 달리는 도로의 가운데 선에 붙여서 이어 움직임. 도로 고르기는 뒤에서 계산 */
    private val roadExec = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val roadBusy = java.util.concurrent.atomic.AtomicBoolean(false)
    private var roadLine: elvia.navi.routing.RoadLine? = null; private var roadOf: elvia.navi.routing.Router? = null; private var driveSeq = 0
    private fun driveFree(f: Simulator.SimFix) {
        val mps = f.speedKmh / 3.6; val hd = if (f.headingDeg.isNaN()) 0.0 else f.headingDeg; val seq = ++driveSeq
        fun raw() { val (l, a) = elvia.navi.guidance.CarMotion.straight(f.pos, hd, mps); navi.drive(l, a, mps) }
        val rt = rerouter?.router ?: return raw()
        if (!roadBusy.compareAndSet(false, true)) return
        val good = if (lastGoodHeading >= 0 || sim != null) hd else -1.0; val acc = lastAcc
        val ok = runCatching { roadExec.execute {
            val l = runCatching {
                if (roadOf !== rt) { roadOf = rt; roadLine = elvia.navi.routing.RoadLine(rt) }
                roadLine?.on(f.pos.lat, f.pos.lon, good, f.speedKmh, acc, mono())
            }.getOrNull()
            roadBusy.set(false)
            ui.post { if (seq == driveSeq && !isDestroyed) { if (l != null) navi.drive(l.pts, l.along, mps) else raw() } }
        } }.isSuccess
        if (!ok) { roadBusy.set(false); raw() }
    }

    /** 목적지 없이 주행: 지도 따라가기 + 속도·단속카메라 */
    private fun freeDrive(f: Simulator.SimFix) {
        driveFree(f)
        camTick(f); camChip(); safetyTick(f); hazardFree(f); restTick(false)
        showSpeed(f.speedKmh); st.limit = zoneLimit(camLimit())
        // 보호구역이라 30으로 '가정'한 값으로는 경고음을 울리지 않음 (학교 옆 큰길에서 계속 울렸음). 표시만 함
        speedBeep(f, warnLimit(null))
        val now = mono()
        navi.storeSpeed(f.speedKmh)
        if (prefs.autoZoom) navi.zoomAim = speedZoom(f.speedKmh, null) else navi.zoomAim = 0.0
        followAgain(f, 20_000)
        // 0.2.16 목적지 없이 달릴 때도 다른 앱을 띄우면 카메라 안내가 끊기지 않게
        if (f.speedKmh > 10) { lastMoveAt = now; if (!safeService && wakeVisible) { safeService = true; NaviService.start(this, "단속카메라·과속을 알려 드려요", safe = true) } }
    }
    private var lastMark = 0L
    private var safeService = false; private var lastMoveAt = 0L
    private fun endBackgroundWatch() { safeService = false }   // 길안내 서비스가 이어받음
    /** 속도별 배율 보정. 회전 200m 앞에서는 가깝게 */
    private fun speedZoom(kmh: Double, nextM: Int?): Double = when { nextM != null && nextM < 200 -> 0.3; kmh > 90 -> -1.1; kmh > 60 -> -0.6; else -> 0.0 }
    /** 손으로 지도를 옮긴 뒤 달리는 중에 가만히 두면 저절로 내 차로 돌아감 */
    private fun followAgain(f: Simulator.SimFix, waitMs: Long) {
        if (!navi.following && f.speedKmh > 10 && android.os.SystemClock.uptimeMillis() - navi.lastGestureAt > waitMs && !st.showSettings && !st.panelOpen && !st.searching && st.preview.isBlank() && st.place == null && !st.mapPick) recenter()
    }

    private var lastNext: Triple<Route, elvia.navi.guidance.Instruction, Int>? = null   // "다음 신호에서 어디로 가?"에 답할 값
    private fun tick(f: Simulator.SimFix, inTunnel: Boolean = false) {
        val r = route ?: return; val g = guidance ?: return
        // 방향은 실제로 달리며 얻었을 때만 넘김 (정차·출발 직후의 엉뚱한 방향으로 판단하지 않게)
        val (gs, anns) = g.update(f.pos, f.speedKmh, if (sim != null || inTunnel || lastGoodHeading >= 0) f.headingDeg else Double.NaN)
        onRouteNow = gs.offRouteM < 30 && !gs.wrongWay
        navi.storeSpeed(f.speedKmh)
        if (prefs.autoZoom) navi.zoomAim = speedZoom(f.speedKmh, gs.next?.let { gs.distanceToNextM }) else navi.zoomAim = 0.0
        followAgain(f, 10_000)
        progressM = gs.progressM; curPos = f.pos; keepTrip()
        anns.forEach { a ->
            if (prefs.guideItems == "cam" && a.instruction.sign != 4) return@forEach   // 단속 정보만: 회전 안내는 말하지 않음(화면에는 표시)
            val txt = if (!prefs.autoEnd) a.text.replace(" 안내를 종료합니다.", "") else a.text   // 자동 종료를 껐으면 '종료합니다'라고 하지 않음
            // 0.2.8: '잠시 후'·300m 회전 안내는 앞에 쌓인 긴 안내(휴게소·재탐색 등)를 끊고 바로 말함(회전을 지난 뒤에 나오지 않게)
            if (a.stageM == 0 && a.instruction.sign != 4) cue(elvia.navi.ai.Cue.TURN, "turn_soon", 450) { speak(txt, urgent = true) } else speak(txt, urgent = a.stageM in 1..300)
        }
        if (prefs.guideItems != "cam" && prefs.guideVolume > 0f) g.ahead?.let { x -> studioPlan(x)?.let { studio.prime(it) } ?: guideVoice?.prime(spoken(x)) }   // 0.2.40 다음 회전 안내를 미리 만들어 둠
        camTick(f); safetyTick(f); hazardTick(r, f, gs); junctionTick(r, gs.next, gs.distanceToNextM.toDouble(), f.speedKmh); extrasTick(r, f, gs)
        if (sim == null && !inTunnel && !st.gpsLost && lastAcc <= 30 && prefs.keepTrips) synchronized(tripLock) { trips.add(f.pos) }
        // 화면 값
        showSpeed(f.speedKmh); st.limit = zoneLimit(camLimit() ?: gs.speedLimit)   // 단속카메라 제한속도가 가장 정확
        lastNext = gs.next?.let { Triple(r, it, gs.distanceToNextM) }
        mapMarks(r, gs, f)
        gs.next?.let { n ->
            st.sign = n.sign
            val (dt, du) = fmt(gs.distanceToNextM.toDouble()); st.distText = dt; st.distUnit = du
            st.street = n.levelText ?: n.street.ifBlank { n.action }
            val prevStart = r.instructions.lastOrNull { it.fromIdx < n.fromIdx && it.sign != 0 }?.let { r.cum[it.fromIdx] } ?: 0.0
            val seg = (r.cum[n.fromIdx.coerceIn(0, r.coords.size - 1)] - prevStart).coerceAtLeast(1.0)
            st.progress = (1 - gs.distanceToNextM / seg).toFloat()
            // 차선 안내: 회전 500m(또는 40초) 안에서, 회전 직전 도로에 차선 정보가 있을 때만
            val near = gs.distanceToNextM < maxOf(500.0, f.speedKmh / 3.6 * 40)
            if (near && prefs.laneGuide) {
                val key = r to n.fromIdx
                if (laneKey != key) { laneKey = key; laneCache = runCatching { rerouter?.let { rr -> laneIndex?.forTurn(rr.router, r, n) } }.getOrNull() }
                st.lanes = laneCache ?: emptyList(); sayLane(r, n, gs.distanceToNextM.toDouble())
            } else if (st.lanes.isNotEmpty()) st.lanes = emptyList()
            val nextAfter = r.instructions.firstOrNull { it.fromIdx > n.fromIdx && it.sign != 0 }
            if (nextAfter != null && nextAfter.sign != 4) {
                st.thenSign = nextAfter.sign
                st.thenDist = fmt(r.cum[nextAfter.fromIdx.coerceIn(0, r.coords.size - 1)] - r.cum[n.fromIdx.coerceIn(0, r.coords.size - 1)]).let { "${it.first} ${it.second}" }
                st.thenStreet = nextAfter.street.ifBlank { nextAfter.action }
            } else st.thenSign = null
        }
        lastRawS = gs.remainingS; val remS = (gs.remainingS * etaK).roundToInt()   // 0.2.48 지금 교통으로 다시 맞춘 남은 시간
        val mins = (remS / 60.0).roundToInt().coerceAtLeast(1); lastRemainS = remS; liveTrafficCheck()
        val cal = Calendar.getInstance().apply { add(Calendar.SECOND, remS) }
        val h = cal.get(Calendar.HOUR_OF_DAY)
        st.eta = "${if (h < 12) "오전" else "오후"} ${if (h % 12 == 0) 12 else h % 12}:${"%02d".format(cal.get(Calendar.MINUTE))}"
        st.remainMin = "${elvia.navi.ai.Say.duration(mins)} 남음"
        st.remainDist = if (gs.remainingM >= 10_000) "${(gs.remainingM / 1000.0).roundToInt()} km" else "%.1f km".format(gs.remainingM / 1000.0)
        st.tripProgress = (gs.progressM / r.length.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
        st.remain = "${elvia.navi.ai.Say.duration(mins)} · ${"%.1f".format(gs.remainingM / 1000.0)} km"
        camChip(); floatTick()
        if (gs.arrived && !st.arrived) { cue(elvia.navi.ai.Cue.ARRIVE, "arrive", 0); NaviService.stop(this); clearTrip(); st.junction = null; dropOffer(); st.jamChip = null; st.stops = emptyList(); cctv(0); navi.setTurn(emptyList())
            if (sim == null && prefs.driveLog) dest?.let { driveLog.arrived(destName, it); logSave() }
            if (sim == null && prefs.keepTrips) dest?.let { d -> synchronized(tripLock) { if (trips.finish(d, System.currentTimeMillis())) saveTrips() } }
            if (prefs.autoEnd) ui.postDelayed({ if (st.guiding && st.arrived) endGuidance() }, 7000) }
        // 알림 (뒤로 가 있어도 다음 안내가 보이게)
        val note = "${st.distText}${st.distUnit} ${st.street} · ${st.eta} 도착"
        if (st.guiding && !gs.arrived && !st.arrived && note != lastNotify && mono() - lastNotifyAt > 3000) { lastNotify = note; lastNotifyAt = mono(); NaviService.update(this, note) }
        st.arrived = st.arrived || gs.arrived
        speedBeep(f, warnLimit(gs.speedLimit))   // 가정한 30km/h로는 울리지 않음
        if (!st.arrived) checkOffRoute(f, gs, inTunnel)   // 도착한 뒤에는 목적지로 다시 찾지 않음
        // 0.2.25 경로 선을 따라 끊기지 않게 이동. 경로를 벗어났으면 실제로 달리는 도로에 붙임
        if (gs.offRouteM > 25 || gs.wrongWay) driveFree(f)
        else { driveSeq++; val mps = f.speedKmh / 3.6; val (l, a) = elvia.navi.guidance.CarMotion.cut(r, gs.progressM, mps); navi.drive(l, a, mps) }
        val t = mono()
        if (t - lastRouteDraw > 400) {
            lastRouteDraw = t
            val i = idxOf(r, gs.progressM)
            navi.progress(r.coords, i, gs.snapped)
            if (gs.remainingM < 500 && t - lastMark > 2000) { lastMark = t; dest?.let { navi.markBuilding(it) } }
        }
        if (t - lastLog > 2000) { lastLog = t
            Log.i("ELVIA", "STATE s=${gs.progressM.roundToInt()} v=${st.speed} next=${st.sign}/${st.distText}${st.distUnit} ${st.street} cam=${st.cameraChip} eta=${st.eta} ${st.remain}") }
    }

    /** 지금 위치: 실제 GPS, 없으면(가상 기기) 서울시청 */
    private fun here(): LatLon = lastFix?.pos ?: approxPos ?: LatLon(37.5663, 126.9779)

    /** GPS를 잡기 전 대략 위치 (Wi-Fi·기지국·마지막으로 알던 위치). 지도·경로 출발점에만 쓰고 길안내 계산에는 안 씀 */
    private var approxPos: LatLon? = null
    private fun onApprox(loc: android.location.Location, how: String) {
        if (lastFix != null && mono() - lastGpsAt < 10_000) return
        if (loc.hasAccuracy() && loc.accuracy > 3000f) return
        approxPos = LatLon(loc.latitude, loc.longitude); st.approx = true
        Log.i("ELVIA", "APPROX location from $how acc=${if (loc.hasAccuracy()) loc.accuracy.roundToInt() else -1}")
        if (!st.guiding && lastFix == null) { navi.showIdle(approxPos!!); updateAddress(approxPos!!) }   // GPS를 한 번이라도 잡았으면 대략 위치로 지도를 튀게 하지 않음
    }

    private fun startGps() {
        val lm = getSystemService(LOCATION_SERVICE) as android.location.LocationManager
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION), 7); return
        }
        runCatching {
            lm.requestLocationUpdates(android.location.LocationManager.GPS_PROVIDER, 500L, 0f, gpsListener, android.os.Looper.getMainLooper())
            Log.i("ELVIA", "GPS on")
        }.onFailure { Log.w("ELVIA", "GPS unavailable: $it") }
        // GPS를 잡기 전에도 대략 위치가 보이게: 마지막으로 알던 위치, Wi-Fi·기지국 위치
        runCatching {
            listOf(android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER, android.location.LocationManager.PASSIVE_PROVIDER)
                .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
                .filter { System.currentTimeMillis() - it.time < 7L * 24 * 3600 * 1000 }.maxByOrNull { it.time }
                ?.let { onApprox(it, "last-known") }
        }
        runCatching {
            if (lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER))
                lm.requestLocationUpdates(android.location.LocationManager.NETWORK_PROVIDER, 5000L, 0f, netListener, android.os.Looper.getMainLooper())
            else Log.i("ELVIA", "network location off")
        }.onFailure { Log.w("ELVIA", "network location unavailable: $it") }
    }

    /**
     * 실제 GPS 한 점: 정확도 나쁜 점 버림(50m 넘음), 느릴 때(5km/h 아래) 방향은 이전 값 유지(정차 중 화살표 빙글빙글 방지),
     * 끊겼다 돌아오면 알림음
     */
    private var brgFrom: LatLon? = null; private var gpsSaid = false
    private fun onLocation(loc: android.location.Location) {
        // 0.2.8: 정확도 50~100m 점은 안내 중이면 진행 거리에만 쓰고 이탈 판단(재탐색)에는 쓰지 않음(빌딩 숲·터널 입구) — Ferrostar·MapLibre 방식 참고
        val weak = loc.hasAccuracy() && loc.accuracy > 50f
        if (weak && (loc.accuracy > 100f || !st.guiding)) { Log.i("ELVIA", "GPS drop acc=${loc.accuracy}"); return }
        lastAcc = if (loc.hasAccuracy()) loc.accuracy.toDouble() else 0.0
        val prev = lastFix?.pos
        // 방향: GPS 가 주면 그 값, 안 주면(일부 헤드유닛) 앞 위치→지금 위치로 계산. 5km/h 아래에선 이전 방향 유지
        val moved = prev?.let { Route.dist(it, LatLon(loc.latitude, loc.longitude)) } ?: 0.0
        // 0.2.8: 두 점 사이 실제 시간(초). 갱신 간격이 1초가 아닐 수 있음(5~10Hz 기기)
        val dt = if (lastLocNanos > 0 && loc.elapsedRealtimeNanos > lastLocNanos) (loc.elapsedRealtimeNanos - lastLocNanos) / 1e9 else 0.0
        // 0.2.8: 속도를 안 주는 헤드유닛은 이동 거리 ÷ 시간으로 계산(전에는 0 → 방향·과속 경고·재탐색이 안 됨)
        val kmh = if (loc.hasSpeed()) loc.speed * 3.6
            else if (prev != null && dt in 0.2..5.0) (moved / dt * 3.6).let { v -> (lastFix?.speedKmh ?: v) * 0.4 + v * 0.6 }.coerceIn(0.0, 250.0) else 0.0
        val gpsBrg = if (loc.hasBearing()) loc.bearing.toDouble()
            else brgFrom?.takeIf { Route.dist(it, LatLon(loc.latitude, loc.longitude)) > 3 }?.let { p -> (Math.toDegrees(Math.atan2((loc.longitude - p.lon) * Math.cos(Math.toRadians(p.lat)), loc.latitude - p.lat)) + 360) % 360 }
        LatLon(loc.latitude, loc.longitude).let { p -> if (brgFrom?.let { Route.dist(it, p) > 3 } != false) brgFrom = p }   // 0.2.26 자주 와도 3m 넘게 움직였을 때 방향을 잼
        // 속도는 있는데 위치가 그대로면 '얼어붙은' GPS (터널에서 일부 기기·가상 기기가 마지막 위치를 반복) → 끊긴 것으로 봄
        if (prev != null && loc.hasSpeed() && kmh > 15 && dt >= 0.4 && moved < kmh / 3.6 * dt * 0.1 && st.guiding) { Log.i("ELVIA", "GPS frozen (same position at ${kmh.roundToInt()} km/h)"); return }
        val hd = if (gpsBrg != null && kmh >= 5) gpsBrg.also { lastGoodHeading = it } else lastGoodHeading.takeIf { it >= 0 } ?: gpsBrg ?: 0.0
        val f = Simulator.SimFix(LatLon(loc.latitude, loc.longitude), kmh, hd, mono(), 0)
        if (st.gpsLost) { st.gpsLost = false; if (gpsSaid) cue(elvia.navi.ai.Cue.GPS_BACK, "gps_ok", 0) { speak("GPS가 다시 잡혔어요.") }; gpsSaid = false; Log.i("ELVIA", "GPS back after ${mono() - lastGpsAt} ms") }
        lastLocNanos = loc.elapsedRealtimeNanos
        lastGpsAt = mono(); lastFix = f; drPos = null; drSpeed = kmh; if (lastAcc in 0.1..20.0) { val n = carSpeed.samples; carSpeed.gps(kmh, android.os.SystemClock.uptimeMillis()); if (carSpeed.samples != n && carSpeed.samples % 10 == 0 || carSpeed.samples == 200 && ++carSave % 60 == 0) { prefs.carRatio = carSpeed.ratio.toFloat(); prefs.carLearned = carSpeed.samples } }; carState(); st.gpsWaiting = false; st.gpsFix = true; st.approx = false
        if (lastAcc <= 50) logFix(f.pos, kmh)
        if (st.guiding && sim == null) tick(f, inTunnel = weak) else if (!st.guiding) freeDrive(f)
        updateAddress(f.pos)
    }

    /** GPS 가 2초 넘게 끊기면(터널·지하차도) 경로를 따라 마지막 속도로 위치를 이어서 추정 */
    // 위치 리스너는 필드로 들고 있다가 화면이 사라지면 해제(지도 받은 뒤 다시 만들 때 옛 화면이 계속 위치를 받지 않게)
    /** 0.2.32 안드로이드 10은 아래 빈 함수들이 실제로 있어야 함: 없으면 위치를 껐다 켜거나 꺼진 채로 시작할 때 앱이 꺼짐(AbstractMethodError) */
    private class Fixes(val onFix: (android.location.Location) -> Unit) : android.location.LocationListener {
        override fun onLocationChanged(loc: android.location.Location) = onFix(loc)
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Deprecated("") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }
    private val gpsListener = Fixes { onLocation(it) }
    private val netListener = Fixes { onApprox(it, "network") }
    private var nightCheckAt = 0L
    private val gpsWatch = object : Runnable {
        override fun run() {
            ui.postDelayed(this, 500)
            // 주야간 '자동': 1분마다 시간 확인, 바뀌면 지도 색 전환
            val nowMs = mono(); if (st.showSettings) carState()
            if (nowMs - nightCheckAt > 60_000) { nightCheckAt = nowMs
                if (prefs.dayNight == "auto" && !intent.hasExtra("night")) { val n = autoNight(); if (n != st.night && mapReady) { st.night = n; reloadMapNow() } } }
            if (!st.guiding && lastGpsAt != 0L) {
                // 목적지 없이 달리다 GPS가 끊기면 마지막 속도가 화면에 그대로 멈춰 있었음 → 속도·카메라 표시를 치우고 '찾는 중'으로
                if (st.gpsFix && nowMs - lastGpsAt > 5000) { st.gpsFix = false; if (carSpeed.now() == null) { dial.reset(); st.speed = 0 }; activeCam = null; activeCamDist = Double.MAX_VALUE; camChip(); st.cameraChip = null; st.cameraAlert = false; Log.i("ELVIA", "GPS lost (free drive)") }
                if (safeService && !wakeVisible && nowMs - lastMoveAt > 10 * 60_000) { safeService = false; NaviService.stop(this@MainActivity) }   // 뒤에서 10분 넘게 서 있으면 끝냄
            }
            if (!st.guiding || sim != null || lastGpsAt == 0L) return
            val r = route ?: return; val g = guidance ?: return
            val gap = mono() - lastGpsAt
            if (gap < 2000) return
            if (!st.gpsLost) { st.gpsLost = true; gpsSaid = false; Log.i("ELVIA", "GPS lost → dead reckoning at ${lostSpeed().roundToInt()} km/h") }
            if (!gpsSaid && gap > 5000) { gpsSaid = true; cue(elvia.navi.ai.Cue.GPS_LOST, if (lostSpeed() > 20) "tunnel" else "gps_lost", 0) { speak("GPS가 잠깐 끊겼어요.") } }   // 0.2.33 2~3초씩 잠깐 끊길 때마다 소리가 나던 것
            val d0 = drPos ?: (progressM + lostSpeed() / 3.6 * (gap - 500) / 1000.0)   // 0.2.25 끊긴 2초 동안 간 거리도 더함(뒤로 물러나 보이던 것)
            // 0.2.8: 1분 넘으면 추정 멈춤. 0.2.16: 도로망에 터널로 적힌 구간이면 터널 끝까지(최대 10분) 이어 감 — 긴 터널에서 안내가 멈추던 것
            if (gap > 60_000 && (gap > 600_000 || !inTunnelAt(r, d0))) return
            // 0.2.8: 추정 위치로는 도착 처리하지 않음 — 목적지 60m 앞에서 멈춤(터널에서 GPS가 끊긴 채 '도착했습니다'·안내 종료 방지)
            val d = (d0 + lostSpeed() / 3.6 * 0.5).coerceAtMost(maxOf(d0, r.length - 60.0)); drPos = d
            val i = idxOf(r, d); val a = r.coords[i]; val b = r.coords[i + 1]
            val seg = (r.cum[i + 1] - r.cum[i]).coerceAtLeast(0.01); val k = ((d - r.cum[i]) / seg).coerceIn(0.0, 1.0)
            val p = LatLon(a.lat + (b.lat - a.lat) * k, a.lon + (b.lon - a.lon) * k)
            val brg = (Math.toDegrees(Math.atan2((b.lon - a.lon) * Math.cos(Math.toRadians(a.lat)), b.lat - a.lat)) + 360) % 360
            tick(Simulator.SimFix(p, lostSpeed(), brg, mono(), 0), inTunnel = true)
        }
    }

    /** 경로의 이 지점 도로가 터널인지 (기기 도로망 기준, 도로망이 없으면 false) */
    private fun inTunnelAt(r: Route, d: Double): Boolean {
        val rt = rerouter?.router ?: return false
        val i = idxOf(r, d); val a = r.coords[i]; val b = r.coords[i + 1]; val k = ((d - r.cum[i]) / (r.cum[i + 1] - r.cum[i]).coerceAtLeast(0.01)).coerceIn(0.0, 1.0)
        val brg = (Math.toDegrees(Math.atan2((b.lon - a.lon) * Math.cos(Math.toRadians(a.lat)), b.lat - a.lat)) + 360) % 360
        return runCatching { rt.snap(a.lat + (b.lat - a.lat) * k, a.lon + (b.lon - a.lon) * k, brg, 30.0)?.let { rt.g.isTunnel(it.edge) } }.getOrNull() == true
    }

    private fun askNotify() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 8)
    }
    override fun onRequestPermissionsResult(rc: Int, perms: Array<String>, res: IntArray) {
        super.onRequestPermissionsResult(rc, perms, res)
        if (rc == 7) { if (res.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED) { st.locationOk = true; startGps() }; askNotify() }
        if (rc == 9) {   // 처음 실행 안내에서 한꺼번에 물은 권한
            st.locationOk = checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (st.locationOk) startGps()
            if (st.onboardStep == 1) st.onboardStep = 2
        }
    }

    /** 현재 위치 주소 (네이버 Reverse Geocoding, 30초마다) */
    private fun updateAddress(p: LatLon) {
        val now = mono(); if (!keys.hasNaver || now - lastAddrAt < 30_000) return
        lastAddrAt = now
        Thread { naver.reverse(p.lat, p.lon)?.let { a -> ui.post { st.currentAddr = a } } }.start()
    }

    // 검색 화면
    private var searchGen = 0
    @Volatile private var exactTop = false   // 맨 위 결과가 말한 이름과 정확히 같은지 (음성으로 바로 안내해도 되는지)
    /** 같은 곳(200m 안, 이름 같음 또는 한쪽이 다른 쪽을 포함)이 여러 출처에서 겹치면 앞의 것만 */
    private fun dedupe(l: List<kr.elvia.navi.data.SearchResult>): List<kr.elvia.navi.data.SearchResult> {
        val out = ArrayList<kr.elvia.navi.data.SearchResult>()
        for (r in l) if (out.none { o -> kr.elvia.navi.data.NaverPlaces.meters(o.lat, o.lon, r.lat, r.lon) < 200 &&
                kr.elvia.navi.data.PlaceIndex.norm(o.name).let { a -> val b = kr.elvia.navi.data.PlaceIndex.norm(r.name); a.contains(b) || b.contains(a) } }) out += r
        return out
    }
    override fun search(q: String) {
        val query = q.trim(); if (query.isEmpty()) return
        st.searchBusy = true; st.searchMsg = ""; val sg = ++searchGen
        val along = route.takeIf { st.viaMode && st.guiding }; val alongIdx = along?.let { idxOf(it, progressM) } ?: 0   // 0.2.22 들를 곳은 지나온 곳이 아니라 앞쪽 경로 옆에서 먼저
        Thread {
            val p = here()
            // 주소 모양이면 주소 검색 먼저, 장소 이름이면 장소 검색 먼저. 둘 다 합쳐서 보여 준다.
            val address = kr.elvia.navi.data.NaverPlaces.addressLike(query)
            // 기기 안 장소 이름 색인을 먼저: 이름이 정확히 같은 곳(예: 대전역)을 맨 앞에
            val off = if (address) emptyList() else placeIdx?.find(query, p).orEmpty()
            val exact = off.filter { it.exact }.map { it.result }
            // 0.2.7: '주유소'·'주차장'처럼 종류만 찾으면 기기 안 주유소·충전소·주차장 색인에서 가까운 곳을 먼저(인터넷이 없어도 나옴)
            val kind = kr.elvia.navi.VoiceDest.kind(query)
            val poiKinds = when (kind) { "주유소" -> setOf("fuel"); "충전소", "전기차충전소" -> setOf("charging"); "주차장" -> setOf("parking"); else -> emptySet() }
            val poiNear = if (poiKinds.isEmpty()) emptyList() else poi?.near(poiKinds, p, along, alongIdx).orEmpty().map { (o, d) -> kr.elvia.navi.data.SearchResult(o.name, if (o.kind == "charging") "충전소" else o.brand, o.lat, o.lon, d) }
            val near = poiNear + off.filterNot { it.exact }.map { it.result }
            val onlineQuery = kr.elvia.navi.VoiceDest.nearbyQuery(query, st.currentAddr)
            // 인터넷 검색은 따로 돌리고 오래 기다리지 않음: 기기 지오코더는 시간 제한이 없어 응답이 안 오면 검색이 영영 멈췄음
            val geoRef = java.util.concurrent.atomic.AtomicReference<List<kr.elvia.navi.data.SearchResult>>(emptyList())
            val namedRef = java.util.concurrent.atomic.AtomicReference<List<kr.elvia.navi.data.SearchResult>>(emptyList())
            val online0 = Thread {
                runCatching { if (keys.hasNaver) geoRef.set(naver.geocode(query, p.lat, p.lon)) }
                runCatching { if (!(address && geoRef.get().isNotEmpty())) namedRef.set(placeSearch.search(onlineQuery, p.lat, p.lon)) }
            }.apply { isDaemon = true; start() }
            online0.join(if (exact.isNotEmpty()) 2500L else 7000L)
            if (online0.isAlive) Log.w("ELVIA", "SEARCH '$query' online timed out · offline ${off.size}")
            val geo = geoRef.get(); val named = namedRef.get()
            val online = if (address) geo + named else named + geo
            val res = dedupe(exact + (if (along != null) poiNear else emptyList()) + online + near).take(10)
            val top = exact.isNotEmpty() && res.firstOrNull() == exact.first()
            ui.post {
                if (sg != searchGen) return@post   // 더 나중에 한 검색이 있으면 옛 결과는 버림
                exactTop = top
                st.searchBusy = false; found = res; st.sortNear = false; st.results = res
                st.searchMsg = when {
                    res.isEmpty() && !keys.hasNaver -> "찾지 못했어요. 네이버 지도 키를 넣으면 주소로도 찾을 수 있어요. 설정 › 차량·계정에서 넣을 수 있어요."
                    res.isEmpty() && (naver.lastError != null || placeSearch.lastError != null) ->
                        "검색하지 못했어요 (${naver.lastError ?: placeSearch.lastError}). 인터넷과 키를 확인해 주세요."
                    res.isEmpty() -> "결과가 없어요. 도로명 주소나 조금 더 자세한 이름으로 검색해 주세요."
                    else -> ""
                }
                Log.i("ELVIA", "SEARCH '$query' -> geo ${geo.size} place ${named.size} (${naver.lastError} / ${placeSearch.lastError})")
                voiceResults(res)
            }
        }.start()
    }

    /** 마지막 검색의 원래(정확도) 순서. 지금 보이는 목록이 그 검색 결과일 때만 씀 */
    private var found: List<kr.elvia.navi.data.SearchResult> = emptyList()
    override fun sortResults(near: Boolean) { val now = st.results; if (st.sortNear == near && near) return; if (!st.sortNear || found.toSet() != now.toSet()) found = now
        st.sortNear = near; val l = if (near) found.sortedBy { it.distanceM ?: Double.MAX_VALUE } else found; st.results = l
        voiceChoose?.let { c -> if (c.size <= l.size && l.containsAll(c)) voiceChoose = l.take(VoiceDest.WORD.size) } }   // 말로 고르는 중이면 번호도 화면과 같게
    override fun pick(r: kr.elvia.navi.data.SearchResult) = pick(r, null)
    private fun pick(r: kr.elvia.navi.data.SearchResult, via: LatLon?, preview: Boolean = true, viaName: String = "") {
        if (voiceChoose != null) { voiceChoose = null; ui.removeCallbacks(listenChoice); recognizer?.cancel(); releaseAssistant()
            if (st.voice == 1 || st.voice == 3) { ui.removeCallbacks(hideVoice); ui.postDelayed(hideVoice, if (st.voice == 3 && st.voiceText.contains("안내해 드릴게요")) 7000 else 300); if (st.voice == 1) st.voice = 3 } }   // 0.2.7: 목록을 눌러 고르면 '몇 번째…' 말풍선이 남아 있지 않게
        if (st.viaMode) { st.viaMode = false; st.searching = false; st.panelOpen = false
            val pd = pvDest; if (st.preview.isNotBlank() && pd != null) { pick(pd, LatLon(r.lat, r.lon), true, r.name); return }   // 0.2.49 출발 전 경로 보기에서 들를 곳을 넣음
            addVia(r); return }
        if (st.savePlace.isNotBlank()) {   // 집·회사·즐겨찾기로 저장
            val kind = st.savePlace; val key = if (kind == "fav") r.name else kind
            places.setFavorite(key, elvia.navi.ai.Place(r.name, r.lat, r.lon, r.address))
            st.savePlace = ""; openSearch(false)
            speak(when (kind) { "home" -> "${elvia.navi.ai.Say.eul(r.name)} 집으로 저장했어요."; "work" -> "${elvia.navi.ai.Say.eul(r.name)} 회사로 저장했어요."; else -> "${elvia.navi.ai.Say.eul(r.name)} 즐겨찾기에 넣었어요." })
            return
        }
        placeGen++; val spot = st.place != null; if (spot) { st.place = null; navi.setPin(null) }   // 장소 카드는 어느 갈래로 끝나든 먼저 닫음 (검색 창과 겹치지 않게)
        // 도로망이 없으면 눈에 보이게 알린다(전에는 보이지 않는 곳에만 적혀 반응이 없어 보였음)
        val rr = rerouter ?: if (graphState == "ready") rerouter else null
        if (rr == null) run {
            if (spot) recenter(); st.searching = true; st.searchMsg = graphMsg()
            if (graphState == "loading") { pendingPick = r; speak("도로망을 불러오는 중이에요. 잠시 뒤 바로 안내할게요.") }
            else speak("경로를 계산할 수 없어요. 화면 안내를 봐 주세요.")
            return }
        // 위치를 전혀 모르면(서울시청에서 출발하는 엉뚱한 경로 대신) 위치를 잡을 때까지 기다리라고 알림
        if (lastFix == null && approxPos == null && !intent.getBooleanExtra("simdrive", false)) {
            if (spot) recenter(); st.searching = true; st.searchMsg = "아직 내 위치를 모르겠어요. GPS가 잡히면 다시 골라 주세요."; speak("내 위치를 잡은 뒤에 안내할게요."); return }
        st.searching = false; st.panelOpen = false; st.rerouting = true; rr.mode = runCatching { elvia.navi.routing.RouteMode.valueOf(prefs.routeMode) }.getOrDefault(elvia.navi.routing.RouteMode.RECOMMEND); naverOpt = optFor(rr.mode); val gen = ++routeGen   // 마지막에 고른 경로 종류를 기억
        if (st.preview.isNotBlank()) { val old = pvOpts.firstOrNull()?.route; clearPreview(); navi.setRoute(emptyList(), emptyList()); old?.let { navi.setTraffic(it, emptyList()) } }   // 들를 곳을 넣고 못 찾았을 때 지난 경로가 남지 않게
        val from = here(); val hd = heading()
        Thread {
            val t = mono()
            remember(rr, from, LatLon(r.lat, r.lon)); val (route0, online) = findRoute(rr, from, LatLon(r.lat, r.lon), via, hd, 6000)
            val note = route0?.let { noteOf(it) } ?: ""
            val route = route0?.let { runCatching { rr.annotateLimits(it) }.getOrDefault(it) }
            val ms = mono() - t
            Log.i("ELVIA", "ROUTE source=${if (online != null) "naver-traffic" else "on-device"} (${directions.lastError})")
            ui.post {
                if (gen != routeGen) return@post
                st.rerouting = false
                if (route == null) { if (!st.guiding) recenter(); st.searching = true; st.searchMsg = "${r.name}까지 경로를 찾지 못했어요."; speak("경로를 찾지 못했어요."); Log.w("ELVIA", "ROUTE failed to ${r.name}"); return@post }
                if (route.length < 30) { if (!st.guiding) recenter(); st.searching = true; st.searchMsg = "${elvia.navi.ai.Say.eun(r.name)} 바로 근처예요."; speak("목적지 바로 근처예요."); return@post }
                Log.i("ELVIA", "ROUTE to ${r.name}: ${route.length.roundToInt()} m in $ms ms")
                if (viaName.isBlank()) places.addRecent(elvia.navi.ai.Place(r.name, r.lat, r.lon, r.address), System.currentTimeMillis(),
                    Calendar.getInstance().get(Calendar.DAY_OF_WEEK).let { (it + 5) % 7 + 1 }, Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
                historyShow()
                // 가상 주행은 시험용(simdrive)일 때만. GPS가 없으면 경로만 보여 주고 신호를 기다린다
                simulate = intent.getBooleanExtra("simdrive", false)
                // 0.2.17 바로 출발하지 않고 경로를 먼저 보여 줌 (이미 안내 중이거나 '이어서 안내'면 바로)
                if (preview && prefs.routePreview && !simulate && !st.guiding) {
                    val label = if (online != null) NAVER_NAMES[naverOpt] ?: "실시간 추천" else rr.mode.label
                    pvDest = r; openPreview(r.name, from, LatLon(r.lat, r.lon), via, hd, Opt(label, route, online?.durationS ?: route.totalTimeS, online?.tollFare, online?.traffic ?: emptyList(), if (online == null) rr.mode else null, if (online != null) naverOpt else null, note, online?.fuel ?: 0), viaName)
                    return@post
                }
                st.gpsWaiting = !simulate && lastFix == null
                destAt = LatLon(r.lat, r.lon); destName = r.name; viaPoint = via   // 0.2.32 찾은 뒤에 바꿈: 못 찾으면 지금 가던 길의 들를 곳이 그대로 남게
                speak(if (online != null) "${r.name}까지 실시간 교통 정보로 안내를 시작합니다." else "${r.name}까지 안내를 시작합니다.")
                startGuidance(route, intent.getFloatExtra("speedup", 1f).toDouble())
                setTraffic(route, online?.traffic ?: emptyList()); stopAfterStart()
            }
        }.start()
    }

    // ── 0.2.17 출발 전 경로 보기 ──
    private var pvOpts: List<Opt> = emptyList(); private var pvVia: LatLon? = null; private var pvGen = 0; private var pvDest: kr.elvia.navi.data.SearchResult? = null; private var pvFrom: LatLon? = null
    private fun openPreview(name: String, from: LatLon, to: LatLon, via: LatLon?, hd: Double, first: Opt, viaName: String = "") {
        closePanels(); st.previewVia = if (via == null) "" else viaName.ifBlank { "들를 곳" }; pvFrom = from; pvVia = via; pvOpts = listOf(first); val gen = ++pvGen
        st.previewSel = 0; st.previewOptions = choices(pvOpts); st.previewLeft = PREVIEW_S; st.previewBusy = true; st.preview = name
        showPreviewRoute(first); st.previewSky = ""; routeSky(first.route, 0.0, first.timeS) { stops, w -> if (gen == pvGen) st.previewSky = elvia.navi.guidance.RouteSky.line(stops, w) ?: "" }
        speak("${name}까지 ${hm(first.timeS)} 걸려요. 잠시 뒤 안내를 시작할게요.")
        ui.removeCallbacks(previewTick); ui.postDelayed(previewTick, 1000)
        Thread {
            // 실시간(네이버) 경로들을 먼저 보여 주고, 기기에서 계산한 경로는 끝나는 대로 더함
            fun show(more: List<Opt>, last: Boolean) = ui.post {
                if (gen != pvGen || st.preview.isBlank()) return@post
                val n = pvOpts.size; more.forEach { m -> val s = pvOpts.firstOrNull { sameRoad(it, m) }; if (s == null) pvOpts = pvOpts + m else s.join(m) }
                if (last) st.previewBusy = false; st.previewOptions = choices(pvOpts)
                if (pvOpts.size > n) pvOpts.getOrNull(st.previewSel)?.let { showPreviewRoute(it, !viewTouched) }   // 다른 경로도 지도에 함께
            }
            show(compareRoutes(from, to, via, hd) { show(it, false) }, true)
        }.start()
    }
    private fun showPreviewRoute(o: Opt, fit: Boolean = true) {
        navi.named = true; navi.setRoute(emptyList(), o.route.coords); setTraffic(o.route, o.traffic); st.following = false
        st.previewEta = clockText(System.currentTimeMillis() + o.timeS * 1000L)
        navi.setChoices(pvOpts.map { it.route.coords }, pvOpts.indexOf(o), pvOpts.map { Triple(it.name.substringBefore("("), hm(it.timeS), roadOf(it)) }); navi.setTags(elvia.navi.guidance.RouteView.roadTags(o.route, roadOf(o)))
        navi.setLink(listOfNotNull(pvFrom?.let { link(it, o.route.coords.first()) }, pvDest?.let { link(o.route.coords.last(), LatLon(it.lat, it.lon)) }))
        navi.startPin(o.route.coords.first())
        if (fit) { val all = pvOpts.flatMap { it.route.coords }; afterSheet { fitRoutes(all) } }
    }
    /** 창을 피해 모든 경로가 보이게: 가로는 왼쪽 창 오른쪽, 세로는 위아래 창 사이. 위쪽은 말풍선과 핀 높이만큼 더 */
    private fun fitRoutes(pts: List<LatLon>) {
        val w = mapView.width.toDouble(); val h = mapView.height.toDouble(); val head = st.headRect.takeIf { it.height > 0 }?.bottom?.toDouble() ?: (h * 0.17)
        navi.fit(pts, listOf(if (h > w * 1.1) doubleArrayOf(w * 0.1, head + h * 0.07, w * 0.12, h - sheetTop() + h * 0.03) else doubleArrayOf(sheetRight() + w * 0.05, h * 0.14, w * 0.07, h * 0.08)))
    }
    private fun clockText(ms: Long) = java.text.SimpleDateFormat("a h:mm", java.util.Locale.KOREAN).format(java.util.Date(ms))
    /** 자동 출발 초읽기: 듣는 중·설정을 보는 동안은 멈춰 있고, 지도나 다른 경로를 만지면 끝남(직접 '안내 시작'을 눌러야 출발) */
    private val previewTick = object : Runnable { override fun run() {
        if (st.preview.isBlank() || st.previewLeft <= 0) return
        if (st.voice != 1 && st.voice != 2 && !st.showSettings && !st.showKeys && !st.searching && --st.previewLeft == 0) { startPreview(); return }
        ui.postDelayed(this, 1000)
    } }
    private fun clearPreview() { pvGen++; ui.removeCallbacks(previewTick); st.preview = ""; st.previewOptions = emptyList(); st.previewLeft = 0; st.previewBusy = false; pvOpts = emptyList(); pvVia = null; pvDest = null; pvFrom = null; st.previewVia = ""; navi.named = false; navi.setChoices(emptyList(), -1, emptyList()); navi.setTags(emptyList()); navi.setLink(emptyList()) }
    override fun previewPick(i: Int) {
        val o = pvOpts.getOrNull(i) ?: return
        st.previewLeft = 0; st.previewSel = i; showPreviewRoute(o, false)   // 모든 경로가 이미 보이므로 지도는 그대로
    }
    override fun startPreview() {
        val o = pvOpts.getOrNull(st.previewSel) ?: return; val name = st.preview; val via = pvVia; val chosen = st.previewSel > 0; val to = pvDest
        clearPreview(); routeGen++; destAt = to?.let { LatLon(it.lat, it.lon) }; viaPoint = via; destName = name
        if (chosen) { pickedMode(o.mode); naverOpt = o.naver ?: optFor(o.mode ?: elvia.navi.routing.RouteMode.RECOMMEND) }
        st.gpsWaiting = lastFix == null
        speak("안내를 시작합니다.")
        startGuidance(o.route, 1.0); setTraffic(o.route, o.traffic); stopAfterStart()
    }
    override fun cancelPreview() {
        pendingStop = ""
        val r = pvOpts.getOrNull(st.previewSel)?.route
        clearPreview(); routeGen++; viaPoint = null; hush()
        navi.setRoute(emptyList(), emptyList()); r?.let { navi.setTraffic(it, emptyList()) }; lastTraffic = null
        applyMode(); recenter()
    }

    /**
     * 0.2.16 경로 찾기: 네이버(실시간 교통)와 기기 안 계산을 동시에 시작한다. 네이버가 [waitMs] 안에 답하면 그것을, 아니면 이미 끝난 기기 경로를 쓴다.
     * (전에는 네이버 답을 최대 10초 기다린 뒤에야 기기 계산을 시작해서, 재탐색 중에 갈림길을 지나쳤음)
     * 달리는 중(hd ≥ 0)에 네이버 경로가 뒤쪽으로 출발하라고 하면 쓰지 않는다. 둘째 값은 네이버 경로를 골랐을 때만 있음.
     */
    /** 단지 안에서 마지막으로 정한 (내 자리, 네이버에 물을 출발점) */
    @Volatile private var lotStart: Pair<LatLon, LatLon>? = null
    private fun findRoute(rr: Rerouter, from: LatLon, to: LatLon, via: LatLon?, hd: Double, waitMs: Long): Pair<Route?, kr.elvia.navi.data.OnlineRoute?> {
        // 0.2.46 보호구역 회피·이전에 간 길은 기기에서만 계산. 이번 길에 쓸 자료가 없으면 추천으로
        if (rr.mode == elvia.navi.routing.RouteMode.NO_SCHOOL && rr.router.schools == null || rr.mode == elvia.navi.routing.RouteMode.FAMILIAR && rr.router.driven == null) { rr.mode = elvia.navi.routing.RouteMode.RECOMMEND; naverOpt = optFor(rr.mode) }
        // 0.2.24 단지·주차장 안이면 나갈 도로를 기기에서 먼저 고르고, 네이버에도 그 지점에서 출발하라고 함
        if (rr.offRoad(from, lastFix?.speedKmh ?: 0.0)) {
            // 0.2.49 네이버에는 지금 자리에서 바로도 물어봄: 바로 옆에서 시작하는 길을 주면 단지 안 길을 아는 것이므로 그대로 씀
            val naverOk = keys.hasNaver && !rr.mode.own; val ref = java.util.concurrent.atomic.AtomicReference<kr.elvia.navi.data.OnlineRoute?>()
            val ask = if (naverOk) Thread { ref.set(runCatching { directions.route(from, to, naverOpt, via) }.getOrNull()) }.apply { isDaemon = true; start() } else null
            val local = runCatching { localRoute(rr, from, to, via, -1.0, rr.mode, true) }.getOrNull()
            ask?.join(if (local == null) 11_000L else waitMs); val here = ref.get()
            val inner = here != null && elvia.navi.guidance.RouteView.innerRoad(from, here.route.coords.first(), local?.coords?.first()); lotStart = from to (if (inner || local == null) from else local.coords.first())
            val on = (if (here == null || inner || local == null) here else naverWithin(local.coords.first(), to, via, waitMs))?.takeUnless { gated(it.route, local) }
            Log.i("ELVIA", "ROUTE leaving lot: exit ${local?.let { Route.dist(from, it.coords.first()).roundToInt() }} m away, naver inner road=$inner, used=${if (on != null) "naver" else "device"}")
            return (on?.route?.let { rr.annotateExits(it) } ?: local) to on
        }
        val t0 = mono(); val ref = java.util.concurrent.atomic.AtomicReference<kr.elvia.navi.data.OnlineRoute?>(); val moving = hd >= 0 && (lastFix?.speedKmh ?: 0.0) > 10
        val net = if (keys.hasNaver && !rr.mode.own) Thread { ref.set(runCatching { directions.route(from, to, naverOpt, via) }.getOrNull()) }.apply { isDaemon = true; start() } else null
        val local = runCatching { localRoute(rr, from, to, via, hd, rr.mode) }.getOrNull()
        net?.join(if (local == null) 11_000L else (waitMs - (mono() - t0)).coerceAtLeast(1L))
        val on = ref.get()?.takeUnless { local != null && moving && startsBackward(it.route, hd) }?.takeUnless { gated(it.route, local) }
        Log.i("ELVIA", "ROUTE local=${local != null} naver=${ref.get() != null} used=${if (on != null) "naver" else "device"} ${mono() - t0} ms")
        return (on?.route?.let { rr.annotateExits(it) } ?: local) to on
    }
    /** 하이패스가 없는 차인데 네이버 경로가 전용 요금소를 지나고, 기기 경로는 피할 수 있을 때 */
    private fun gated(r: Route, local: Route?) = local != null && gates?.let { it.crosses(r) && !it.crosses(local) } == true
    private fun naverWithin(from: LatLon, to: LatLon, via: LatLon?, ms: Long): kr.elvia.navi.data.OnlineRoute? {
        val ref = java.util.concurrent.atomic.AtomicReference<kr.elvia.navi.data.OnlineRoute?>()
        Thread { ref.set(runCatching { directions.route(from, to, naverOpt, via) }.getOrNull()) }.apply { isDaemon = true; start() }.join(ms)
        return ref.get()
    }
    private fun localRoute(rr: Rerouter, from: LatLon, to: LatLon, via: LatLon?, hd: Double, m: elvia.navi.routing.RouteMode, leaving: Boolean = false): Route? {
        if (via == null) return rr.router.route(from.lat, from.lon, to.lat, to.lon, hd, m, leaving)
        val a = rr.router.route(from.lat, from.lon, via.lat, via.lon, hd, m, leaving) ?: return null
        val b = rr.router.route(via.lat, via.lon, to.lat, to.lon, mode = m) ?: return null
        return rr.join(a, b)
    }
    /** 경로의 첫 30m 방향이 지금 달리는 방향과 반대(120° 넘게)인가 */
    private fun startsBackward(r: Route, hd: Double): Boolean {
        val i = r.cum.indexOfFirst { it >= 30 }.takeIf { it > 0 } ?: return false; val a = r.coords[0]; val b = r.coords[i]
        val brg = Math.toDegrees(Math.atan2((b.lon - a.lon) * Math.cos(Math.toRadians(a.lat)), b.lat - a.lat))
        return Math.abs(((brg - hd + 900) % 360) - 180) > 120
    }

    override fun openSearch(open: Boolean) { st.searching = open; if (!open) { st.results = emptyList(); st.searchMsg = ""; st.savePlace = ""; pendingPick = null } }
    /** 돋보기: 목적지 입력 창(집·회사·즐겨찾기·최근 목적지)을 열고 입력 칸에 커서 */
    override fun openPanel() { if (st.mapPick) mapPick(0); if (st.place != null) placeClose(false); if (st.preview.isNotBlank()) cancelPreview(); historyShow(); closePanels(); usualShow(); st.panelOpen = true; st.searchFocus++ }
    /** X: 입력 창과 결과를 모두 닫음 → 경로가 없으면 안전운전 모드 */
    override fun closePanel() { st.panelOpen = false; st.viaMode = false; st.voiceQuery = ""; openSearch(false)
        searchGen++; voicePick = false; pendingPick = null   // X: 진행 중인 (음성) 검색·대기 중인 목적지도 취소
        if (st.voice != 0 || voiceChoose != null) voiceCancel()   // 0.2.7: '찾는 중…'·'몇 번째…' 말풍선과 번호 듣기도 함께 닫음
        hideKeys() }
    private fun asResult(p: elvia.navi.ai.Place) = kr.elvia.navi.data.SearchResult(p.name, p.address, p.lat, p.lon)
    override fun placeButton(kind: String, change: Boolean) {
        st.searchMsg = ""
        if (kind == "fav") {
            val favs = places.favorites.filterKeys { it != "home" && it != "work" }.values.map { asResult(it) }
            if (favs.isEmpty() || change) { st.savePlace = "fav"; st.results = emptyList(); st.searching = true; return }
            st.savePlace = ""; st.sortNear = false; st.results = favs; st.searchMsg = "즐겨찾기 · 길게 누르면 새로 추가"; st.searching = true; return
        }
        val saved = places.favorites[kind]
        if (saved == null || change) { st.savePlace = kind; st.results = emptyList(); st.searching = true; return }
        pick(asResult(saved))
    }
    override fun saveKeys(id: String, secret: String, searchId: String, searchSecret: String) {
        if (id.isNotBlank() && secret.isNotBlank()) { keys.naverId = id; keys.naverSecret = secret }
        if (searchId.isNotBlank() && searchSecret.isNotBlank()) { keys.searchId = searchId; keys.searchSecret = searchSecret }
        keyTurn++; st.keyBusy = false; keyState(); st.showKeys = false
        keyCheck(true); if (st.onboardStep < 0) { st.settingsTab = 4; st.showSettings = true }   // 저장하면 바로 결과가 보이게
        Log.i("ELVIA", "naver keys saved: maps=${keys.hasNaver} search=${keys.hasSearch}")
    }
    private fun keyState() { if (!::its.isInitialized) its = kr.elvia.navi.data.ItsRoad(keys); st.hasIts = keys.hasIts; st.hasKeys = keys.hasNaver; st.searchKeys = keys.hasSearch; st.keyTail = keys.naverId.takeLast(4); keyResults = emptyMap(); keyShow() }
    private var keyResults = emptyMap<String, elvia.navi.ai.KeyCheck.Result>(); private var keyTurn = 0
    private fun keyShow() { st.keyHead = elvia.navi.ai.KeyCheck.head(keys.hasNaver || keys.hasSearch, st.keyBusy, keyResults.values.toList()); st.keyLines = keyResults.map { elvia.navi.ai.KeyCheck.line(it.key, it.value) } }
    /** 0.2.40 저장한 키로 네이버에 한 번씩 물어 실제로 작동하는지 봄. 정해진 공공장소만 물어보고 내 위치는 보내지 않음 */
    private fun keyCheck(again: Boolean) {
        if (st.keyBusy || !(keys.hasNaver || keys.hasSearch) || (!again && keyResults.isNotEmpty() && keyResults.values.none { it == elvia.navi.ai.KeyCheck.Result.OFFLINE })) return
        st.keyBusy = true; keyShow(); val turn = ++keyTurn
        Thread {
            val r = LinkedHashMap<String, elvia.navi.ai.KeyCheck.Result>()
            if (keys.hasNaver) {
                val m = kr.elvia.navi.data.NaverMaps(keys); m.geocode("서울특별시 중구 세종대로 110"); r["주소 검색"] = elvia.navi.ai.KeyCheck.of(m.lastError)
                val d = kr.elvia.navi.data.NaverDirections(keys); d.route(LatLon(37.5663, 126.9779), LatLon(37.5547, 126.9707)); r["실시간 교통 길찾기"] = elvia.navi.ai.KeyCheck.of(d.lastError)
            }
            if (keys.hasSearch) r["장소 이름 검색"] = elvia.navi.ai.KeyCheck.of(kr.elvia.navi.data.NaverPlaces(this, keys).probe())
            ui.post { if (turn != keyTurn || isDestroyed) return@post; st.keyBusy = false; keyResults = r; keyShow(); Log.i("ELVIA", "naver key check $r") }
        }.start()
    }
    /** 저장한 국가교통정보센터 키가 되는지 정해진 곳(대전 둘레)으로 한 번 물어봄 */
    private fun itsCheck() { st.hasIts = keys.hasIts; if (!keys.hasIts) { st.itsState = ""; return }; st.itsState = "확인하는 중…"; eventAt = -1_000_000_000L
        Thread { val l = its.events(LatLon(36.2, 127.2), LatLon(36.5, 127.6)); val e = its.lastError; ui.post { st.itsState = if (l != null) "✓ 작동해요" else "! 아직 안 돼요 (${e ?: "인터넷 확인"}). 신청한 키는 승인까지 시간이 걸릴 수 있어요" } }.start() }
    override fun showKeys(show: Boolean) { st.showKeys = show }

    // 부팅 화면: 실제 준비 상태를 150ms마다 읽어 단계·진행률 표시. GPS는 실내에서 안 잡힐 수 있어 3초 지나면 넘어감. 최대 10초.
    private var bootStarted = 0L
    private val bootTick = object : Runnable {
        override fun run() {
            if (!st.boot) return
            val el = mono() - bootStarted
            var m = 1
            val gps = lastFix != null
            if (gps || el > 3000 || !st.locationOk) m = m or 2
            if (mapReady) m = m or 4
            if (dataReady) m = m or 8
            val all = m == 15
            if (all) m = m or 16
            st.bootDone = m
            st.bootMsg = when {
                m and 4 == 0 -> "지도와 위치 정보를 불러오는 중…"
                m and 8 == 0 -> "경로 엔진과 단속카메라 정보를 준비하는 중…"
                m and 2 == 0 -> "GPS 신호를 찾는 중…"
                else -> "준비가 끝났어요."
            }
            val done = Integer.bitCount(m) / 5f
            val creep = (el / 10_000f).coerceAtMost(0.15f)          // 오래 걸려도 막대가 멈춰 보이지 않게
            st.bootProgress = maxOf(st.bootProgress, if (all) 1f else (done + creep).coerceAtMost(0.95f))
            if (all || el > 10_000) {
                if (!all) Log.w("ELVIA", "boot screen timeout (steps=$m)")
                ui.postDelayed({ st.boot = false }, if (all) 450L else 0L)
                Log.i("ELVIA", "STARTUP boot screen ${el} ms steps=$m gps=$gps")
                return
            }
            ui.postDelayed(this, 150)
        }
    }

    private fun onboardPrefs() = getSharedPreferences("navi_onboard", MODE_PRIVATE)

    override fun onboard(action: String) {
        when (action) {
            "next" -> st.onboardStep = (st.onboardStep + 1).coerceAtMost(3)
            "permissions" -> {
                val want = arrayListOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)   // 12 이상은 둘을 같이 요청해야 창이 뜸
                if (android.os.Build.VERSION.SDK_INT >= 33) want += android.Manifest.permission.POST_NOTIFICATIONS
                requestPermissions(want.toTypedArray(), 9)
            }
            "keys" -> st.showKeys = true
            "finish" -> {
                onboardPrefs().edit().putBoolean("done", true).apply()
                st.onboardStep = -1
                if (!st.locationOk) startGps()   // 안내에서 건너뛰었으면 지금 한 번 묻는다
                Log.i("ELVIA", "onboarding done location=${st.locationOk} keys=${keys.hasNaver} data=${st.needData.isBlank()}")
            }
        }
    }
    /** 0.2.11 설정 화면에 받아 둔 데이터 날짜 표시 */
    private fun showDataInfo(note: String = "") {
        val md = kr.elvia.navi.data.MapData(mapDir ?: filesDir)
        fun d(f: String) = md.items.firstOrNull { it.file == f }?.let { md.installedTag(it) }?.substringAfterLast('-')?.takeIf { it.length == 8 }
            ?.let { "${it.substring(0, 4)}-${it.substring(4, 6)}-${it.substring(6)}" } ?: "확인 전"
        val at = getSharedPreferences("elvia_data", MODE_PRIVATE).getLong("checkedAt", 0)
        val atTxt = if (at == 0L) "아직 안 함" else java.text.SimpleDateFormat("M월 d일 HH:mm", Locale.KOREA).format(java.util.Date(at))
        st.dataInfo = "받아 둔 데이터: 단속카메라 ${d("kr-cameras.geojson")} · 지도 ${d("korea.pmtiles")} · 도로망 ${d("kr-roads.elvg")}\n자동 업데이트 확인: 하루 한 번 (마지막 $atTxt)" + if (note.isNotBlank()) "\n$note" else ""
    }
    private fun unmetered(): Boolean = runCatching {
        val cm = getSystemService(android.net.ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
    }.getOrDefault(false)
    @Volatile private var dataChecking = false; private var meteredOk = 0L   // 와이파이가 아니어도 받겠다고 한 번 더 누를 수 있는 시각까지
    /**
     * 0.2.11 지도·단속카메라 자동 갱신 (하루 한 번, force 면 바로).
     *  - 작은 파일(단속카메라·주유소·휴게소·보호구역·장소 이름)은 어느 인터넷에서나 받아 바로 적용
     *  - 큰 파일(지도·가게·도로망)은 와이파이 같은 데이터 요금 없는 연결에서만 받아 두고, 다음에 내비를 켤 때 적용
     *  - 새 파일은 따로 받은 뒤 다 받아지면 한 번에 바꿔 끼우므로, 끊겨도 쓰던 데이터는 그대로
     */
    private fun checkDataUpdate(force: Boolean) {
        val dir = mapDir ?: filesDir
        val p = getSharedPreferences("elvia_data", MODE_PRIVATE)
        if (dataChecking || st.needData.isNotBlank() || st.dlBusy) return
        if (!force && System.currentTimeMillis() - p.getLong("checkedAt", 0) < 20 * 3600_000L) return
        dataChecking = true
        val anyNet = force && mono() < meteredOk; meteredOk = 0
        if (force) showDataInfo("업데이트 확인 중…")
        Thread {
            var note = ""
            try {
                val md = kr.elvia.navi.data.MapData(dir)
                val rel = md.releases()
                if (rel == null) { note = if (force) "인터넷에 연결되지 않아 확인하지 못했어요." else ""; return@Thread }
                p.edit().putLong("checkedAt", System.currentTimeMillis()).apply()
                val ups = md.updates(rel); val done = arrayListOf<String>(); val later = arrayListOf<String>(); val wait = arrayListOf<String>(); var waitMb = 0L
                for (r in ups) {
                    val big = md.big(r)
                    if (!force && !md.worthIt(r)) { Log.i("ELVIA", "data update ${r.item.file}: ${r.tag} is under 30 days newer — skip"); continue }
                    if (big && !unmetered() && !anyNet) { wait += r.item.label; waitMb += r.size / 1_000_000; continue }
                    if (dir.usableSpace < r.size + 200_000_000L) { Log.w("ELVIA", "data update ${r.item.file}: not enough space"); wait += r.item.label; continue }
                    if (force) ui.post { showDataInfo("${r.item.label} 받는 중…") }
                    if (!md.fetch(r, now = !big) { _, _, _ -> }) { Log.w("ELVIA", "data update ${r.item.file} failed"); continue }
                    if (big) later += r.item.label else { done += r.item.label; reloadData(r.item.file, dir) }
                }
                Log.i("ELVIA", "data update check: ${ups.map { it.item.file + "@" + it.tag }} done=$done later=$later wait=$wait")
                note = listOfNotNull(
                    done.takeIf { it.isNotEmpty() }?.let { "${it.joinToString("·")} 새로 받음" },
                    later.takeIf { it.isNotEmpty() }?.let { "${it.joinToString("·")} 새 버전 받아 둠 — 다음에 내비를 켤 때 적용" },
                    wait.takeIf { it.isNotEmpty() }?.let { "${it.joinToString("·")} 새 버전 있음 — " + if (force && waitMb > 0) { meteredOk = mono() + 120_000; "지금은 데이터 요금이 들 수 있는 연결이에요. 그래도 받으려면(약 ${waitMb}MB) 2분 안에 한 번 더 눌러 주세요" } else "와이파이에서 받아요" },
                ).joinToString("\n").ifBlank { if (force) "모두 최신이에요." else "" }
            } catch (e: Throwable) { Log.w("ELVIA", "data update error: $e") }
            finally { dataChecking = false; val n = note; ui.post { showDataInfo(n) } }
        }.apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }
    /** 작은 데이터 파일을 바꿔 끼운 뒤 메모리에 다시 읽음. 단속카메라는 안내 중이면 안내가 끝난 뒤 (이미 알린 카메라를 다시 알리지 않게) */
    private fun reloadData(file: String, dir: java.io.File) = when (file) {
        "kr-cameras.geojson" -> { val cams = Cameras.load(java.io.File(dir, file)); val secs = elvia.navi.camera.SectionData.pair(cams); ui.post { if (st.guiding) pendingCams = cams else { camEngine = CameraAlertEngine(cams, prefs.cameraSettings()); sections = elvia.navi.camera.SectionEngine(secs) } } }
        "kr-poi.tsv" -> poi = kr.elvia.navi.data.PoiIndex(java.io.File(dir, file))
        "kr-rest.tsv", "kr-zones.tsv" -> { safety = kr.elvia.navi.data.SafetyIndex(dir); roadMarks() }
        "kr-places.tsv" -> placeIdx = kr.elvia.navi.data.PlaceIndex(java.io.File(dir, file))
        else -> Unit
    }
    private var pendingCams: List<elvia.navi.camera.Camera>? = null

    override fun downloadData() {
        if (st.dlBusy) return; st.dlBusy = true
        Thread {
            val ok = kr.elvia.navi.data.MapData(mapDir ?: filesDir).download { label, got, total ->
                ui.post { st.dlText = "$label  ${got / 1_000_000} / ${total / 1_000_000} MB"; st.dlProgress = if (total > 0) got.toFloat() / total else 0f }
            }
            ui.post { st.dlBusy = false; if (ok) { st.needData = ""; recreate() } else st.dlText = "받기가 멈췄어요. 인터넷을 확인하고 다시 눌러 주세요 (받은 부분부터 이어받아요)." }
        }.start()
    }

    private fun idxOf(r: Route, d: Double): Int {
        var lo = 0; var hi = r.cum.size - 1
        while (lo < hi) { val m = (lo + hi + 1) / 2; if (r.cum[m] <= d) lo = m else hi = m - 1 }
        return lo.coerceIn(0, r.coords.size - 2)
    }

    private var wrongSince = 0L; private var rerouteFailAt = 0L
    /** 0.2.24 단지·주차장 안에서 안내를 시작한 자리. 도로로 나갈 때까지는 '경로를 다시 찾았습니다'를 되풀이하지 않음 */
    private var lotFrom: LatLon? = null; private var lotRoad = false
    /** 경로 이탈 판단 → 재탐색 (Supervisor 규칙: 다른 도로 1초, 25m 2초, 터널 대기) */
    private fun checkOffRoute(f: Simulator.SimFix, gs: elvia.navi.guidance.GuidanceState, inTunnel: Boolean = false) {
        val r = route ?: return; val rr = rerouter ?: return
        // 경유지를 지나면 재탐색에서 뺌: 60m 안을 지났거나, 경로에서 경유지 자리를 지났거나, 근처(150m)에 멈췄을 때 (주차장처럼 도로에서 떨어진 곳)
        viaPoint?.let { v -> val d0 = Route.dist(v, f.pos); val vs = r.instructions.firstOrNull { it.sign == 5 }?.let { r.cum[it.fromIdx.coerceIn(0, r.coords.size - 1)] }
            if (d0 < 60 || (d0 < 150 && f.speedKmh < 10) || (vs != null && onRouteNow && gs.progressM >= vs - 20)) { viaPoint = null; saveTrip() } }
        // 가상 주행 테스트: 정해진 지점에서 일부러 다른 길로 빠짐
        if (detourAt > 0 && !detourDone && gs.progressM >= detourAt) {
            detourDone = true
            rr.detour(f.pos, f.headingDeg, r, idxOf(r, gs.progressM))?.let { d -> sim?.follow(d); Log.i("ELVIA", "DETOUR start at ${gs.progressM.roundToInt()} m, ${d.length.roundToInt()} m off-route path") }
                ?: Log.w("ELVIA", "DETOUR not possible here")
        }
        lotFrom?.let { s ->
            if ((!lotRoad && gs.offRouteM < 15) || f.speedKmh >= 15 || Route.dist(s, f.pos) > 250) { lotFrom = null; rr.resetTrack() } else return
        }
        val now = mono()
        if (!inTunnel) rr.track(f.pos, if (f.speedKmh >= 5) f.headingDeg else -1.0, now)   // 맵매칭용 최근 위치 (정차 중 방향은 믿지 않음)
        if (gs.offRouteM > 8 && now - lastOtherCheck > 250) { lastOtherCheck = now; lastOther = rr.onOtherRoad(f.pos, f.headingDeg, r, idxOf(r, gs.progressM)) }
        else if (gs.offRouteM <= 8) lastOther = false
        // 0.2.16 경로 위에서 반대로 3초 넘게 달리면 이탈로 봄 (유턴하는 순간의 방향 흔들림은 기다림)
        wrongSince = if (gs.wrongWay && f.speedKmh > 10) (if (wrongSince == 0L) now else wrongSince) else 0L
        val wrong = wrongSince != 0L && now - wrongSince > 3000
        // 도착 직전 주차장·건물 안에서 천천히 도는 동안에는 다시 찾지 않음 (8초마다 '다시 찾았습니다'를 되풀이했음)
        if (gs.remainingM < 150 && f.speedKmh < 20 && dest?.let { Route.dist(it, f.pos) < 200 } == true) return
        val ds = supervisor.on(elvia.navi.ai.NaviEvent.Tick(now, f.speedKmh, gs.offRouteM, st.guiding, onOtherRoad = lastOther || wrong, inTunnel = inTunnel || st.gpsLost, accuracyM = if (sim == null) lastAcc else 0.0))
        if (ds.any { it is elvia.navi.ai.Decision.DoReroute } && !st.rerouting) {
            st.rerouting = true; val pos = f.pos; val hd = f.headingDeg; val d = dest ?: return; val gen = ++routeGen
            Log.i("ELVIA", "REROUTE trigger off=${gs.offRouteM.roundToInt()} m otherRoad=$lastOther")
            val quietFail = now - rerouteFailAt < 60_000   // 0.2.32 길 자료가 없는 곳에서 8초마다 같은 말을 되풀이하지 않게
            if (!quietFail) cue(elvia.navi.ai.Cue.REROUTE, "reroute", 0)
            Thread {
                val t = mono()
                val via = viaPoint
                val found = findRoute(rr, pos, d, via, hd, 2500)
                val nr = found.first ?: runCatching { rr.reroute(pos, hd, d) }.getOrNull(); val online = found.second   // 경유지 경로가 안 되면 목적지로 바로
                val ms = mono() - t
                ui.post {
                    if (gen != routeGen || !st.guiding) return@post   // 그 사이 안내를 끝냈거나 새 경로를 골랐으면 버림
                    st.rerouting = false
                    if (nr == null) { Log.w("ELVIA", "REROUTE failed ($ms ms)"); if (quietFail) return@post; rerouteFailAt = mono(); voiceSay("새 경로를 찾지 못했어요", "잠시 후 다시 찾을게요. 지금 경로선은 그대로 보여 줘요.", 6000); speak("새 경로를 찾지 못했어요. 잠시 후 다시 찾을게요."); return@post }
                    Log.i("ELVIA", "REROUTE done in $ms ms: ${nr.length.roundToInt()} m, ${nr.instructions.size} instructions")
                    rerouteFailAt = 0L; val nl = nr; val eng = GuidanceEngine(nl); wrongSince = 0L; route = nl; guidance = eng; progressM = 0.0; drPos = null; sim?.follow(nl)
                    navi.setRoute(emptyList(), nl.coords); setTraffic(nl, online?.traffic ?: emptyList())
                    if (elvia.navi.ai.SoundPlan.speaks(prefs.cue(elvia.navi.ai.Cue.REROUTE))) speak("경로를 다시 찾았습니다.")
                    // 새 경로를 먼저 보여 주고, 시간이 걸리는 제한속도 붙이기는 뒤에서 채움
                    if (online != null) Thread { runCatching { eng.limits = rr.annotateLimits(nl) } }.apply { isDaemon = true }.start()
                }
            }.start()
        }
    }

    private fun fmt(d: Double): Pair<String, String> =
        if (d >= 1000) "%.1f".format(d / 1000) to "km" else ((d / 10).roundToInt() * 10).toString() to "m"

    // ── 0.2.33 음성 엔진: 메모리가 모자라거나 엔진이 업데이트되면 연결이 끊기는데, 다시 붙지 않아 앱을 껐다 켤 때까지 안내 음성이 안 나왔음.
    //    말하기가 실패하면 다시 연결하고 방금 못 한 말을 읽는다. 시동 직후라 엔진이 아직 없으면 10초 간격으로 다시 해 본다 ──
    private var ttsGoogle = false; private var ttsPlain = false   // ttsPlain: 구글 엔진이 안 열리거나 한국어가 없어 기본 엔진을 씀
    private var ttsAt = 0L; private var ttsFails = 0; private var ttsBusy = false
    private val ttsAgain = ArrayList<Pair<String, Long>>()
    private fun ttsKeep(text: String) { val now = mono(); ttsAgain.removeAll { now - it.second > 6000 }; ttsAgain += text to now }
    private fun ttsDead(text: String) {
        ttsKeep(text); if (ttsBusy || isDestroyed || mono() - ttsAt < 10_000) return
        Log.w("ELVIA", "TTS connection lost → reconnect"); ttsStart()
    }
    private fun ttsStart() {
        guideVoice?.close(); guideVoice = null; runCatching { tts?.shutdown() }; ttsBusy = true; ttsAt = mono(); val turn = ttsAt
        // 0.2.43 구글 음성이 있으면 그 엔진으로. 차량 기기의 기본 엔진은 한국어가 없거나 듣기 나쁜 것일 때가 많다
        val engine = if (!ttsPlain && runCatching { packageManager.getApplicationInfo(GOOGLE_TTS, 0).enabled }.getOrDefault(false)) GOOGLE_TTS else null
        ttsGoogle = engine != null
        tts = TextToSpeech(this, { ok -> ui.post { if (!isDestroyed && turn == ttsAt) ttsReady(ok) } }, engine)
    }
    private fun ttsReady(ok: Int) {
        ttsBusy = false
        if (ok != TextToSpeech.SUCCESS && ttsGoogle) { ttsPlain = true; ttsStart(); return }
        if (ok != TextToSpeech.SUCCESS) {
            st.ttsWarn = if (prefs.studio) "음성 엔진을 시작하지 못했어요. 길 안내는 나오지만 질문에 대한 대답은 화면으로만 보여 줘요." else "음성 엔진을 시작하지 못했어요. 화면 안내만 나와요."
            if (++ttsFails <= 6) ui.postDelayed({ if (guideVoice == null && !ttsBusy) ttsStart() }, 10_000)
            return
        }
        ttsFails = 0; st.ttsWarn = ""
        val t = tts ?: return
        val lr = t.setLanguage(Locale.KOREAN)
        if (lr == TextToSpeech.LANG_MISSING_DATA || lr == TextToSpeech.LANG_NOT_SUPPORTED) {
            if (ttsGoogle) { ttsPlain = true; ttsStart(); return }
            st.ttsWarn = "한국어 음성이 없어요. Play 스토어에서 'Google 음성 인식 및 합성'을 설치하고 한국어 음성을 받아 주세요."
            Log.w("ELVIA", "TTS Korean missing ($lr), engine=${t.defaultEngine}")
        } else Log.i("ELVIA", "TTS Korean ok, engine=${t.defaultEngine}")
        t.setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
        guideVoice = GuideVoice(this, t, prefs, fx, { x -> ui.post { ttsDead(x) } }) { choiceSpoken(it) }.also { v -> t.setOnUtteranceProgressListener(v); v.onElvia = { st.elviaVoice = v.elviaState }; st.elviaVoice = "none" }
        applyVoice()
        if (ttsGoogle && !prefs.voiceMoved) elvia.navi.ai.NaviVoice.toGoogle(prefs.voiceFeel, st.voices.map { it.first }.filter { it.isNotEmpty() })?.let { v ->
            prefs.voiceMoved = true; if (prefs.elviaVoice) { prefs.elviaVoice = false; prefs.voiceName = v; applyVoice() } }
        guideVoice?.connect()
        val now = mono(); val again = ttsAgain.filter { now - it.second < 6000 }.map { it.first }; ttsAgain.clear(); again.forEach { x -> studio.after { guideVoice?.say(x, x.hashCode().toString(), false) } }
    }
    /** 자동: 대기 중엔 파란 점, 안내 중엔 흰 원 화살표 */
    private fun carIconNow() = if (prefs.carIcon == "auto") (if (st.guiding) "loc-dot-nav" else "loc-dot") else prefs.carIcon
    private fun applyVoice() {
        guideVoice?.let { it.load(); st.voices = it.choices; st.onlineVoice = it.hasOnline }
    }
    private fun hush() { studio.stop(); guideVoice?.stop() ?: runCatching { tts?.stop() } }
    private fun spoken(raw: String) = elvia.navi.ai.NaviVoice.soften(raw).let { if (prefs.talkStyle == "friendly") elvia.navi.ai.NaviVoice.friendly(it) else it }   // 0.2.28 딱딱한 안내문을 부드러운 말로 · 0.2.37 편한 말투
    private fun speak(raw: String, id: String = raw.hashCode().toString(), urgent: Boolean = false) {
        val text = spoken(raw)
        Log.i("ELVIA", "SPEAK $text"); st.lastSpeech = text; if ("줄여 주세요" in text) lastSlowSay = mono()
        if (prefs.guideVolume <= 0f) { if (id == choiceUtterance) choiceSpoken(id); return }   // 0.2.31 음소거면 음악 소리도 줄이지 않음
        // 0.2.44 앱에 든 목소리로 말할 수 있는 안내면 그것으로. 못 하는 말과 재생 실패는 기기 음성으로
        studioPlan(raw)?.let { p -> if (urgent) guideVoice?.stop(); studio.say(p, id, urgent, { guideVoice?.speaking == true }) { byEngine(text, id, urgent) }; return }
        if (urgent) studio.stop()
        studio.after { byEngine(text, id, urgent) }
    }
    private fun byEngine(text: String, id: String, urgent: Boolean) {
        if (guideVoice == null && ttsBusy && id != choiceUtterance) ttsKeep(text)   // 엔진을 켜는 중이면 준비되자마자 읽음
        guideVoice?.say(text, id, urgent)   // 음성 엔진이 없으면 음악 소리를 줄인 채로 두지 않음
    }

    // 버튼
    override fun zoomIn() { navi.zoom = (navi.currentZoom() + 0.5).coerceAtMost(19.0); navi.applyZoom() }
    override fun zoomOut() { navi.zoom = (navi.currentZoom() - 0.5).coerceAtLeast(10.0); navi.applyZoom() }
    override fun north() { setting("northUp", (!prefs.northUp).toString()) }
    override fun recenter() { if (st.mapPick) { pickStart(curPos ?: here()); return }; if (st.preview.isNotBlank() && !st.guiding) { fitRoutes(pvOpts.flatMap { it.route.coords }); return }; if (st.place != null) { showPlace(); return }; navi.recenter(); st.following = true }
    // 3D/2D: 지도를 다시 불러오지 않고 기울기와 건물 입체만 바꿈(즉시). 설정에도 저장
    override fun toggle3d() { st.mode3d = !st.mode3d; prefs.mode3d = st.mode3d
        if (st.mode3d && prefs.northUp) { prefs.northUp = false; navi.northUp = false; st.northUp = false }   // 3D는 진행 방향 위 (설정 '지도 뷰'와 맞춤)
        st.settingsRev++; applyMode(); navi.applyView() }
    override fun endGuidance() { marksOff(); pendingCams?.let { camEngine = CameraAlertEngine(it, prefs.cameraSettings()); sections = elvia.navi.camera.SectionEngine(elvia.navi.camera.SectionData.pair(it)); pendingCams = null }; routeGen++; st.lanes = emptyList(); laneKey = null; laneCache = null; rerouter?.resetTrack(); st.gpsWaiting = false; curPos = null; clearTrip(); st.endAsk = false; onRouteNow = false; window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (mono() - lastGpsAt < 5000 && (lastFix?.speedKmh ?: 0.0) > 10) { safeService = true; lastMoveAt = mono(); NaviService.start(this, "단속카메라·과속을 알려 드려요", safe = true) } else { safeService = false; NaviService.stop(this) }
        closePanels(); st.guiding = false; sim = null; hush(); floatTurn.hide(); st.floatAsk = false; st.warnChip = null; st.junction = null; jKey = null; jPic = null; hazardRoute = null; hazards = emptyList(); tolls = emptyList()
        dropOffer(); cctv(0); xRoute = null; jams = emptyList(); events = emptyList(); st.jamChip = null; st.stops = emptyList(); st.destSky = ""; skySpans = emptyList(); destSkySay = null; destSkyFor = null; parkFor = null; etaK = 1.0; usualShow()
        pendingPick = null; st.distText = ""; st.street = ""; st.eta = ""; st.remainMin = ""; st.remainDist = ""; st.tripProgress = 0f   // 다음 안내 첫 화면에 지난 값이 남지 않게
        st.viaMode = false; st.searching = false; st.panelOpen = false; st.searchMsg = ""; st.voiceQuery = ""; st.results = emptyList(); dest = null; viaPoint = null; st.arrived = false; st.gpsLost = false; st.rerouting = false
        activeCam = null; activeCamDist = Double.MAX_VALUE; st.cameraChip = null; st.cameraAlert = false; navi.changeCarIcon(carIconNow()); navi.setRoute(emptyList(), emptyList()); route?.let { navi.setTraffic(it, emptyList()) }; navi.showIdle(here()) }
    /** 안내 종료 버튼은 4초 안에 두 번 눌러야 끝남 (주행 중 옆 버튼을 누르려다 끝나지 않게) */
    override fun askEnd() {
        if (st.endAsk || st.arrived) { ui.removeCallbacks(endAskOff); endGuidance(); return }
        st.endAsk = true; ui.postDelayed(endAskOff, 4000)
    }
    private val endAskOff = Runnable { st.endAsk = false }
    // ── 마이크: 앱 안에서 듣고(대기=회색, 듣는 중=불빛), 버튼 위 창으로 대화한다.
    //    목적지를 말하면 번호 붙은 검색 결과를 보여 주고 "몇 번째 장소로 안내할까요?"라고 물은 뒤, 대답한 번호로 안내한다 ──
    private var recognizer: android.speech.SpeechRecognizer? = null
    private var voicePick = false
    /** 번호를 묻고 대답을 기다리는 중이면 고를 후보(최대 6개). */
    private var voiceChoose: List<kr.elvia.navi.data.SearchResult>? = null
    private var voiceRetry = 0
    private val hideVoice = Runnable { if (st.voice != 1) { st.voice = 0; st.voiceSub = ""; wakeSchedule(1200) } }
    private val listenChoice = Runnable { if (voiceChoose != null || flow.asking) listen() }
    private val micPermission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) mic() else voiceSay("마이크 권한이 없어 들을 수 없어요", "설정 › 앱 › ELVIA 내비에서 마이크를 허용해 주세요")
    }
    private fun voiceSay(text: String, sub: String = "", hideMs: Long = 5000) {
        st.voice = 3; st.voiceText = text; st.voiceSub = sub
        ui.removeCallbacks(hideVoice); if (hideMs > 0) ui.postDelayed(hideVoice, hideMs)
    }
    override fun voiceCancel() {
        voicePick = false; voiceChoose = null; flow.forget()
        ui.removeCallbacks(hideVoice); ui.removeCallbacks(listenChoice)
        recognizer?.cancel(); st.voice = 0; st.voiceSub = ""; wakeSchedule(1200)
    }
    override fun mic() {
        if (st.voice == 1) { voiceCancel(); return }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(android.Manifest.permission.RECORD_AUDIO); return
        }
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) {
            openSearch(true); voiceSay("이 기기에 음성 인식 서비스가 없어요", "검색창에 입력해 주세요"); return
        }
        // 번호를 묻는 중에 마이크를 다시 누르면 번호 대답을 바로 듣는다
        if (voiceChoose == null) voicePick = false
        hush(); ui.removeCallbacks(listenChoice); wakeStop()
        // 내비 마이크는 내비가 직접 듣는다(비서가 안 될 때도 쓸 수 있게). 듣는 동안 비서 호출어는 listen()에서 잠깐 쉬게 함.
        listen()
    }
    private var pendingStop = ""; private var stopUntil = 0L
    /** 안내가 막 시작됐을 때: 함께 말한 들를 곳을 찾는다 (안내 시작 음성이 끝날 즈음) */
    private fun stopAfterStart() {
        val q = pendingStop; pendingStop = ""
        if (q.isEmpty() || mono() > stopUntil) return
        ui.postDelayed({ if (st.guiding && st.voice != 1) { closePanels(); st.viaMode = true; st.searching = true; st.voiceQuery = q; voicePick = true; voiceSay("들를 곳 ‘$q’ 찾는 중…", "", 5000); search(q) } }, 4000)
    }
    /** 말한 문장에서 목적지를 뽑아 검색한다(결과가 오면 voiceResults가 몇 번째로 갈지 묻는다). */
    private fun destHeard(raw: String, others: List<String> = emptyList()) {
        flow.forget()
        val heard = elvia.navi.ai.Tidy.tidy(raw)
        if (st.preview.isNotBlank()) {   // 0.2.17 경로를 보여 주는 중에는 "안내 시작"·"취소"를 먼저 알아들음
            val q = heard.replace(" ", "")
            if (Regex("(?:안내)?(?:시작|출발)(?:해|해줘|하자|할게|해주세요)?|가자|응|네|좋아").matches(q)) { voiceCancel(); startPreview(); return }
            if (Regex("(?:안내)?(?:취소|그만|아니|아니야|닫아)(?:해|해줘|해주세요)?").matches(q)) { cancelPreview(); voiceSay("안내를 취소했어요", "", 2500); return }
        }
        if (st.place != null) { val q = heard.replace(" ", "")   // 0.2.49 장소를 확인하는 중
            if (Regex("(?:도착지로|여기로|이리로)?(?:안내|출발|시작|가자|가줘|길찾기)(?:시작)?(?:해|해줘|하자|해주세요)?|도착지로|여기로|응|네|좋아").matches(q)) { voiceCancel(); placeGo(); return }
            if (Regex("(?:취소|그만|아니|아니야|닫아)(?:해|해줘|해주세요)?").matches(q)) { voiceCancel(); placeClose(false); return } }
        pendingStop = ""
        val both = elvia.navi.ai.DriveTalk.stopThenGo(heard)   // 0.2.21 "주유소 들렀다 대전역 가자": 목적지로 먼저 안내를 시작한 뒤 들를 곳을 찾아 넣음
        val said = if (both != null) "${both.second} 안내해 줘" else heard
        if (both != null) { st.viaMode = false; pendingStop = both.first; stopUntil = mono() + 180_000 }
        if (voiceCommand(said)) return
        val place = VoiceDest.parse(said)
        if (both != null) findDest(place, heard) else step(flow.heard(heard, place, others), heard)   // 0.2.34 규칙이 모르는 말: 기기 안의 명령 이해 AI
    }
    private val flow by lazy { elvia.navi.ai.VoiceFlow(NaviNlu::understand, { s, l -> when (Taught.of(this, s, l)) { Taught.YES -> true; Taught.NO -> false; else -> null } }, { s, l, y -> Taught.learn(this, s, l, y) }) }
    private fun step(s: elvia.navi.ai.VoiceFlow.Step, heard: String) {
        when (s) {
            is elvia.navi.ai.VoiceFlow.Step.Run -> if (!voiceCommand(s.command)) findDest(s.orFind.ifEmpty { VoiceDest.parse(heard) }, heard)
            is elvia.navi.ai.VoiceFlow.Step.Find -> findDest(s.query, heard)
            is elvia.navi.ai.VoiceFlow.Step.Ask -> ask(s.question, "맞으면 ‘응’, 아니면 ‘아니’라고 말씀해 주세요")
            is elvia.navi.ai.VoiceFlow.Step.ToAssistant -> "그 말은 ‘엘비아’라고 부르고 비서에게 말씀해 주세요.".let { voiceSay(it, "“$heard”", 4500); speak(it) }
            is elvia.navi.ai.VoiceFlow.Step.Keep -> "네, 그대로 둘게요.".let { voiceSay(it, "“$heard”", 2500); speak(it) }
            is elvia.navi.ai.VoiceFlow.Step.Refused -> voiceSay("알겠어요", "마이크를 눌러 다시 말씀해 주세요", 2500)
            is elvia.navi.ai.VoiceFlow.Step.Again -> destHeard(s.heard)
        }
    }
    private fun findDest(dest: String, heard: String) {
        if (dest.isEmpty()) { voiceSay("어디로 갈까요?", "마이크를 눌러 목적지를 말씀해 주세요"); return }
        ui.removeCallbacks(hideVoice)
        st.voice = 2; st.voiceText = "‘$dest’ 찾는 중…"; st.voiceSub = "“$heard”"
        st.voiceQuery = dest; voicePick = true
        search(dest)
    }

    /** 0.2.39 목소리 느낌을 바꾸고 어울리는 기기 목소리를 고름 */
    private fun mood(key: String) {
        prefs.voiceFeel = key; prefs.studio = false   // 느낌은 기기·엘비아 목소리에만 있음
        elvia.navi.ai.VoiceMood.of(key)?.let { m -> val names = st.voices.map { it.first }.filter { it.isNotEmpty() }; prefs.voiceName = elvia.navi.ai.NaviVoice.forMood(m, names, prefs.voiceName) }
        applyVoice()
    }
    /**
     * 0.2.8: '집으로 가자', '회사 가자', '안내 종료해 줘'는 장소 검색이 아니라 바로 실행(전에는 '집'을 검색하거나 '안내 종료'를 장소로 찾음).
     * 이미 들어 있는 한국어 명령 해석기(IntentParser)를 먼저 쓰고, 해당 없으면 기존 목적지 검색.
     */
    private fun voiceCommand(heard: String): Boolean {
        elvia.navi.ai.VoiceMood.heard(heard)?.let { m -> mood(m.key); st.settingsRev++; val t = "네, ${m.label} 안내할게요."; voiceSay(t, "“$heard”", 3500); speak(t); return true }
        driveSay(heard)?.let { voiceSay(it, "“$heard”", 4500); speak(it); return true }
        val cmd = runCatching { elvia.navi.ai.IntentParser.parse(heard) }.getOrNull() ?: return false
        when (cmd) {
            is elvia.navi.ai.NaviCommand.GoHome, is elvia.navi.ai.NaviCommand.GoWork -> {
                val kind = if (cmd is elvia.navi.ai.NaviCommand.GoHome) "home" else "work"
                val name = if (kind == "home") "집" else "회사"
                if (places.favorites[kind] == null) { voiceSay("$name 주소가 아직 없어요", "아래 ‘$name’ 버튼을 길게 눌러 저장해 주세요"); return true }
                voiceSay("${name}${if (kind == "home") "으로" else "로"} 안내할게요", "“$heard”", 2500); placeButton(kind, false); return true
            }
            is elvia.navi.ai.NaviCommand.CancelGuidance -> {
                if (st.guiding) { endGuidance(); voiceSay("안내를 종료했어요", "", 2500) } else voiceSay("지금은 안내 중이 아니에요", "", 2500)
                return true
            }
            else -> return false
        }
    }

    private var driveShow = false   // 방금 실행한 말이 내비 화면을 봐야 하는 것인지 (비서가 내비를 앞으로 띄움)
    /** 0.2.20 달리면서 하는 말(남은 시간·안내 종료·지도 확대·다른 경로·안내 소리·들를 곳)을 실행하고 대답할 문장을 돌려줌. 해당 없으면 null */
    private fun driveSay(heard: String, asked: Boolean = false): String? {
        val a = elvia.navi.ai.DriveTalk.parse(heard) ?: return null
        driveShow = false
        val none = "지금은 안내 중이 아니에요."
        return when (a) {
            is elvia.navi.ai.DriveAction.Stop -> if (st.guiding) { endGuidance(); "안내를 종료했어요." } else if (st.preview.isNotBlank()) { cancelPreview(); "안내를 취소했어요." } else none
            is elvia.navi.ai.DriveAction.Options -> if (!st.guiding) none else if (st.faster != null) if (offerPassed()) { dropOffer(); "갈라지는 곳을 지나서 지금 길로 계속 갈게요." } else { fasterTake(); "빠른 길로 바꿨어요." } else { driveShow = true; closePanels(); routeOptions(); "다른 경로를 비교해 볼게요. 화면에서 골라 주세요." }
            is elvia.navi.ai.DriveAction.Cctv -> { driveShow = a.on; cctv(if (a.on) 1 else 0); if (!a.on) "CCTV를 닫았어요." else if (!keys.hasIts) "CCTV를 보려면 국가교통정보센터 키가 필요해요." else "앞쪽 도로 CCTV를 찾아볼게요." }
            is elvia.navi.ai.DriveAction.Sky -> if (!st.guiding) none else if (st.destSky.isBlank()) "아직 날씨를 받지 못했어요." else "도착할 무렵 목적지는 ${st.destSky.replace("°", "도")}" + (skySpans.firstOrNull { it.end > progressM }?.let { ", 가는 길에 ${elvia.navi.guidance.RouteSky.LABEL[it.kind]} 구간이 있어요." } ?: "예요. 가는 길에 눈이나 많은 비는 없어요.")
            is elvia.navi.ai.DriveAction.Zoom -> { repeat(2) { if (a.steps > 0) zoomIn() else zoomOut() }; if (a.steps > 0) "지도를 확대했어요." else "지도를 축소했어요." }
            is elvia.navi.ai.DriveAction.View -> when (a.mode) {
                elvia.navi.ai.ViewMode.DRIVE_3D -> { if (!st.mode3d) toggle3d(); "3D 지도로 바꿨어요." }
                elvia.navi.ai.ViewMode.HEADING_UP_2D -> { if (st.mode3d) toggle3d(); if (prefs.northUp) setting("northUp", "false"); "2D 지도로 바꿨어요." }
                else -> { if (st.mode3d) toggle3d(); if (!prefs.northUp) setting("northUp", "true"); "북쪽이 위로 오게 바꿨어요." }
            }
            is elvia.navi.ai.DriveAction.Volume -> {
                val name = if (a.warning) "경고음" else "안내 음성"; val now = if (a.warning) prefs.warnVolume else prefs.guideVolume
                val to = (a.level?.let { it / 100f } ?: if (a.on) (if (now <= 0f) 1f else now) else now + 0.2f * (a.change ?: 0)).coerceIn(if (a.level == 0) 0f else 0.1f, 1f)
                if (a.warning) { prefs.warnVolume = to; fx.warnVolume = to } else { prefs.guideVolume = to; if (to == 0f) hush() }
                st.settingsRev++
                when { to == 0f -> "${name}을 껐어요."; a.change == 1 && now >= 1f -> "$name 크기가 이미 최대예요. 더 키우려면 기기 볼륨을 올려 주세요."; else -> "$name 크기를 ${(to * 100).roundToInt()}퍼센트로 맞췄어요." }
            }
            is elvia.navi.ai.DriveAction.Ask -> when (a.what) {
                elvia.navi.ai.Question.SPEED_LIMIT -> st.limit?.let { "지금 도로 제한속도는 시속 ${it}킬로미터예요." } ?: "지금 도로의 제한속도는 자료에 없어요."
                elvia.navi.ai.Question.NEXT_REST_AREA -> restSay()
                elvia.navi.ai.Question.NEXT_TURN -> if (!st.guiding) none else lastNext?.takeIf { it.first === route }?.let { elvia.navi.ai.Say.turn(it.third, it.second.action, it.second.street) } ?: "아직 다음 안내가 없어요. 도로를 따라 가 주세요."
                else -> if (!st.guiding || st.remainMin.isBlank()) none else when (a.what) {
                    elvia.navi.ai.Question.ARRIVAL_TIME -> "${elvia.navi.ai.Say.clock(st.eta)}에 도착할 것 같아요. ${elvia.navi.ai.Say.left(st.remainMin)}."
                    elvia.navi.ai.Question.REMAINING_DISTANCE -> "${st.remainDist.replace("km", "킬로미터")} 남았어요."
                    else -> "${elvia.navi.ai.Say.left(st.remainMin)}. ${elvia.navi.ai.Say.clock(st.eta)} 도착 예정이에요."
                }
            }
            is elvia.navi.ai.DriveAction.Via -> if (!st.guiding) (if (a.query.isBlank()) none else null) else {
                driveShow = true; closePanels(); st.viaMode = true; st.searching = true
                if (a.query.isBlank()) { st.searchMsg = "들를 곳을 검색하세요"; "들를 곳을 검색해 주세요." }
                else { st.voiceQuery = a.query; voicePick = true; val q = a.query
                    if (asked) ui.postDelayed({ if (st.viaMode) search(q) }, 2500) else search(q)   // 비서가 대답을 읽는 동안 내비가 겹쳐 말하지 않게
                    "들를 곳으로 ${a.query} 찾을게요." }
            }
        }
    }
    /** 앞쪽 가장 가까운 휴게소. 안내 중이면 경로 위의 것만 */
    private fun restSay(): String {
        val p = curPos ?: lastFix?.pos ?: return "아직 내 위치를 잡지 못했어요."
        val sf = safety ?: return "휴게소 자료가 아직 없어요."
        val g = guidance.takeIf { st.guiding }
        val hit = if (g != null) sf.rest.filter { it.kind == "services" && Math.abs(it.lat - p.lat) < 1.0 && Math.abs(it.lon - p.lon) < 1.2 }
            .mapNotNull { s -> g.pathDistance(LatLon(s.lat, s.lon), 100_000.0, 150.0)?.let { s to it } }.minByOrNull { it.second }
            else lastFix?.headingDeg?.let { sf.restAhead(p, it, 4000.0, setOf("services")) }
        val (s, d) = hit ?: return if (g != null) "남은 경로에 휴게소가 보이지 않아요." else "앞쪽 가까이에는 휴게소가 보이지 않아요."
        val name = s.name.ifBlank { "휴게소" }.let { if ("휴게소" in it) it else "$it 휴게소" }
        return "다음 휴게소는 $name, 약 ${if (d >= 1000) "${(d / 1000).roundToInt()}킬로미터" else "${(d / 100).roundToInt() * 100}미터"} 앞이에요."
    }
    /** 비서가 넘긴 말: 결과 문장을 돌려주면 비서가 읽음 (1 = 대답, 2 = 대답하고 내비 화면도 보여 줌, 3 = 내비가 할 말이 아님) */
    private val askReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: android.content.Intent) {
            if (!isOrderedBroadcast || !Seal.fromAssistant(c, i)) return
            val said = runCatching { driveSay(i.getStringExtra("text").orEmpty(), true) }.onFailure { Log.w("ELVIA", "ask failed: $it") }.getOrNull()
            if (said == null) { resultCode = 3; return }   // 켜져 있지만 내비가 할 말이 아님
            Log.i("ELVIA", "ASK '${i.getStringExtra("text")}' -> $said")
            resultCode = if (driveShow) 2 else 1; resultData = said
        }
    }

    // ── 선택 호출어 "코코": 화면이 보일 때만, 다른 음성 대화가 없을 때 짧게 반복해서 듣는다 ──
    private var wakeRec: android.speech.SpeechRecognizer? = null
    /** 0.2.8: 이 오류 뒤엔 같은 인식기를 다시 쓰면 계속 실패(클라이언트·사용 중·서버·연결 끊김·언어 미지원) */
    private val staleErrors = setOf(android.speech.SpeechRecognizer.ERROR_CLIENT, android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY, android.speech.SpeechRecognizer.ERROR_SERVER, 11, 12, 13)
    private var wakeVisible = false
    private var wakeErrors = 0
    private var wakeRest = ""
    private var wakePartial = false
    private var micAsked = false
    /** 0.2.7: '코코' 호출이 켜져 있는데 마이크 권한이 없으면(설치 직후) 한 번만 묻는다. 전엔 마이크 버튼을 누를 때만 물어 '코코'가 안 됐음. */
    private fun askMicOnce() {
        if (micAsked || !wakeVisible) return
        micAsked = true
        wakeMicPermission.launch(android.Manifest.permission.RECORD_AUDIO)
    }
    private val wakeMicPermission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok -> if (ok) wakeSchedule(500) }
    private val wakeLoop = Runnable { wakeListen() }
    private val wakeFire = Runnable { wakeGo(wakeRest) }
    private fun wakeSchedule(ms: Long) { if (!prefs.cocoSelf) return; ui.removeCallbacks(wakeLoop); ui.postDelayed(wakeLoop, ms) }
    private fun wakeStop() { ui.removeCallbacks(wakeLoop); ui.removeCallbacks(wakeFire); runCatching { wakeRec?.cancel() } }
    /** ELVIA 비서가 깔려 있으면 비서가 '코코'·'엘비아'를 대신 듣는다. 내비까지 기기 음성인식기를 붙잡고 있으면
     *  비서 마이크가 '사용 중(8)' 오류로 실패해서, 이때는 내비의 '코코' 대기를 쓰지 않는다. */
    private val assistantInstalled by lazy { runCatching { packageManager.getPackageInfo("com.k3.assistant", 0); true }.getOrDefault(false) }
    private val assistantOld by lazy { @Suppress("DEPRECATION") runCatching { packageManager.getPackageInfo("com.k3.assistant", 0).versionCode < 480 }.getOrDefault(false) }
    private fun wakeAllowed() = wakeVisible && prefs.naviWake && android.os.SystemClock.elapsedRealtime() >= assistantBusyUntil && selfListen() && st.voice == 0 && voiceChoose == null && !voicePick &&
        guideVoice?.speaking != true && !studio.busy &&
        checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED &&
        android.speech.SpeechRecognizer.isRecognitionAvailable(this)
    private fun wakeListen() {
        if (!wakeVisible || !prefs.naviWake || !prefs.cocoSelf) return   // 0.2.25 기본은 비서만 들음
        val now = android.os.SystemClock.elapsedRealtime()
        if (now < assistantBusyUntil) { wakeSchedule(assistantBusyUntil - now + 300); return }   // 0.2.7: 비서가 듣는 동안 쉬었다가 반드시 다시 시작(전엔 여기서 끝나 '코코'가 영영 꺼졌음)
        if (assistantOn()) { wakeSchedule(5000); return }                                   // 비서가 대신 듣는 중
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) { askMicOnce(); return }
        if (!wakeAllowed()) { wakeSchedule(1500); return }
        val r = wakeRec ?: android.speech.SpeechRecognizer.createSpeechRecognizer(this).also { wakeRec = it }
        r.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onReadyForSpeech(b: android.os.Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, b: android.os.Bundle?) {}
            override fun onPartialResults(b: android.os.Bundle?) {
                val list = b?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION) ?: return
                val rest = list.firstNotNullOfOrNull { VoiceDest.wake(it) } ?: return
                wakeRest = rest; wakePartial = true
                ui.removeCallbacks(wakeFire)
                // "코코"만 들렸으면 잠깐 기다렸다가 연다(뒤에 목적지를 이어 말하면 끝까지 듣는다)
                if (rest.isEmpty()) ui.postDelayed(wakeFire, 1000)
            }
            override fun onResults(b: android.os.Bundle?) {
                ui.removeCallbacks(wakeFire)
                wakeErrors = 0
                val list = b?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val rest = list.firstNotNullOfOrNull { VoiceDest.wake(it) } ?: if (wakePartial) wakeRest else null   // 0.2.7: 중간 결과에서 들린 '코코'를 마지막 결과가 덮어 놓치던 것
                wakePartial = false
                if (rest != null) wakeGo(rest) else wakeSchedule(200)
            }
            override fun onError(e: Int) {
                if (st.voice != 0) return                 // 호출되어 이미 대화 중
                wakeErrors++
                if (e in staleErrors) { runCatching { wakeRec?.destroy() }; wakeRec = null }   // 0.2.8: 고장 난 인식기를 다시 쓰지 않고 새로 만듦
                val ms = when (e) {
                    android.speech.SpeechRecognizer.ERROR_NO_MATCH, android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> { wakeErrors = 0; 200L }
                    android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> return
                    android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 2000L
                    android.speech.SpeechRecognizer.ERROR_NETWORK, android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> 5000L
                    else -> (1000L * wakeErrors).coerceAtMost(15000L)
                }
                wakeSchedule(ms)
            }
        })
        val i = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            .putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 3)   // 0.2.7: 기기 안 인식 팩이 없는 기기에서 계속 실패하던 PREFER_OFFLINE 제거 · 후보 3개 중 '코코' 찾기
        wakePartial = false
        try { r.startListening(i) } catch (e: RuntimeException) { wakeErrors++; wakeSchedule(3000) }
    }
    /** 호출됨: 뒤에 목적지까지 말했으면 바로 검색, "코코"만이면 마이크를 연다. */
    private fun wakeGo(rest: String) {
        wakeStop(); runCatching { wakeRec?.destroy() }; wakeRec = null   // 0.2.7: 호출 인식기를 완전히 놓은 뒤 명령을 들음(겹치면 '사용 중(8)' 오류)
        if (st.voice != 0 || voiceChoose != null) return
        Log.i("ELVIA", "WAKE 코코 rest='$rest'")
        if (voiceCommand(rest)) cue(elvia.navi.ai.Cue.MIC, "mic_open", 0)
        else if (VoiceDest.parse(rest).isNotEmpty()) { cue(elvia.navi.ai.Cue.MIC, "mic_open", 0); hush(); destHeard(rest) }
        else { st.voice = 1; st.voiceText = "무엇을 도와드릴까요?"; st.voiceSub = "목적지를 말씀해 주세요"; ui.postDelayed({ if (st.voice == 1) { st.voice = 0; mic() } }, 250) }
    }
    /** 한 번 듣는다. voiceChoose가 있으면 번호 대답, 없으면 목적지를 듣는다. */
    private fun listen() {
        val choosing = voiceChoose != null; val asking = flow.question
        wakeStop(); runCatching { wakeRec?.destroy() }; wakeRec = null   // 0.2.8: '코코' 인식기를 완전히 놓고 듣기(두 인식기가 겹치면 '사용 중(8)')
        if (assistantInstalled) runCatching {   // 이 앱이 직접 듣는 동안 비서 호출어 듣기를 잠깐 쉬게 함
            sendBroadcast(android.content.Intent("com.k3.assistant.action.NAVI_MIC_PAUSE").setPackage("com.k3.assistant").putExtra("ms", 12_000L).let { Seal.sign(this, it) })
        }
        cue(elvia.navi.ai.Cue.MIC, "mic_open", 0)
        ui.removeCallbacks(hideVoice)
        st.voice = 1
        if (asking.isNotEmpty()) { st.voiceText = asking; st.voiceSub = "맞으면 ‘응’, 아니면 ‘아니’라고 말씀해 주세요" }
        else if (choosing) { st.voiceText = "몇 번째 장소로 안내할까요?"; st.voiceSub = "‘첫 번째’처럼 말씀해 주세요" }
        else { st.voiceText = if (st.viaMode) "어디를 들를까요?" else "무엇을 도와드릴까요?"; st.voiceSub = "목적지를 말씀해 주세요" }
        val r = recognizer ?: android.speech.SpeechRecognizer.createSpeechRecognizer(this).also { recognizer = it }
        r.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onReadyForSpeech(b: android.os.Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) { st.voiceLevel = (v / 8f).coerceIn(0f, 1f) }   // 0.2.7: 보통 말소리(4~8 dB)가 게이지 절반~끝까지 가게(전엔 크게 말해도 절반)
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() { st.voiceLevel = 0f; if (st.voice == 1) st.voiceSub = "알아듣는 중…" }
            override fun onEvent(t: Int, b: android.os.Bundle?) {}
            override fun onPartialResults(b: android.os.Bundle?) {
                val p = b?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!p.isNullOrBlank() && st.voice == 1) st.voiceSub = "“$p”"
            }
            override fun onError(e: Int) {
                if (e in staleErrors) { runCatching { recognizer?.destroy() }; recognizer = null }   // 0.2.8: 오류(5·8·11 등) 난 인식기는 버리고 다음에 새로 만듦
                if (st.voice != 1) return
                releaseAssistant()
                val quiet = e == android.speech.SpeechRecognizer.ERROR_NO_MATCH || e == android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                if (choosing && quiet) { choiceAgain(); return }
                voiceChoose = null; flow.forget()
                if (quiet) { voiceCancel(); return }   // 0.2.5: 못 들었으면 오류 문구 없이 조용히 닫음(다시 ‘코코’ 대기)
                voiceSay(when {
                    quiet -> "잘 듣지 못했어요"
                    e == android.speech.SpeechRecognizer.ERROR_NETWORK || e == android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "인터넷 연결을 확인해 주세요"
                    else -> "음성 인식을 하지 못했어요"
                }, if (choosing) "목록에서 눌러 고르거나 마이크를 눌러 주세요" else "마이크를 눌러 다시 말해 주세요")
            }
            override fun onResults(b: android.os.Bundle?) {
                val alts = b?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().map { it.trim() }
                val heard = alts.firstOrNull().orEmpty()
                releaseAssistant()
                // 0.2.8: 번호 고르기는 후보 여러 개 중 번호로 알아들은 첫 후보를 씀('세 번째'를 '세번 째'·'새 번째'로 받아도)
                if (choosing) { val names = voiceChoose?.map { it.name }.orEmpty(); choiceHeard(alts.firstOrNull { VoiceDest.choice(it, names) != -1 } ?: heard); return }
                if (flow.asking) step(flow.answered(heard), heard) else destHeard(heard, alts.drop(1))
            }
        })
        val i = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            .putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        try { r.startListening(i) } catch (e: RuntimeException) { voiceChoose = null; flow.forget(); voiceSay("음성 인식을 시작하지 못했어요", "잠시 뒤 다시 눌러 주세요") }
    }
    /** 검색이 끝나면 불림: 음성으로 시작한 검색이면 결과를 보여 주고 몇 번째로 갈지 묻는다(하나뿐이면 바로 안내). */
    private fun voiceResults(res: List<kr.elvia.navi.data.SearchResult>) {
        if (!voicePick) return
        voicePick = false
        if (res.isEmpty() && !st.viaMode) pendingStop = ""   // 목적지를 못 찾았으면 들를 곳도 잊는다
        if (res.isEmpty()) { voiceSay("‘${st.voiceQuery}’${elvia.navi.ai.Say.eul(st.voiceQuery).takeLast(1)} 찾지 못했어요", st.searchMsg.ifBlank { "다른 이름으로 다시 말씀해 주세요" }, 7000); return }
        // 바로 안내는 이름이 말한 것과 같을 때만: 결과가 하나여도 이름이 다르면(대전역 → '대전') 목록을 보여 주고 묻는다
        val q = kr.elvia.navi.data.PlaceIndex.norm(st.voiceQuery)
        fun same(r: kr.elvia.navi.data.SearchResult) = !r.guessedName && kr.elvia.navi.data.PlaceIndex.norm(r.name).let { it == q || it == q + "역" }
        val second = res.getOrNull(1)
        val sure = same(res[0]) && (exactTop || res.size == 1) &&
            (second == null || !same(second) || kr.elvia.navi.data.NaverPlaces.meters(res[0].lat, res[0].lon, second.lat, second.lon) < 600)
        if (sure) {
            val r = res[0]
            voiceSay(if (st.viaMode) "들를 곳: ${r.name}" else "${VoiceDest.towards(r.name)} 경로 안내해 드릴게요", r.address, 7000)
            pick(r); return
        }
        st.searching = true                      // 번호 붙은 결과 목록을 연다
        voiceChoose = res.take(VoiceDest.WORD.size); voiceRetry = 0
        askChoice(if (st.viaMode) "들를 곳은 몇 번째로 할까요?" else "몇 번째 장소로 안내할까요?")
    }
    /** 질문을 말하고, 안내 음성이 끝날 즈음 번호 대답을 듣기 시작한다(자기 목소리를 듣지 않도록). */
    private fun askChoice(q: String) = ask(q, "‘첫 번째’처럼 말씀해 주세요")
    private fun ask(q: String, hint: String) {
        voiceSay(q, hint, 0)
        ui.removeCallbacks(listenChoice)
        if (tts == null) { ui.postDelayed(listenChoice, 300); return }
        choiceUtterance = "choice-" + android.os.SystemClock.elapsedRealtime()
        speak(q, choiceUtterance)
        ui.postDelayed(listenChoice, 1200L + q.length * 160L)   // 0.2.7: 끝났다는 신호(onDone)를 받으면 바로 듣고, 신호가 안 오면 넉넉히 기다린 뒤 듣는다(자기 목소리를 듣지 않게)
    }
    @Volatile private var choiceUtterance = ""
    private fun choiceSpoken(id: String?) { if (id != null && id == choiceUtterance) ui.post { choiceUtterance = ""; ui.removeCallbacks(listenChoice); ui.postDelayed(listenChoice, 250) } }
    private fun choiceAgain() {
        if (voiceRetry++ >= 1) {
            voiceChoose = null
            voiceSay("번호를 알아듣지 못했어요", "목록에서 눌러 고르거나 마이크를 눌러 주세요", 7000); return
        }
        askChoice(if (st.viaMode) "다시 말씀해 주세요. 몇 번째 장소에 들를까요?" else "다시 말씀해 주세요. 몇 번째 장소로 갈까요?")
    }
    private fun choiceHeard(heard: String) {
        val list = voiceChoose ?: return
        val i = VoiceDest.choice(heard, list.map { it.name })
        Log.i("ELVIA", "VOICE choice '$heard' -> $i of ${list.size}")
        when {
            i == -2 -> {   // 0.2.22 들를 곳만 그만둔 것인데 "안내를 취소했어요"라고 했고, 다음에 찾은 목적지가 들를 곳으로 들어갔음
                val via = st.viaMode; pendingStop = ""; voiceChoose = null; voiceCancel()
                if (via) closePanel()
                voiceSay(if (via) "들를 곳은 넣지 않을게요" else "안내를 취소했어요", "", 3000)
            }
            i < 0 -> choiceAgain()
            else -> {
                voiceChoose = null
                val r = list[i]
                val say = if (st.viaMode) "${VoiceDest.WORD[i]} 장소에 들를게요" else "${VoiceDest.WORD[i]} 경로로 안내해 드릴게요"
                voiceSay(say, r.name, 7000)
                speak(say)
                pick(r)
            }
        }
    }

    // ── 빠른 메뉴 ──
    private var destName = "목적지"; set(v) { field = v; st.goal = if (v == "목적지") "" else v }
    override fun quick(kind: String) {
        closePanels()
        when (kind) {
            "fuel", "parking" -> {
                val r = route; val pos = curPos ?: here()
                val idx = r?.let { idxOf(it, progressM) } ?: 0
                val kinds = if (kind == "fuel") setOf("fuel", "charging") else setOf("parking")
                val px = poi; st.nearbyTitle = if (kind == "fuel") "주유소·충전소" else "주차장"; val title = st.nearbyTitle
                Thread { val list = px?.near(kinds, pos, r, idx).orEmpty(); ui.post { if (st.nearbyTitle != title) return@post   // 그 사이 닫았음
                st.nearby = list.map { (p, d) -> kr.elvia.navi.data.SearchResult(p.name, "${fmt(d).let { it.first + it.second }} · ${if (p.kind == "charging") "충전소" else p.brand}".trimEnd(' ', '·'), p.lat, p.lon) }
                Log.i("ELVIA", "QUICK $kind -> ${st.nearby.size} (${st.nearby.take(3).joinToString { it.name + " " + it.address }})") } }.start()
            }
            "route" -> routeOptions()
            "via" -> { st.viaMode = true; st.searching = true; st.searchMsg = "들를 곳을 검색하세요" }
        }
    }
    override fun closePanels() { st.nearbyTitle = ""; st.nearby = emptyList(); st.routeOptions = emptyList(); opts = emptyList()
        if (optionsBusy) { optionsBusy = false; optionsGen++ } }   // 계산 중에 닫으면 나중에 다시 뜨지 않게
    private var optionsBusy = false; private var optionsGen = 0
    override fun pickNearby(r: kr.elvia.navi.data.SearchResult) { val park = st.nearbyTitle == PARK_TITLE; closePanels(); if (park) parkAt(r) else addVia(r) }

    /** 들를 곳 추가: 지금 위치 → 경유지 → 원래 목적지 */
    private fun addVia(v: kr.elvia.navi.data.SearchResult) {
        val d = dest ?: run { pick(v); return }; val rr = rerouter ?: return
        val from = curPos ?: here(); val hd = if (sim != null) -1.0 else heading()
        st.rerouting = true; val gen = ++routeGen
        Thread {
            val via = LatLon(v.lat, v.lon)
            val (nr0, online) = findRoute(rr, from, d, via, hd, 6000)
            val nr = nr0?.let { runCatching { rr.annotateLimits(it) }.getOrDefault(it) }
            ui.post {
                if (gen != routeGen) return@post
                st.rerouting = false
                if (nr == null) { voiceSay("${v.name} 경유 경로를 찾지 못했어요", "원래 경로로 계속 안내해요.", 6000); speak("${elvia.navi.ai.Say.eul(v.name)} 경유하는 경로를 찾지 못했어요."); return@post }
                Log.i("ELVIA", "VIA ${v.name}: ${nr.length.roundToInt()} m")
                speak(if (viaPoint != null) "들를 곳을 ${v.name}${GuidanceEngine.ro(v.name)} 바꿨어요." else "${elvia.navi.ai.Say.eul(v.name)} 경유합니다.")   // 경유지는 한 곳만: 앞의 것이 바뀌면 알림
                viaPoint = via
                startGuidanceKeepingDest(nr, d, online?.traffic ?: emptyList())
            }
        }.start()
    }

    private fun startGuidanceKeepingDest(r: Route, d: LatLon, traffic: List<kr.elvia.navi.data.Traffic>) {
        if (sim != null) { route = r; guidance = GuidanceEngine(r); progressM = 0.0; sim?.follow(r); navi.setRoute(emptyList(), r.coords) }
        else startGuidance(r, 1.0)
        dest = d; saveTrip(); setTraffic(r, traffic)
    }

    /** 실시간 교통(네이버 키)과 기기 안 계산을 합친 경로 후보 하나 */
    private class Opt(val name: String, val route: Route, val timeS: Int, val toll: Int?, val traffic: List<kr.elvia.navi.data.Traffic>, val mode: elvia.navi.routing.RouteMode?, val naver: String?, val note: String = "", val fuel: Int = 0) {
        val also = LinkedHashSet<String>()   // 같은 길로 나온 다른 종류의 이름
        fun join(o: Opt) { (listOf(o.name) + o.also).map { it.substringBefore("(") }.forEach { if (it != name.substringBefore("(")) also += it } } }
    private fun roadOf(o: Opt) = elvia.navi.guidance.RouteView.mainRoad(o.route, pvOpts.firstOrNull()?.route)
    private var opts: List<Opt> = emptyList()
    private fun hm(s: Int): String = elvia.navi.ai.Say.duration((s / 60.0).roundToInt().coerceAtLeast(1))

    /** 실제로 같은 길 (0.2.51: 거리·시간만 비슷한 다른 길이 하나로 합쳐지거나, 같은 길이 시간만 달라 둘로 나오던 것을 길 모양으로 비교) */
    private fun sameRoad(a: Opt, b: Opt) = elvia.navi.guidance.RouteView.same(a.route, b.route)
    /** 네이버(키가 있을 때)와 기기 안 계산으로 여러 경로를 구해 같은 길은 하나로 합침 (뒤 스레드에서 부름) */
    private fun compareRoutes(from: LatLon, d: LatLon, via: LatLon?, hd0: Double, early: ((List<Opt>) -> Unit)? = null): List<Opt> {
        val rr = rerouter; val list = ArrayList<Opt>(); rr?.takeIf { it.mode != elvia.navi.routing.RouteMode.FAMILIAR }?.let { remember(it, from, d) }   // 간 길로 가는 중에는 그 기록을 그대로
        val lot = rr?.offRoad(from, lastFix?.speedKmh ?: 0.0) == true; val hd = if (lot) -1.0 else hd0   // 0.2.24 단지·주차장 안
        val known = lotStart?.takeIf { Route.dist(it.first, from) < 30 }?.second
        val start = if (lot && known != null) known else if (lot && keys.hasNaver) runCatching { localRoute(rr!!, from, d, via, hd, rr.mode, true) }.getOrNull()?.coords?.first() ?: from else from
        if (keys.hasNaver) runCatching {
            directions.routes(start, d, listOf("traoptimal", "trafast", "tracomfort", "traavoidtoll", "traavoidcaronly"), via).forEach { o ->
                list += Opt(NAVER_NAMES[o.option] ?: o.option, o.route, o.durationS, o.tollFare, o.traffic, null, o.option, fuel = o.fuel) }
        }
        fun tidy(l: List<Opt>): List<Opt> { val uniq = ArrayList<Opt>(); val ok = gates?.let { h -> l.filter { !h.crosses(it.route) }.ifEmpty { l } } ?: l   // 하이패스가 없으면 전용 요금소를 지나는 경로는 뺌
            for (o in ok) { val s = uniq.firstOrNull { sameRoad(it, o) }; if (s == null) uniq += o else s.join(o) }
            return uniq.map { o -> (if (o.naver != null && rr != null) Opt(o.name, runCatching { rr.annotateLimits(o.route) }.getOrDefault(o.route), o.timeS, o.toll, o.traffic, null, o.naver, noteOf(o.route), o.fuel) else Opt(o.name, o.route, o.timeS, o.toll, o.traffic, o.mode, o.naver, noteOf(o.route))).also { it.also += o.also } } }
        if (early != null && list.isNotEmpty() && rr != null) early(tidy(list))
        if (rr != null) for (m in elvia.navi.routing.RouteMode.values()) { val r = runCatching { localRoute(rr, from, d, via, hd, m, lot) }.getOrNull() ?: continue
            list += Opt(if (keys.hasNaver && !m.own) "${m.label}(기기)" else m.label, r, r.totalTimeS, null, emptyList(), m, null) }
        return tidy(list)
    }
    /** 화면 카드: 첫 경로와 비교 */
    private fun choices(list: List<Opt>): List<kr.elvia.navi.ui.RouteChoice> { val base = list.firstOrNull() ?: return emptyList()
        val tags = elvia.navi.guidance.RouteView.tags(list.map { elvia.navi.guidance.RouteView.Cost(it.timeS, it.route.length, it.toll) })
        return list.mapIndexed { i, o ->
            val km = o.route.length / 1000
            val cmp = if (i == 0) "가장 먼저 추천" else {
                val dm = ((o.timeS - base.timeS) / 60.0).roundToInt(); val dk = km - base.route.length / 1000
                "${if (dm >= 0) "+" else ""}${dm}분 · ${if (dk >= 0) "+" else ""}${"%.1f".format(dk)}km" }
            kr.elvia.navi.ui.RouteChoice(o.name, "${"%.1f".format(km)}km${o.toll?.let { " · " + elvia.navi.guidance.TollCar.text(it, prefs.carType, prefs.carEco, prefs.hipass, Calendar.getInstance().get(Calendar.YEAR)) } ?: ""}${if (o.fuel >= 100) " · 연료비 약 ${"%,d".format(o.fuel / 100 * 100)}원" else ""}", hm(o.timeS), cmp, o.naver != null, listOfNotNull(o.toll?.let { elvia.navi.guidance.TollCar.note(it, prefs.carType, prefs.carEco, prefs.hipass, Calendar.getInstance().get(Calendar.YEAR)) }, o.also.takeIf { it.isNotEmpty() }?.let { it.joinToString("·") + "도 이 길" }, o.note.ifBlank { null }).joinToString(" · "), tags.getOrElse(i) { emptyList() }, elvia.navi.guidance.RouteView.mainRoad(o.route, base.route), clockText(System.currentTimeMillis() + o.timeS * 1000L).substringAfter(" ") + " 도착")
        } }

    /** 경로 고르기: 기기 안에서 추천·큰길 우선·거리 우선·무료 우선·고속도로 회피를 계산(인터넷 없이),
     *  네이버 키가 있으면 실시간 추천·빠른 길·편한 길·무료·자동차전용 회피를 더한다. 같은 길은 하나로 합치고 첫 경로와 비교해 보여 줌 */
    private fun routeOptions() {
        val d = dest ?: return; val from = curPos ?: here(); val rr = rerouter
        val hd = if (sim != null) -1.0 else heading()
        // 경로 비교는 재탐색(경로 이탈)을 막지 않게 따로 표시: routeGen·rerouting을 쓰지 않음
        val via = viaPoint   // 0.2.16 들를 곳을 넣어 둔 채 비교 (전에는 말없이 빠졌음)
        optionsBusy = true; val gen = ++optionsGen; val rg = routeGen
        st.routeOptions = listOf(kr.elvia.navi.ui.RouteChoice("계산 중…", "여러 경로를 비교하고 있어요", "", "", false))
        Thread {
            val annotated = compareRoutes(from, d, via, hd)
            ui.post {
                if (gen != optionsGen) return@post   // 닫았음
                optionsBusy = false
                if (rg != routeGen || !st.guiding) { st.routeOptions = emptyList(); return@post }   // 그 사이 경로가 바뀜 → '계산 중' 카드도 치움
                opts = annotated
                st.routeOptions = if (annotated.isEmpty()) listOf(kr.elvia.navi.ui.RouteChoice("경로 없음", "다른 경로를 찾지 못했어요${if (keys.hasNaver) " (${directions.lastError})" else ""}"))
                    else choices(annotated)
                Log.i("ELVIA", "ROUTE OPTIONS ${st.routeOptions.joinToString { it.label + " " + it.time + " " + it.detail }}")
            }
        }.start()
    }
    override fun pickRouteOption(i: Int) {
        val o = opts.getOrNull(i); val d = dest; closePanels()
        if (o == null || d == null) return
        pickedMode(o.mode)
        naverOpt = o.naver ?: optFor(o.mode ?: rerouter?.mode ?: elvia.navi.routing.RouteMode.RECOMMEND)
        speak("${o.name.substringBefore("(")} 경로로 안내합니다.")
        routeGen++
        startGuidanceKeepingDest(o.route, d, o.traffic)
    }

    /** 경로선 위 실시간 교통 색 (설정에서 끌 수 있음). 지도를 다시 불러와도 되살리려고 기억해 둠 */
    private var lastTraffic: Pair<Route, List<kr.elvia.navi.data.Traffic>>? = null
    private var etaK = 1.0; private var lastRawS = 0
    private fun setTraffic(r: Route, segs: List<kr.elvia.navi.data.Traffic>) {
        if (lastTraffic?.first !== r) { etaK = 1.0; liveCheckAt = mono() - if (segs.isEmpty()) 270_000 else 0 }   // 교통을 모르는 길이면 30초 뒤에 바로 물어봄
        lastTraffic = r to segs; jams = elvia.navi.guidance.JamTalk.merge(segs.map { elvia.navi.guidance.Jam(r.cum[it.from.coerceIn(0, r.coords.size - 1)], r.cum[it.to.coerceIn(0, r.coords.size - 1)], it.level) })
        navi.setTraffic(r, if (prefs.showTraffic) segs else emptyList()); st.bar = if (prefs.showTraffic) elvia.navi.guidance.RouteView.bar(r.length, jams) else emptyList()
    }

    /** 5분마다 실시간 교통을 새로 받아 (네이버 키) 경로 색·정체·도착 시각을 맞추고, 3분 넘게 빠른 길이 있으면 물어보거나(기본) 바로 바꿈 */
    private fun liveTrafficCheck() {
        if (!keys.hasNaver || !st.guiding || st.arrived || st.rerouting || lotFrom != null || st.gpsLost || !onRouteNow) return
        val now = mono(); if (now - liveCheckAt < 5 * 60_000) return; liveCheckAt = now
        val d = dest ?: return; val pos = curPos ?: return; val r = route ?: return; val gen = routeGen; val rr = rerouter; val raw = lastRawS
        val look = prefs.liveReroute && rr?.mode?.own != true && st.faster == null
        val opts = if (look && naverOpt == "traoptimal") listOf(naverOpt, "trafast") else listOf(naverOpt)   // 무료도로처럼 직접 고른 종류는 그 안에서만 비교
        Thread {
            val l = runCatching { directions.routes(pos, d, opts, viaPoint) }.getOrDefault(emptyList()).map { o -> o to elvia.navi.guidance.TrafficMatch.map(r, o.route, o.traffic.map { Triple(it.from, it.to, it.level) }) }
            if (l.isEmpty()) return@Thread
            val same = l.filter { it.second.second >= 0.93 }.minByOrNull { it.first.durationS }?.first; val most = l.maxByOrNull { it.second.second }!!
            val fast = lastFix?.let { it.speedKmh > 10 } == true && lastGoodHeading >= 0
            val best = if (!look) null else l.filter { it.second.second < 0.93 }.map { it.first }.filter { gates?.crosses(it.route) != true && !(fast && startsBackward(it.route, lastGoodHeading)) }.minByOrNull { it.durationS }
            val nl = best?.let { b -> rr?.let { runCatching { it.annotateLimits(b.route) }.getOrNull() } ?: b.route }
            ui.post {
                if (gen != routeGen || !st.guiding || route !== r || st.arrived) return@post
                if (most.second.second > 0.3) setTraffic(r, most.second.first.map { kr.elvia.navi.data.Traffic(it.first, it.second, it.third) })
                if (same != null && raw > 60) etaK = (same.durationS.toDouble() / raw).coerceIn(0.4, 5.0)
                val cur = same?.durationS ?: lastRemainS
                Log.i("ELVIA", "TRAFFIC same=${same?.durationS} best=${best?.durationS} raw=$raw share=${"%.2f".format(most.second.second)} jams=${jams.size}")
                if (best == null || nl == null || cur <= 0) return@post
                val gain = cur - best.durationS; if (!fasterAsk.worth(gain, cur, mono())) return@post
                offer = Offer(r, nl, best.traffic, gain)
                if (prefs.fasterMode == "auto") { fasterTake(); speak("교통 상황이 바뀌어 ${(gain / 60.0).roundToInt()}분 빠른 길로 바꿨어요."); return@post }
                fun more(m: Double, toll: Int?) = "%.1fkm".format(m / 1000) + (toll?.let { " · " + elvia.navi.guidance.TollCar.text(it, prefs.carType, prefs.carEco, prefs.hipass, Calendar.getInstance().get(Calendar.YEAR)) } ?: "")
                navi.setAlt(nl.coords); st.faster = kr.elvia.navi.ui.FasterOffer((gain / 60.0).roundToInt(), hm(cur), more((r.length - progressM).coerceAtLeast(0.0), same?.tollFare), hm(best.durationS), more(nl.length, best.tollFare), newRoad(best.route, r), OFFER_S)
                if (!talking() && canTalk()) speak("더 빠른 길이 있습니다. 화면에서 골라 주세요."); ui.removeCallbacks(offerTick); ui.postDelayed(offerTick, 1000)
            }
        }.start()
    }
    private class Offer(val on: Route, val route: Route, val traffic: List<kr.elvia.navi.data.Traffic>, val gain: Int)
    private var offer: Offer? = null; private val fasterAsk = elvia.navi.guidance.FasterAsk()
    private val offerTick = object : Runnable { override fun run() { val f = st.faster ?: return; if (offerPassed()) { dropOffer(); return }; if (f.left <= 1) { fasterAnswer(false); return }; st.faster = f.copy(left = f.left - 1); ui.postDelayed(this, 1000) } }
    /** 물어보는 사이에 새 길로 갈라지는 곳을 지나쳤는지 */
    private fun offerPassed(): Boolean { val o = offer ?: return false; val p = curPos ?: return false; return elvia.navi.guidance.ItsData.along(o.route, listOf(p), { it }, 60.0, false, 0.0, 4000.0).isEmpty() }
    private fun dropOffer() { offer = null; if (st.faster != null) { st.faster = null; navi.setAlt(emptyList()) }; ui.removeCallbacks(offerTick) }
    private fun fasterTake() { val o = offer ?: return; dropOffer(); routeGen++
        route = o.route; guidance = GuidanceEngine(o.route); progressM = 0.0; drPos = null
        navi.setRoute(emptyList(), o.route.coords); setTraffic(o.route, o.traffic); sim?.follow(o.route); saveTrip() }
    /** 대답이 없으면 지금 길 그대로 */
    override fun fasterAnswer(yes: Boolean) { val o = offer ?: run { dropOffer(); return }; if (yes && offerPassed()) { dropOffer(); speak("갈라지는 곳을 지나서 지금 길로 계속 안내합니다.") } else if (yes) { fasterTake(); speak("빠른 경로로 안내합니다.") } else { fasterAsk.refused(o.gain, mono()); dropOffer() } }
    /** 새 길에만 있는 가장 긴 도로 이름 */
    private fun newRoad(o: Route, r: Route): String { val mine = r.streets.map { it.third }.toSet(); val e = o.coords.size - 1
        return o.streets.filter { it.third.isNotBlank() && it.third !in mine }.groupBy { it.third }.mapValues { (_, v) -> v.sumOf { o.cum[it.second.coerceIn(0, e)] - o.cum[it.first.coerceIn(0, e)] } }.maxByOrNull { it.value }?.takeIf { it.value >= 800 }?.let { "${it.key} 쪽으로 가는 길" } ?: "" }
    private var lastRemainS = 0

    // ── 0.2.49 안내 중 지도 표시: 회전 화살표, 단지 안 점선, 도로 이름 ──
    private var turnKey: Pair<Route, Int>? = null; private var linkAt: LatLon? = null; private var linkMs = 0L; private var destAt: LatLon? = null
    private fun mapMarks(r: Route, gs: elvia.navi.guidance.GuidanceState, f: Simulator.SimFix) {
        val n = gs.next?.takeIf { gs.distanceToNextM < 600 && !st.arrived && onRouteNow }; val k = n?.let { r to it.fromIdx } ?: (r to -1)
        if (turnKey?.first !== k.first || turnKey?.second != k.second) { turnKey = k; navi.setTurn(n?.let { elvia.navi.guidance.RouteView.turnArrows(r, it) } ?: emptyList()) }
        val t = mono(); if (t - linkMs > 1000 && (linkAt == null || Route.dist(linkAt!!, f.pos) > 8)) { linkMs = t; linkAt = f.pos
            navi.setLink(listOfNotNull(if (lotFrom != null && gs.offRouteM > 15) link(f.pos, gs.snapped) else null, destAt?.let { link(r.coords.last(), it) }))
            val to = (destAt ?: r.coords.last()).takeIf { prefs.destLine && !st.arrived && Route.dist(it, f.pos) > 300 }; navi.setWay(f.pos.takeIf { to != null }, to) }
        val s = r.streetAt(idxOf(r, gs.progressM)).substringBefore("|"); if (s != st.road) st.road = s
    }
    /** 경로 위 방지턱·건널목을 지도에 (알림을 꺼 둔 것은 빼고) */
    private fun spotsShow(r: Route) { val off = hazardOff(); navi.setSpots(hazards.filter { (it.kind == "bump" || it.kind == "rail") && it.kind !in off }.take(300).map { it.kind to elvia.navi.guidance.RouteView.pointAt(r, it.s) }) }
    private fun link(a: LatLon, b: LatLon) = elvia.navi.guidance.RouteView.link(a, b, if (!prefs.keepTrips) emptyList() else synchronized(tripLock) { trips.near(a) })
    private fun marksOff() { turnKey = null; linkAt = null; destAt = null; navi.setTurn(emptyList()); navi.setLink(emptyList()); navi.setWay(null, null); navi.setSpots(emptyList()); st.bar = emptyList(); st.road = "" }

    // ── 0.2.49 고른 장소를 지도에서 확인 → 도착지로 ──
    private var viewTouched = false; private var placeGen = 0
    private fun hideKeys() { currentFocus?.let { v -> (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0) } }
    private fun historyShow() { val day = java.text.SimpleDateFormat("MM.dd.", java.util.Locale.KOREAN)
        st.history = places.history(12).map { (p, w, t) -> kr.elvia.navi.ui.HistRow(p?.let { asResult(it) }, w, if (t > 0) day.format(java.util.Date(t)) else "") } }
    override fun searchTyped(q: String) { if (q.isBlank()) return; if (st.savePlace.isBlank()) { places.addWord(q, System.currentTimeMillis()); historyShow() }; st.searching = true; hideKeys(); search(q) }
    override fun forget(h: kr.elvia.navi.ui.HistRow) { val p = h.place; if (p != null) places.removeRecent(p.lat, p.lon) else places.removeWord(h.word); historyShow() }
    override fun openPlace(r: kr.elvia.navi.data.SearchResult) {
        if (st.guiding || st.viaMode || st.savePlace.isNotBlank() || voiceChoose != null || !prefs.placeCheck) { pick(r); return }   // 달리는 중·저장·음성으로 고르는 중에는 바로
        hideKeys(); val back = st.searching && st.results.isNotEmpty(); st.searching = false; st.panelOpen = false; st.searchMsg = ""; closePanels(); if (st.preview.isNotBlank()) clearPreview()
        val me = lastFix?.pos ?: approxPos; val kind = r.kind.ifBlank { if (r.address in kr.elvia.navi.data.PlaceIndex.LABEL.values) r.address else "" }; val addr = r.address.takeIf { it != kind }.orEmpty()
        st.place = kr.elvia.navi.ui.PlaceView(r, kind, addr, me?.let { fmt(Route.dist(it, LatLon(r.lat, r.lon))).let { (a, b) -> "$a$b" } } ?: "", places.favorites.any { it.key != "home" && it.key != "work" && same(it.value, r) }, back)
        showPlace(); val gen = ++placeGen
        if (addr.isBlank() && keys.hasNaver) Thread { val a = naver.reverse(r.lat, r.lon) ?: return@Thread; ui.post { val p = st.place; if (gen == placeGen && p != null) st.place = p.copy(addr = a, r = if (p.r.address.isBlank() || p.r.address == p.kind) p.r.copy(address = a) else p.r) } }.start()
    }
    private fun same(p: elvia.navi.ai.Place, r: kr.elvia.navi.data.SearchResult) = Math.abs(p.lat - r.lat) < 0.0003 && Math.abs(p.lon - r.lon) < 0.0003
    private fun showPlace() { val p = st.place ?: return; st.following = false; navi.setRoute(emptyList(), emptyList()); navi.setPin(LatLon(p.r.lat, p.r.lon))
        afterSheet { navi.fit(listOf(LatLon(p.r.lat, p.r.lon)), listOf(if (mapView.height > mapView.width * 1.1) doubleArrayOf(0.0, 0.0, 0.0, mapView.height - sheetTop()) else doubleArrayOf(sheetRight(), 0.0, 0.0, 0.0)), 16.0) } }
    /** 가로 화면: 왼쪽 창의 오른쪽 끝 */
    private fun sheetRight(): Double = st.sheetRect.right.toDouble().takeIf { st.sheetRect.width > 0 && it in mapView.width * 0.15..mapView.width * 0.75 } ?: (mapView.width * 0.43)
    /** 지도에 창이 그려진 뒤 그 자리를 피해 맞춤. 창이 아직 안 그려졌으면 어림으로 먼저 맞추고 잠시 뒤 한 번 더 */
    private fun afterSheet(f: () -> Unit) { viewTouched = false; f(); ui.postDelayed({ if (!viewTouched && !isDestroyed && !st.following && (st.place != null || st.preview.isNotBlank() || marksOn)) f() }, 350) }
    private fun sheetTop(): Double = st.sheetRect.top.toDouble().takeIf { st.sheetRect.height > 0 && it in mapView.height * 0.3..mapView.height.toDouble() } ?: (mapView.height * 0.68)
    /** 검색 결과를 지도에 번호 핀으로. 첫 결과와 그 둘레(8km) 결과가 함께 보이게 맞춤. 달리는 중이면 지도는 그대로 두고 핀만 */
    private var marksOn = false
    private fun showMarks(l: List<kr.elvia.navi.data.SearchResult>) {
        val p = l.map { LatLon(it.lat, it.lon) }; navi.setMarks(p); val was = marksOn; marksOn = p.isNotEmpty()
        if (p.isEmpty()) { if (was && !st.guiding && st.place == null && st.preview.isBlank() && !st.mapPick && !viewTouched) recenter(); return }
        if ((lastFix?.speedKmh ?: 0.0) >= 5) { viewTouched = true; return }
        navi.setRoute(emptyList(), emptyList()); val near = p.filter { Route.dist(it, p[0]) < 8000 }
        afterSheet { val w = mapView.width.toDouble(); val h = mapView.height.toDouble()
            navi.fit(near, listOf(if (h > w * 1.1) doubleArrayOf(w * 0.08, h * 0.08, w * 0.08, h * 0.72) else doubleArrayOf(sheetRight() + w * 0.05, h * 0.14, w * 0.07, h * 0.08)), 16.0) } }
    /** 장소 확인 카드의 '주차장': 그 둘레 800m 주차장을 가까운 순서로 보여 주고, 고르면 거기로 */
    override fun placePark() { val p = st.place ?: return; val px = poi; val d = LatLon(p.r.lat, p.r.lon); val gen = ++placeGen
        Thread { val l = px?.around("parking", d, 800.0, 6).orEmpty(); ui.post { if (gen != placeGen || st.place == null) return@post
            st.place = null; navi.setPin(null); st.searchBusy = false; st.sortNear = false; st.results = l.map { (q, m) -> kr.elvia.navi.data.SearchResult(q.name.ifBlank { "주차장" }, "목적지에서 ${fmt(m).let { it.first + it.second }}", q.lat, q.lon, lastFix?.pos?.let { Route.dist(it, LatLon(q.lat, q.lon)) }) }
            st.searchMsg = if (l.isEmpty()) "${p.r.name} 둘레 800m 안에서 주차장을 찾지 못했어요." else "${p.r.name} 근처 주차장"; st.searching = true } }.start() }
    override fun placeGo() { st.place?.let { pick(it.r) } }
    override fun placeClose(back: Boolean) { placeGen++; st.place = null; navi.setPin(null); applyMode(); recenter(); if (back && st.results.isNotEmpty()) st.searching = true else openSearch(false) }
    override fun placeStar() { val p = st.place ?: return; val r = p.r
        if (p.fav) places.favorites.filter { it.key != "home" && it.key != "work" && same(it.value, r) }.keys.toList().forEach { places.removeFavorite(it) } else places.setFavorite(if (r.name == "home" || r.name == "work") r.name + " " else r.name, elvia.navi.ai.Place(r.name, r.lat, r.lon, r.address))
        st.place = p.copy(fav = !p.fav) }
    /** 지도를 길게 누른 곳 */
    private fun spotAt(p: LatLon) { val px = placeIdx; Thread { val near = px?.nearest(p); ui.post { if (!st.guiding && st.preview.isBlank()) openPlace(kr.elvia.navi.data.SearchResult(spotName(near), "", p.lat, p.lon)) } }.start() }
    private fun spotName(near: Pair<String, Double>?) = near?.let { if (it.second < 40) it.first else "${it.first} 근처" } ?: "지도에서 고른 곳"
    private var pickAt: LatLon? = null; private var pickGen = 0; private var pickAddr = ""
    override fun mapPick(op: Int) { when (op) {
        1 -> { hideKeys(); val p = st.place?.let { LatLon(it.r.lat, it.r.lon) } ?: curPos ?: here(); st.place = null; navi.setPin(null); closePanels(); st.searching = false; st.panelOpen = false; st.searchMsg = ""; st.mapPickName = ""; st.mapPick = true; st.following = false; pickStart(p) }
        0 -> { pickGen++; st.mapPick = false; if (st.preview.isNotBlank()) { st.viaMode = false; pvOpts.getOrNull(st.previewSel)?.let { showPreviewRoute(it) } } else { navi.recenter(); st.following = true; if (st.viaMode || st.savePlace.isNotBlank()) st.searching = true else st.panelOpen = true } }
        2 -> { val p = navi.center() ?: return; val name = st.mapPickName.ifBlank { "지도에서 고른 곳" }; pickGen++; st.mapPick = false; val saved = st.savePlace.isNotBlank()
            openPlace(kr.elvia.navi.data.SearchResult(name, pickAddr, p.lat, p.lon)); if (st.guiding || saved) { navi.recenter(); st.following = true } } } }
    private fun pickStart(p: LatLon) = navi.fit(listOf(p), listOf(doubleArrayOf(0.0, 0.0, 0.0, st.dockPx.toDouble())), 16.0)
    /** 지도가 멈출 때마다 핀 아래의 이름과 주소 */
    private fun pickName() { val p = navi.center() ?: return; if (pickAt?.let { Route.dist(it, p) < 3 } == true && st.mapPickName.isNotBlank()) return; pickAt = p; pickAddr = ""; val gen = ++pickGen; val px = placeIdx
        Thread { val near = px?.nearest(p); ui.post { if (gen == pickGen && st.mapPick) st.mapPickName = spotName(near) }
            if (!keys.hasNaver) return@Thread; Thread.sleep(500); if (gen != pickGen) return@Thread   // 계속 움직이는 동안에는 묻지 않음
            val a = naver.reverse(p.lat, p.lon) ?: return@Thread; ui.post { if (gen == pickGen && st.mapPick) { pickAddr = a; if (near == null || near.second >= 40) st.mapPickName = a } } }.start() }
    override fun previewVia(add: Boolean) { val d = pvDest ?: return; if (!add) { pick(d, null); return }
        st.previewLeft = 0; st.viaMode = true; st.results = emptyList(); st.searching = true; st.searchMsg = "들를 곳을 검색하세요" }

    // ── 설정 ──
    override fun showSettings(show: Boolean) { st.showSettings = show; if (show) { keyCheck(false); drivesShow() } }
    override fun settingValue(key: String): String = when (key) {
        "theme" -> prefs.theme; "routeColor" -> prefs.routeColor; "carIcon" -> prefs.carIcon; "dayNight" -> prefs.dayNight; "mode3d" -> prefs.mode3d.toString()
        "guideVolume" -> prefs.guideVolume.toString(); "warnVolume" -> prefs.warnVolume.toString()
        "textScale" -> prefs.textScale().toString(); "carType" -> prefs.carType.toString(); "carEco" -> prefs.carEco.toString(); "speechRate" -> prefs.speechRate.toString(); "voiceName" -> prefs.voiceName; "onlineVoice" -> prefs.onlineVoice.toString(); "elviaVoice" -> prefs.elviaVoice.toString(); "studioList" -> studioList.joinToString(","); "laneVoice" -> prefs.laneVoice.toString(); "junctionView" -> prefs.junctionView.toString(); "tollGuide" -> prefs.tollGuide.toString(); "hipass" -> prefs.hipass; "keepTrips" -> prefs.keepTrips.toString(); "tripCount" -> synchronized(tripLock) { trips.size.toString() }; "warnBump" -> prefs.warnBump.toString(); "warnCurve" -> prefs.warnCurve.toString(); "warnRail" -> prefs.warnRail.toString(); "warnIce" -> prefs.warnIce.toString(); "warnAcc" -> prefs.warnAcc.toString(); "warnFlood" -> prefs.warnFlood.toString(); "jamGuide" -> prefs.jamGuide.toString(); "fasterMode" -> if (!prefs.liveReroute) "off" else prefs.fasterMode; "routeSky" -> prefs.routeSky.toString(); "parkSuggest" -> prefs.parkSuggest.toString(); "roadStops" -> prefs.roadStops.toString(); "driveLog" -> prefs.driveLog.toString(); "restAlarm" -> prefs.restAlarm.toString(); "itsGuide" -> prefs.itsGuide.toString(); "floatOk" -> floatTurn.allowed().toString(); "floatTurn" -> (prefs.floatTurn && floatTurn.allowed()).toString(); "voiceKind" -> if (prefs.studio) "studio" else if (prefs.elviaVoice) "elvia" else "google"; "studioWho" -> prefs.studioWho; "studioNames" -> prefs.studioNames.toString(); "guideDuck" -> prefs.guideDuck.toString()
        "camLow" -> prefs.camLow.toString(); "camMid" -> prefs.camMid.toString(); "camHigh" -> prefs.camHigh.toString(); "speedOver" -> prefs.speedOver.toString()
        "storeLevel" -> prefs.storeLevel; "buildings3d" -> prefs.buildings3d.toString(); "showTraffic" -> prefs.showTraffic.toString(); "guideItems" -> prefs.guideItems; "liveReroute" -> prefs.liveReroute.toString(); "autoZoom" -> prefs.autoZoom.toString()
        "destLine" -> prefs.destLine.toString(); "placeCheck" -> prefs.placeCheck.toString(); "routePreview" -> prefs.routePreview.toString(); "uiScale" -> prefs.uiScale; "dockGap" -> if (prefs.dockGap == "0") "auto" else prefs.dockGap; "hideBar" -> prefs.hideBar.toString(); "carSpeed" -> prefs.carSpeed.toString()
        "zoneChild" -> prefs.zoneChild.toString(); "zoneSenior" -> prefs.zoneSenior.toString(); "restServices" -> prefs.restServices.toString(); "restShelter" -> prefs.restShelter.toString()
        "carIconSize" -> prefs.carIconSize.toString(); "camSpeedVoice" -> prefs.camSpeedVoice.toString(); "camSignal" -> prefs.camSignal.toString(); "camLane" -> prefs.camLane.toString()
        "camParking" -> prefs.camParking.toString(); "camSchool" -> prefs.camSchool.toString(); "zoomLevel" -> prefs.zoomLevel
        "viewMode" -> if (prefs.northUp) "north" else if (prefs.mode3d) "3d" else "2d"
        "micSound" -> prefs.micSound; "voiceFeel" -> prefs.voiceFeel
        "soundSet" -> prefs.soundSet; "talkStyle" -> prefs.talkStyle
        "effects" -> prefs.effects.toString(); "chimeOnly" -> prefs.chimeOnly.toString(); "cameraDistance" -> prefs.cameraDistance; "speedBeep" -> prefs.speedBeep.toString(); "laneGuide" -> prefs.laneGuide.toString()
        "northUp" -> prefs.northUp.toString(); "textSize" -> prefs.textSize; "showLimit" -> prefs.showLimit.toString(); "autoEnd" -> prefs.autoEnd.toString(); "naviWake" -> prefs.naviWake.toString(); "cocoSelf" -> prefs.cocoSelf.toString(); "cocoStatus" -> elvia.navi.ai.CocoPolicy.status(prefs.naviWake, prefs.cocoSelf, assistantOn(), assistantCoco(), assistantOld); "panelAlpha" -> prefs.panelAlpha
        else -> if (key.startsWith("cue_")) elvia.navi.ai.Cue.of(key.drop(4))?.let { prefs.cue(it) } ?: "" else ""
    }
    override fun setting(key: String, value: String) {
        var reloadMap = false
        if (key.startsWith("cue_")) elvia.navi.ai.Cue.of(key.drop(4))?.let { prefs.cue(it, value) }
        when (key) {
            "theme" -> { prefs.theme = value; themeName = value; reloadMap = true }
            "routeColor" -> { prefs.routeColor = value; navi.routeColor = value; reloadMap = true }
            "dayNight" -> { prefs.dayNight = value; st.night = autoNight(); reloadMap = true }
            "mode3d" -> { prefs.mode3d = value == "true"; st.mode3d = prefs.mode3d; applyMode(); navi.applyView() }
            // 지도 뷰모드: 3D / 2D / 정북 고정(2D + 북쪽 위)
            "viewMode" -> { prefs.northUp = value == "north"; prefs.mode3d = value == "3d"; st.mode3d = prefs.mode3d; st.northUp = prefs.northUp; navi.northUp = prefs.northUp
                applyMode(); navi.recenter(); st.following = true }
            "storeLevel" -> { prefs.storeLevel = value; navi.showStores(value) }
            "buildings3d" -> { prefs.buildings3d = value == "true"; applyMode() }
            "showTraffic" -> { prefs.showTraffic = value == "true"; lastTraffic?.let { (r, segs) -> if (r === route) { navi.setTraffic(r, if (prefs.showTraffic) segs else emptyList()); st.bar = if (prefs.showTraffic) elvia.navi.guidance.RouteView.bar(r.length, jams) else emptyList() } } }
            "guideItems" -> prefs.guideItems = value
            "zoneChild" -> prefs.zoneChild = value == "true"; "zoneSenior" -> prefs.zoneSenior = value == "true"
            "restServices" -> prefs.restServices = value == "true"; "restShelter" -> prefs.restShelter = value == "true"
            "carIconSize" -> { prefs.carIconSize = value.toFloat().coerceIn(0.6f, 1.6f); navi.changeCarSize(prefs.carIconSize) }
            "camSpeedVoice" -> { prefs.camSpeedVoice = value == "true"; camEngine?.updateSettings(prefs.cameraSettings()) }
            "camSignal" -> { prefs.camSignal = value == "true"; camEngine?.updateSettings(prefs.cameraSettings()) }
            "camLane" -> { prefs.camLane = value == "true"; camEngine?.updateSettings(prefs.cameraSettings()) }
            "camParking" -> { prefs.camParking = value == "true"; camEngine?.updateSettings(prefs.cameraSettings()) }
            "camSchool" -> { prefs.camSchool = value == "true"; camEngine?.updateSettings(prefs.cameraSettings()) }
            "zoomLevel" -> { prefs.zoomLevel = value; applyMode(); navi.applyView() }
            // 설정 초기화: 키·즐겨찾기·최근 목적지는 그대로 두고 화면·음성·알림 설정만 처음으로
            "dataCheck" -> { checkDataUpdate(true); return }
            "reset" -> { prefs.reset(); st.showSettings = false; speak("설정을 처음 상태로 되돌렸어요."); ui.postDelayed({ recreate() }, 600); return }
            "liveReroute" -> prefs.liveReroute = value == "true"
            "fasterMode" -> { prefs.liveReroute = value != "off"; if (value != "off") prefs.fasterMode = value; if (value == "off") dropOffer() }
            "jamGuide" -> prefs.jamGuide = value == "true"; "routeSky" -> prefs.routeSky = value == "true"; "warnFlood" -> prefs.warnFlood = value == "true"; "parkSuggest" -> prefs.parkSuggest = value == "true"; "roadStops" -> prefs.roadStops = value == "true"
            "restAlarm" -> prefs.restAlarm = value == "true"; "itsGuide" -> { prefs.itsGuide = value == "true"; if (!prefs.itsGuide) events = emptyList() }
            "driveLog" -> prefs.driveLog = value == "true"; "driveClear" -> { driveLog.clear(); Thread { synchronized(logFile) { logFile.delete() } }.start(); st.usual = null; drivesShow() }
            "itsKey" -> { keys.its = value; itsCheck(); st.settingsRev++; Log.i("ELVIA", "its key saved: ${keys.hasIts}"); return }   // 키 값은 기록에 남기지 않음
            "autoZoom" -> prefs.autoZoom = value == "true"
            "placeCheck" -> prefs.placeCheck = value == "true"
            "destLine" -> { prefs.destLine = value == "true"; linkAt = null; if (!prefs.destLine) navi.setWay(null, null) }
            "routePreview" -> { prefs.routePreview = value == "true"; if (!prefs.routePreview && st.preview.isNotBlank()) st.previewLeft = 0 }
            "carSpeed" -> { prefs.carSpeed = value == "true"; carStart() }
            "hideBar" -> { prefs.hideBar = value == "true"; topBar() }
            "dockGap" -> { prefs.dockGap = value; st.dockGap = value }
            "uiScale" -> { prefs.uiScale = value; st.uiScale = value.toFloatOrNull()?.coerceIn(1f, 1.25f) ?: 1.15f }
            "camLow" -> { prefs.camLow = value.toInt(); camEngine?.updateSettings(prefs.cameraSettings()) }
            "camMid" -> { prefs.camMid = value.toInt(); camEngine?.updateSettings(prefs.cameraSettings()) }
            "camHigh" -> { prefs.camHigh = value.toInt(); camEngine?.updateSettings(prefs.cameraSettings()) }
            "speedOver" -> { prefs.speedOver = value.toInt(); camEngine?.updateSettings(prefs.cameraSettings()) }
            "textScale" -> { prefs.textScaleF = value.toFloat(); navi.textScale = prefs.textScale(); reloadMap = true }
            "speechRate" -> { prefs.speechRate = value.toFloat(); hush(); speak("이 빠르기로 안내할게요.") }
            "voiceName" -> { prefs.voiceName = value; applyVoice(); hush(); speak("이 목소리로 안내할게요.") }
            "guideDuck" -> { prefs.guideDuck = value == "true"; fx.duck = prefs.guideDuck }
            "keyCheck" -> keyCheck(true)
            "elviaVoice" -> { prefs.elviaVoice = value == "true"; prefs.voiceMoved = true; hush(); guideVoice?.connect(); if (!prefs.elviaVoice) speak("300미터 앞에서 우회전하세요. 이 목소리로 안내할게요.") }
            "voiceKind" -> { prefs.studio = value == "studio"; hush()
                if (!prefs.studio) { prefs.elviaVoice = value == "elvia"; prefs.voiceMoved = true; guideVoice?.connect() }
                if (!prefs.studio && prefs.elviaVoice) speak("300미터 앞에서 우회전입니다.") else { speak("300미터 앞에서 우회전입니다."); speak("이 목소리로 안내할게요.") } }
            "studioWho" -> { prefs.studioWho = value; hush(); speak("300미터 앞에서 우회전입니다."); speak("이 목소리로 안내할게요.") }
            "studioNames" -> { prefs.studioNames = value == "true"; hush(); speak("300미터 앞에서 대학로로 우회전입니다.") }
            "onlineVoice" -> { prefs.onlineVoice = value == "true"; hush(); speak("300미터 앞에서 대학로로 우회전입니다. 오늘도 편안하게 모실게요.") }
            "guideVolume" -> { prefs.guideVolume = value.toFloat(); hush(); speak("안내 음량입니다.") }
            "warnVolume" -> { prefs.warnVolume = value.toFloat(); fx.warnVolume = prefs.warnVolume; fx.play("cam_approach") }
            "micSound" -> { prefs.micSound = value; fx.mic = value; fx.play("mic_open") }
            "voiceFeel" -> { mood(value); hush(); speak("300미터 앞에서 대학로로 우회전입니다. 이어서 좌회전입니다.") }
            "soundSet" -> { prefs.soundSet = value; fx.sample(value) }
            "talkStyle" -> { prefs.talkStyle = value; hush(); speak("300미터 앞에서 대학로로 우회전입니다. 이어서 좌회전입니다.") }
            "effects" -> { prefs.effects = value == "true"; fx.enabled = prefs.effects }
            "chimeOnly" -> prefs.chimeOnly = value == "true"
            "cameraDistance" -> { prefs.cameraDistance = value; camEngine?.updateSettings(prefs.cameraSettings()) }
            "speedBeep" -> prefs.speedBeep = value == "true"
            "laneVoice" -> prefs.laneVoice = value == "true"
            "junctionView" -> prefs.junctionView = value == "true"; "tollGuide" -> prefs.tollGuide = value == "true"; "hipass" -> { prefs.hipass = value; Thread { roadMarks() }.start() }
            "carType" -> { prefs.carType = value.toIntOrNull() ?: 0; Thread { roadMarks() }.start() }; "carEco" -> prefs.carEco = value == "true"
            "keepTrips" -> prefs.keepTrips = value == "true"; "tripClear" -> { synchronized(tripLock) { trips.clear() }; rerouter?.router?.driven = null; saveTrips() }
            "warnBump" -> { prefs.warnBump = value == "true"; hazardRoute?.let { spotsShow(it) } }; "warnCurve" -> prefs.warnCurve = value == "true"; "warnRail" -> { prefs.warnRail = value == "true"; hazardRoute?.let { spotsShow(it) } }; "warnIce" -> prefs.warnIce = value == "true"; "warnAcc" -> prefs.warnAcc = value == "true"
            "floatTurn" -> { prefs.floatTurn = value == "true"
                if (prefs.floatTurn && !floatTurn.allowed()) runCatching { startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName"))) }
                    .onFailure { voiceSay("기기 설정에서 허용해 주세요", "이 기기는 ‘다른 앱 위에 표시’ 화면을 바로 열 수 없어요. 기기 설정 → 앱 → ELVIA Navigation에서 허용해 주세요.", 8000) } }
            "laneGuide" -> { prefs.laneGuide = value == "true"; if (!prefs.laneGuide) st.lanes = emptyList() }
            "northUp" -> { prefs.northUp = value == "true"; st.northUp = prefs.northUp; navi.northUp = prefs.northUp; navi.recenter(); st.following = true }
            "textSize" -> { prefs.textSize = value; navi.textScale = prefs.textScale(); reloadMap = true }
            "showLimit" -> { prefs.showLimit = value == "true"; st.showLimit = prefs.showLimit }
            "autoEnd" -> prefs.autoEnd = value == "true"
            "carIcon" -> { prefs.carIcon = value; navi.changeCarIcon(carIconNow()) }
            "panelAlpha" -> { prefs.panelAlpha = value; st.panelAlpha = value.toFloatOrNull()?.coerceIn(0.4f, 1f) ?: 1f }
            "cocoSelf" -> { prefs.cocoSelf = value == "true"; if (prefs.cocoSelf) { micAsked = false; wakeSchedule(500) } else wakeStop() }
            "naviWake" -> { prefs.naviWake = value == "true"; tellAssistant(); if (prefs.naviWake) { micAsked = false; wakeSchedule(500) } else wakeStop() }
        }
        st.settingsRev++
        Log.i("ELVIA", "SETTING $key=$value")
        if (reloadMap) reloadMapNow()
    }

    override fun onStart() { super.onStart(); mapView.onStart(); val was = away; away = false; floatTurn.hide(); if (was) st.settingsRev++   // 기기 설정에서 허용하고 돌아왔을 때 스위치를 새로 그림
        // 안내 중에 다른 앱을 보고 돌아왔는데 작은 안내창을 못 썼으면 물어봄 (많아야 두 번)
        if (was && st.guiding && !st.arrived && prefs.floatTurn && prefs.floatAsked < 2 && !floatTurn.allowed()) { prefs.floatAsked++; st.floatAsk = true; ui.removeCallbacks(hideFloatAsk); ui.postDelayed(hideFloatAsk, 15_000) } }
    /** 0.2.25 상단바: 전체화면이면 숨김(설정에서 끌 수 있음), 분할 화면이면 그대로. 다른 창이 떴다 사라지면 시스템이 다시 띄우므로 매번 적용 */
    private fun topBar() {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (prefs.hideBar && !isInMultiWindowMode) c.hide(WindowInsetsCompat.Type.statusBars()) else c.show(WindowInsetsCompat.Type.statusBars())
    }
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) topBar() }
    override fun onMultiWindowModeChanged(multi: Boolean, c: android.content.res.Configuration) { super.onMultiWindowModeChanged(multi, c); topBar() }
    override fun onResume() { super.onResume(); mapView.onResume(); wakeVisible = true; tellAssistant(); wakeSchedule(1000) }
    override fun onPause() { wakeVisible = false; tellAssistant(); wakeStop(); if (st.voice == 1) voiceCancel(); mapView.onPause(); super.onPause() }   // 0.2.7: 화면을 떠나면 듣던 명령도 멈춤
    override fun onStop() { away = !isFinishing && !isChangingConfigurations; floatTick(); cctv(0); if (driveLog.now != null) logSave(); mapView.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); mapView.onLowMemory() }
    override fun onDestroy() {
        roadExec.shutdownNow(); carLink?.stop(); carLink = null
        runCatching { unregisterReceiver(askReceiver) }; runCatching { unregisterReceiver(voiceReceiver) }; runCatching { unregisterReceiver(assistantMicReceiver) }; runCatching { unregisterReceiver(cocoReceiver) }; ui.removeCallbacks(cocoBeat)
        runCatching { (getSystemService(LOCATION_SERVICE) as android.location.LocationManager).let { it.removeUpdates(gpsListener); it.removeUpdates(netListener) } }
        sim = null; ui.removeCallbacksAndMessages(null); ui.removeCallbacks(listenChoice); wakeStop(); wakeRec?.destroy(); wakeRec = null; recognizer?.destroy(); recognizer = null; NaviService.stop(this); ui.removeCallbacks(gpsWatch); floatTurn.hide(); studio.close(); guideVoice?.close(); tts?.shutdown(); fx.release(); tileServer?.stop(); mapView.onDestroy(); super.onDestroy() }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); mapView.onSaveInstanceState(o) }
}
