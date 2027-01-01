package elvia.navi.guidance
import kotlin.math.*
import kotlin.test.*

class HazardsTest {
    private val o = LatLon(36.35, 127.38)
    private fun at(x: Double, y: Double) = LatLon(o.lat + y / 111_320, o.lon + x / (111_320 * cos(Math.toRadians(o.lat))))
    private fun route(pts: List<LatLon>, vararg turns: Int) = Route(pts, turns.map { Instruction(2, "우회전", "", 0, 0, it, it + 1) } + Instruction(4, "도착", "", 0, 0, pts.size - 1, pts.size - 1))
    private val straight = (0..40).map { at(0.0, it * 25.0) }
    private fun line(kind: String, p: LatLon) = "$kind\t${p.lat}\t${p.lon}"

    @Test fun spotsOnRoute() {
        val x = HazardIndex(sequenceOf(line("bump", at(1.0, 400.0)), line("rail", at(0.0, 700.0)), line("bump", at(25.0, 500.0)), line("bump", at(7.0, 255.0)), line("bump", at(7.0, 850.0)), "이상한 줄"))
        assertEquals(5, x.size)
        val h = x.along(route(straight, 10))   // 250m에서 회전: 그 옆 7m 떨어진 방지턱은 옆길 것일 수 있음
        assertEquals(listOf("bump" to 400, "rail" to 700, "bump" to 850), h.map { it.kind to it.s.roundToInt() })
    }
    @Test fun freeDrive() {
        val x = HazardIndex(sequenceOf(line("rail", at(0.0, 120.0)), line("bump", at(30.0, 60.0)), line("bump", at(0.0, -50.0))))
        assertEquals("rail", x.ahead(at(0.0, 0.0), 0.0, 200.0)?.kind); assertNull(x.ahead(at(0.0, 0.0), 90.0, 25.0)); assertNull(x.ahead(at(0.0, 0.0), Double.NaN, 200.0)); assertNull(x.ahead(at(0.0, 0.0), 0.0, 100.0))
    }
    /** 직선 300m → 반지름 R 로 90도 오른쪽 → 직선 300m */
    private fun bend(r: Double, right: Boolean = true, deg: Int = 90) = (0..12).map { 0.0 to it * 25.0 }.toMutableList().also { l ->
        for (a in 5..deg step 5) { val t = Math.toRadians(a.toDouble()); l += r * (1 - cos(t)) to 300 + r * sin(t) }
        val t = Math.toRadians(deg.toDouble()); val (x, y) = l.last(); for (i in 1..12) l += x + sin(t) * 25 * i to y + cos(t) * 25 * i
    }.map { (x, y) -> at(if (right) x else -x, y) }
    @Test fun curves() {
        val c = HazardIndex.curves(route(bend(35.0))); assertEquals(1, c.size, "$c"); assertEquals("curveR", c[0].kind); assertTrue(c[0].s in 270.0..330.0, "${c[0]}"); assertTrue(c[0].safeKmh in 28.0..42.0, "${c[0]}")
        assertEquals(listOf("curveL"), HazardIndex.curves(route(bend(50.0, false))).map { it.kind })
        assertTrue(HazardIndex.curves(route(bend(250.0))).isEmpty()); assertTrue(HazardIndex.curves(route(straight)).isEmpty()); assertTrue(HazardIndex.curves(route(bend(35.0, deg = 30))).isEmpty())
        assertTrue(HazardIndex.curves(route(bend(10.0), 13)).isEmpty())   // 회전 안내가 나오는 교차로
    }
    @Test fun windingRoad() {   // 고갯길: 굽이마다 말하지 않고, 아주 급한 곳은 다시 말함
        val t = HazardTalk(); val l = (1..8).map { Hazard(if (it % 2 == 0) "curveL" else "curveR", it * 150.0, if (it == 5) 25.0 else 44.0) }
        val said = (0..1200 step 5).mapNotNull { m -> t.step(l, m.toDouble(), 54.0, (m / 15.0 * 1000).toLong(), false).say }
        assertEquals(2, said.size, "$said")
    }
    @Test fun talk() {
        val t = HazardTalk(); val l = listOf(Hazard("bump", 500.0), Hazard("bump", 560.0), Hazard("curveL", 900.0, 40.0), Hazard("rail", 1500.0))
        assertNull(t.step(l, 300.0, 50.0, 0, false).say)
        val a = t.step(l, 400.0, 50.0, 1000, false); assertEquals("100미터 앞 과속방지턱이 있습니다.", a.say); assertEquals("과속방지턱 100m", a.chip)
        assertNull(t.step(l, 410.0, 50.0, 1500, false).say); assertNull(t.step(l, 510.0, 50.0, 5000, false).say)            // 이어지는 방지턱은 화면만
        assertNull(t.step(l, 820.0, 42.0, 60_000, false).chip)                                                                // 천천히 가면 급커브를 알리지 않음
        assertNull(t.step(l, 810.0, 70.0, 61_000, true).say); assertEquals("100미터 앞 왼쪽 급커브에 주의하세요.", t.step(l, 815.0, 70.0, 62_000, false).say)   // 말하는 중이면 끝난 뒤에
        assertNull(t.step(l, 1400.0, 50.0, 90_000, false, setOf("rail")).chip); assertNotNull(t.step(l, 1400.0, 50.0, 90_000, false).say)
        assertNull(t.step(l, 1495.0, 3.0, 99_000, false).chip)
    }

