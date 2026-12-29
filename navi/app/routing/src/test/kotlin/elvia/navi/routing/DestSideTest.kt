package elvia.navi.routing

import elvia.navi.guidance.Route
import elvia.navi.guidance.LatLon
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.random.Random

/** 0.2.16: 목적지를 지나쳤다가 되돌아오는 경로가 없어야 함 (실제 도로망, 무작위 400쌍) */
class DestSideTest {
    @Test fun noPassingTheDestination() {
        val f = File(System.getProperty("graph").ifBlank { "graph/seoul.elvg" }); assumeTrue(f.exists())
        val r = Router(RoadGraph(f)); val g = r.g; val rnd = Random(3); var n = 0; var passed = 0; var longer = 0; var oldPassed = 0
        while (n < 400) {
            val a = rnd.nextInt(g.nodeCount); val e = rnd.nextInt(g.edgeCount)
            if (g.roadClass(e) !in 7..13 || g.lengthM(e) < 40) continue
            val m = g.geometry(e).let { it[it.size / 2 - 1] to it[it.size / 2] }.let { (x, y) -> doubleArrayOf((x[0] + y[0]) / 2, (x[1] + y[1]) / 2) }
            val d = RoadGraph.meters(g.lat(a), g.lon(a), m[0], m[1]); if (d !in 500.0..5000.0) continue
            val p = r.route(g.lat(a), g.lon(a), m[0], m[1]) ?: continue
            n++
            // 끝나기 60m 전보다 앞에서 이미 목적지 5m 안을 지났으면 '지나쳤다 되돌아옴'
            fun passes(q: Route) = q.coords.indices.any { i -> i > 0 && q.length - q.cum[i] > 60 && seg(m, q.coords[i - 1], q.coords[i]) < 1.0 }
            if (passes(p)) passed++
            // 한 방향만 볼 때보다 오래 걸리면 안 됨
            val s = r.snapWide(g.lat(a), g.lon(a))!!; val b = r.snapWide(m[0], m[1])!!
            r.searchEdges(s, b)?.let { val o = r.toRoute(it, s, b); if (passes(o)) oldPassed++; if (o.totalTimeS + 30 < p.totalTimeS) longer++ }
        }
        println("dest side: $n routes, passed-then-returned $passed (one-sided $oldPassed), slower than one-sided $longer")
        assertTrue(passed <= 4, "지나침 $passed"); assertTrue(longer <= 4, "느려짐 $longer")
    }
    private fun seg(m: DoubleArray, a: LatLon, b: LatLon): Double {
        val kx = 111_320.0 * Math.cos(Math.toRadians(m[0])); val ky = 111_320.0
        val ax = (a.lon - m[1]) * kx; val ay = (a.lat - m[0]) * ky; val bx = (b.lon - a.lon) * kx; val by = (b.lat - a.lat) * ky
        val l2 = bx * bx + by * by; val t = if (l2 > 0) (-(ax * bx + ay * by) / l2).coerceIn(0.0, 1.0) else 0.0
        return Math.hypot(ax + bx * t, ay + by * t)
    }
}
