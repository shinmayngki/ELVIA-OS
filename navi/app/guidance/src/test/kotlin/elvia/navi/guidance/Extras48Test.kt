package elvia.navi.guidance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 0.2.48 정체 미리 안내 · 교통 옮기기 · 빠른 길 묻기 · 고속도로 목록 · 가는 길 날씨 · 침수 · 주행 기록 */
class Extras48Test {
    private val lat0 = 36.0; private val k = 1 / 111_320.0
    /** 북쪽으로 곧은 길, 100m마다 점 */
    private fun north(km: Double, ins: List<Instruction> = emptyList(), from: Double = 0.0, shift: Double = 0.0): Route { val n = (km * 10).toInt(); return Route((0..n).map { LatLon(lat0 + (from + it * 100) * k, 127.0 + shift * k / 0.809) }, ins) }

    @Test fun jamMergeAndTalk() {
        val j = JamTalk.merge(listOf(Jam(5000.0, 5600.0, 3), Jam(5700.0, 7000.0, 3), Jam(9000.0, 9200.0, 3), Jam(20000.0, 21000.0, 2), Jam(30000.0, 34000.0, 2)))
        assertEquals(listOf(Jam(5000.0, 7000.0, 3), Jam(30000.0, 34000.0, 2)), j)
        val t = JamTalk(); assertNull(t.step(j, 1000.0, 100.0, 0, false).chip)
        val o = t.step(j, 2000.0, 100.0, 1000, false); assertEquals("3킬로미터 앞 정체 구간이 있습니다. 약 2킬로미터 구간입니다.", o.say); assertEquals("정체 3.0km 앞부터", o.chip)
        assertNull(t.step(j, 2500.0, 100.0, 2000, false).say)
        assertNull(t.step(listOf(Jam(5400.0, 7200.0, 3)), 2600.0, 100.0, 400_000, false).say, "새로 받은 같은 정체는 다시 말하지 않음")
        assertEquals("정체 1.5km 남음", t.step(j, 5500.0, 20.0, 3000, false).chip)
        assertEquals("4킬로미터 구간", t.step(j, 27000.0, 90.0, 900_000, false).say!!.substringAfter("약 ").removeSuffix("입니다."))
    }
    @Test fun jamWaitsWhileTalking() { val t = JamTalk(); val j = listOf(Jam(3000.0, 4000.0, 3)); assertNull(t.step(j, 100.0, 90.0, 0, true).say); assertNotNull(t.step(j, 200.0, 90.0, 500, false).say) }

    @Test fun trafficMovesOntoOurRoute() {
        val r = north(20.0); val o = north(15.0, from = 5000.0, shift = 8.0)   // 5km 지난 자리에서 새로 받음, 선이 8m 옆
        val (segs, share) = TrafficMatch.map(r, o, listOf(Triple(20, 40, 3)))
        assertTrue(share > 0.97, "$share"); val (a, b, l) = segs.single(); assertEquals(3, l); assertTrue(r.cum[a] in 6800.0..7200.0 && r.cum[b] in 8800.0..9200.0, "${r.cum[a]} ${r.cum[b]}")
        assertTrue(TrafficMatch.map(r, north(15.0, from = 5000.0, shift = 300.0), emptyList()).second < 0.05)
    }
    @Test fun trafficMatchIsQuick() { val r = north(400.0); val t = System.nanoTime(); TrafficMatch.map(r, north(395.0, from = 5000.0), (0 until 3000 step 10).map { Triple(it, it + 10, 2) }); assertTrue((System.nanoTime() - t) / 1e6 < 1500) }

    @Test fun fasterAskRemembersRefusal() {
        val f = FasterAsk(); assertTrue(!f.worth(120, 3600, 0)); assertTrue(f.worth(200, 3600, 0)); assertTrue(!f.worth(200, 3 * 3600, 0))
        f.refused(200, 0); assertTrue(!f.worth(250, 3600, 300_000)); assertTrue(f.worth(400, 3600, 300_000)); assertTrue(f.worth(200, 3600, 21 * 60_000L))
    }

