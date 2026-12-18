package elvia.navi.ai

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/** 가짜 내비 엔진: 실제 지도·경로 대신 상태만 흉내 낸다 */
class FakePort : NaviPort {
    var pos: Place? = Place("현재위치", 37.5665, 126.9780)
    var guiding = false; var dest: Place? = null; var view = ViewMode.DRIVE_3D; var waypoints = 0
    val cam = HashMap<String?, Int>(); val vol = hashMapOf(VolumeTarget.GUIDANCE to 70, VolumeTarget.WARNING to 80)
    var reroutes = 0
    override fun currentPosition() = pos
    override fun searchNearby(category: PlaceCategory, limit: Int) =
        listOf(Place("ELVIA ${category.korean} 1호점", 37.567, 126.979), Place("${category.korean} 2호점", 37.568, 126.98))
    override fun searchPlace(query: String, limit: Int) = when {
        query.contains("서울역") -> listOf(Place("서울역", 37.5547, 126.9707))
        query.contains("스타벅스") -> listOf(Place("스타벅스 시청점", 37.565, 126.977), Place("스타벅스 광화문점", 37.571, 126.976))
        else -> emptyList()
    }
    override fun startGuidance(dest: Place): Boolean { this.dest = dest; guiding = true; return true }
    override fun addWaypoint(p: Place): Boolean { waypoints++; return true }
    override fun stopGuidance() { guiding = false; dest = null }
    override fun reroute(): Boolean { reroutes++; return true }
    override fun setViewMode(m: ViewMode) { view = m }
    override fun setCameraDistance(band: String?, meters: Int): Boolean { cam[band] = meters; return true }
    override fun setVolume(t: VolumeTarget, level: Int) { vol[t] = level }
    override fun volume(t: VolumeTarget) = vol[t]!!
    override fun status() = GuidanceStatus(guiding, dest, 12_400, 1_260, view, 50, "서울 중구 태평로1가", "망향휴게소" to 23_000, waypoints)
}

class FakeMaster : ElviaAiMaster {
    val spoken = ArrayList<Speech>(); var externalCalls = 0; var answerYes = true
    override fun speak(speech: Speech) { spoken += speech }
    override fun askExternalAi(text: String): String? { externalCalls++; return "외부 AI 답변: $text" }
    override fun confirm(question: String, onAnswer: (Boolean) -> Unit) = onAnswer(answerYes)
}

class NaviAiTest {
    companion object {
        val report = StringBuilder()
        @JvmStatic @AfterAll fun save() { File("build/ai-report.txt").apply { parentFile.mkdirs() }.writeText(report.toString()) }
        fun log(s: String) { report.appendLine(s) }
    }

    // ---------------- 1. 한국어 명령 해석 ----------------
    @Test fun `음성 명령 해석`() {
        val cases: List<Pair<String, (NaviCommand) -> Boolean>> = listOf(
            "집으로 가자" to { it == NaviCommand.GoHome },
            "엘비아 우리 집 안내해 줘" to { it == NaviCommand.GoHome },
            "회사 가자" to { it == NaviCommand.GoWork },
            "출근길 안내" to { it == NaviCommand.GoWork },
            "가까운 주유소 찾아 줘" to { it == NaviCommand.SearchNearby(PlaceCategory.FUEL) },
            "근처에 전기차 충전소 있어?" to { it == NaviCommand.SearchNearby(PlaceCategory.CHARGING) },
            "주차장 어디 있어" to { it == NaviCommand.SearchNearby(PlaceCategory.PARKING) },
            "가는 길에 휴게소 들러 줘" to { it == NaviCommand.AddWaypoint(PlaceCategory.REST_AREA, null) },
            "중간에 편의점 들렀다 가자" to { it == NaviCommand.AddWaypoint(PlaceCategory.CONVENIENCE, null) },
            "서울역으로 가자" to { it is NaviCommand.SearchPlace && it.query == "서울역" },
            "스타벅스 안내해 줘" to { it is NaviCommand.SearchPlace && it.query == "스타벅스" },
            "안내 종료해" to { it == NaviCommand.CancelGuidance },
            "다른 경로로 바꿔 줘" to { it == NaviCommand.Reroute },
            "2D로 바꿔 줘" to { it == NaviCommand.SetViewMode(ViewMode.HEADING_UP_2D) },
            "3D 화면 보여 줘" to { it == NaviCommand.SetViewMode(ViewMode.DRIVE_3D) },
            "지도 북쪽 고정" to { it == NaviCommand.SetViewMode(ViewMode.NORTH_UP_2D) },
            "고속에서는 카메라 700미터 앞에서 알려 줘" to { it == NaviCommand.SetCameraDistance("고속", 700) },
            "카메라 안내 오백 미터로" to { it == NaviCommand.SetCameraDistance(null, 500) },
            "안내 소리 키워 줘" to { it == NaviCommand.SetVolume(VolumeTarget.GUIDANCE, +1, null) },
            "경고음 30으로" to { it == NaviCommand.SetVolume(VolumeTarget.WARNING, null, 30) },
            "얼마나 남았어?" to { it == NaviCommand.Ask(Question.REMAINING_TIME) },
            "몇 시에 도착해" to { it == NaviCommand.Ask(Question.ARRIVAL_TIME) },
            "다음 휴게소 어디야" to { it == NaviCommand.Ask(Question.NEXT_REST_AREA) },
            "여기 어디야" to { it == NaviCommand.Ask(Question.CURRENT_LOCATION) },
            "여기 집으로 저장해 줘" to { it == NaviCommand.SaveCurrentAs("집") },
            "오늘 저녁 뭐 먹지" to { it is NaviCommand.Unknown },
        )
        var ok = 0
        log("■ 음성 명령 해석 (인터넷 없이)")
        cases.forEach { (text, check) ->
            val c = IntentParser.parse(text); val pass = check(c); if (pass) ok++
            log("   ${if (pass) "OK " else "BAD"} \"$text\" → $c")
        }
        log("   결과: ${cases.size}개 중 $ok 개 정확")
        assertEquals(cases.size, ok)
    }

