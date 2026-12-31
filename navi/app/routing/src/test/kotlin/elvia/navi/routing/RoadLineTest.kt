package elvia.navi.routing

import elvia.navi.guidance.LatLon
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.*
import kotlin.random.Random

/** 0.2.25: GPS 가 차로·오차만큼 옆으로 치우쳐도 현위치가 달리는 도로 가운데 선에 붙는가 (실제 도로망에서 무작위 주행) */
class RoadLineTest {
    @Test fun staysOnDrivenRoad() {
        val f = File(System.getProperty("graph").ifBlank { "graph/seoul.elvg" }); assumeTrue(f.exists())
        val r = Router(RoadGraph(f)); val g = r.g; val rnd = Random(11); val jr = java.util.Random(11)
        var n = 0; var on = 0; var none = 0; var raw = 0.0; var ns = 0L; var worst = 0L; var trips = 0
        while (trips < 25) {
            val a = rnd.nextInt(g.nodeCount); val b = rnd.nextInt(g.nodeCount)
            if (RoadGraph.meters(g.lat(a), g.lon(a), g.lat(b), g.lon(b)) !in 1500.0..5000.0) continue
            val rt = r.route(g.lat(a), g.lon(a), g.lat(b), g.lon(b)) ?: continue
            trips++; val rl = RoadLine(r); var s = 20.0; var i = 0; val v = 12.0; var bias = 0.0; var k = 0
            while (s < min(rt.length - 20, 1500.0)) {
                while (rt.cum[i + 1] < s) i++
                val p = rt.coords[i]; val q = rt.coords[i + 1]; val t = (s - rt.cum[i]) / (rt.cum[i + 1] - rt.cum[i]).coerceAtLeast(0.01)
                val kx = 111_320.0 * cos(Math.toRadians(p.lat)); val hd = (Math.toDegrees(atan2((q.lon - p.lon) * kx, (q.lat - p.lat) * 111_320.0)) + 360) % 360
                val la = p.lat + (q.lat - p.lat) * t; val lo = p.lon + (q.lon - p.lon) * t
                bias = bias * 0.9 + jr.nextGaussian() * 1.5; val side = 4.0 + bias; val h = Math.toRadians(hd + 90)
                val gy = la + cos(h) * side / 111_320.0; val gx = lo + sin(h) * side / kx
                val t0 = System.nanoTime(); val l = rl.on(gy, gx, hd, v * 3.6, 8.0, k * 1000L); val dt = System.nanoTime() - t0; ns += dt; worst = max(worst, dt)
                k++; s += v; if (k < 3) continue
                n++; raw += abs(side)
                if (l == null) { none++; continue }
                var c = 0.0; var j = 0; while (j < l.pts.size - 2 && c + d(l.pts[j], l.pts[j + 1]) < l.along) { c += d(l.pts[j], l.pts[j + 1]); j++ }
                val u = ((l.along - c) / d(l.pts[j], l.pts[j + 1]).coerceAtLeast(0.01)).coerceIn(0.0, 1.0)
                val at = LatLon(l.pts[j].lat + (l.pts[j + 1].lat - l.pts[j].lat) * u, l.pts[j].lon + (l.pts[j + 1].lon - l.pts[j].lon) * u)
                if (rt.coords.subList(max(0, i - 8), min(rt.coords.size, i + 9)).zipWithNext().minOf { (x, y) -> seg(at, x, y) } < 1.0) on++
            }
        }
        println("road line: $n points, centred ${on * 100 / n}%, not snapped ${none * 100 / n}%, raw offset avg ${"%.1f".format(raw / n)} m, ${ns / n / 1000} us avg, ${worst / 1_000_000} ms worst")
        assertTrue(on >= n * 0.93, "$on of $n"); assertTrue(none <= n * 0.03)
    }
    @Test fun parkingLotIsNotForcedOntoRoad() {
        val f = File(System.getProperty("graph").ifBlank { "graph/seoul.elvg" }); assumeTrue(f.exists())
        val r = Router(RoadGraph(f)); val g = r.g; val rnd = Random(5); var n = 0; var tries = 0
        while (n < 50 && tries++ < 20_000) { val v = rnd.nextInt(g.nodeCount); val la = g.lat(v) + rnd.nextDouble(-0.001, 0.001); val lo = g.lon(v) + rnd.nextDouble(-0.001, 0.001)
            val s = r.snap(la, lo, -1.0, 150.0) ?: continue; if (s.dist < 34) continue
            n++; assertTrue(RoadLine(r).on(la, lo, 90.0, 20.0, 8.0, 0) == null) }
        assertTrue(n >= 20)
    }
    private fun d(a: LatLon, b: LatLon) = RoadGraph.meters(a.lat, a.lon, b.lat, b.lon)
    private fun seg(p: LatLon, a: LatLon, b: LatLon): Double { val kx = 111_320.0 * cos(Math.toRadians(a.lat)); val ky = 111_320.0
        val bx = (b.lon - a.lon) * kx; val by = (b.lat - a.lat) * ky; val px = (p.lon - a.lon) * kx; val py = (p.lat - a.lat) * ky; val l2 = bx * bx + by * by
        val t = if (l2 > 0) ((px * bx + py * by) / l2).coerceIn(0.0, 1.0) else 0.0; return hypot(px - bx * t, py - by * t) }
}