    @Test fun roadStops() {
        val r = north(30.0, listOf(Instruction(7, "", "", 0, 0, 199, 300), Instruction(4, "도착", "", 0, 0, 300, 300)))
        fun at(m: Double, side: Double) = LatLon(lat0 + m * k, 127.0 + side * k / 0.809)
        val ix = RoadStops(sequenceOf("${at(5000.0, 2.0).lat}\t${at(5000.0, 2.0).lon}\t유성IC", "${at(5600.0, 9.0).lat}\t${at(5600.0, 9.0).lon}\t유성IC", "${at(12000.0, -30.0).lat}\t${at(12000.0, -30.0).lon}\t반대편IC", "${at(20000.0, 1.0).lat}\t${at(20000.0, 1.0).lon}\t회덕분기점", "${at(8000.0, 1.0).lat}\t${at(8000.0, 1.0).lon}\t신탄진", "x\ty\tz"))
        val l = ix.along(r, listOf(RoadStops.Spot("services", at(10000.0, 120.0), "옥천휴게소(부산)"), RoadStops.Spot("services", at(10000.0, -130.0), "옥천휴게소(서울)")), listOf(25000.0 to "대전", 26000.0 to ""))
        assertEquals(listOf("유성IC", "신탄진 나들목", "옥천휴게소(부산)", "회덕분기점", "대전 요금소", "요금소"), l.map { it.name })
        assertEquals(listOf("회덕분기점"), l.filter { it.exit }.map { it.name }); assertEquals("jc", l[3].kind)
        val v = RoadStopView(); assertTrue(v.step(l, 0.0, 50.0, 0).isEmpty()); assertEquals(4, v.step(l, 0.0, 90.0, 1000).size); assertEquals("신탄진 나들목", v.step(l, 5100.0, 10.0, 60_000).first().name); assertTrue(v.step(l, 5100.0, 10.0, 700_000).isEmpty())
    }

    private fun w(t0: Long, n: Int = 40, temp: Double = 5.0, wet: (Int) -> Double = { 0.0 }, code: (Int) -> Int = { 0 }, gust: Double = 10.0) =
        RoadWeather(LongArray(n) { t0 + it * 3600L }, DoubleArray(n) { temp }, DoubleArray(n) { wet(it) }, DoubleArray(n) { 50.0 }, DoubleArray(n), DoubleArray(n) { 20000.0 }, DoubleArray(n) { code(it).toDouble() }, DoubleArray(n) { gust })

    @Test fun routeWeatherUsesPassingTime() {
        val r = north(100.0); val now = 24 * 3600L; val st = RouteSky.stops(r, 0.0, 2 * 3600, now); assertEquals(6, st.size); assertEquals(now + 7200, st.last().at)
        val m = st.associate { it.key to w(0) } + mapOf(st.last().key to w(0, temp = 3.0, wet = { if (it == 27) 1.0 else 0.0 }, code = { if (it == 26) 61 else 0 }), st[2].key to w(0, temp = -1.0, code = { 73 }))
        assertEquals("도착 무렵 3° 비 · 가는 길 30km쯤부터 눈", RouteSky.line(st, m)); assertEquals("목적지에 비가 옵니다.", RouteSky.destSay(st, m))
        assertNull(RouteSky.destSay(st, emptyMap())); assertNull(RouteSky.line(st, emptyMap()))
        val t = SkyTalk(); val sp = RouteSky.spans(st, m); assertEquals(1, sp.size); assertNull(t.step(sp, 10_000.0, 0, false)); assertEquals("5킬로미터 앞 눈이 오는 구간입니다.", t.step(sp, 25_000.0, 0, false)); assertNull(t.step(sp, 26_000.0, 1000, false))
    }
    @Test fun skyParsesRealShape() {   // Open-Meteo 응답 모양(문서 기준)
        val t = (0 until 38).joinToString(",") { "${it * 3600}" }
        fun c(v: String) = (0 until 38).joinToString(",") { v }
        val j = """{"latitude":37.5,"hourly":{"time":[$t],"temperature_2m":[${c("2.5")}],"precipitation":[${c("6.0")}],"relative_humidity_2m":[${c("90")}],"snow_depth":[${c("0.0")}],"visibility":[${c("null")}],"weather_code":[${c("65")}],"wind_gusts_10m":[${c("80.1")}]}}"""
        val x = RoadWeather.parse(j).single(); assertEquals("rain", x.road(25 * 3600L)); assertEquals("비", x.sky(25 * 3600L)!!.word); assertTrue(!x.flood(25 * 3600L)); assertNull(x.road(99 * 3600L))
        assertTrue("wind_gusts_10m" in RoadWeather.url(listOf("37.5,127.0")))
    }