    // ---------------- 2. Executor: 실행 + 결과 확인 ----------------
    @Test fun `실행기는 실제 상태로 성공을 확인한다`() {
        val port = FakePort(); val store = PlaceStore(); val ex = Executor(port, store)
        log("■ Executor 실행")
        val r1 = ex.execute(NaviCommand.GoHome); log("   집 미등록: ${r1.ok} \"${r1.speech}\""); assertFalse(r1.ok)
        ex.execute(NaviCommand.SaveCurrentAs("집"))
        val r2 = ex.execute(NaviCommand.GoHome); log("   집 등록 후: ${r2.ok} \"${r2.speech}\""); assertTrue(r2.ok && port.guiding)
        assertEquals(1, store.recents.size)
        val r3 = ex.execute(NaviCommand.AddWaypoint(PlaceCategory.FUEL, null)); log("   경유지: \"${r3.speech}\""); assertTrue(r3.ok && port.waypoints == 1)
        val r4 = ex.execute(NaviCommand.SetCameraDistance("고속", 650)); log("   카메라 거리: \"${r4.speech}\""); assertEquals(700, port.cam["고속"])
        val r5 = ex.execute(NaviCommand.SetVolume(VolumeTarget.GUIDANCE, +1, null)); log("   볼륨: \"${r5.speech}\""); assertEquals(80, port.vol[VolumeTarget.GUIDANCE])
        val r6 = ex.execute(NaviCommand.Ask(Question.REMAINING_TIME)); log("   남은 시간: \"${r6.speech}\""); assertTrue("21분" in r6.speech)
        val r7 = ex.execute(NaviCommand.SearchPlace("스타벅스")); log("   후보 여러 곳: \"${r7.speech}\""); assertEquals(2, r7.needsChoice.size)
        val r8 = ex.execute(NaviCommand.SetViewMode(ViewMode.HEADING_UP_2D)); log("   화면: \"${r8.speech}\""); assertEquals(ViewMode.HEADING_UP_2D, port.view)
        val r9 = ex.execute(NaviCommand.CancelGuidance); log("   종료: \"${r9.speech}\""); assertTrue(r9.ok && !port.guiding)
        val r10 = ex.execute(NaviCommand.Reroute); log("   안내 중 아님 재탐색: ${r10.ok} \"${r10.speech}\""); assertFalse(r10.ok)
    }

    // ---------------- 3. Supervisor 판단 ----------------
    @Test fun `경로 이탈 - 다른 도로면 1초, 그 밖엔 25m 2초, 터널은 기다림`() {
        // GPS 튐: 30m 벗어남 1번(0.5초) → 재탐색 안 함
        val sv = Supervisor(); var n = 0
        n += sv.on(NaviEvent.Tick(0, 50.0, 30.0, true)).count { it is Decision.DoReroute }
        n += sv.on(NaviEvent.Tick(500, 50.0, 3.0, true)).count { it is Decision.DoReroute }
        assertEquals(0, n, "한 번 튄 GPS는 무시")
        // 25m 넘게 계속 벗어남: 2초에 한 번
        val b = Supervisor(); var nb = 0; var at = -1L
        for (k in 0..20) { val t = k * 250L; val c = b.on(NaviEvent.Tick(t, 50.0, 30.0, true)).count { it is Decision.DoReroute }; if (c > 0 && at < 0) at = t; nb += c }
        assertEquals(1, nb); assertEquals(2000L, at, "2초 뒤 재탐색")
        // 갈림길에서 다른 도로로 들어섬: 1초
        val c = Supervisor(); var atc = -1L
        for (k in 0..8) { val t = k * 250L; if (c.on(NaviEvent.Tick(t, 40.0, 12.0, true, onOtherRoad = true)).any { it is Decision.DoReroute } && atc < 0) atc = t }
        assertEquals(1000L, atc, "다른 도로면 1초 뒤 재탐색")
        // 터널 안은 기다림
        val tunnel = Supervisor(); var tr = 0
        for (s in 0..30) tr += tunnel.on(NaviEvent.Tick(s * 1000L, 70.0, 120.0, true, inTunnel = true)).count { it is Decision.DoReroute }
        assertEquals(0, tr)
        log("■ Supervisor: GPS 튐 무시, 25m×2초 → 재탐색, 다른 도로 1초 → 재탐색, 터널 → 대기 (OK)")
    }

