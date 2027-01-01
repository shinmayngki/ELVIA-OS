package elvia.navi.guidance

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapMotionTest {
    private fun run(f: Fling, every: Long): List<Double> { val out = ArrayList<Double>(); var t = 0L; while (!f.done && t < 10_000) { t += every; out += f.step(t).first }; return out }

    @Test fun flingStartsAtHandSpeedAndSlowsDown() {
        val v = 2000.0; val steps = run(assertNotNull(Fling.of(v, 0.0, 1.0, 0)), 16)
        assertTrue(abs(steps[0] - v * 0.016) < v * 0.016 * 0.03, "손을 뗀 바로 다음 장면도 손 속도 그대로: ${steps[0]}")
        assertTrue(steps.dropLast(1).zipWithNext().all { (a, b) -> b <= a }, "점점 느려지기만")
        assertTrue(steps.last() < 1.0, "멈출 때 툭 서지 않음: ${steps.last()}")
        assertTrue(steps.sum() in 780.0..800.0, "간 거리 ${steps.sum()}")
        assertTrue(steps.size * 16 in 1200..2400, "걸린 시간 ${steps.size * 16}ms")
    }
    @Test fun flingDistanceDoesNotDependOnFrameRate() {
        val a = run(assertNotNull(Fling.of(1500.0, 0.0, 1.0, 0)), 8).sum(); val b = run(assertNotNull(Fling.of(1500.0, 0.0, 1.0, 0)), 50).sum()
        assertTrue(abs(a - b) < 0.5, "$a / $b")
    }
    @Test fun gentleReleaseStaysAndHardSwipeIsCapped() {
        assertNull(Fling.of(50.0, 50.0, 1.0, 0)); assertNull(Fling.of(Double.NaN, 0.0, 1.0, 0)); assertNull(Fling.of(150.0, 0.0, 2.0, 0))
        assertTrue(run(assertNotNull(Fling.of(40000.0, 0.0, 1.0, 0)), 16).sum() < 2200)
    }

    private val home = Cam(37.5, 127.0, 16.6, 55.0, 350.0, 200.0, 300.0)
    @Test fun glideEndsExactlyOnMovingCar() {
        // 도착점이 초속 25m로 계속 움직여도 마지막 장면과 그다음 장면 사이에 튀지 않음
        fun car(t: Long) = home.copy(lat = 37.5 + 25.0 * t / 1000 / 110574)
        val g = Glide(Cam(37.503, 127.002, 15.0, 0.0, 20.0), car(0), 0, 450, 1920.0, 1200.0, 1.0)
        val at = (0..50).map { g.at(car(it * 16L), it * 16L) }
        val m = at.zipWithNext { a, b -> hypot((b.lat - a.lat) * 110574, (b.lon - a.lon) * 88000) }
        assertEquals(car(50 * 16L), at.last()); assertTrue(g.done(450))
        val i = at.indices.first { it * 16 >= 450 }; assertTrue(m[i - 1] < 2.0, "끝에서 튐 ${m[i - 1]}m"); assertTrue(m.max() == m[0] || m.max() == m[1], "누르자마자 가장 빠르게")
    }
    @Test fun glideTurnsTheShortWay() {
        val g = Glide(home.copy(bearing = 20.0), home, 0, 400, 1920.0, 1200.0, 1.0)
        val b = (0..25).map { g.at(home, it * 16L).bearing }; assertTrue(b.all { it <= 20.001 || it >= 349.999 }, "$b")
    }
    @Test fun farReturnDoesNotSweepTheWholeMap() {
        val from = Cam(35.1, 129.0, 9.0, 0.0, 0.0); val a = Glide(from, home, 0, 450, 1920.0, 1200.0, 1.0).at(home, 0)
        assertTrue(abs(a.lat - 37.5) < 0.1 && abs(a.zoom - 13.6) < 0.01, "$a")
        val near = Cam(37.501, 127.001, 16.0, 0.0, 0.0); val n = Glide(near, home, 0, 450, 1920.0, 1200.0, 1.0).at(home, 0)
        assertTrue(abs(n.lat - near.lat) < 1e-9 && abs(n.lon - near.lon) < 1e-9, "가까우면 보던 자리 그대로")
    }
    @Test fun tollByCar() {
        assertEquals("통행료 7,100원", TollCar.text(7100, 0, false, "any", 2027)); assertEquals("통행료 7,100원 (1종)", TollCar.text(7100, 1, false, "yes", 2027))
        assertEquals("통행료 3,550원 (경차)", TollCar.text(3550, 6, true, "yes", 2027)); assertEquals("통행료 없음", TollCar.text(0, 3, false, "no", 2027))
        assertEquals("통행료 약 5,680원 (1종)", TollCar.text(7100, 1, true, "yes", 2027)); assertEquals("전기·수소차 20% 할인 어림", TollCar.note(7100, 1, true, "yes", 2027)); assertEquals(null, TollCar.note(7100, 6, true, "yes", 2027)); assertEquals(null, TollCar.note(0, 1, true, "yes", 2027)); assertEquals("통행료 7,100원 (1종)", TollCar.text(7100, 1, true, "no", 2027))
        assertEquals("통행료 7,100원 (1종)", TollCar.text(7100, 1, true, "yes", 2028)); assertTrue(listOf(3, 4, 5).all(TollCar::big) && !TollCar.big(2) && !TollCar.big(6))
        assertEquals((0..6).toSet(), TollCar.kinds.map { it.first.toInt() }.toSet())
    }
    @Test fun destinationBuilding() {
        fun box(x: Double, y: Double, w: Double) = listOf(0.0 to 0.0, w to 0.0, w to w, 0.0 to w, 0.0 to 0.0).map { (a, b) -> LatLon(37.5 + (y + b) / 110574, 127.0 + (x + a) / (111320 * Math.cos(Math.toRadians(37.5)))) }
        fun p(x: Double, y: Double) = LatLon(37.5 + y / 110574, 127.0 + x / (111320 * Math.cos(Math.toRadians(37.5))))
        val two = listOf(box(0.0, 0.0, 20.0), box(40.0, 0.0, 20.0))
        assertEquals(1, Footprint.pick(two, p(50.0, 10.0))); assertEquals(0, Footprint.pick(two, p(25.0, 10.0))); assertEquals(-1, Footprint.pick(two, p(50.0, 60.0))); assertEquals(-1, Footprint.pick(emptyList(), p(0.0, 0.0)))
    }
    @Test fun underpassIsSpokenEvenWhenGoingStraight() {
        val c = (0..40).map { LatLon(37.5 + it * 50 / 110574.0, 127.0) }
        val r = Route(c, listOf(Instruction(0, "출발", "", 1000, 60, 0, 20), Instruction(0, "지하차도 진입", "", 1000, 60, 20, 40, level = "u_in"), Instruction(4, "도착", "", 0, 0, 40, 40)), emptyList())
        val g = GuidanceEngine(r); val said = (0..19).flatMap { g.update(c[it], 50.0, 0.0).second }.map { it.text }
        assertTrue(said.any { "지하차도로 진입입니다." in it }, "$said"); assertTrue(said.none { "직진" in it })
    }
}
