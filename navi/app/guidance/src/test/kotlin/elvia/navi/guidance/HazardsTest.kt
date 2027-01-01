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
}