    @Test fun `2시간 주행 휴식 제안과 연료 제안은 반복하지 않는다`() {
        val sv = Supervisor(); val sug = ArrayList<String>()
        var t = 0L
        while (t <= 2 * 3600_000L + 20 * 60_000L) {   // 2시간 20분, 연료 12%가 계속 들어옴
            sv.on(NaviEvent.Tick(t, 90.0, 0.0, true, fuelPercent = 12)).filterIsInstance<Decision.Suggest>().forEach { sug += it.text }
            t += 10_000
        }
        log("■ Supervisor 제안 (2시간 20분 주행, 연료 12% 계속 수신)"); sug.forEach { log("   \"$it\"") }
        assertEquals(1, sug.count { "휴게소" in it })
        assertEquals(8, sug.count { "주유소" in it }, "20분 간격으로만 다시 알림: 0~140분 → 8번")
    }

    @Test fun `안내 음성 우선순위·중복·비서 듣는 중·외부 내비`() {
        val sv = Supervisor()
        sv.on(NaviEvent.SpeechRequest(0, Speech("주변에 카페가 있어요", SpeechPriority.INFO)))
        val d = sv.on(NaviEvent.SpeechRequest(0, Speech("300미터 앞 과속 단속 카메라", SpeechPriority.CAMERA))).filterIsInstance<Decision.Say>()
        assertEquals(SpeechPriority.CAMERA, d.first().speech.priority, "카메라 안내가 먼저")
        val dup = sv.on(NaviEvent.SpeechRequest(5000, Speech("300미터 앞 과속 단속 카메라", SpeechPriority.CAMERA)))
        assertTrue(dup.isEmpty(), "같은 안내 15초 안 반복 금지")
        sv.on(NaviEvent.AssistantListening(6000, true))
        val held = sv.on(NaviEvent.SpeechRequest(6000, Speech("200미터 앞 우회전", SpeechPriority.TURN)))
        val warn = sv.on(NaviEvent.SpeechRequest(6000, Speech("전방 사고 주의", SpeechPriority.WARNING)))
        assertTrue(held.isEmpty()); assertEquals(1, warn.size)
        val released = sv.on(NaviEvent.AssistantListening(9000, false)).filterIsInstance<Decision.Say>()
        assertEquals("200미터 앞 우회전", released.single().speech.text)
        sv.on(NaviEvent.ExternalNaviGuiding(10_000, true))
        assertTrue(sv.on(NaviEvent.SpeechRequest(10_000, Speech("500미터 앞 카메라", SpeechPriority.CAMERA))).isEmpty())
        log("■ 안내 음성 중재: 카메라>정보 순서, 15초 중복 차단, 비서 듣는 중 보류(경고만 통과), 외부 내비 중 카메라 생략 (OK)")
    }

    // ---------------- 4. AI Master 연결 ----------------
    @Test fun `해석 못 한 말은 외부 AI로, 제안은 확인 후 실행`() {
        val port = FakePort(); val master = FakeMaster(); val ai = NaviAi(port, PlaceStore(), master)
        val r = ai.handleUtterance("오늘 저녁 뭐 먹지")
        assertEquals(1, master.externalCalls); assertTrue(r.ok)
        ai.handleUtterance("가까운 주유소 찾아 줘"); assertTrue(port.guiding)
        var t = 0L
        while (t <= 2 * 3600_000L + 60_000) { ai.onEvent(NaviEvent.Tick(t, 90.0, 0.0, true)); t += 60_000 }
        assertEquals(1, port.waypoints, "휴게소 제안 수락 → 경유지 추가")
        log("■ AI Master 연결: 로컬 명령은 내비 AI가 처리, 모르는 말은 외부 AI(${master.externalCalls}회), 휴식 제안 수락 → 휴게소 경유 (OK)")
        log("   비서가 말한 문장: " + master.spoken.joinToString(" / ") { it.text })
    }

