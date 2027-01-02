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
    /** 처음과 끝의 방향 차이(도) */
    private fun bend(l: List<LatLon>): Double { fun h(a: LatLon, b: LatLon) = Math.toDegrees(atan2((b.lon - a.lon) * cos(Math.toRadians(a.lat)), b.lat - a.lat))
        return abs((h(l[l.size - 2], l.last()) - h(l[0], l[1]) + 540) % 360 - 180) }
    /** 다음 회전과, 바로 뒤(120m 안)에 이어지는 회전까지. 두 회전이 거의 붙어 있으면 한 화살표로 이어 그림 */
    fun turnArrows(r: Route, n: Instruction): List<Pair<List<LatLon>, Double>> {
        val one = turnArrow(r, n) ?: return emptyList(); fun s(x: Instruction) = r.cum[x.fromIdx.coerceIn(0, r.coords.size - 1)]
        val m = r.instructions.firstOrNull { it.fromIdx > n.fromIdx && it.isTurn }?.takeIf { it.sign != 4 && it.sign != 5 && n.sign != 6 } ?: return listOf(one)
        val gap = s(m) - s(n); if (gap > 120) return listOf(one)
        val b = turnArrow(r, m, before = 15.0, after = 25.0)?.first ?: return listOf(one); if (bend(b) < 25) return listOf(one)   // 거의 곧게 가는 합류·갈림은 두 번째로 그리지 않음
        if (gap < 24) return listOfNotNull(turnArrow(r, m, before = gap + 45))
        return listOfNotNull(turnArrow(r, n, after = minOf(45.0, gap * 0.5)), turnArrow(r, m, before = minOf(45.0, gap * 0.5 - 3)))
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

    /** 실제로 같은 길인지: 길이가 비슷하고 서로의 97% 이상이 25m 안에서 겹침 (시간은 계산 방식이 달라 보지 않음) */
    fun same(a: Route, b: Route): Boolean = abs(a.length - b.length) < maxOf(b.length * 0.03, 60.0) && on(a, b) >= 0.97 && on(b, a) >= 0.97
    /** [a] 위의 고른 간격 120곳 가운데 [b] 에서 25m 안인 비율 */
    private fun on(a: Route, b: Route): Double {
        if (a.coords.size < 2 || b.coords.size < 2) return 0.0
        val kx = 111_320.0 * cos(Math.toRadians(a.coords[0].lat)); val ky = 111_320.0; val n = 120; var hit = 0; var j = 1
        for (q in 0..n) { val s = a.length * q / n; while (j < a.coords.size - 1 && a.cum[j] < s) j++
            val p = at(a.coords[j - 1], a.coords[j], ((s - a.cum[j - 1]) / (a.cum[j] - a.cum[j - 1]).coerceAtLeast(1e-6)).coerceIn(0.0, 1.0))
            for (i in 1 until b.coords.size) { val u = b.coords[i - 1]; val v = b.coords[i]; val bx = (v.lon - u.lon) * kx; val by = (v.lat - u.lat) * ky; val px = (p.lon - u.lon) * kx; val py = (p.lat - u.lat) * ky
                val l = bx * bx + by * by; val t = if (l > 0) ((px * bx + py * by) / l).coerceIn(0.0, 1.0) else 0.0; val dx = px - bx * t; val dy = py - by * t; if (dx * dx + dy * dy < 625) { hit++; break } } }
        return hit / (n + 1.0)
    }

    /** 경로를 대표하는 길 이름: 가장 길게 달리는 길. [base](추천 경로)가 있으면 그 경로에는 적게 나오는 길을 먼저 */
    fun mainRoad(r: Route, base: Route? = null): String {
        fun sums(x: Route) = HashMap<String, Double>().also { m -> for ((a, b, n0) in x.streets) { val n = n0.substringBefore("|").trim(); if (n.isEmpty()) continue
            val i = a.coerceIn(0, x.coords.size - 1); val j = b.coerceIn(i, x.coords.size - 1); m[n] = (m[n] ?: 0.0) + x.cum[j] - x.cum[i] } }
        val own = sums(r); if (own.isEmpty()) return ""; val other = base?.takeIf { it !== r }?.let { sums(it) }
        val diff = other?.let { o -> own.maxByOrNull { (k, v) -> v - (o[k] ?: 0.0) }?.takeIf { (k, v) -> v - (o[k] ?: 0.0) > maxOf(300.0, r.length * 0.08) } }
        return (diff ?: own.maxByOrNull { it.value })?.key ?: ""
    }

    /** 경로 위 [s] m 지점 */
    fun pointAt(r: Route, s: Double): LatLon { val i = r.cum.indexOfFirst { it >= s }; if (i <= 0) return if (i == 0) r.coords.first() else r.coords.last()
        return at(r.coords[i - 1], r.coords[i], ((s - r.cum[i - 1]) / (r.cum[i] - r.cum[i - 1]).coerceAtLeast(1e-6)).coerceIn(0.0, 1.0)) }
    /** 고른 경로 위에 적을 길 이름과 자리: 길게 달리는 길부터 [max]개(전체의 12% 이상), 말풍선에 이미 적힌 [skip]은 빼고. 자리는 그 길의 가운데 */
    fun roadTags(r: Route, skip: String, max: Int = 3): List<Pair<String, LatLon>> {
        val runs = ArrayList<Triple<String, Double, Double>>()
        for ((a, b, n0) in r.streets) { val n = n0.substringBefore("|").trim(); val i = a.coerceIn(0, r.coords.size - 1); val j = b.coerceIn(i, r.coords.size - 1); if (n.isEmpty()) continue
            val l = runs.lastOrNull(); if (l != null && l.first == n && r.cum[i] - l.third < 150) runs[runs.size - 1] = Triple(n, l.second, r.cum[j]) else runs += Triple(n, r.cum[i], r.cum[j]) }
        return runs.filter { it.first != skip && it.third - it.second >= r.length * 0.12 }.sortedByDescending { it.third - it.second }.distinctBy { it.first }.take(max).map { it.first to pointAt(r, (it.second + it.third) / 2) }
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
