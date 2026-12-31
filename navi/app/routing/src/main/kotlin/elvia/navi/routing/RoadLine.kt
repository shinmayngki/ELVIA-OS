package elvia.navi.routing

import elvia.navi.guidance.LatLon
import kotlin.math.abs

/**
 * 0.2.25 목적지 없이 달릴 때 현위치를 도로 가운데 선에 붙이고, 그 도로가 앞으로 이어지는 모양을 준다.
 * 최근 점 여러 개로 고르므로([MapMatcher]) 평행한 골목으로 튀지 않는다. 도로에서 멀면(주차장·단지 안) null.
 */
class RoadLine(private val router: Router) {
    private val g = router.g
    private val matcher = MapMatcher(router)
    class Line(val pts: List<LatLon>, val along: Double, val dist: Double)

    fun reset() = matcher.reset()

    /** [heading] 마지막으로 믿을 수 있던 진행 방향(없으면 음수) */
    fun on(lat: Double, lon: Double, heading: Double, speedKmh: Double, accuracyM: Double, timeMs: Long): Line? {
        matcher.add(lat, lon, if (speedKmh >= 5) heading else -1.0, timeMs)
        val c = (if (matcher.size >= 2) matcher.match() else null)
        var edge: Int; var along: Double; val d: Double; val brg: Double
        if (c != null) { edge = c.edge; along = c.along; d = c.dist; brg = c.bearing }
        else { val s = router.snap(lat, lon, heading, 20.0) ?: return null; edge = s.edge; along = s.along; d = s.dist; brg = s.bearing }
        // 큰길은 차로 폭 + GPS 오차만큼, 천천히 갈 때(주차장·단지 안)는 더 가까워야 붙임
        val reach = if (speedKmh < 12) 14.0 else (12.0 + accuracyM).coerceIn(20.0, 32.0)
        if (d > reach) return null
        if (heading >= 0 && turn(brg, heading) > 100) {   // 양방향 도로: 달리던 쪽 방향으로
            val r = router.reverseOf(edge); if (r < 0) return null
            along = (g.lengthM(edge) - along).coerceAtLeast(0.0); edge = r
        }
        val pts = ArrayList<LatLon>(); var len = 0.0
        fun put(e: Int) { for (p in g.geometry(e)) { val q = LatLon(p[0], p[1]); val l = pts.lastOrNull(); if (l != q) { if (l != null) len += RoadGraph.meters(l.lat, l.lon, q.lat, q.lon); pts += q } } }
        put(edge); val want = along + maxOf(80.0, speedKmh / 3.6 * 4); var e = edge; var hops = 0
        while (len < want && hops++ < 30) {      // 가장 곧게 이어지는 길로
            val v = g.target(e); val rev = router.reverseOf(e); val out = end(e)
            var best = -1; var ba = 60.0
            for (f in g.firstEdge(v) until g.lastEdge(v)) if (f != rev) { val a = turn(start(f), out) + if (g.wayId(f) == g.wayId(e)) 0.0 else 5.0; if (a < ba) { ba = a; best = f } }
            if (best < 0) break
            put(best); e = best
        }
        return if (pts.size < 2) null else Line(pts, along, d)
    }

    private fun turn(a: Double, b: Double) = abs(((a - b + 540) % 360) - 180)
    private fun brg(a: DoubleArray, b: DoubleArray) = (Math.toDegrees(Math.atan2((b[1] - a[1]) * Math.cos(Math.toRadians(a[0])), b[0] - a[0])) + 360) % 360
    private fun start(e: Int) = g.geometry(e).let { brg(it[0], it[1]) }
    private fun end(e: Int) = g.geometry(e).let { brg(it[it.size - 2], it.last()) }
}
