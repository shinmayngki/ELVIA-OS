package elvia.navi.guidance

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

/** 0.2.49 경로 비교·회전 화살표·단지 안 길을 지도에 그릴 때 쓰는 계산 (화면과 따로 시험할 수 있게) */
object RouteView {
    private fun dist(a: LatLon, b: LatLon) = Route.dist(a, b)
    private fun at(a: LatLon, b: LatLon, t: Double) = LatLon(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)

    /** 경로의 [from]~[to] m 구간 */
    fun slice(r: Route, from: Double, to: Double): List<LatLon> {
        val a = from.coerceIn(0.0, r.length); val b = to.coerceIn(a, r.length); val out = ArrayList<LatLon>(); if (b - a < 0.5) return out
        for (i in 1 until r.coords.size) { val s0 = r.cum[i - 1]; val s1 = r.cum[i]; if (s1 < a || s1 <= s0) continue; if (s0 > b) break
            if (out.isEmpty()) out += at(r.coords[i - 1], r.coords[i], ((a - s0) / (s1 - s0)).coerceIn(0.0, 1.0))
            out += if (s1 <= b) r.coords[i] else at(r.coords[i - 1], r.coords[i], (b - s0) / (s1 - s0)) }
        return out
    }

    /** 회전할 곳에 얹는 화살표: 회전 앞 [before] m 부터 뒤 [after] m 까지. 직진·도착이면 없음. 둘째 값은 화살촉 방향(도) */
    fun turnArrow(r: Route, n: Instruction, before: Double = 45.0, after: Double = 45.0): Pair<List<LatLon>, Double>? {
        if (!n.isTurn || n.sign == 4 || n.sign == 5) return null
        val s = r.cum[n.fromIdx.coerceIn(0, r.coords.size - 1)]
        // 회전교차로는 나가는 곳까지 돌아야 하므로 그 길이만큼 더, 다음 회전이 바로 이어지면 거기까지만
        val turn = if (n.sign == 6) ringLength(r, s) else 0.0
        val next = r.instructions.firstOrNull { it.fromIdx > n.fromIdx && it.isTurn }?.let { r.cum[it.fromIdx.coerceIn(0, r.coords.size - 1)] - s } ?: Double.MAX_VALUE
        val p = slice(r, s - before, s + maxOf(turn + minOf(after, 30.0), minOf(after, maxOf(next - 5, 20.0)))); if (p.size < 2) return null
        val b = p.last(); val a = p.lastOrNull { dist(it, b) >= 4 } ?: p.first()
        return p to (Math.toDegrees(atan2((b.lon - a.lon) * cos(Math.toRadians(a.lat)), b.lat - a.lat)) + 360) % 360
    }
    /** 회전교차로 안을 도는 길이 어림: 들어간 뒤 방향이 계속 왼쪽으로 꺾이는 동안 */
    private fun ringLength(r: Route, s: Double): Double {
        var i = r.cum.indexOfFirst { it >= s }.coerceAtLeast(1); val i0 = i
        fun brg(k: Int) = Math.toDegrees(atan2((r.coords[k + 1].lon - r.coords[k].lon) * cos(Math.toRadians(r.coords[k].lat)), r.coords[k + 1].lat - r.coords[k].lat))
        while (i + 2 < r.coords.size && r.cum[i + 1] - s < 150) { val d = ((brg(i + 1) - brg(i) + 540) % 360) - 180; if (i > i0 && d > 15) break; i++ }   // 오른쪽으로 꺾이면 나가는 곳
        return (r.cum[i] - s).coerceIn(0.0, 150.0)
    }

