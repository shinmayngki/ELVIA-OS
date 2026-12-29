package elvia.navi.guidance

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.cos

/** 0.2.16: 유턴 경로·거꾸로 주행·남은 시간·경로 위 거리 (미터 좌표로 만든 경로) */
class SnapHeadingTest {
    private val lat0 = 37.5; private val lon0 = 127.0
    private fun p(x: Double, y: Double) = LatLon(lat0 + y / 111_320.0, lon0 + x / (111_320.0 * cos(Math.toRadians(lat0))))
    /** 북쪽 1km → 유턴(8m 옆 차로) → 남쪽 1km, 목적지는 출발지 바로 옆 */
    private fun uturn(): Route {
        val up = (0..20).map { p(0.0, it * 50.0) }; val down = (20 downTo 0).map { p(-8.0, it * 50.0) }
        return Route(up + down, listOf(Instruction(0, "출발", "", 1000, 60, 0, 20), Instruction(-98, "유턴", "", 1000, 60, 20, 41), Instruction(4, "도착", "", 0, 0, 41, 41)))
    }

    @Test fun `유턴 경로를 건너뛰지 않고 끝까지 안내`() {
        val e = GuidanceEngine(uturn()); val said = ArrayList<String>(); var last = 0.0
        for (y in 0..1000 step 10) {   // 되돌아오는 차로 쪽으로 6m 치우친 GPS
            val (st, a) = e.update(p(-6.0, y.toDouble()), 40.0, 0.0); said += a.map { it.text }
            assertFalse(st.arrived, "y=$y 에서 벌써 도착"); assertTrue(st.progressM <= 1010, "y=$y 진행 ${st.progressM}"); last = st.progressM
        }
        assertTrue(last > 980); assertTrue(said.any { "유턴" in it }, "$said")
        var arrived = false
        for (y in 1000 downTo 0 step 10) if (e.update(p(-7.0, y.toDouble()), 40.0, 180.0).first.arrived) { arrived = true; assertTrue(y < 40) ; break }
        assertTrue(arrived)
    }

    @Test fun `거꾸로 달리면 알아챔`() {
        val r = Route((0..40).map { p(0.0, it * 50.0) }, listOf(Instruction(0, "출발", "", 2000, 120, 0, 40), Instruction(4, "도착", "", 0, 0, 40, 40)))
        val e = GuidanceEngine(r)
        assertFalse(e.update(p(0.0, 1000.0), 40.0, 5.0).first.wrongWay)
        val back = e.update(p(0.0, 950.0), 40.0, 180.0).first
        assertTrue(back.wrongWay); assertTrue(abs(back.progressM - 1000) < 5)
        assertFalse(e.update(p(0.0, 960.0), 40.0, 0.0).first.wrongWay)
        assertFalse(e.update(p(0.0, 900.0), 40.0).first.wrongWay, "방향을 모르면 판단하지 않음")
    }

    @Test fun `남은 시간은 구간별로`() {   // 10km 고속(6분) + 2km 시내(8분)
        val pts = (0..120).map { p(0.0, it * 100.0) }
        val r = Route(pts, listOf(Instruction(0, "출발", "", 10000, 360, 0, 100), Instruction(2, "우회전", "", 2000, 480, 100, 120), Instruction(4, "도착", "", 0, 0, 120, 120)))
        val e = GuidanceEngine(r)
        assertEquals(840, e.remainingSeconds(0.0)); assertEquals(480.0, e.remainingSeconds(r.cum[100]).toDouble(), 2.0)
        assertEquals(240.0, e.remainingSeconds(r.cum[110]).toDouble(), 2.0); assertEquals(0, e.remainingSeconds(r.length))
    }

    @Test fun `경로를 따라 잰 거리`() {   // 북쪽 300m 뒤 동쪽으로 꺾음
        val r = Route((0..6).map { p(0.0, it * 50.0) } + (1..10).map { p(it * 50.0, 300.0) }, listOf(Instruction(0, "", "", 800, 60, 0, 16), Instruction(4, "", "", 0, 0, 16, 16)))
        val e = GuidanceEngine(r); e.update(p(0.0, 100.0), 40.0, 0.0)
        assertEquals(400.0, e.pathDistance(p(200.0, 305.0), 1000.0)!!, 5.0)
        assertEquals(null, e.pathDistance(p(0.0, 600.0), 1000.0)); assertEquals(null, e.pathDistance(p(0.0, 20.0), 1000.0))
    }
}
