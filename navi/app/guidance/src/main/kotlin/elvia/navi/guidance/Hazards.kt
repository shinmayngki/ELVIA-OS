package elvia.navi.guidance

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** 0.2.45 앞쪽 주의 구간. s: 경로를 따라 잰 거리(m). kind: bump 방지턱, rail 건널목, curveL/curveR 급커브 … safeKmh: 급커브를 편하게 도는 속도 */
data class Hazard(val kind: String, val s: Double, val safeKmh: Double = 0.0)

/**
 * 과속방지턱·철길 건널목(kr-warn.tsv: 종류 · 위도 · 경도, OpenStreetMap)을 경로 위에서 찾고, 급커브는 경로 모양에서 계산한다.
 * 데이터에 있는 것만 알린다. 없는 곳이 안전하다는 뜻은 아니다.
 */
class HazardIndex(lines: Sequence<String>) {
    class Spot(val kind: String, val at: LatLon)
    private val grid = HashMap<Long, ArrayList<Spot>>(); var size = 0; private set
    init { for (l in lines) { val c = l.split('\t'); val a = c.getOrNull(1)?.toDoubleOrNull() ?: continue; val b = c.getOrNull(2)?.toDoubleOrNull() ?: continue
        if (c[0] in LABEL) { grid.getOrPut(cell(a, b)) { ArrayList(2) } += Spot(c[0], LatLon(a, b)); size++ } } }
    private fun row(v: Double) = Math.floor(v / CELL).toLong()
    private fun cell(lat: Double, lon: Double) = row(lat) * 1_000_000 + row(lon)

    /** 경로 위의 주의 구간 전부, 가까운 순 */
    fun along(r: Route): List<Hazard> {
        val best = HashMap<Spot, Pair<Double, Double>>()   // 표시 → (옆으로 떨어진 거리, 경로 거리)
        val turns = r.instructions.filter { it.sign != 0 && it.sign != 4 }.map { r.cum[it.fromIdx.coerceIn(0, r.coords.size - 1)] }
        for (i in 1 until r.coords.size) {
            val a = r.coords[i - 1]; val b = r.coords[i]; val m = 22.0 / 80_000
            for (y in row(minOf(a.lat, b.lat) - m)..row(maxOf(a.lat, b.lat) + m)) for (x in row(minOf(a.lon, b.lon) - m)..row(maxOf(a.lon, b.lon) + m)) grid[y * 1_000_000 + x]?.forEach { sp ->
                val kx = KY * cos(Math.toRadians(sp.at.lat)); val ax = (a.lon - sp.at.lon) * kx; val ay = (a.lat - sp.at.lat) * KY; val dx = (b.lon - a.lon) * kx; val dy = (b.lat - a.lat) * KY
                val lim = if (sp.kind in TOLL) 22.0 else NEAR2; val k = (-(ax * dx + ay * dy) / (dx * dx + dy * dy).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0); val d = hypot(ax + dx * k, ay + dy * k)
                if (d <= lim && d < (best[sp]?.first ?: Double.MAX_VALUE)) best[sp] = d to r.cum[i - 1] + (r.cum[i] - r.cum[i - 1]) * k
            }
        }
        // 도로 선과 딱 맞으면 내 길. 조금 떨어져 있으면(네이버 경로 선은 차로 쪽으로 밀려 있음) 교차로 근처 옆길의 것일 수 있어 회전 지점에서 먼 것만
        val spots = best.filter { (sp, v) -> sp.kind in TOLL || v.first <= NEAR || turns.none { abs(it - v.second) < 30 } }.map { (sp, v) -> Hazard(sp.kind, v.second) }
        return (spots + curves(r)).sortedBy { it.s }
    }

    /** 목적지 없이 달릴 때: 진행 방향 바로 앞 maxM 안에서 가장 가까운 것 (굽은 길 너머는 알 수 없음) */
    fun ahead(p: LatLon, heading: Double, maxM: Double): Hazard? {
        if (heading.isNaN()) return null
        val h = Math.toRadians(heading); val kx = KY * cos(Math.toRadians(p.lat)); var out: Hazard? = null
        for (y in row(p.lat) - 1..row(p.lat) + 1) for (x in row(p.lon) - 1..row(p.lon) + 1) grid[y * 1_000_000 + x]?.forEach { sp ->
            if (sp.kind in TOLL) return@forEach
            val dx = (sp.at.lon - p.lon) * kx; val dy = (sp.at.lat - p.lat) * KY
            val fwd = dx * sin(h) + dy * cos(h); val side = abs(dx * cos(h) - dy * sin(h))
            if (fwd in 15.0..maxM && side < 9.0 && fwd < (out?.s ?: Double.MAX_VALUE)) out = Hazard(sp.kind, fwd)
        }
        return out
    }