    /** 경로마다 시간 말풍선을 놓을 곳: 다른 경로와 가장 많이 떨어진 지점, 말풍선끼리도 떨어지게 */
    fun bubbles(routes: List<List<LatLon>>, sel: Int = 0): List<LatLon?> {
        val thin = routes.map { l -> if (l.size < 2) l else { val k = (l.size / 120).coerceAtLeast(1); l.filterIndexed { i, _ -> i % k == 0 } + l.last() } }
        val all = thin.flatten(); if (all.isEmpty()) return routes.map { null }
        val lat0 = all.first().lat; val kx = 111_320.0 * cos(Math.toRadians(lat0)); val ky = 111_320.0
        val span = hypot((all.maxOf { it.lon } - all.minOf { it.lon }) * kx, (all.maxOf { it.lat } - all.minOf { it.lat }) * ky).coerceAtLeast(1.0)
        fun d(a: LatLon, b: LatLon) = hypot((a.lon - b.lon) * kx, (a.lat - b.lat) * ky)
        fun off(p: LatLon, l: List<LatLon>): Double = (1 until l.size).minOfOrNull { i -> val a = l[i - 1]; val b = l[i]; val bx = (b.lon - a.lon) * kx; val by = (b.lat - a.lat) * ky; val px = (p.lon - a.lon) * kx; val py = (p.lat - a.lat) * ky
            val q = bx * bx + by * by; val t = if (q > 0) ((px * bx + py * by) / q).coerceIn(0.0, 1.0) else 0.0; hypot(px - bx * t, py - by * t) } ?: Double.MAX_VALUE
        val put = arrayOfNulls<LatLon>(routes.size); val taken = ArrayList<LatLon>(); thin.filter { it.size >= 2 }.forEach { taken += it.first(); taken += it.last() }   // 양 끝은 핀 자리
        // 고르지 않은 경로 먼저: 반드시 그 경로만 지나는 곳에. 고른 경로는 색이 있으니 마지막에 남은 넓은 자리로
        for (k in thin.indices.sortedBy { it == sel }) { val l = thin[k]; if (l.size < 2) continue
            val others = thin.filterIndexed { j, o -> j != k && o.size >= 2 }
            val cand = (2..38).map { l[(l.size - 1) * it / 40] }; val away = cand.map { p -> others.minOfOrNull { off(p, it) } ?: 0.0 }; val most = away.max()
            put[k] = cand.indices.filter { k == sel || away[it] >= most * 0.6 }.maxByOrNull { i ->
                away[i].coerceAtMost(span * 0.15) / span + (taken.minOfOrNull { d(cand[i], it) } ?: span).coerceAtMost(span * 0.3) / span * 2 - abs(i - 18) * 0.001 }?.let { cand[it] }
            put[k]?.let { taken += it } }
        return put.toList()
    }

    /** 경로 카드의 꼬리표. time 초, m 미터, toll 통행료(모르면 null) */
    class Cost(val timeS: Int, val m: Double, val toll: Int?)
    fun tags(l: List<Cost>): List<List<String>> {
        if (l.size < 2) return l.map { if (it.toll == 0) listOf("통행료 없음") else emptyList() }
        val fast = l.minOf { it.timeS / 60 }; val short = l.minOf { it.m }
        return l.map { c -> listOfNotNull("최단 시간".takeIf { c.timeS / 60 == fast }, "최단 거리".takeIf { c.m <= short + 50 }, "통행료 없음".takeIf { c.toll == 0 }) }
    }

    /** 도로에서 떨어진 곳(단지·건물)과 경로 사이를 잇는 점선. 전에 이 길로 나간 적이 있으면 그 자취를, 없으면 곧은 선을 씀. 가까우면 없음 */
    fun link(from: LatLon, to: LatLon, trips: List<List<LatLon>> = emptyList(), min: Double = 15.0): List<LatLon> {
        val direct = dist(from, to); if (direct < min || direct > 600) return emptyList()
        var best: List<LatLon>? = null; var bestM = direct * 4 + 60
        for (t in trips) {
            val i = t.indices.minByOrNull { dist(t[it], from) } ?: continue; val j = t.indices.minByOrNull { dist(t[it], to) } ?: continue
            if (i == j || dist(t[i], from) > 20 || dist(t[j], to) > 20) continue
            val p = (if (i < j) t.subList(i, j + 1) else t.subList(j, i + 1).reversed()); val m = (1 until p.size).sumOf { dist(p[it - 1], p[it]) }
            if (m < bestM) { bestM = m; best = listOf(from) + p + to }
        }
        return best ?: listOf(from, to)
    }

    /**
     * 단지 안에서 네이버 경로를 그대로 쓸지: 네이버 길이 내 바로 옆([NEAR_M] 안)에서 시작하고 우리가 아는 도로보다 가까우면
     * 네이버가 단지 안 길을 아는 것. 아니면(담장 너머 도로일 수 있음) 나갈 도로를 기기에서 고른다.
     */
    fun innerRoad(me: LatLon, naverStart: LatLon, deviceStart: LatLon?): Boolean { val a = dist(me, naverStart); return a <= NEAR_M && (deviceStart == null || a < dist(me, deviceStart) - 5) }
    const val NEAR_M = 30.0

    /** 세로 막대의 한 칸: 경로 전체를 0~1로 */
    data class Part(val from: Float, val to: Float, val level: Int)
    /** 막히는 구간만(2 서행, 3 정체). 아주 짧은 곳도 보이게 최소 길이를 줌 */
    fun bar(length: Double, jams: List<Jam>): List<Part> = if (length <= 0) emptyList() else jams.filter { it.level >= 2 && it.end > it.s }.map { j ->
        val a = (j.s / length).coerceIn(0.0, 1.0); val b = (j.end / length).coerceIn(a, 1.0); Part(a.toFloat(), maxOf(b, minOf(1.0, a + 0.012)).toFloat(), j.level) }
}
