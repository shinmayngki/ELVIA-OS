package elvia.navi.routing

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.random.Random

/** 0.2.49: 아파트 단지·주차장 안 길은 출발·도착 때만 쓰고 지름길로는 쓰지 않음 (단지 길이 든 도로망으로만 돌림) */
class LotRoadTest {
    @Test fun lotsOnlyNearEnds() {
        val f = File(System.getProperty("graph").ifBlank { "graph/seoul.elvg" }); assumeTrue(f.exists())
        val g = RoadGraph(f); val lots = (0 until g.edgeCount).filter { g.isLot(it) && g.lengthM(it) > 15 }; assumeTrue(lots.size > 100)
        val r = Router(g); val rnd = Random(3)
        // 아무 두 곳 사이: 단지 길은 양 끝 1km 안에서만
        var n = 0; var used = 0
        while (n < 150) { val a = rnd.nextInt(g.nodeCount); val b = rnd.nextInt(g.nodeCount); val d = RoadGraph.meters(g.lat(a), g.lon(a), g.lat(b), g.lon(b)); if (d !in 3000.0..15000.0) continue; n++
            val path = r.searchEdges(r.snapWide(g.lat(a), g.lon(a)) ?: continue, r.snapWide(g.lat(b), g.lon(b)) ?: continue) ?: continue
            for (e in path.drop(1).dropLast(1)) if (g.isLot(e)) { used++; val v = g.target(e)
                assertTrue(minOf(RoadGraph.meters(g.lat(v), g.lon(v), g.lat(b), g.lon(b)), RoadGraph.meters(g.lat(v), g.lon(v), g.lat(a), g.lon(a))) < Router.LOT_REACH + 800) } }
        // 단지 안에서 출발해 밖으로, 밖에서 단지 안으로
        var ok = 0; var inside = 0; var out = 0; var m = 0
        while (m < 200) { val e = lots[rnd.nextInt(lots.size)]; val p = g.geometry(e).let { (it[0][0] + it[1][0]) / 2 to (it[0][1] + it[1][1]) / 2 }; val w = rnd.nextInt(g.nodeCount)
            if (RoadGraph.meters(p.first, p.second, g.lat(w), g.lon(w)) !in 2000.0..12000.0) continue; m++
            val x = r.route(p.first, p.second, g.lat(w), g.lon(w), leaving = true); val y = r.route(g.lat(w), g.lon(w), p.first, p.second)
            if (x != null && y != null) ok++
            if (x != null && RoadGraph.meters(x.coords[0].lat, x.coords[0].lon, p.first, p.second) < 12) out++
            if (y != null && RoadGraph.meters(y.coords.last().lat, y.coords.last().lon, p.first, p.second) < 12) inside++ }
        println("lots ${lots.size}: random $n routes used $used lot edges · inside starts $out/$m, inside ends $inside/$m, routed $ok/$m")
        assertTrue(ok >= m * 0.98, "$ok/$m"); assertTrue(out >= m * 0.9); assertTrue(inside >= m * 0.9)
    }
    /** 단지 길을 넣어도 보통 길 찾기 결과는 그대로여야 함 */
    @Test fun sameElsewhere() {
        val f = File(System.getProperty("graph").ifBlank { "graph/seoul.elvg" }); val o = File(f.path.replace("_new", "_old")); assumeTrue(f.exists() && o.exists() && f != o)
        val a = Router(RoadGraph(o)); val b = Router(RoadGraph(f)); val g = a.g; val rnd = Random(5); var n = 0; var same = 0; var worse = 0
        while (n < 120) { val u = rnd.nextInt(g.nodeCount); val v = rnd.nextInt(g.nodeCount); if (RoadGraph.meters(g.lat(u), g.lon(u), g.lat(v), g.lon(v)) !in 2000.0..12000.0) continue
            val x = a.route(g.lat(u), g.lon(u), g.lat(v), g.lon(v)) ?: continue; n++; val y = b.route(g.lat(u), g.lon(u), g.lat(v), g.lon(v))
            if (y == null) { worse++; continue }; if (Math.abs(x.length - y.length) < 30 && Math.abs(x.instructions.size - y.instructions.size) <= 1) same++; if (y.totalTimeS > x.totalTimeS + 60) worse++ }
        println("same $same/$n, worse $worse"); assertTrue(same >= n * 0.9, "$same/$n"); assertEquals(0, worse)
    }
}
