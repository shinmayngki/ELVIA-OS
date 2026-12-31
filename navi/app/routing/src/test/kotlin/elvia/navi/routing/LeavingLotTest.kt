package elvia.navi.routing

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.random.Random

/** 0.2.24: 도로에서 떨어진 곳(단지·주차장)에서는 몇 m 가까운 골목보다 큰길로 나감 (실제 도로망, 무작위 지점) */
class LeavingLotTest {
    @Test fun leavesByMainRoad() {
        val f = File(System.getProperty("graph").ifBlank { "graph/seoul.elvg" }); assumeTrue(f.exists())
        val r = Router(RoadGraph(f)); val g = r.g; val rnd = Random(7); var n = 0; var old = 0; var now = 0; var fail = 0; var t = 0L; var tries = 0
        fun main(e: Int) = g.roadClass(e) in 5..10
        while (n < 200 && tries++ < 60_000) {
            val v = rnd.nextInt(g.nodeCount); val lat = g.lat(v) + rnd.nextDouble(-0.001, 0.001); val lon = g.lon(v) + rnd.nextDouble(-0.001, 0.001)
            val near = r.snap(lat, lon, -1.0, 150.0) ?: continue
            val ex = r.exits(lat, lon)
            if (near.dist <= Router.OFF_ROAD_M) { assertTrue(ex.isEmpty()); continue }
            // 골목과 큰길이 15m 안쪽 차이로 비슷하게 떨어진 곳만
            if (ex.none { main(it.first.edge) && it.first.dist < near.dist + 15 } || ex.none { !main(it.first.edge) && it.first.dist < near.dist + 15 }) continue
            val w = rnd.nextInt(g.nodeCount); if (RoadGraph.meters(lat, lon, g.lat(w), g.lon(w)) !in 2000.0..9000.0) continue
            val a = r.route(lat, lon, g.lat(w), g.lon(w)) ?: continue
            val s = System.nanoTime(); val b = r.route(lat, lon, g.lat(w), g.lon(w), leaving = true); t += System.nanoTime() - s
            n++; if (b == null) { fail++; continue }
            fun startMain(c: elvia.navi.guidance.LatLon) = ex.filter { RoadGraph.meters(it.first.lat, it.first.lon, c.lat, c.lon) < 1.0 }.any { main(it.first.edge) }
            if (startMain(a.coords[0])) old++; if (startMain(b.coords[0])) now++
            // 큰길로 나가느라 3분 넘게 늦어지면 안 됨
            assertTrue(b.totalTimeS <= a.totalTimeS + Router.ALLEY_S + 30, "$lat,$lon ${a.totalTimeS} -> ${b.totalTimeS}")
        }
        println("leaving lot: $n places, by main road $old -> $now, failed $fail, ${t / 1_000_000 / n.coerceAtLeast(1)} ms each")
        assertTrue(n >= 50); assertEquals(0, fail); assertTrue(now > old && now >= n * 0.8, "$old -> $now of $n")
    }
}
