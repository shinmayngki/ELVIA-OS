package elvia.navi.routing

import elvia.navi.guidance.Instruction
import elvia.navi.guidance.LatLon
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.random.Random

/** 경로선만 보고 센 출구 수가 경로 계산기가 센 수와 같은지 (실제 도로망의 회전교차로, 경로선에 몇 m 오차를 섞음) */
class RoundaboutExitsTest {
    @Test fun countsLikeTheRouter() {
        val f = File(System.getProperty("graph").ifBlank { "graph/seoul.elvg" }); assumeTrue(f.exists())
        val g = RoadGraph(f); val r = Router(g); val x = RoundaboutExits(g); val rnd = Random(7)
        val rings = (0 until g.edgeCount).filter { g.isRoundabout(it) }.shuffled(rnd)
        for (noise in listOf(0.0, 3.0)) {
            var n = 0; var same = 0; var wrong = 0; var unknown = 0; val t = System.nanoTime(); var ms = 0.0
            for (e in rings) {
                if (n >= 300) break
                val c = g.target(e); val k = 0.004
                val q = r.route(g.lat(c) + (rnd.nextDouble() - .5) * 2 * k, g.lon(c) + (rnd.nextDouble() - .5) * 2 * k, g.lat(c) + (rnd.nextDouble() - .5) * 2 * k, g.lon(c) + (rnd.nextDouble() - .5) * 2 * k) ?: continue
                val i = q.instructions.firstOrNull { it.sign == 6 && q.cum[it.fromIdx] > 40 && q.length - q.cum[it.fromIdx] > 150 } ?: continue
                val dx = (rnd.nextDouble() - .5) * 2 * noise / 88_000; val dy = (rnd.nextDouble() - .5) * 2 * noise / 111_000
                val moved = elvia.navi.guidance.Route(q.coords.map { LatLon(it.lat + dy, it.lon + dx) }, q.instructions.map { if (it.sign == 6) it.copy(exit = null) else it })
                val a = System.nanoTime(); val got = x.count(moved, i.fromIdx); ms = maxOf(ms, (System.nanoTime() - a) / 1e6)
                n++; if (got == null) unknown++ else if (got == i.exit) same++ else wrong++
            }
            println("ROUNDABOUT noise=$noise n=$n same=$same wrong=$wrong unknown=$unknown max=${"%.1f".format(ms)}ms")
            assertTrue(n > 30); assertTrue(wrong <= n * 0.03, "틀린 출구 $wrong/$n"); assertTrue(same >= n * 0.6)
        }
    }

    @Test fun wording() {
        assertEquals("회전교차로에서 두 번째 출구", Instruction(6, "", "", 0, 0, 0, 0, exit = 2, clock = 3).action)
        assertEquals("회전교차로에서 3시 방향", Instruction(6, "", "", 0, 0, 0, 0, clock = 3).action)
        assertEquals("회전교차로", Instruction(6, "", "", 0, 0, 0, 0).action)
    }
}
