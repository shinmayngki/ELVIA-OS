package elvia.navi.routing
import elvia.navi.guidance.LatLon
import java.io.File
import kotlin.test.*

/** 0.2.46 어린이 보호구역 회피 · 이전에 간 길 · 하이패스 전용 요금소 · 갈림길 그림 (수도권 도로망) */
class OwnModesTest {
    private val g = RoadGraph(File(System.getProperty("graph") ?: System.getenv("ELVG") ?: "capital.elvg")); private val rt = Router(g)
    private val a = doubleArrayOf(37.2636, 127.0286); private val b = doubleArrayOf(37.2400, 127.0600)
    private fun go(m: RouteMode = RouteMode.RECOMMEND) = rt.route(a[0], a[1], b[0], b[1], mode = m)
    @Test fun noDataNoRoute() { assertNull(go(RouteMode.NO_SCHOOL)); assertNull(go(RouteMode.FAMILIAR)); assertNotNull(go()) }
    @Test fun avoidsZone() {
        val r = go()!!; val mid = r.coords.minByOrNull { Math.abs(r.cum[r.coords.indexOf(it)] - r.length / 2) }!!
        rt.schools = SchoolZones(g, doubleArrayOf(mid.lat), doubleArrayOf(mid.lon)); assertEquals(1, rt.schools!!.count(r))
        val x = go(RouteMode.NO_SCHOOL)!!; assertEquals(0, rt.schools!!.count(x)); assertTrue(x.length < r.length * 2); assertEquals(r.length, go()!!.length, 1.0, "다른 종류에는 영향 없음")
        // 목적지가 보호구역 안이어도 길은 찾음
        rt.schools = SchoolZones(g, doubleArrayOf(b[0]), doubleArrayOf(b[1])); assertNotNull(go(RouteMode.NO_SCHOOL))
    }
    @Test fun followsOldTrack() {
        val s = go(RouteMode.SHORTEST)!!; val r = go()!!; rt.driven = DrivenRoads(g, listOf(s.coords.map { LatLon(it.lat + 0.00003, it.lon) }))
        val f = go(RouteMode.FAMILIAR)!!; assertTrue(rt.driven!!.share(f) >= rt.driven!!.share(r)); assertTrue(rt.driven!!.share(f) > 0.9, "${rt.driven!!.share(f)}")
        rt.driven = DrivenRoads(g, listOf(s.coords.reversed())); assertTrue(rt.driven!!.share(s) < 0.2, "반대 방향은 간 길이 아님")
    }
    @Test fun hipassOnly() {   // 큰길에 있는 요금소만 봄
        fun far() = rt.route(37.5665, 126.9780, 37.2636, 127.0286)!!
        val r = far(); val i = r.coords.indices.first { r.cum[it] > r.length / 2 }; val h = HipassGates(g, doubleArrayOf(r.coords[i].lat), doubleArrayOf(r.coords[i].lon)); assertTrue(h.crosses(r)); rt.noHipass = h
        val x = far(); assertFalse(h.crosses(x, 8.0), "${x.length} ${r.length}"); rt.noHipass = null; assertEquals(r.length, far().length, 1.0)
    }
    @Test fun junctions() {
        val r = rt.route(37.5665, 126.9780, 37.2636, 127.0286)!!; var n = 0; val t = r.instructions.filter { it.sign != 0 && it.sign != 4 }
        for (i in t) if (Junction.worth(g, rt, r, i.fromIdx, i.sign)) { val j = assertNotNull(Junction.build(g, r, i.fromIdx)); n++
            assertTrue(j.mine.any { Math.hypot(it[0].toDouble(), it[1].toDouble()) < 1 }, "회전 지점이 그림 가운데"); val (l, d) = j.arrow(62f); assertEquals(1.0, Math.hypot(d.first.toDouble(), d.second.toDouble()), 0.01); assertTrue(l.size >= 2)
            val p = l.first(); assertTrue(p[1] > 0, "아래에서 들어옴 $p") }
        assertTrue(n in 1..t.size); assertFalse(Junction.worth(g, rt, r, r.coords.size - 1, 4))
    }
}