    companion object {
        private const val CELL = 0.01; private const val KY = 111_320.0; private const val NEAR = 4.0; private const val NEAR2 = 9.0
        /** 요금소·하이패스 전용 요금소 (kr-toll.tsv). 주의 구간이 아니라 [TollTalk] 이 안내 */
        val TOLL = setOf("toll", "hpgate")
        val LABEL = mapOf("toll" to "요금소", "hpgate" to "하이패스 전용 요금소", "bump" to "과속방지턱", "rail" to "철길 건널목", "curveL" to "왼쪽 급커브", "curveR" to "오른쪽 급커브",
            "acc" to "사고 다발 구간", "ice" to "결빙 주의 구간", "fog" to "안개 주의 구간", "rock" to "낙석 주의 구간", "steep" to "급경사 구간", "animal" to "야생동물 주의 구간")
        /** 음성 문장 (거리는 50m 단위) */
        fun say(kind: String, m: Double): String { val d = (Math.round(m / 50) * 50).coerceIn(50, 300); val n = LABEL[kind] ?: "주의 구간"
            return "${d}미터 앞 " + when (kind) { "bump", "rail" -> "${n}이 있습니다."; "curveL", "curveR" -> "${n}에 주의하세요."; else -> "${n}입니다." } }

        /** 경로 모양에서 급커브: 50~80m 사이에 45도 넘게 꺾이는 곳. 회전 안내가 있는 교차로와 회전교차로는 뺌 */
        fun curves(r: Route): List<Hazard> {
            if (r.length < 120) return emptyList()
            val ins = r.instructions.filter { it.sign != 0 }.map { r.cum[it.fromIdx.coerceIn(0, r.coords.size - 1)] }.sorted()
            var i = 0
            val n = (r.length / STEP).toInt(); val pts = Array(n + 1) { k -> val s = k * STEP
                while (i < r.coords.size - 2 && r.cum[i + 1] < s) i++
                val f = ((s - r.cum[i]) / (r.cum[i + 1] - r.cum[i]).coerceAtLeast(1e-6)).coerceIn(0.0, 1.0); val a = r.coords[i]; val b = r.coords[i + 1]; LatLon(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f) }
            fun brg(a: LatLon, b: LatLon) = Math.toDegrees(atan2((b.lon - a.lon) * cos(Math.toRadians(a.lat)), b.lat - a.lat))
            fun bend(k: Int, w: Int): Double { if (k - w < 0 || k + w > n) return 0.0; val g = w / 3   // 앞뒤 20~30m 선의 방향 차이
                return (brg(pts[k + g], pts[k + w]) - brg(pts[k - w], pts[k - g]) + 540) % 360 - 180 }
            val out = ArrayList<Hazard>(); var k = 0
            while (k <= n) {
                // 한 굽이에서 가장 급한 곳을 찾되, 알리는 자리는 굽이가 시작되는 곳
                var radius = Double.MAX_VALUE; var side = 0.0
                for (w in intArrayOf(5, 8)) { val b = bend(k, w); if (abs(b) >= 45 && abs(b) < 170) { val rr = 2 * w * STEP * 0.67 / Math.toRadians(abs(b)); if (rr < radius) { radius = rr; side = b } } }
                if (side == 0.0) { k++; continue }
                val s = k * STEP; var e = k; var min = radius
                while (e + 1 <= n) { val b = maxOf(abs(bend(e + 1, 5)), abs(bend(e + 1, 8)) * 5 / 8.0); if (b < 30) break; e++; val v = bend(e, 5); if (abs(v) in 45.0..170.0) min = minOf(min, 10 * STEP * 0.67 / Math.toRadians(abs(v))) }
                if (ins.none { it in s - 45..e * STEP + 45 }) out += Hazard(if (side > 0) "curveR" else "curveL", s, sqrt(2.5 * min) * 3.6)
                k = e + 4
            }
            return out
        }
        private const val STEP = 5.0
    }
}

/** 언제 말하고 무엇을 화면에 보일지. 급커브는 그 속도로 돌기에 빠를 때만, 방지턱이 이어지면 처음 것만 말한다 */
class HazardTalk {
    private var said = HashSet<String>(); private var bumpAt = -1_000_000L; private var curveAt = -1_000_000L
    fun reset() { said.clear() }
    class Out(val chip: String?, val say: String?)

    /** [list] 경로 위 목록, [at] 지금 경로 거리. [busy] 말하는 중이면 지금은 말하지 않고 다음에 다시 본다 */
    fun step(list: List<Hazard>, at: Double, kmh: Double, now: Long, busy: Boolean, off: Set<String> = emptySet()): Out {
        if (kmh < 10) return Out(null, null)
        val look = (kmh / 3.6 * 8).coerceIn(80.0, 250.0)
        var i = list.binarySearch { it.s.compareTo(at + 8) }.let { if (it < 0) -it - 1 else it }
        var chip: String? = null
        while (i < list.size && list[i].s - at <= look) {
            val h = list[i++]; val d = h.s - at; if (h.kind in off) continue
            if (h.kind.startsWith("curve") && kmh < h.safeKmh + 5) continue
            if (chip == null) chip = "${HazardIndex.LABEL[h.kind]} ${Math.round(d / 10) * 10}m"
            val key = "${h.kind}:${h.s.toInt()}"
            if (key in said) continue
            if (h.kind == "bump") { if (kmh < 30) continue; if (now - bumpAt < 40_000) { said += key; continue } }
            if (h.kind.startsWith("curve") && now - curveAt < 45_000 && kmh < h.safeKmh + 25) { said += key; continue }   // 고갯길처럼 굽이가 이어지면 처음과 아주 급한 곳만
            if (busy || d < 35) continue
            said += key; if (h.kind == "bump") bumpAt = now; if (h.kind.startsWith("curve")) curveAt = now
            return Out(chip, HazardIndex.say(h.kind, d))
        }
        return Out(chip, null)
    }

    private var freeKind = ""; private var freeAt = -1_000_000L
    /** 목적지 없이 달릴 때 */
    fun free(h: Hazard?, kmh: Double, now: Long, busy: Boolean, off: Set<String> = emptySet()): Out {
        if (h == null || h.kind in off || kmh < 20) return Out(null, null)
        val chip = "${HazardIndex.LABEL[h.kind]} ${Math.round(h.s / 10) * 10}m"
        if (busy || h.s < 35 || (h.kind == "bump" && kmh < 30) || (freeKind == h.kind && now - freeAt < 40_000)) return Out(chip, null)
        freeKind = h.kind; freeAt = now; return Out(chip, HazardIndex.say(h.kind, h.s))
    }
}
