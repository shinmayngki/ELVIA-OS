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
}
