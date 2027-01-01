package elvia.navi.guidance

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/** 경로 위의 막히는 구간. s~end: 경로를 따라 잰 거리(m). level 2 서행, 3 정체 (네이버 길찾기의 구간별 교통) */
data class Jam(val s: Double, val end: Double, val level: Int)

/** 0.2.48 앞쪽 정체를 미리 안내. 실시간 교통(네이버 키)이 있을 때만. 막히는 까닭은 모르므로 길이만 말한다 */
class JamTalk {
    class Out(val chip: String?, val say: String?)
    private val said = ArrayList<Double>(); private var lastAt = -1_000_000L
    fun reset() { said.clear() }

    /** [jams] 가까운 순. 빠른 길은 3km, 느린 길은 1km 앞에서 한 번. 3분 안에 잇따르면 화면으로만 */
    fun step(jams: List<Jam>, at: Double, kmh: Double, now: Long, busy: Boolean): Out {
        jams.firstOrNull { at >= it.s - 20 && it.end - at > 200 }?.let { return Out("${if (it.level >= 3) "정체" else "서행"} ${len(it.end - at)} 남음", null) }
        val reach = if (kmh >= 65) 3000.0 else 1000.0
        val j = jams.firstOrNull { it.s > at } ?: return Out(null, null); val d = j.s - at
        if (d > reach + 60) return Out(null, null)
        val chip = "${if (j.level >= 3) "정체" else "서행"} ${len(d)} 앞부터"
        if (said.any { abs(it - j.s) < 1500 }) return Out(chip, null)   // 교통을 새로 받아 시작점이 조금 바뀐 같은 정체
        if (busy || d < 300 || now - lastAt < 180_000) return Out(chip, null)
        said += j.s; lastAt = now
        val m = if (d >= 950) "${(d / 1000).roundToInt().coerceAtLeast(1)}킬로미터" else "${(d / 50).roundToInt() * 50}미터"
        val k = ((j.end - j.s) / 1000).roundToInt()
        return Out(chip, "$m 앞 ${if (j.level >= 3) "정체" else "서행"} 구간이 있습니다." + if (k in 1..30) " 약 ${k}킬로미터 구간입니다." else "")
    }

    companion object {
        private fun len(m: Double) = if (m < 1000) "${(m / 50).roundToInt().coerceAtLeast(1) * 50}m" else "%.1fkm".format(java.util.Locale.US, m / 1000)
        /** 교통 구간(시작 m, 끝 m, 막힘) → 알릴 만한 정체. 정체는 500m, 서행은 3km 넘게 이어질 때. 300m 안에 이어지면 하나로 */
        fun merge(segs: List<Jam>): List<Jam> {
            fun join(l: List<Jam>, level: Int, min: Double): List<Jam> { val o = ArrayList<Jam>()
                for (j in l.sortedBy { it.s }) { if (j.end <= j.s) continue; val p = o.lastOrNull(); if (p != null && j.s - p.end < 300) o[o.size - 1] = p.copy(end = maxOf(p.end, j.end)) else o += Jam(j.s, j.end, level) }
                return o.filter { it.end - it.s >= min } }
            val hard = join(segs.filter { it.level >= 3 }, 3, 500.0)
            val slow = join(segs.filter { it.level >= 2 }, 2, 3000.0).filter { s -> hard.none { it.s < s.end && it.end > s.s } }   // 정체가 섞인 서행은 정체만
            return (hard + slow).sortedBy { it.s }
        }
    }
}

/** 새로 받은 경로의 교통을 지금 안내 중인 경로로 옮긴다. 안내를 끊지 않고 색과 도착 시각만 새로 맞추려고 */
object TrafficMatch {
    /** [segs] 새 경로 점 번호 (from, to, 막힘). 돌려주는 것: 지금 경로 점 번호로 바꾼 구간과, 새 경로가 지금 길과 겹치는 비율 */
    fun map(r: Route, o: Route, segs: List<Triple<Int, Int, Int>>, near: Double = 30.0): Pair<List<Triple<Int, Int, Int>>, Double> {
        if (o.coords.size < 2 || r.coords.size < 2) return emptyList<Triple<Int, Int, Int>>() to 0.0
        val at = IntArray(o.coords.size) { -1 }; var from = start(r, o.coords[0]); var on = 0.0
        for (i in o.coords.indices) {
            var best = near; var k = -1; var j = from; val lim = (if (at.getOrElse(i - 1) { -1 } >= 0) 1500.0 else 6000.0)
            while (j < r.coords.size - 1 && r.cum[j] - r.cum[from] < lim) { val d = off(o.coords[i], r.coords[j], r.coords[j + 1]); if (d < best) { best = d; k = j } else if (k >= 0 && r.cum[j] - r.cum[k] > 300) break; j++ }
            if (k >= 0) { at[i] = k; from = k; if (i > 0 && at[i - 1] >= 0) on += o.cum[i] - o.cum[i - 1] }
        }
        val out = segs.mapNotNull { (a, b, l) -> val x = (a..b.coerceAtMost(at.size - 1)).firstOrNull { at[it] >= 0 }; val y = (b.coerceAtMost(at.size - 1) downTo a).firstOrNull { at[it] >= 0 }
            if (x == null || y == null || at[y] <= at[x]) null else Triple(at[x], (at[y] + 1).coerceAtMost(r.coords.size - 1), l) }
        return out to (on / o.length.coerceAtLeast(1.0)).coerceIn(0.0, 1.0)
    }
    private fun start(r: Route, p: LatLon): Int { var b = Double.MAX_VALUE; var k = 0; for (j in 0 until r.coords.size - 1) { val d = off(p, r.coords[j], r.coords[j + 1]); if (d < b - 0.5) { b = d; k = j } }; return k }
    private fun off(p: LatLon, a: LatLon, b: LatLon): Double { val kx = 111_320.0 * cos(Math.toRadians(a.lat)); val ky = 111_320.0
        val bx = (b.lon - a.lon) * kx; val by = (b.lat - a.lat) * ky; val px = (p.lon - a.lon) * kx; val py = (p.lat - a.lat) * ky; val l = bx * bx + by * by
        val t = if (l > 0) ((px * bx + py * by) / l).coerceIn(0.0, 1.0) else 0.0; return hypot(px - bx * t, py - by * t) }
}

/** 0.2.48 더 빠른 길을 물어볼지. 거절한 뒤에는 그때보다 3분 넘게 더 벌어질 때만, 또는 20분 뒤에 다시 묻는다 */
class FasterAsk {
    private var noAt = -1_000_000_000L; private var noGain = 0
    fun reset() { noAt = -1_000_000_000L; noGain = 0 }
    fun refused(gainS: Int, now: Long) { noAt = now; noGain = gainS }
    fun worth(gainS: Int, remainS: Int, now: Long): Boolean = gainS >= 180 && gainS >= remainS * 0.05 && (now - noAt > 20 * 60_000L || gainS >= noGain + 180)
}