    @Test fun floodOnlyInHeavyRain() {
        fun line(m: Int, x: Double, id: String) = "flood\t${lat0 + m * k}\t${127.0 + x * k / 0.809}\t$id"
        val ix = HazardIndex((1000..1100 step 20).map { line(it, 2.0, "u1") }.asSequence() + (-60..60 step 20).map { line(2000, it.toDouble(), "u2") }.asSequence())   // u2 는 가로지르는 지하차도
        val h = ix.along(north(4.0)).single { it.kind == "flood" }; assertTrue(h.s in 995.0..1005.0, "${h.s}"); assertEquals("200미터 앞 지하차도 침수에 주의하세요.", HazardIndex.say("flood", 210.0))
        val s = SpotWeather(); val now = 30 * 3600L; assertEquals(SpotWeather.Say.NO, s.say(h, now), "날씨를 모르면 조용히")
        val key = listOf(RoadWeather.key(h.at[0])); s.put(key, listOf(w(0, wet = { if (it in 25..30) 2.0 else 0.0 })), now); assertEquals(SpotWeather.Say.NO, s.say(h, now))
        s.put(key, listOf(w(0, wet = { if (it in 28..30) 12.0 else 0.0 })), now); assertEquals(SpotWeather.Say.YES, s.say(h, now))
        assertEquals("flood", ix.ahead(LatLon(lat0 + 900 * k, 127.0), 0.0, 200.0)?.kind); assertNull(ix.ahead(LatLon(lat0 + 1900 * k, 127.0), 0.0, 200.0), "위를 가로지르는 길")
        val side = Route(north(4.0).coords, listOf(Instruction(1, "", "", 0, 0, 9, 40, level = "u_side"), Instruction(4, "", "", 0, 0, 40, 40))); assertTrue(ix.along(side).none { it.kind == "flood" })
    }

    @Test fun driveLog() {
        val l = DriveLog(); var t = 1_000_000L; var m = 0.0
        fun go(s: Int, kmh: Double) { repeat(s) { t += 1000; m += kmh / 3.6; l.add(LatLon(lat0 + m * k, 127.0), kmh, t) } }
        go(600, 72.0); l.arrived("회사\t1", LatLon(36.1, 127.0)); repeat(1000) { t += 1000; l.add(LatLon(lat0 + m * k, 127.0), 0.0, t) }
        val d = l.all.single(); assertEquals(12.0, d.m / 1000, 0.1); assertEquals(72, d.avg); assertEquals(72, d.top); assertEquals("회사 1", d.name)
        assertEquals(d.copy(m = Math.round(d.m).toDouble()), DriveLog(l.lines().asSequence() + "깨진 줄").all.single()); assertEquals(0L, l.sinceRest)
        go(7300, 80.0); assertTrue(l.sinceRest > 7_200_000); val rt = RestTalk(); assertNull(rt.step(3_600_000, false)); assertNull(rt.step(l.sinceRest, true)); assertNotNull(rt.step(l.sinceRest, false)); assertNull(rt.step(l.sinceRest + 60_000, false)); assertEquals("잠시 쉬었다 가세요.", rt.step(3 * 3_600_000L, false))
        go(1, 80.0); assertEquals(2, l.lines().size); l.clear(); assertTrue(l.lines().isEmpty())
    }
    @Test fun usualPlace() {
        val day = 86_400_000L; val h9 = 9 * 3_600_000L
        fun week(t: Long) = ((t / day) % 7).toInt() + 1
        fun min(t: Long) = (t % day / 60_000).toInt()
        val l = DriveLog((1..5).map { "${it * day + h9}\t${it * day + h9 + 1000}\t9000\t900\t80\t회사\t36.5\t127.5" }.asSequence())
        assertEquals("회사", l.usual(8 * day + h9 + 600_000, LatLon(36.0, 127.0), ::week, ::min)?.name); assertNull(l.usual(8 * day + h9 + 4 * 3_600_000, null, ::week, ::min)); assertNull(l.usual(7 * day + h9, null, ::week, ::min)); assertNull(l.usual(8 * day + h9, LatLon(36.5, 127.5), ::week, ::min))
    }
}

