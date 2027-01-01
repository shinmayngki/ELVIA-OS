package elvia.navi.routing

import elvia.navi.guidance.LatLon
import elvia.navi.guidance.Route
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.*

/**
 * 시험이 아니라 자료 만들기 (safety/build_hazards.py 의 가운데 단계). -Dice=작업폴더 를 줄 때만 돈다.
 * 결빙 구간의 시작·끝을 실제 도로를 따라 잇고, 자료에 적힌 길이와 맞는 것만 약 120m 간격의 점으로 내보낸다.
 */
class IceSectionsBuild {
    private fun sample(r: Route): List<LatLon> { val n = max(2, (r.length / 120).roundToInt()); var i = 0
        return (0..n).map { k -> val s = r.length * k / n; while (i < r.coords.size - 2 && r.cum[i + 1] < s) i++
            val f = ((s - r.cum[i]) / (r.cum[i + 1] - r.cum[i]).coerceAtLeast(1e-6)).coerceIn(0.0, 1.0); val a = r.coords[i]; val b = r.coords[i + 1]; LatLon(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f) } }
    private fun off(p: LatLon, r: Route) = (1 until r.coords.size).minOf { i -> val a = r.coords[i - 1]; val b = r.coords[i]; val kx = 111_320 * cos(Math.toRadians(p.lat))
        val ax = (a.lon - p.lon) * kx; val ay = (a.lat - p.lat) * 111_320; val dx = (b.lon - a.lon) * kx; val dy = (b.lat - a.lat) * 111_320
        val k = (-(ax * dx + ay * dy) / (dx * dx + dy * dy).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0); hypot(ax + dx * k, ay + dy * k) }

    @Test fun build() {
        val w = System.getProperty("ice") ?: ""; assumeTrue(w.isNotBlank())
        val router = Router(RoadGraph(File(System.getProperty("graph")))); val g = router.g; val c = java.util.TreeMap<String, Int>(); fun hit(k: String) { c.merge(k, 1, Int::plus) }
        val out = StringBuilder(); val why = StringBuilder()
        for (l in File(w, "ice_in.tsv").readLines()) {
            val f = l.split('\t'); val (a, b) = f[1].toDouble() to f[2].toDouble(); val (p, q) = f[3].toDouble() to f[4].toDouble(); val len = f[5].toDouble() * 1000; val d = RoadGraph.meters(a, b, p, q)
            val sa = router.snap(a, b, maxDist = 60.0); val sb = router.snap(p, q, maxDist = 60.0)
            if (sa == null || sb == null) { hit("도로에서 멂"); continue }
            // 적힌 길이와 비슷하거나(굽은 고갯길), 거의 곧은 길이면 맞는 것으로 본다
            fun ok(r: Route?) = r != null && r.length > 40 && (r.length in len * 0.7 - 100..len * 1.3 + 150 || r.length < d * 1.25 + 60) && r.length < 20_000
            fun best(x: Double, y: Double, u: Double, v: Double) = listOf(RouteMode.SHORTEST, RouteMode.RECOMMEND).mapNotNull { router.route(x, y, u, v, mode = it) }.filter { ok(it) }.minByOrNull { abs(it.length - len) }
            // 좌표가 옆길이나 반대편 차로에 붙은 경우: 방향별로 가까운 도로를 모두 대 본다
            fun near(x: Double, y: Double) = (0 until 360 step 45).mapNotNull { router.snap(x, y, it.toDouble(), 45.0) }.distinctBy { it.edge }
            fun wide(x: Double, y: Double, u: Double, v: Double): Route? { val ends = near(u, v); return near(x, y).flatMap { s -> ends.mapNotNull { e -> if (s.edge == e.edge) null else router.searchEdges(s, listOf(e), 60_000)?.let { router.toRoute(it.first, s, e) } } }.filter { ok(it) }.minByOrNull { abs(it.length - len) } }
            var go = best(a, b, p, q); var back = best(p, q, a, b)
            if (go == null && back == null) { go = wide(a, b, p, q); back = wide(p, q, a, b); if (go != null || back != null) hit("옆 도로 후보로 찾음") }
            if (go == null && back == null) { hit("길이가 안 맞음"); why.append("$l\t${d.toInt()}m\t${router.route(a, b, p, q)?.length?.toInt()}\n"); continue }
            val one = go ?: back!!; val s1 = sample(one); s1.forEach { out.append("ice\t%.5f\t%.5f\t%s\n".format(it.lat, it.lon, f[0])) }; hit("사용"); c.merge("총 m", one.length.toInt(), Int::plus)
            // 중앙분리대가 있는 길은 반대편 차로가 따로 그려져 있다 → 그쪽도
            if (go != null && back != null) { val g1 = go; val s2 = sample(back); if (s2.map { off(it, g1) }.average() > 5) { s2.forEach { out.append("ice\t%.5f\t%.5f\t%s\n".format(it.lat, it.lon, f[0] + "b")) }; hit("반대편 따로") } }
        }
        File(w, "ice.tsv").writeText(out.toString()); File(w, "ice_why.tsv").writeText(why.toString()); println("결빙 구간: $c")
    }
}