    /** 0.2.47 결빙 구간: 점을 둘 이상 지나야 내 길. 가로지르는 길의 구간은 알리지 않음 */
    @Test fun iceSections() {
        fun ice(id: String, vararg p: LatLon) = p.map { line("ice", it) + "\t$id" }
        val x = HazardIndex((ice("1", at(3.0, 300.0), at(3.0, 420.0), at(3.0, 540.0)) + ice("2", at(-120.0, 700.0), at(0.0, 700.0), at(120.0, 700.0)) + ice("3", at(0.0, 800.0), at(0.0, 920.0))).asSequence())
        val h = x.along(route(straight)); assertEquals(1, h.size, "$h"); assertEquals(300, h[0].s.roundToInt()); assertEquals(920, h[0].end.roundToInt())   // 600m 안에 이어지면 하나로
        val t = HazardTalk(); assertEquals("100미터 앞 결빙 주의 구간입니다.", t.step(h, 190.0, 60.0, 0, false).say)
        val inside = t.step(h, 420.0, 60.0, 9000, false); assertNull(inside.say); assertEquals("결빙 주의 구간 · 500m 남음", inside.chip)
        assertNull(t.step(h, 420.0, 60.0, 9000, false, setOf("ice")).chip); assertNull(t.step(h, 850.0, 60.0, 9000, false).chip)
    }
    @Test fun iceFreeOnce() {   // 목적지 없이 그 구간을 달리는 동안 한 번만. 처음 만난 점이 너무 가까워 못 말했으면 다음 점에서
        val x = HazardIndex((0..30).map { line("ice", at(0.0, it * 120.0)) + "\t7" }.asSequence()); val t = HazardTalk(); var said = 0
        for (m in 90..3300 step 15) t.free(x.ahead(at(0.0, m.toDouble()), 0.0, 130.0), 54.0, m * 1000L / 15, false).say?.let { said++ }
        assertEquals(1, said)
    }
    @Test fun accidentAreas() {
        val x = HazardIndex(sequenceOf(line("acc", at(25.0, 300.0)), line("acc", at(-20.0, 500.0)), line("acc", at(60.0, 800.0)), line("acc", at(0.0, 950.0))))
        val h = x.along(route(straight)); assertEquals(listOf(300, 950), h.map { it.s.roundToInt() })
        assertTrue(x.along(route(straight).copy(maxSpeed = listOf(Triple(0, 40, 100)))).none { it.kind == "acc" })   // 자동차 전용 도로
        val t = HazardTalk(); assertEquals("100미터 앞 사고 다발 구간입니다.", t.step(h, 200.0, 50.0, 0, false).say); val n = t.step(h, 850.0, 50.0, 47_000, false); assertNull(n.say); assertEquals("사고 다발 구간 100m", n.chip)
    }

