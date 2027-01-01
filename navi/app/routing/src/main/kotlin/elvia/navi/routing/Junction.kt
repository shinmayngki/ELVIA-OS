package elvia.navi.routing

import elvia.navi.guidance.LatLon
import elvia.navi.guidance.Route
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 0.2.46 갈림길 큰 그림. 도로망의 실제 모양을 회전 지점 둘레만 잘라, 들어가는 방향이 위로 가게 돌린 그림 재료(미터, 위가 -y).
 * 차선 수나 표지판은 도로망에 없어 그리지 않는다.
 */
class Junction(val roads: List<Road>, val mine: List<FloatArray>, val radius: Float) {
    /** 갈 길을 회전 지점 뒤 [after] m 까지만 자른 것과 그 끝의 방향 */
    fun arrow(after: Float): Pair<List<FloatArray>, Pair<Float, Float>> {
        val z = mine.indices.minByOrNull { mine[it][0] * mine[it][0] + mine[it][1] * mine[it][1] } ?: 0; val o = ArrayList(mine.subList(0, z + 1)); var left = after; var d = 0f to -1f
        for (i in z + 1 until mine.size) { val a = mine[i - 1]; val b = mine[i]; val l = kotlin.math.hypot(b[0] - a[0], b[1] - a[1]); if (l < 0.01f) continue; d = (b[0] - a[0]) / l to (b[1] - a[1]) / l
            if (l >= left) { o += floatArrayOf(a[0] + d.first * left, a[1] + d.second * left); break }; o += b; left -= l }
        return o to d
    }
    class Road(val pts: List<FloatArray>, val widthM: Float)

