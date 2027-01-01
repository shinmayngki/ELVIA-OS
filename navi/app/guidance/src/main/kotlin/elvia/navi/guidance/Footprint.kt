package elvia.navi.guidance

import kotlin.math.hypot

/** 0.2.46 목적지가 들어 있는 건물 찾기. 지도 자료는 높이가 같은 건물을 한 묶음으로 주므로, 그 가운데 하나만 골라낸다 */
object Footprint {
    private fun inside(r: List<LatLon>, p: LatLon): Boolean {
        var hit = false; var j = r.size - 1
        for (i in r.indices) { val a = r[i]; val b = r[j]; j = i
            if ((a.lat > p.lat) != (b.lat > p.lat) && p.lon < (b.lon - a.lon) * (p.lat - a.lat) / (b.lat - a.lat) + a.lon) hit = !hit }
        return hit
    }
    /** 가장 가까운 벽까지 거리(m) */
    private fun wall(r: List<LatLon>, p: LatLon): Double {
        val kx = 111320 * Math.cos(Math.toRadians(p.lat)); val ky = 110574.0; var best = Double.MAX_VALUE
        for (i in 1 until r.size) { val ax = (r[i - 1].lon - p.lon) * kx; val ay = (r[i - 1].lat - p.lat) * ky; val bx = (r[i].lon - p.lon) * kx; val by = (r[i].lat - p.lat) * ky
            val dx = bx - ax; val dy = by - ay; val l = dx * dx + dy * dy
            val t = if (l == 0.0) 0.0 else (-(ax * dx + ay * dy) / l).coerceIn(0.0, 1.0); best = minOf(best, hypot(ax + dx * t, ay + dy * t)) }
        return best
    }
    /** [rings] 건물 바깥 테두리들. 점을 품은 것, 없으면 벽이 [near] m 안인 가장 가까운 것의 순서. 없으면 -1 */
    fun pick(rings: List<List<LatLon>>, p: LatLon, near: Double = 12.0): Int {
        val i = rings.indexOfFirst { it.size >= 4 && inside(it, p) }; if (i >= 0) return i
        return rings.indices.filter { rings[it].size >= 4 }.minByOrNull { wall(rings[it], p) }?.takeIf { wall(rings[it], p) <= near } ?: -1
    }
}