    private val now = 1_800_000_000L
    /** 지난 24시간 + 앞으로 6시간. i=24 가 지금 */
    private fun sky(temp: (Int) -> Double, wet: (Int) -> Double = { 0.0 }, rh: Double = 60.0, snow: Double = 0.0, vis: Double = 20_000.0) = "{\"latitude\":38.2,\"hourly\":{\"time\":[${(0..30).joinToString(",") { "${now - 600 + (it - 24) * 3600L}" }}]," +
        "\"temperature_2m\":[${(0..30).joinToString(",") { "${temp(it)}" }}],\"precipitation\":[${(0..30).joinToString(",") { "${wet(it)}" }}],\"relative_humidity_2m\":[${(0..30).joinToString(",") { "$rh" }}],\"snow_depth\":[${(0..30).joinToString(",") { "$snow" }}],\"visibility\":[${(0..30).joinToString(",") { if (it == 3) "null" else "$vis" }}],\"weather_code\":[${(0..30).joinToString(",") { "3" }}]}}"
    private fun ice(json: String) = RoadWeather.parse(json).single().ice(now)
    @Test fun iceOnlyWhenItCanFreeze() {
        assertFalse(ice(sky({ 10.0 })), "맑고 따뜻"); assertFalse(ice(sky({ -8.0 })), "마른 추위"); assertFalse(ice(sky({ 6.0 }, { 1.0 })), "비 오지만 6도")
        assertTrue(ice(sky({ 0.0 }, { if (it == 20) 0.8 else 0.0 })), "몇 시간 전 비, 지금 0도"); assertTrue(ice(sky({ -1.0 }, { if (it == 25) 0.5 else 0.0 })), "곧 눈")
        assertFalse(ice(sky({ if (it in 10..18) 8.0 else 1.0 }, { if (it == 5) 1.0 else 0.0 })), "비가 온 뒤 낮에 말랐음")
        assertTrue(ice(sky({ if (it in 13..18) 4.0 else -3.0 }, snow = 0.05)), "낮에 녹은 눈이 다시 얾"); assertFalse(ice(sky({ -6.0 }, snow = 0.05)), "눈은 쌓였지만 길은 마름")
        assertTrue(ice(sky({ -2.0 }, rh = 97.0)), "서리"); val w = RoadWeather.parse("[${sky({ 1.0 })},${sky({ 1.0 }, vis = 300.0)}]"); assertEquals(listOf(false, true), w.map { it.fog(now) })
        assertTrue(w[0].knows(now + 5 * 3600)); assertFalse(w[0].knows(now + 9 * 3600)); assertFalse(w[0].ice(now + 9 * 3600))
    }
    @Test fun weatherDecidesIceTalk() {
        val x = HazardIndex((0..5).map { line("ice", at(0.0, 300.0 + it * 120)) + "\t1" }.asSequence()); val h = x.along(route(straight)); val sw = SpotWeather(); val t = HazardTalk(); fun q(z: Hazard) = sw.say(z, now) != SpotWeather.Say.YES
        assertEquals(SpotWeather.Say.SCREEN, sw.say(h[0], now)); val a = t.step(h, 190.0, 60.0, 0, false, emptySet(), ::q); assertNull(a.say); assertEquals("결빙 주의 구간 110m", a.chip)   // 날씨를 모르면 화면에만
        val k = sw.stale(h[0].at, now); assertTrue(k.isNotEmpty()); sw.put(k, k.map { RoadWeather.parse(sky({ -1.0 }, { 0.5 })).single() }, now); assertTrue(sw.stale(h[0].at, now + 60).isEmpty())
        assertNotNull(t.step(h, 195.0, 60.0, 500, false, emptySet(), ::q).say)   // 날씨가 늦게 와도 지나기 전이면 말함
        sw.put(k, k.map { RoadWeather.parse(sky({ 9.0 })).single() }, now); assertEquals(SpotWeather.Say.NO, sw.say(h[0], now)); assertEquals(SpotWeather.Say.YES, sw.say(Hazard("bump", 1.0), now))
        assertTrue(x.near(at(0.0, 0.0)).isNotEmpty()); assertTrue(x.near(at(30_000.0, 0.0)).isEmpty())
    }
}