    companion object {
        /** 헷갈릴 만한 곳인가: 나란히 갈라지는 큰길·연결로, 회전교차로, 다섯 갈래 넘는 교차로, 바로 앞에 같은 쪽 길이 또 있는 곳 */
        fun worth(g: RoadGraph, router: Router, r: Route, idx: Int, sign: Int): Boolean {
            if (sign == 0 || abs(sign) == 4 || sign == 5 || abs(sign) == 8 || sign == -98 || idx !in 1 until r.coords.size) return false
            if (abs(sign) == 6) return true
            if (abs(sign) == 7) return true
            val near = around(g, r.coords[idx], 90.0); val into = into(g, r, idx, near); if (into > 10) return false   // 골목으로 꺾는 곳은 그림이 비어 도움이 안 됨
            val big = around(g, r.coords[idx], 30.0).any { g.roadClass(it) <= 4 || (g.roadClass(it) in 6..10 && g.roadClass(it) % 2 == 0) }
            if (abs(sign) == 1 && big) return true
            val (arms, before) = look(g, r, idx, sign, near, into); return arms >= 5 || before
        }
        private fun around(g: RoadGraph, p: LatLon, m: Double) = g.edgesNear(p.lat, p.lon).filter { e -> g.geometry(e).any { RoadGraph.meters(it[0], it[1], p.lat, p.lon) < m } || g.geometry(e).let { q -> var h = false; walk(q, 30.0) { a, b -> if (RoadGraph.meters(a, b, p.lat, p.lon) < m) h = true }; h } }
        /** 회전한 뒤 들어가는 도로의 등급 */
        private fun into(g: RoadGraph, r: Route, idx: Int, near: List<Int>): Int { val p = r.coords[idx]; val q = r.coords[minOf(idx + 1, r.coords.size - 1)]; val a = (p.lat * 2 + q.lat) / 3; val b = (p.lon * 2 + q.lon) / 3
            return near.filter { e -> var h = false; walk(g.geometry(e), 15.0) { x, y -> if (RoadGraph.meters(x, y, a, b) < 12) h = true }; h }.minOfOrNull { g.roadClass(it) } ?: 99 }
        /** (회전 지점에서 갈라지는 길 수, 회전 전 70m 안에 같은 쪽으로 빠지는 다른 길이 있는가) */
        private fun look(g: RoadGraph, r: Route, idx: Int, sign: Int, near: List<Int>, into: Int): Pair<Int, Boolean> {
            val p = r.coords[idx]; val arms = HashSet<Int>(); var before = false; val back = r.cum[idx]
            for (e in near) for (out in listOf(true, false)) {
                val q = g.geometry(e).let { if (out) it else it.reversed() }; if (q.size < 2) continue; val s = q[0]
                val h = bearing(q[0][0], q[0][1], q[1][0], q[1][1])
                if (RoadGraph.meters(s[0], s[1], p.lat, p.lon) < 14) { arms += ((h + 15) / 30).toInt() % 12; continue }
                if (!out) continue
                // 들어가는 길 위의 앞선 갈림길인가
                for (i in idx downTo 1) { if (back - r.cum[i] > 75) break; val a = r.coords[i - 1]; val b = r.coords[i]; if (back - r.cum[i - 1] < 22) continue
                    val d = segDist(s[0], s[1], a, b); val along = back - r.cum[i]; if (d > 8 || along > 75) continue
                    if (RoadGraph.meters(s[0], s[1], p.lat, p.lon) < 32) continue   // 중앙분리대로 나뉜 같은 도로
                    val t = ((h - bearing(a.lat, a.lon, b.lat, b.lon) + 540) % 360) - 180; if (g.lengthM(e) > 20 && g.roadClass(e) <= into + 2 && (if (sign > 0) t in 40.0..140.0 else t in -140.0..-40.0)) before = true }
            }
            return arms.size to before
        }
        private fun segDist(la: Double, lo: Double, a: LatLon, b: LatLon): Double { val kx = 111_320.0 * cos(Math.toRadians(la)); val ky = 111_320.0; val ax = (a.lon - lo) * kx; val ay = (a.lat - la) * ky; val dx = (b.lon - a.lon) * kx; val dy = (b.lat - a.lat) * ky
            val t = (-(ax * dx + ay * dy) / (dx * dx + dy * dy).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0); return Math.hypot(ax + dx * t, ay + dy * t) }

        fun build(g: RoadGraph, r: Route, idx: Int, radius: Double = 110.0): Junction? {
            val p = r.coords.getOrNull(idx) ?: return null; var i = idx; while (i > 0 && r.cum[idx] - r.cum[i] < 40) i--
            if (i == idx) return null
            val h = Math.toRadians(bearing(r.coords[i].lat, r.coords[i].lon, p.lat, p.lon)); val kx = 111_320.0 * cos(Math.toRadians(p.lat)); val c = cos(h); val s = sin(h)
            fun xy(la: Double, lo: Double): FloatArray { val x = (lo - p.lon) * kx; val y = (la - p.lat) * 111_320.0; return floatArrayOf((x * c - y * s).toFloat(), (-(x * s + y * c)).toFloat()) }
            val done = HashSet<Long>(); val roads = ArrayList<Road>()
            for (e in around(g, p, radius * 1.45)) { val a = minOf(g.source(e), g.target(e)).toLong(); val b = maxOf(g.source(e), g.target(e)).toLong(); if (!done.add(a * 100_000_003L + b * 31 + g.lengthM(e).toLong())) continue
                val k = g.roadClass(e); if (k > 13) continue
                roads += Road(g.geometry(e).map { xy(it[0], it[1]) }, when { k <= 1 -> 15f; k <= 5 -> if (k % 2 == 0) 8f else 13f; k <= 7 -> 11f; k <= 10 -> 9f; else -> 6.5f }) }
            val a = r.cum[idx] - radius * 1.5; val z = r.cum[idx] + radius * 1.5; val mine = ArrayList<FloatArray>()
            for (j in r.coords.indices) if (r.cum[j] in a..z) mine += xy(r.coords[j].lat, r.coords[j].lon)
            // 그림 밖까지 이어지게 앞뒤 한 점씩
            r.coords.indices.lastOrNull { r.cum[it] < a }?.let { mine.add(0, xy(r.coords[it].lat, r.coords[it].lon)) }; r.coords.indices.firstOrNull { r.cum[it] > z }?.let { mine += xy(r.coords[it].lat, r.coords[it].lon) }
            return if (mine.size < 2 || roads.size < 2) null else Junction(roads.sortedBy { it.widthM }, mine, radius.toFloat())
        }
    }
}
