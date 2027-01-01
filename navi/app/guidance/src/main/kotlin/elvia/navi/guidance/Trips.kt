package elvia.navi.guidance

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * 0.2.46 지나간 길 기억(이전에 간 길로 안내). 기기 안 파일에만 저장하고 밖으로 보내지 않는다.
 * 한 줄에 하나: 끝난 시각 \t 도착 위도 \t 도착 경도 \t 점들(위도·경도를 1e-5 도 단위로, 앞 점과의 차이)
 */
class Trips(lines: Sequence<String> = emptySequence()) {
    class Trip(val at: Long, val to: LatLon, val pts: List<LatLon>)
    private val list = ArrayList<Trip>(); val size get() = list.size
    init { for (l in lines) runCatching { val c = l.split('\t'); var y = 0; var x = 0; val q = c[3].split(',').map { it.toInt() }
        list += Trip(c[0].toLong(), LatLon(c[1].toDouble(), c[2].toDouble()), (0 until q.size / 2).map { y += q[it * 2]; x += q[it * 2 + 1]; LatLon(y / 1e5, x / 1e5) }) } }

    private val now = ArrayList<LatLon>()
    fun start() { now.clear() }
    /** 달리는 동안의 위치. 정확도가 나쁜 점은 부르는 쪽에서 뺌 */
    fun add(p: LatLon) { val l = now.lastOrNull(); if (l == null || dist(l, p) >= 15) now += p; if (now.size > 40_000) now.clear() }
    /** 도착: 2km 넘게 달렸고 도착지 300m 안에서 끝났을 때만 남김. 남겼으면 true */
    fun finish(dest: LatLon, at: Long): Boolean {
        val p = ArrayList(now); now.clear()
        if (p.size < 2 || (1 until p.size).sumOf { dist(p[it - 1], p[it]) } < 2000 || dist(p.last(), dest) > 300) return false
        list += Trip(at, dest, thin(p)); while (list.size > MAX) list.removeAt(0); return true
    }
    fun clear() { list.clear(); now.clear() }

    /** 이 목적지로 간 적이 있고 지금 위치가 그 길에서 가까운 것, 최근 순 */
    fun to(dest: LatLon, from: LatLon): List<List<LatLon>> = list.filter { t -> dist(t.to, dest) < 300 && nearest(from, t.pts) < 400 && dist(from, dest) > 1000 }.sortedByDescending { it.at }.take(3).map { it.pts }

    /** 0.2.49 이 점을 지나간 길의 자취 (단지 안 점선용), 최근 순 */
    fun near(p: LatLon, m: Double = 20.0): List<List<LatLon>> = list.asReversed().asSequence().filter { t -> t.pts.any { dist(it, p) <= m } }.take(5).map { it.pts }.toList()

    fun lines(): List<String> = list.map { t -> var y = 0; var x = 0
        "${t.at}\t${t.to.lat}\t${t.to.lon}\t" + t.pts.joinToString(",") { val a = (it.lat * 1e5).roundToInt(); val b = (it.lon * 1e5).roundToInt(); val s = "${a - y},${b - x}"; y = a; x = b; s } }

    companion object {
        const val MAX = 40
        private fun dist(a: LatLon, b: LatLon) = hypot((a.lat - b.lat) * 111_320.0, (a.lon - b.lon) * 111_320.0 * cos(Math.toRadians(a.lat)))
        private fun off(p: LatLon, a: LatLon, b: LatLon): Double { val kx = 111_320.0 * cos(Math.toRadians(a.lat)); val ky = 111_320.0; val bx = (b.lon - a.lon) * kx; val by = (b.lat - a.lat) * ky; val px = (p.lon - a.lon) * kx; val py = (p.lat - a.lat) * ky
            val l = bx * bx + by * by; val t = if (l > 0) ((px * bx + py * by) / l).coerceIn(0.0, 1.0) else 0.0; return hypot(px - bx * t, py - by * t) }
        private fun nearest(p: LatLon, l: List<LatLon>) = (1 until l.size).minOfOrNull { off(p, l[it - 1], l[it]) } ?: Double.MAX_VALUE
        /** 선에서 5m 안에 드는 점은 버림 (저장 크기 줄이기) */
        fun thin(p: List<LatLon>, tol: Double = 5.0): List<LatLon> {
            val keep = BooleanArray(p.size); keep[0] = true; keep[p.size - 1] = true; val st = ArrayDeque<IntArray>(); st += intArrayOf(0, p.size - 1)
            while (st.isNotEmpty()) { val (a, b) = st.removeLast().let { it[0] to it[1] }; var m = -1; var d = tol; for (i in a + 1 until b) { val o = off(p[i], p[a], p[b]); if (o > d) { d = o; m = i } }
                if (m > 0) { keep[m] = true; st += intArrayOf(a, m); st += intArrayOf(m, b) } }
            return p.filterIndexed { i, _ -> keep[i] }
        }
    }
}

/** 0.2.46 요금소 안내: 경로 위 요금소마다 1km 앞(느린 길은 500m)에서 한 번. hipass: yes / no / 모름 "" */
class TollTalk {
    private val said = HashSet<Int>()
    fun reset() { said.clear() }
    class Out(val chip: String?, val say: String?)
    fun step(list: List<Hazard>, at: Double, kmh: Double, hipass: String, busy: Boolean): Out {
        val t = list.firstOrNull { it.s > at + 5 } ?: return Out(null, null); val d = t.s - at; val first = if (kmh >= 60) 1000.0 else 500.0
        if (d > first + 20) return Out(null, null)
        val only = t.kind == "hpgate"; val chip = (if (only) "하이패스 전용 " else "요금소 ") + (if (d >= 995) "1.0km" else "${(d / 10).roundToInt() * 10}m")
        val k = t.s.roundToInt() / 50; if (k in said || (k - 1) in said || (k + 1) in said || busy || d < 150) return Out(chip, null)
        said += k; val m = if (d > 950) "1킬로미터" else "${((d / 50).roundToInt() * 50).coerceIn(50, 950)}미터"
        return Out(chip, "$m 앞 " + (if (only) "하이패스 전용 요금소가 있습니다." else "요금소가 있습니다.") + when { only -> ""; hipass == "yes" -> " 하이패스 차로를 이용하세요."; hipass == "no" -> " 일반 차로를 이용하세요."; else -> "" })
    }
    companion object {
        /** 요금소는 차로마다 점이 따로 있으므로 400m 안은 하나로. 하나라도 일반이면 일반 */
        fun merge(l: List<Hazard>): List<Hazard> { val o = ArrayList<Hazard>(); for (h in l.sortedBy { it.s }) { val p = o.lastOrNull(); if (p != null && h.s - p.s < 400) { if (h.kind == "toll" && p.kind != "toll") o[o.size - 1] = Hazard("toll", p.s) } else o += h }; return o }
    }
}
