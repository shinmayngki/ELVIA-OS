import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import elvia.navi.ai.StudioVoice
import elvia.navi.routing.Lane
import kr.elvia.navi.*
import kr.elvia.navi.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSettings
import java.io.File

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [35], application = Application::class, qualifiers = "w1280dp-h720dp-land-mdpi")
class Nav245Test {
    private val app get() = RuntimeEnvironment.getApplication()
    private val out = File("/tmp/claude-0/s/133659060920/scratchpad/navrob/out").apply { mkdirs() }
    private fun save(v: View, name: String) { val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private val info = FloatInfo(2, "300", "m", "한밭대로", "오후 3:20 도착 · 25분 남음", null, false)

    @Test fun floatLook() {
        listOf("a" to info, "b" to FloatInfo(-7, "1.2", "km", "경부고속도로 서울 방향으로 나가는 아주 긴 이름", "오후 11:20 도착 · 1시간 25분 남음", "단속 320 m", true), "c" to FloatInfo(-8, "80", "m", "유턴", "", "과속방지턱 120m", false)).forEach { (n, i) ->
            val v = FloatTurn.TurnView(app); v.info = i; v.measure(View.MeasureSpec.makeMeasureSpec(v.w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(v.h, View.MeasureSpec.EXACTLY)); v.layout(0, 0, v.w, v.h); save(v, "float_$n") } }

    private fun windows(): List<View> = org.robolectric.shadow.api.Shadow.extract<org.robolectric.shadows.ShadowWindowManagerImpl>(app.getSystemService(Context.WINDOW_SERVICE) as WindowManager).views
    private fun tap(v: View, x: Float, y: Float, x2: Float = x, y2: Float = y) { for ((a, p) in listOf(MotionEvent.ACTION_DOWN to (x to y), MotionEvent.ACTION_MOVE to (x2 to y2), MotionEvent.ACTION_UP to (x2 to y2))) v.dispatchTouchEvent(MotionEvent.obtain(0, 10, a, p.first, p.second, 0)) }
    @Test fun floatWindow() {
        val p = Settings(app); val f = FloatTurn(app, p)
        ShadowSettings.setCanDrawOverlays(false); f.show(info); assertFalse("허용 전에는 뜨지 않음", f.showing)
        ShadowSettings.setCanDrawOverlays(true); f.show(info); assertTrue(f.showing); val v = windows().last(); v.layout(0, 0, 344, 104)
        tap(v, 50f, 50f, 400f, 300f); assertTrue(p.floatX > 0.2f && p.floatY > 0.2f); assertTrue(f.showing); assertNull(shadowOf(app).nextStartedActivity)
        tap(v, 60f, 60f); assertEquals("kr.elvia.navi.MainActivity", shadowOf(app).nextStartedActivity?.component?.className); assertTrue(f.showing)
        tap(v, 325f, 20f); assertFalse("X로 닫힘", f.showing); f.show(info); assertFalse("이번 안내 동안은 다시 뜨지 않음", f.showing)
        f.newTrip(); f.show(info); assertTrue(f.showing); f.hide(); assertFalse(f.showing)
        p.floatTurn = false; f.show(info); assertFalse(f.showing)
    }
    /** 안내문이 쓰는 소리 조각이 목소리마다 빠짐없이 들어 있는지 */
    @Test fun clipsComplete() { val v = listOf("w", "x", "y", "m", "n").filter { runCatching { app.assets.open("studio/$it/start.ogg").close() }.isSuccess }; println("목소리 $v"); assertTrue("$v", "w" in v && "m" in v)
        for (w in v) assertEquals(w, emptyList<String>(), StudioVoice.ids.filter { id -> runCatching { app.assets.open("studio/$w/$id.ogg").use { s -> val b = ByteArray(4); s.read(b); String(b) == "OggS" } }.getOrDefault(false).not() }) }
    /** 소리 조각을 못 풀면 기기 음성으로 넘어가고, 그 뒤 기다리던 말도 나온다 */
    @Test fun studioFallback() {
        val p = Settings(app); val fx = SoundFx(app); val ended = ArrayList<String>(); val s = StudioPlayer(app, p, fx) { ended += it }; var fail = 0; var later = 0
        s.say(StudioVoice.Plan(listOf("없는조각")), "k", false, { false }) { fail++ }; assertTrue(s.busy); s.after { later++ }
        for (i in 0 until 50) { Thread.sleep(20); shadowOf(Looper.getMainLooper()).idle(); if (!s.busy) break }
        assertEquals(1, fail); assertEquals(1, later); assertFalse(s.busy); assertTrue(ended.isEmpty())
        s.say(StudioVoice.Plan(listOf("없는조각")), "k", false, { false }) { fail++ }; s.stop(); assertFalse(s.busy); Thread.sleep(100); shadowOf(Looper.getMainLooper()).idle(); assertEquals("멈춘 말은 다시 나오지 않음", 1, fail); s.close()
    }

    private val values = mutableMapOf("voiceKind" to "studio", "studioWho" to "w", "studioList" to "w,x,y,m,n", "studioNames" to "false", "floatOk" to "false")
    private fun actions() = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(NaviActions::class.java)) { _, m, a -> if (m.name == "settingValue") values[a[0]] ?: (if (a[0] in setOf("speechRate", "guideVolume", "warnVolume", "textScale", "carIconSize", "panelAlpha")) "1.0" else "true") else null } as NaviActions
    private fun screen(name: String, st: NaviState) {
        shadowOf(app.packageManager).addActivityIfNotPresent(android.content.ComponentName(app, ComponentActivity::class.java))
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup(); val a = c.get(); val map = View(a).apply { setBackgroundColor(0xFF5A6B60.toInt()) }
        a.setContent { NaviScreen(st, map, actions()) }; repeat(24) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300)) }
        // 크기를 재고 다시 그리는 일까지 끝난 뒤의 모습
        repeat(3) { a.window.decorView.draw(Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888))); repeat(4) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)) } }
        save(a.window.decorView, name); c.pause().stop().destroy()
    }
    private fun guiding() = NaviState().apply { guiding = true; gpsFix = true; bootDone = 31; sign = 2; distText = "320"; distUnit = "m"; street = "한밭대로"; eta = "오후 3:20"; remainMin = "25분 남음"; remainDist = "12 km"; speed = 52; limit = 50; lanes = listOf(Lane(listOf("left"), false), Lane(listOf("through"), false), Lane(listOf("right"), true)); thenSign = -2; thenDist = "150 m"; thenStreet = "대학로" }
    @Test fun guide() = screen("guide", guiding().apply { warnChip = "과속방지턱 120m"; zoneChip = "어린이 보호구역"; cameraChip = "단속 300 m"; floatAsk = true })
    @Config(qualifiers = "w1920dp-h1200dp-land-mdpi") @Test fun guideWide() = screen("guide_wide", guiding().apply { warnChip = "오른쪽 급커브 90m"; floatAsk = true })
    @Config(qualifiers = "w720dp-h1280dp-port-mdpi") @Test fun guidePort() = screen("guide_port", guiding().apply { warnChip = "철길 건널목 150m"; floatAsk = true })
    @Config(qualifiers = "w720dp-h3200dp-port-mdpi") @Test fun setCamTall() = screen("set_cam_tall", NaviState().apply { gpsFix = true; showSettings = true; settingsTab = 1 })
    @Test fun setVoice() = screen("set_voice", NaviState().apply { gpsFix = true; showSettings = true; settingsTab = 0 })
    @Test fun setCam() = screen("set_cam", NaviState().apply { gpsFix = true; showSettings = true; settingsTab = 1 })
    @Test fun setGuide() = screen("set_guide", NaviState().apply { gpsFix = true; showSettings = true; settingsTab = 3 })

    // ── 0.2.46 ──
    private fun junction(k: Int): elvia.navi.routing.Junction { val l = File(System.getProperty("jdir") ?: "/tmp/claude-0/s/133659060920/scratchpad/f46", "j$k.txt").readLines().drop(1).filter { it.isNotBlank() }.map { it.split(' ') }
        fun pts(c: List<String>) = c.drop(2).map { p -> p.split(',').let { floatArrayOf(it[0].toFloat(), it[1].toFloat()) } }
        return elvia.navi.routing.Junction(l.filter { it[0] == "R" }.map { elvia.navi.routing.Junction.Road(pts(it), it[1].toFloat()) }, pts(l.first { it[0] == "M" }), 110f) }
    private fun fork(k: Int) = guiding().apply { junction = junction(k); warnChip = "하이패스 전용 450m"; cameraChip = "이동식 단속 300 m"; zoneChip = "어린이 보호구역" }
    @Test fun fork() = screen("fork", fork(9))
    @Config(qualifiers = "w1920dp-h1200dp-land-mdpi") @Test fun forkWide() = screen("fork_wide", fork(8))
    @Config(qualifiers = "w720dp-h1280dp-port-mdpi") @Test fun forkPort() = screen("fork_port", fork(23))
    @Config(qualifiers = "w960dp-h600dp-land-mdpi") @Test fun forkSplit() = screen("fork_big", fork(9).apply { uiScale = 1.15f; night = true })
    @Test fun forkBusy() = screen("fork_busy", fork(9).apply { rerouting = true })
    @Config(qualifiers = "w720dp-h2600dp-port-mdpi") @Test fun setWarnTall() = screen("set_warn_tall", NaviState().apply { gpsFix = true; showSettings = true; settingsTab = 1 })
    @Test fun iceChip() = screen("ice_chip", fork(9).apply { junction = null; warnChip = "결빙 주의 구간 · 1.2km 남음" })
    @Config(qualifiers = "w720dp-h2400dp-port-mdpi") @Test fun setGuideTall() { values["tripCount"] = "3"; values["hipass"] = "no"; screen("set_guide_tall", NaviState().apply { gpsFix = true; showSettings = true; settingsTab = 3 }) }
    @Test fun previewNote() = screen("preview_note", NaviState().apply { gpsFix = true; bootDone = 31; preview = "대전역"; previewEta = "오후 3:20"; previewOptions = listOf(RouteChoice("실시간 추천", "38.8km · 통행료 3,400원", "36분", "", true, "어린이 보호구역 5곳"), RouteChoice("어린이 보호구역 회피", "42.7km", "37분", "", false, "어린이 보호구역 2곳"), RouteChoice("이전에 간 길", "39.9km", "38분", "", false, "어린이 보호구역 5곳 · 간 적 있는 길")) })
    /** 0.2.46 지도 파일 서버: 내용이 정확하고, 조각마다 기다리지 않음 */
    @Test fun tileServer() {
        val d = File(app.cacheDir, "tiles").apply { mkdirs() }; val data = ByteArray(700_000).also { java.util.Random(1).nextBytes(it) }; val f = File(d, "a.pmtiles"); f.writeBytes(data)
        val sv = kr.elvia.navi.data.LocalTileServer(d).start(); val c = java.net.Socket("127.0.0.1", sv.port); val inp = java.io.DataInputStream(c.getInputStream().buffered()); val o = c.getOutputStream()
        fun get(name: String, a: Int, b: Int): Pair<String, ByteArray> { o.write("GET /$name HTTP/1.1\r\nRange: bytes=$a-$b\r\n\r\n".toByteArray()); var head = ""; var n = 0
            while (true) { @Suppress("DEPRECATION") val l = inp.readLine(); if (l.isNullOrEmpty()) break; head += l + "\n"; if (l.startsWith("Content-Length:")) n = l.substringAfter(':').trim().toInt() }
            return head to ByteArray(n).also { inp.readFully(it) } }
        for ((a, b) in listOf(0 to 0, 0 to 126, 100 to 14_100, 5 to 262_500, 0 to 699_999, 699_990 to 800_000)) { val (h, x) = get("a.pmtiles", a, b); val e = minOf(b, 699_999); assertTrue(h, "206" in h && "bytes $a-$e/700000" in h); assertArrayEquals("$a-$b", data.copyOfRange(a, e + 1), x) }
        assertTrue("404" in get("none.pmtiles", 0, 1).first); assertTrue("404" in get("../a.pmtiles", 0, 1).first)
        val t = LongArray(200) { val q = System.nanoTime(); get("a.pmtiles", it * 1000, it * 1000 + 14_000); (System.nanoTime() - q) / 1000 }.sorted(); println("TILE 중간 ${t[100]}us 95% ${t[190]}us"); assertTrue("조각 하나에 ${t[100]}us", t[100] < 15_000)
        f.writeBytes(ByteArray(1000) { 7 }); f.setLastModified(5_000_000); assertArrayEquals("새로 받은 파일", ByteArray(11) { 7 }, get("a.pmtiles", 0, 10).second); c.close(); sv.stop()
    }
    /** 네이버 안내의 지하차도·고가도로 */
    @Test fun naverLevels() { val n = kr.elvia.navi.data.NaverDirections
        assertEquals("u_in", n.levelOf(56, "지하차도 진입")); assertEquals("u_side", n.levelOf(65, "왼쪽 지하차도 옆길")); assertEquals("o_side", n.levelOf(0, "고가도로 옆길로 진입")); assertEquals("o_in", n.levelOf(71, "오른쪽 진입"))
        assertNull(n.levelOf(2, "'지하철역앞'에서 좌회전")); assertNull(n.levelOf(3, "우회전")); assertEquals("u_in", n.levelOf(0, "지하차도 진입 후 직진")) }
    @Config(qualifiers = "w720dp-h2800dp-port-mdpi") @Test fun setToll() { values["hipass"] = "yes"; values["carType"] = "1"; values["carEco"] = "true"; screen("set_toll", NaviState().apply { gpsFix = true; showSettings = true; settingsTab = 3; hasKeys = true }) }
    @Test fun previewToll() = screen("preview_toll", NaviState().apply { gpsFix = true; bootDone = 31; preview = "부산역"; previewEta = "오후 7:20"; previewOptions = listOf(
        RouteChoice("실시간 추천", "283.4km · " + elvia.navi.guidance.TollCar.text(13900, 1, true, "yes", 2027), "3시간 20분", "가장 먼저 추천", true, elvia.navi.guidance.TollCar.note(13900, 1, true, "yes", 2027) + " · 어린이 보호구역 2곳"), RouteChoice("무료도로", "301.0km · " + elvia.navi.guidance.TollCar.text(0, 1, true, "yes", 2027), "5시간 2분", "+102분 · +17.6km", true, "")) })

    private val offer48 = kr.elvia.navi.ui.FasterOffer(8, "1시간 12분", "84.3km · 통행료 4,800원", "1시간 4분", "91.0km · 통행료 6,200원", "중부내륙고속도로 쪽으로 가는 길", 17)
    private val stops48 = listOf("ic" to "신탄진 나들목", "services" to "청주휴게소(서울)", "jc" to "남이분기점", "toll" to "서청주 요금소").mapIndexed { i, (k, n) -> kr.elvia.navi.ui.StopRow(k, n, listOf("2.4km", "9.8km", "14.2km", "20.1km")[i], i == 2) }
    @Test fun x48faster() = screen("x48_faster", guiding().apply { faster = offer48; stops = stops48; cameraChip = "단속 300 m"; jamChip = "정체 3.0km 앞부터" })
    @Config(qualifiers = "w1920dp-h1200dp-land-mdpi") @Test fun x48fasterWide() = screen("x48_faster_wide", guiding().apply { faster = offer48; destSky = "3° 이슬비" })
    @Config(qualifiers = "w720dp-h1280dp-port-mdpi") @Test fun x48fasterPort() = screen("x48_faster_port", guiding().apply { faster = offer48; cameraChip = "단속 300 m" })
    @Test fun x48stops() = screen("x48_stops", guiding().apply { stops = stops48; hasIts = true; cameraChip = "단속 300 m"; jamChip = "정체 1.5km 남음"; destSky = "-12° 눈" })
    @Config(qualifiers = "w1920dp-h1200dp-land-mdpi") @Test fun x48stopsWide() = screen("x48_stops_wide", guiding().apply { stops = stops48; destSky = "3° 비"; jamChip = "사고 2.1km 앞" })
    @Config(qualifiers = "w720dp-h1280dp-port-mdpi") @Test fun x48stopsPort() = screen("x48_stops_port", guiding().apply { stops = stops48; hasIts = true; cameraChip = "단속 300 m"; jamChip = "정체 3.0km 앞부터" })
    @Test fun x48cctv() = screen("x48_cctv", guiding().apply { stops = stops48; cctv = kr.elvia.navi.ui.CctvView("[경부선] 대전터널 부산방향 입구", "4.2km", "", "가까운 CCTV를 찾는 중…", 5) })
    @Config(qualifiers = "w720dp-h1280dp-port-mdpi") @Test fun x48cctvPort() = screen("x48_cctv_port", guiding().apply { cctv = kr.elvia.navi.ui.CctvView("[경부선] 대전터널", "4.2km", "", "앞쪽 가까운 곳에 CCTV가 없어요", 5) })
    @Test fun x48park() = screen("x48_park", guiding().apply { nearbyTitle = "목적지 주변 주차장"; nearby = listOf("시청 지하주차장" to 120, "둔산 공영주차장" to 340, "이름이 아주 아주 긴 어느 백화점 고객 전용 지상 주차장" to 580).map { kr.elvia.navi.data.SearchResult(it.first, "목적지까지 걸어서 ${it.second}m", 36.0, 127.0) } })
    @Test fun x48preview() = screen("x48_preview", NaviState().apply { gpsFix = true; bootDone = 31; preview = "강릉역"; previewEta = "오후 3:20"; previewSky = "도착 무렵 -3° 눈 · 가는 길 84km쯤부터 눈"; previewLeft = 7
        previewOptions = listOf(kr.elvia.navi.ui.RouteChoice("실시간 추천", "233.1km · 통행료 11,500원", "2시간 41분", "", true, "어린이 보호구역 2곳"), kr.elvia.navi.ui.RouteChoice("거리 우선", "221.0km", "3시간 20분")) })
    @Test fun x48usual() = screen("x48_usual", NaviState().apply { gpsFix = true; bootDone = 31; panelOpen = true; usual = kr.elvia.navi.data.SearchResult("회사", "이 시간에 자주 가는 곳", 36.0, 127.0); recents = listOf(kr.elvia.navi.data.SearchResult("대전역", "대전 동구", 36.3, 127.4)) })
    @Config(qualifiers = "w1280dp-h2600dp-port-mdpi") @Test fun x48set() = screen("x48_set", NaviState().apply { gpsFix = true; bootDone = 31; hasKeys = true; hasIts = true; itsState = "✓ 작동해요"; showSettings = true; settingsTab = 4; driveSum = "이번 달 12번 · 342.1km · 9시간 12분"
        drives = listOf(kr.elvia.navi.ui.DriveRow("1월 1일(금) 오전 9:02 · 회사", "12.1km · 31분 달림 · 평균 23km/h · 최고 82km/h"), kr.elvia.navi.ui.DriveRow("1월 1일(금) 오후 1:10 · 달리는 중", "3.1km · 8분 달림 · 평균 23km/h · 최고 61km/h")) })
    @Config(qualifiers = "w1280dp-h2600dp-port-mdpi") @Test fun x48set3() { values["fasterMode"] = "ask"; screen("x48_set3", NaviState().apply { gpsFix = true; bootDone = 31; hasKeys = true; showSettings = true; settingsTab = 3 }) }

    // 0.2.49 장소 확인 · 지도에서 고르기 · 경로 비교 · 정체 막대
    private fun res(n: String, a: String = "대전 서구 둔산로 100", d: Double? = 2300.0) = kr.elvia.navi.data.SearchResult(n, a, 36.35, 127.38, d)
    private fun idle49() = NaviState().apply { gpsFix = true; bootDone = 31; speed = 0; limit = 50; currentAddr = "대전 서구 둔산로 100" }
    private fun place49(far: Boolean = false) = idle49().apply { zoneChip = "어린이 보호구역"; cameraChip = "단속 300 m"; following = false; place = PlaceView(res("국립중앙과학관" + if (far) " 어린이 과학체험관 별관 지하주차장 입구" else ""), "박물관", "대전 유성구 대덕대로 481", "4.2km", true, true) }
    private fun hist49() = idle49().apply { panelOpen = true; usual = res("회사", "이 시간에 자주 가는 곳"); history = listOf(HistRow(res("대전역", "기차역"), "", "01.01."), HistRow(null, "맛집", "12.30."), HistRow(res("국립중앙과학관 어린이 과학체험관", "대전 유성구 대덕대로 481"), "", "12.28."), HistRow(res("유성온천역"), "", "")) }
    private fun route49(v: Boolean = true) = idle49().apply { zoneChip = "어린이 보호구역"; cameraChip = "단속 300 m"; following = false; preview = "국립중앙과학관 어린이 과학체험관"; previewVia = if (v) "둔산 주유소" else ""; previewEta = "오후 3:20"; previewSky = "도착 무렵 3° 비"; previewLeft = 8; previewBusy = !v; previewOptions = listOf(
        RouteChoice("실시간 추천", "9.4km · 무료 · 연료비 약 1,200원", "23분", "가장 먼저 추천", true, "무료 우선도 이 길 · 어린이 보호구역 2곳", listOf("최단 시간", "통행료 없음"), "한밭대로", "3:20 도착"), RouteChoice("큰길 우선(기기)", "10.1km", "27분", "+4분 · +0.7km", false, "어린이 보호구역 없음", road = "계룡로", eta = "3:24 도착"),
        RouteChoice("거리 우선(기기)", "8.2km", "1시간 29분", "+66분 · -1.2km", false, "", listOf("최단 거리"), "대전과학기술로중앙길", "4:26 도착"), RouteChoice("무료 우선", "9.9km · 무료", "26분", "+3분 · +0.5km", true, "", listOf("통행료 없음"))) }
    private fun bar49() = guiding().apply { currentAddr = "대전 서구 둔산로 100"; tripProgress = 0.3f; bar = listOf(elvia.navi.guidance.RouteView.Part(0.1f, 0.2f, 2), elvia.navi.guidance.RouteView.Part(0.45f, 0.55f, 3), elvia.navi.guidance.RouteView.Part(0.55f, 0.7f, 2)); stops = listOf(StopRow("ic", "신탄진 IC", "3.1km", false), StopRow("services", "죽암휴게소", "9km", false)) }
    @Test fun y49place() = screen("y49_place", place49()); @Config(qualifiers = P) @Test fun y49placePort() = screen("y49_place_port", place49(true)); @Config(qualifiers = W) @Test fun y49placeWide() = screen("y49_place_wide", place49().apply { night = true })
    @Test fun y49pick() = screen("y49_pick", idle49().apply { mapPick = true; mapPickName = "대전 서구 둔산로 100"; following = false }); @Config(qualifiers = P) @Test fun y49pickPort() = screen("y49_pick_port", idle49().apply { mapPick = true; mapPickName = "정부대전청사 근처" })
    @Test fun y49hist() = screen("y49_hist", hist49()); @Config(qualifiers = P) @Test fun y49histPort() = screen("y49_hist_port", hist49())
    @Test fun y49route() = screen("y49_route", route49()); @Config(qualifiers = P) @Test fun y49routePort() = screen("y49_route_port", route49()); @Config(qualifiers = W) @Test fun y49routeWide() = screen("y49_route_wide", route49(false))
    @Test fun y49routeVoice() = screen("y49_route_voice", route49().apply { night = true; previewSel = 2; voice = 1; voiceText = "말씀해 주세요"; voiceSub = "‘안내 시작’이라고 말해도 돼요" })
    @Test fun y49bar() = screen("y49_bar", bar49()); @Config(qualifiers = P) @Test fun y49barPort() = screen("y49_bar_port", bar49()); @Config(qualifiers = W) @Test fun y49barWide() = screen("y49_bar_wide", bar49())
    @Config(qualifiers = P) @Test fun y49pickGuidePort() = screen("y49_pick_guide_port", bar49().apply { stops = emptyList(); mapPick = true; mapPickName = "정부대전청사 근처" })
    @Test fun y49pickGuide() = screen("y49_pick_guide", bar49().apply { mapPick = true; mapPickName = "정부대전청사 근처" }); @Test fun y49pickVia() = screen("y49_pick_via", route49(false).apply { mapPick = true; mapPickName = "정부대전청사 근처" })
    // 0.2.49 단계별 구성: 가로(1920x1200 · 1280x720)와 세로
    private fun opt49() = route49().previewOptions
    private fun near49() = listOf("시청 지하주차장" to 120, "둔산 공영주차장" to 340, "이름이 아주 아주 긴 어느 백화점 고객 전용 지상 주차장" to 580, "은하수 주차장" to 700).map { res(it.first, "${it.second}m · 공영") }
    private val set49: Map<String, () -> NaviState> = mapOf(
        "idle" to { idle49() }, "idle_moved" to { idle49().apply { following = false; zoneChip = "어린이 보호구역"; cameraChip = "단속 300 m" } }, "idle_menu" to { idle49().apply { menu = true } },
        "idle_near" to { idle49().apply { nearbyTitle = "주차장"; nearby = near49() } }, "idle_voice" to { idle49().apply { voice = 1; voiceText = "말씀해 주세요"; voiceSub = "목적지나 ‘근처 주유소’처럼 말해 보세요" } },
        "gps" to { NaviState().apply { bootDone = 31; locationOk = true } }, "resume" to { idle49().apply { resume = "국립중앙과학관 어린이 과학체험관" } },
        "result" to { idle49().apply { panelOpen = true; searching = true; results = List(6) { res("대전역 서광장 공영주차장 ${it + 1}", "대전 동구 중앙로 ${200 + it}") } } }, "result_drive" to { idle49().apply { speed = 42; panelOpen = true; searching = true; voice = 3; voiceText = "몇 번째로 갈까요?"; results = List(6) { res("대전역 ${it + 1}", "대전 동구 중앙로 ${200 + it}") } } },
        "route_drive" to { route49().apply { speed = 42 } }, "guide_chip" to { bar49().apply { cameraChip = "단속 300 m"; zoneChip = "어린이 보호구역" } }, "guide_moved" to { bar49().apply { following = false; cameraChip = "단속 300 m"; jamChip = "정체 3.0km 앞부터" } },
        "guide_menu" to { bar49().apply { menu = true; cameraChip = "단속 300 m"; zoneChip = "어린이 보호구역" } }, "guide_find" to { bar49().apply { panelOpen = true; cameraChip = "단속 300 m"; history = hist49().history } }, "guide_opts" to { bar49().apply { routeOptions = opt49() } },
        "guide_near" to { bar49().apply { nearbyTitle = "주유소·충전소"; nearby = near49() } }, "guide_voice" to { bar49().apply { voice = 1; voiceText = "말씀해 주세요"; voiceSub = "‘안내 종료’, ‘근처 주유소’처럼 말해 보세요" } }, "guide_re" to { bar49().apply { rerouting = true } }, "guide_lost" to { bar49().apply { gpsLost = true; destSky = "3° 비" } })
    private fun all49(t: String, part: Int) = set49.entries.filterIndexed { i, _ -> i % 2 == part }.forEach { (n, f) -> screen("z49_${n}_$t", f()) }
    @Config(qualifiers = W) @Test fun z49wide0() = all49("w", 0); @Config(qualifiers = W) @Test fun z49wide1() = all49("w", 1)
    @Test fun z49land0() = all49("l", 0); @Test fun z49land1() = all49("l", 1)
    @Config(qualifiers = P) @Test fun z49port0() = all49("p", 0); @Config(qualifiers = P) @Test fun z49port1() = all49("p", 1)
    @Config(qualifiers = "w1920dp-h720dp-land-mdpi") @Test fun z49long() = listOf("idle_moved", "guide_moved", "guide_find").forEach { screen("z49_${it}_x", set49.getValue(it)()) }
    companion object { private const val P = "w720dp-h1280dp-port-mdpi"; private const val W = "w1920dp-h1200dp-land-mdpi" }
}