class ItsDataTest {
    private val r = Route((0..100).map { LatLon(36.0 + it * 0.001, 127.0) }, emptyList())
    @Test fun events() {   // 예제 모양 (실제 응답은 인증키가 있어야 확인 가능)
        val j = """{"header":{"resultCode":0},"body":{"totalCount":3,"items":[{"type":"고속도로","eventType":"교통사고","eventDetailType":"사고","coordX":"127.00005","coordY":"36.050","message":"(1차로) 승용차 사고 처리중"},{"eventType":"공사","coordX":127.0002,"coordY":36.07,"message":""},{"eventType":"공사","coordX":"126.9997","coordY":"36.06","message":"반대편"},{"eventType":"기타","coordX":"","coordY":""}]}}"""
        val l = ItsData.parseEvents(j); assertEquals(listOf("acc", "work", "work"), l.map { it.kind })
        val a = ItsData.along(r, l, { it.at }, 40.0, true).map { (e, s) -> e.copy(s = s) }; assertEquals(2, a.size); assertEquals(5566.0, a[0].s, 30.0)
        val t = EventTalk(); assertEquals("3킬로미터 앞 사고 처리 중인 곳이 있습니다.", t.step(a, 2600.0, 90.0, false).say); assertNull(t.step(a, 2700.0, 90.0, false).say); assertEquals("800미터 앞 도로 공사 구간이 있습니다.", t.step(a, 7000.0, 40.0, false).say)
    }
    @Test fun cctv() {
        val j = """{"response":{"coordtype":1,"data":[{"cctvname":"[경부선] 대전","cctvurl":"https://cctvsec.ktict.co.kr/1/abc","coordx":127.0005,"coordy":36.03},{"cctvname":"x","cctvurl":"","coordx":127.0,"coordy":36.01}],"datacount":2}}"""
        val l = ItsData.parseCctv(j); assertEquals("[경부선] 대전", l.single().name); assertTrue(ItsData.parseCctv("""{"response":{"datacount":0}}""").isEmpty())
        val u = ItsData.cctv("K", "ex", true, LatLon(36.5, 127.5), LatLon(36.0, 127.0)); assertTrue("minX=127.0000&maxX=127.5000&minY=36.0000&maxY=36.5000" in u && "cctvType=4" in u)
    }
}

class DriveClockTest {
    @Test fun clockFixedWhileDriving() {   // 차 시계가 달리는 중에 맞춰져도 기록 시각과 휴식 시간이 틀어지지 않음
        val d = DriveLog(); val real = 1_798_800_000_000L
        for (i in 0..1200) d.add(LatLon(36.0 + i * 0.0002, 127.0), 80.0, 50_000L + i * 1000L, if (i < 30) 1000L * i else real + i * 1000L)
        assertEquals(real, d.now!!.from); assertEquals(1_200_000L, d.sinceRest); assertEquals(1200, d.now!!.movingS)
        assertTrue(!d.close(false)); assertTrue(d.all.isEmpty())   // 기록을 꺼 두었으면 남기지 않음
    }
}
