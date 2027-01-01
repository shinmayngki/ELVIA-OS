package elvia.navi.routing

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

/**
 * 최근 GPS 몇 개를 함께 보고 '지금 어느 도로 위인가'를 고르는 맵매칭 (은닉 마르코프 모델 + 비터비).
 * 공개 논문(Newson & Krumm 2009, "Hidden Markov Map Matching Through Noise and Sparseness")의 생각을 직접 구현:
 *  - 각 GPS 점마다 가까운 도로 후보 (거리·진행 방향이 맞을수록 점수 높음)
 *  - 연달아 오는 두 점 사이에 '도로를 따라 간 거리'와 '직선거리'가 비슷할수록 그 연결 점수 높음
 *    (평행 도로·고가 아래 도로로 갑자기 건너뛰는 것을 막음)
 *  - 점수가 가장 높은 후보 줄을 비터비로 고르고, 그 마지막 후보를 지금 도로로 씀
 * 한 점만 보고 붙이면(snap) 갈림길·평행 도로에서 옆 도로로 잘못 붙어 엉뚱하게 재탐색하던 것을 줄이려는 것.
 */
class MapMatcher(private val router: Router, private val window: Int = 6) {
    private val g = router.g

    class Cand(val edge: Int, val along: Double, val lat: Double, val lon: Double, val dist: Double, val bearing: Double, val emit: Double)
    private class Obs(val lat: Double, val lon: Double, val heading: Double, val timeMs: Long) { var cands: List<Cand>? = null }

    private val obs = ArrayDeque<Obs>()

    /** 위치 오차 표준편차(m), 경로 거리 차이 척도(m), 후보 반경(m) */
    var sigma = 6.0; var beta = 8.0; var radius = 35.0

    fun reset() = obs.clear()
    val size get() = obs.size

    /** GPS 한 번 추가 (heading<0 이면 방향 모름) */
    fun add(lat: Double, lon: Double, heading: Double, timeMs: Long) {
        obs.lastOrNull()?.let { last ->
            if (timeMs - last.timeMs > 15_000) obs.clear()   // 오래 끊겼으면 처음부터
            else if (timeMs - last.timeMs < 700 && RoadGraph.meters(last.lat, last.lon, lat, lon) < 3.0) return   // 거의 같은 점은 건너뜀
        }
        obs.addLast(Obs(lat, lon, heading, timeMs))
        while (obs.size > window) obs.removeFirst()
    }

    private fun candidates(o: Obs): List<Cand> {
        o.cands?.let { return it }
        val best = HashMap<Int, Cand>()
        for (e0 in g.edgesNear(o.lat, o.lon)) for (e in intArrayOf(e0, router.reverseOf(e0))) {
            if (e < 0 || best.containsKey(e)) continue
            val geo = g.geometry(e, g.source(e)); val lot = if (g.isLot(e)) 2.0 else 0.0   // 큰길 옆 주차장 통로로 잘못 붙지 않게
            var acc = 0.0; var c: Cand? = null
            for (i in 0 until geo.size - 1) {
                val a = geo[i]; val b = geo[i + 1]
                val kx = 111_320.0 * cos(Math.toRadians(a[0])); val ky = 111_320.0
                val bx = (b[1] - a[1]) * kx; val by = (b[0] - a[0]) * ky; val px = (o.lon - a[1]) * kx; val py = (o.lat - a[0]) * ky
                val l2 = bx * bx + by * by; val t = if (l2 > 0) ((px * bx + py * by) / l2).coerceIn(0.0, 1.0) else 0.0
                val d = hypot(px - bx * t, py - by * t); val segLen = Math.sqrt(l2)
                if (d <= radius && (c == null || d < c.dist)) {
                    val brg = (Math.toDegrees(atan2(bx, by)) + 360) % 360
                    val diff = if (o.heading < 0) 0.0 else abs(((brg - o.heading + 540) % 360) - 180)
                    // 거리: 정규분포 로그. 방향: 45° 어긋나면 -0.5, 110° 넘게 어긋나면(반대 차로) 크게 깎음
                    val emit = -0.5 * (d / sigma) * (d / sigma) - (if (diff > 110) 20.0 else 0.5 * (diff / 45.0) * (diff / 45.0)) - lot
                    c = Cand(e, acc + segLen * t, a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, d, brg, emit)
                }
                acc += segLen
            }
            if (c != null) best[e] = c
        }
        return best.values.sortedByDescending { it.emit }.take(8).also { o.cands = it }
    }

    /** 도로를 따라 a → b 거리 (못 찾으면 null). 바로 되돌아가는 유턴은 따지지 않음 */
    fun netDist(a: Cand, b: Cand, limit: Double): Double? {
        if (a.edge == b.edge) return if (b.along >= a.along - 5.0) maxOf(0.0, b.along - a.along) else null
        val start = g.lengthM(a.edge) - a.along
        if (start > limit) return null
        // 작은 다익스트라 (깊이·거리 제한)
        val dist = HashMap<Int, Double>(); val pq = java.util.PriorityQueue<Pair<Double, Int>>(compareBy { it.first })
        dist[a.edge] = start; pq += start to a.edge
        var pops = 0
        while (pq.isNotEmpty() && pops++ < 400) {
            val (d, e) = pq.poll()
            if (d > (dist[e] ?: Double.MAX_VALUE)) continue
            val v = g.target(e); val back = g.source(e); val way = g.wayId(e)
            for (f in g.firstEdge(v) until g.lastEdge(v)) {
                if (g.target(f) == back && g.wayId(f) == way) continue
                if (f == b.edge) return d + b.along
                val nd = d + g.lengthM(f)
                if (nd <= limit && nd < (dist[f] ?: Double.MAX_VALUE)) { dist[f] = nd; pq += nd to f }
            }
        }
        return null
    }

    /** 비터비로 고른 지금 도로 (점이 2개 미만이거나 후보가 없으면 null) */
    fun match(): Cand? {
        if (obs.size < 2) return null
        val list = obs.toList()
        var prevC = candidates(list[0]); if (prevC.isEmpty()) return null
        var score = DoubleArray(prevC.size) { prevC[it].emit }
        for (k in 1 until list.size) {
            val cur = candidates(list[k]); if (cur.isEmpty()) continue   // 후보 없는 점(잠깐 튄 GPS)은 건너뜀
            val gc = RoadGraph.meters(list[k - 1].lat, list[k - 1].lon, list[k].lat, list[k].lon)
            val limit = gc * 2.5 + 80.0
            val next = DoubleArray(cur.size) { Double.NEGATIVE_INFINITY }
            for (j in cur.indices) for (i in prevC.indices) {
                val nd = netDist(prevC[i], cur[j], limit)
                val tr = if (nd == null) -12.0 else -abs(nd - gc) / beta
                val s = score[i] + tr + cur[j].emit
                if (s > next[j]) next[j] = s
            }
            prevC = cur; score = next
        }
        var bi = 0; for (i in score.indices) if (score[i] > score[bi]) bi = i
        return prevC[bi]
    }
}
