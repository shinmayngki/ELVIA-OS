package elvia.navi.routing

import elvia.navi.guidance.Instruction
import elvia.navi.guidance.LatLon
import elvia.navi.guidance.Route
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * 네이버 경로의 회전교차로가 몇 번째 출구인지 기기 도로망으로 센다 (네이버 자료에는 시계 방향만 있음).
 * 경로선이 회전교차로에 들어오는 길과 나가는 길을 찾고, 그 사이 출구를 센다. 애매하면 null → 'N시 방향'으로 말함.
 */
class RoundaboutExits(private val g: RoadGraph) {
    fun annotate(r: Route): Route {
        if (r.instructions.none { it.sign == 6 && it.exit == null }) return r
        return r.copy(instructions = r.instructions.map { if (it.sign == 6 && it.exit == null) fix(it, r) else it })
    }
    private fun fix(i: Instruction, r: Route): Instruction = count(r, i.fromIdx)?.let { i.copy(exit = it) } ?: i

    fun count(r: Route, idx: Int): Int? {
        val s0 = r.cum[idx.coerceIn(0, r.coords.size - 1)]
        val here = at(r, s0)
        val ringAll = near(here, 120.0).filter { g.isRoundabout(it) }
        if (ringAll.isEmpty()) return null
        // 경로가 고리에 닿는 구간
        fun onRing(p: LatLon, ring: List<Int>) = ring.minOf { distTo(p, it) }
        var a = -1.0; var s = (s0 - 60).coerceAtLeast(0.0); var ring: List<Int> = emptyList()
        while (s < s0 + 120 && s < r.length) {
            val p = at(r, s); val e = ringAll.minBy { distTo(p, it) }
            if (distTo(p, e) < 7.0) { ring = loop(e); if (ring.isNotEmpty()) { a = s; break } }
            s += 3
        }
        if (a < 0) return null
        var b = a; s = a; var off = 0.0
        while (s < r.length && off < 25 && s < a + 600) { if (onRing(at(r, s), ring) < 7.0) { b = s; off = 0.0 } else off += 3; s += 3 }
        if (b + 15 > r.length || a < 5) return null
        // 고리의 마디마다 들어오는 길·나가는 길
        val nodes = ring.map { g.target(it) }
        val before = at(r, (a - 18).coerceAtLeast(0.0)); val after = at(r, (b + 18).coerceAtMost(r.length))
        val local = near(here, 160.0)
        val ins = nodes.indices.mapNotNull { k -> local.filter { g.target(it) == nodes[k] && !g.isRoundabout(it) }.minOfOrNull { distTo(before, it) }?.let { k to it } }.sortedBy { it.second }
        val outs = nodes.indices.mapNotNull { k -> outOf(nodes[k]).minOfOrNull { distTo(after, it) }?.let { k to it } }.sortedBy { it.second }
        val i = pick(ins) ?: return null; val o = pick(outs) ?: return null
        var n = 0; var k = (i + 1) % nodes.size; var steps = 0
        while (steps++ < nodes.size) { if (outOf(nodes[k]).isNotEmpty()) n++; if (k == o) return n; k = (k + 1) % nodes.size }
        return null
    }

    private fun pick(l: List<Pair<Int, Double>>): Int? {
        val f = l.firstOrNull() ?: return null
        if (f.second > 12) return null
        val second = l.getOrNull(1)
        return if (second != null && second.second - f.second < 3) null else f.first
    }
    private fun outOf(n: Int) = (g.firstEdge(n) until g.lastEdge(n)).filter { !g.isRoundabout(it) }
    private fun loop(e: Int): List<Int> {
        val out = ArrayList<Int>(); var c = e
        repeat(60) {
            out += c; val n = g.target(c)
            c = (g.firstEdge(n) until g.lastEdge(n)).firstOrNull { g.isRoundabout(it) && g.target(it) != g.source(c) } ?: return emptyList()
            if (c == e) return out
        }
        return emptyList()
    }
    private fun near(p: LatLon, m: Double): List<Int> = g.edgesNear(p.lat, p.lon).toList().flatMap { e -> listOf(e) + rev(e) }.distinct().filter { distTo(p, it) < m }
    private fun rev(e: Int): List<Int> { val s = g.source(e); val t = g.target(e); return (g.firstEdge(t) until g.lastEdge(t)).filter { g.target(it) == s } }

    private fun at(r: Route, s: Double): LatLon {
        val x = s.coerceIn(0.0, r.length); var lo = 0; var hi = r.coords.size - 1
        while (lo < hi - 1) { val m = (lo + hi) / 2; if (r.cum[m] <= x) lo = m else hi = m }
        val a = r.coords[lo]; val b = r.coords[hi]; val k = ((x - r.cum[lo]) / (r.cum[hi] - r.cum[lo]).coerceAtLeast(0.01)).coerceIn(0.0, 1.0)
        return LatLon(a.lat + (b.lat - a.lat) * k, a.lon + (b.lon - a.lon) * k)
    }
    private fun distTo(p: LatLon, e: Int): Double {
        val geo = g.geometry(e); val kx = 111_320.0 * cos(Math.toRadians(p.lat)); val ky = 111_320.0; var best = Double.MAX_VALUE
        for (i in 0 until geo.size - 1) {
            val ax = (geo[i][1] - p.lon) * kx; val ay = (geo[i][0] - p.lat) * ky; val bx = (geo[i + 1][1] - p.lon) * kx; val by = (geo[i + 1][0] - p.lat) * ky
            val dx = bx - ax; val dy = by - ay; val l2 = dx * dx + dy * dy
            val f = if (l2 < 1e-9) 0.0 else (-(ax * dx + ay * dy) / l2).coerceIn(0.0, 1.0)
            best = minOf(best, sqrt((ax + dx * f) * (ax + dx * f) + (ay + dy * f) * (ay + dy * f)))
        }
        return best
    }
}