    // ---------------- 5. 즐겨찾기·최근·습관 ----------------
    @Test fun `저장소 유지와 습관 제안`() {
        val f = File("build/test-places.txt"); f.delete()
        val s = PlaceStore(f)
        s.setFavorite("회사", Place("회사", 37.40, 127.10))
        repeat(4) { s.addRecent(Place("회사", 37.40, 127.10), 1000L * it, weekday = it % 5 + 1, hour = 8) }
        s.addRecent(Place("헬스장", 37.50, 127.0), 9999, 2, 8)
        val again = PlaceStore(f)
        assertEquals(2, again.recents.size, "같은 곳은 한 번만")
        assertNotNull(again.favorite("회사"))
        val h = HabitModel(again)
        assertEquals("회사", h.suggest(3, 8)?.name)
        assertNull(h.suggest(6, 8), "주말엔 제안 안 함")
        log("■ 즐겨찾기·최근 목적지 파일 저장/복원 OK, 평일 8시 → '회사로 안내할까요?' 제안, 주말 → 제안 없음")
    }

    // ---------------- 6. Dead Reckoning (터널) ----------------
    private fun tunnelRun(withRoute: Boolean, curved: Boolean): Pair<Double, Double> {
        // 1.6km 터널: 직선 또는 반경 800m 곡선, 시속 80km, 자이로 오차 0.4°/s
        val lat0 = 37.40; val lon0 = 127.10
        val pts = ArrayList<Pair<Double, Double>>()
        val n = 160
        for (i in 0..n) {
            val s = i * 10.0
            val (dx, dy) = if (!curved) 0.0 to s else { val a = s / 800.0; 800.0 * (1 - cos(a)) to 800.0 * sin(a) }
            pts += (lat0 + dy / 111_320.0) to (lon0 + dx / (111_320.0 * cos(Math.toRadians(lat0))))
        }
        val dr = DeadReckoning(if (withRoute) pts else null)
        dr.gps(pts[0].first, pts[0].second, 5.0, 0.0, 0)
        val v = 80.0; var t = 0L; var s = 0.0; var maxErr = 0.0
        while (s < 1600) {
            t += 200; s += v / 3.6 * 0.2
            val trueYaw = if (curved) Math.toDegrees(v / 3.6 / 800.0) else 0.0
            dr.sensors(v, trueYaw + 0.4, t, gpsAvailable = false)
            val idx = (s / 10).toInt().coerceAtMost(n - 1); val f = (s - idx * 10) / 10
            val tl = pts[idx].first + (pts[idx + 1].first - pts[idx].first) * f
            val to = pts[idx].second + (pts[idx + 1].second - pts[idx].second) * f
            maxErr = maxOf(maxErr, DeadReckoning.meters(dr.lat, dr.lon, tl, to))
        }
        return maxErr to t / 1000.0
    }

    @Test fun `터널에서 GPS 없이 위치 추정`() {
        log("■ Dead Reckoning: 1.6km 터널, 시속 80km, GPS 없음, 자이로 오차 0.4°/s")
        for (curved in listOf(false, true)) {
            val (free, sec) = tunnelRun(false, curved); val (onRoute, _) = tunnelRun(true, curved)
            log("   ${if (curved) "곡선" else "직선"} 터널 ${"%.0f".format(sec)}초: 센서만 최대 오차 ${"%.0f".format(free)}m / 경로 고정 최대 오차 ${"%.1f".format(onRoute)}m")
            assertTrue(onRoute < 15.0, "경로 고정 시 15m 이내")
        }
    }

    @Test fun `GPS 복귀 시 순간이동 없이 보정`() {
        val dr = DeadReckoning()
        dr.gps(37.0, 127.0, 5.0, 0.0, 0)
        dr.sensors(60.0, 0.0, 1000, false); dr.sensors(60.0, 0.0, 2000, false); dr.sensors(60.0, 0.0, 3000, false)
        val before = DeadReckoning.meters(dr.lat, dr.lon, 37.0, 127.0)
        dr.gps(37.0 + 100 / 111_320.0, 127.0, 8.0, 0.0, 3100)   // 실제는 100m 지점
        val jump = DeadReckoning.meters(dr.lat, dr.lon, 37.0 + before / 111_320.0, 127.0)
        log("■ GPS 복귀: 추정 ${"%.0f".format(before)}m 지점, 실제 100m → 한 번에 ${"%.1f".format(jump)}m만 이동 (차이 ${"%.0f".format(100 - before)}m를 나눠서 부드럽게 보정)")
        assertTrue(jump < (100 - before) * 0.35)
        val big = DeadReckoning(); big.gps(37.0, 127.0, 5.0, 0.0, 0); big.gps(37.01, 127.0, 120.0, 0.0, 100)
        assertTrue(DeadReckoning.meters(big.lat, big.lon, 37.0, 127.0) < 1, "정확도 120m GPS는 무시")
    }
}
