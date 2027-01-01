package elvia.navi.guidance

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** 0.2.45 앞쪽 주의 구간. s: 경로를 따라 잰 거리(m). kind: bump 방지턱, rail 건널목, curveL/curveR 급커브 … safeKmh: 급커브를 편하게 도는 속도 */
data class Hazard(val kind: String, val s: Double, val safeKmh: Double = 0.0,
                  /** 0.2.47 구간이 끝나는 곳(결빙). 한 지점이면 s 와 같음 */ val end: Double = s, /** 구간 번호 */ val id: String = "", /** 날씨를 볼 자리 */ val at: List<LatLon> = emptyList())

/**
 * 과속방지턱·철길 건널목(kr-warn.tsv: 종류 · 위도 · 경도, OpenStreetMap)을 경로 위에서 찾고, 급커브는 경로 모양에서 계산한다.
 * 0.2.47 결빙 구간은 도로를 따라 찍은 점들(구간 번호가 같음), 사고 다발은 가운데 점 하나 (kr-hazard.tsv, safety/build_hazards.py).
 * 데이터에 있는 것만 알린다. 없는 곳이 안전하다는 뜻은 아니다.
 */
class HazardIndex(lines: Sequence<String>) {
    class Spot(val kind: String, val at: LatLon, val id: String)
    private val grid = HashMap<Long, ArrayList<Spot>>(); var size = 0; private set
    init { for (l in lines) { val c = l.split('\t'); val a = c.getOrNull(1)?.toDoubleOrNull() ?: continue; val b = c.getOrNull(2)?.toDoubleOrNull() ?: continue
        if (c[0] in LABEL) { grid.getOrPut(cell(a, b)) { ArrayList(2) } += Spot(c[0], LatLon(a, b), c.getOrNull(3) ?: ""); size++ } } }
    private fun row(v: Double) = Math.floor(v / CELL).toLong()
    private fun cell(lat: Double, lon: Double) = row(lat) * 1_000_000 + row(lon)

    /** 경로 위의 주의 구간 전부, 가까운 순 */
    fun along(r: Route): List<Hazard> {
        val best = HashMap<Spot, Pair<Double, Double>>()   // 표시 → (옆으로 떨어진 거리, 경로 거리)
        val turns = r.instructions.filter { it.sign != 0 && it.sign != 4 }.map { r.cum[it.fromIdx.coerceIn(0, r.coords.size - 1)] }
        for (i in 1 until r.coords.size) {
            val a = r.coords[i - 1]; val b = r.coords[i]; val m = REACH / 80_000
            for (y in row(minOf(a.lat, b.lat) - m)..row(maxOf(a.lat, b.lat) + m)) for (x in row(minOf(a.lon, b.lon) - m)..row(maxOf(a.lon, b.lon) + m)) grid[y * 1_000_000 + x]?.forEach { sp ->
                val kx = KY * cos(Math.toRadians(sp.at.lat)); val ax = (a.lon - sp.at.lon) * kx; val ay = (a.lat - sp.at.lat) * KY; val dx = (b.lon - a.lon) * kx; val dy = (b.lat - a.lat) * KY
                val lim = reach(sp.kind); val k = (-(ax * dx + ay * dy) / (dx * dx + dy * dy).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0); val d = hypot(ax + dx * k, ay + dy * k)
                if (d <= lim && d < (best[sp]?.first ?: Double.MAX_VALUE)) best[sp] = d to r.cum[i - 1] + (r.cum[i] - r.cum[i - 1]) * k
            }
        }
        // 도로 선과 딱 맞으면 내 길. 조금 떨어져 있으면(네이버 경로 선은 차로 쪽으로 밀려 있음) 교차로 근처 옆길의 것일 수 있어 회전 지점에서 먼 것만
        val spots = best.filter { (sp, v) -> sp.kind !in AREA && sp.id.isEmpty() }.filter { (sp, v) -> sp.kind in TOLL || v.first <= NEAR || turns.none { abs(it - v.second) < 30 } }.map { (sp, v) -> Hazard(sp.kind, v.second) }
        // 안내가 "지하차도 옆길"인 곳은 지하차도로 내려가지 않는다
        val side = r.instructions.filter { it.level == "u_side" }.map { r.cum[it.fromIdx.coerceIn(0, r.coords.size - 1)] }
        return (spots + curves(r) + areas(r, best) + sections(best).filter { h -> h.kind != "flood" || side.none { h.s - it in -100.0..500.0 } }).sortedBy { it.s }
    }

    /** 사고 다발(보행자·자전거): 시속 80km 이상인 도로는 사람이 다니지 않는 길이므로 뺀다. 300m 안에 이어지면 하나로 */
    private fun areas(r: Route, best: Map<Spot, Pair<Double, Double>>): List<Hazard> { val out = ArrayList<Hazard>()
        for (v in best.filter { it.key.kind in AREA }.values.sortedBy { it.second }) { val i = r.cum.binarySearch(v.second).let { if (it < 0) -it - 2 else it }.coerceIn(0, r.coords.size - 1)
            if ((r.speedLimitAt(i) ?: 0) >= 80) continue
            val p = out.lastOrNull(); if (p != null && v.second - p.end < 300) out[out.size - 1] = p.copy(end = v.second) else out += Hazard("acc", v.second) }
        return out }
    /** 구간: 그 구간의 점을 둘 이상 지나야 내 길로 본다 (가로질러 가는 길은 하나만 닿는다). 600m 안에 이어지면 하나로 */
    private fun sections(best: Map<Spot, Pair<Double, Double>>): List<Hazard> { val out = ArrayList<Hazard>()
        val l = best.entries.filter { it.key.id.isNotEmpty() }.groupBy { it.key.kind to it.key.id }.mapNotNull { (k, v) -> val a = v.minOf { it.value.second }; val b = v.maxOf { it.value.second }; if (v.size < 2 || b - a < 25) null else v.sortedBy { it.value.second }.let { o -> Hazard(k.first, a, 0.0, b, k.second, listOf(wx(o[0].key), wx(o[o.size / 2].key))) } }.sortedBy { it.s }
        for (h in l) { val p = out.lastOrNull(); if (p != null && p.kind == h.kind && h.s - p.end < 600) out[out.size - 1] = p.copy(end = maxOf(p.end, h.end), at = (p.at + h.at).take(6)) else out += h }
        return out }
    /** 목적지 없이 달릴 때 날씨를 미리 물어볼 곳: 5km 안 구간마다 점 하나 */
    fun near(p: LatLon, off: Set<String> = emptySet()): List<LatLon> { val m = HashMap<String, LatLon>()
        for (y in row(p.lat) - 5..row(p.lat) + 5) for (x in row(p.lon) - 6..row(p.lon) + 6) grid[y * 1_000_000 + x]?.forEach { if (it.id.isNotEmpty() && it.kind !in off) { val w = wx(it); m.putIfAbsent(RoadWeather.key(w), w) } }
        return m.values.sortedBy { Route.dist(it, p) } }
    /** 날씨를 물을 자리. 비는 넓게 내리므로 지하차도는 0.1도로 묶는다 */
    private fun wx(s: Spot) = if (s.kind == "flood") LatLon(Math.round(s.at.lat * 10) / 10.0, Math.round(s.at.lon * 10) / 10.0) else s.at
    private fun reach(kind: String) = when { kind in TOLL -> 22.0; kind in AREA -> REACH; kind == "flood" -> 9.0; kind in LONG -> 14.0; else -> NEAR2 }

    private fun near3(p: LatLon): List<Spot> { val o = ArrayList<Spot>(); for (y in row(p.lat) - 1..row(p.lat) + 1) for (x in row(p.lon) - 1..row(p.lon) + 1) grid[y * 1_000_000 + x]?.let { o += it }; return o }
    /** 목적지 없이 달릴 때: 진행 방향 바로 앞 maxM 안에서 가장 가까운 것 (굽은 길 너머는 알 수 없음) */
    fun ahead(p: LatLon, heading: Double, maxM: Double): Hazard? {
        if (heading.isNaN()) return null
        val h = Math.toRadians(heading); val kx = KY * cos(Math.toRadians(p.lat)); var out: Hazard? = null
        for (y in row(p.lat) - 1..row(p.lat) + 1) for (x in row(p.lon) - 1..row(p.lon) + 1) grid[y * 1_000_000 + x]?.forEach { sp ->
            if (sp.kind in TOLL) return@forEach
            val dx = (sp.at.lon - p.lon) * kx; val dy = (sp.at.lat - p.lat) * KY
            val fwd = dx * sin(h) + dy * cos(h); val side = abs(dx * cos(h) - dy * sin(h))
            // 지하차도 위를 가로지르는 길은 점 하나만 닿는다. 앞으로 이어지는 점이 더 있을 때만
            if (sp.kind == "flood" && side < 9 && near3(p).none { o -> o.id == sp.id && o !== sp && run { val ox = (o.at.lon - p.lon) * kx; val oy = (o.at.lat - p.lat) * KY; ox * sin(h) + oy * cos(h) > fwd + 12 && abs(ox * cos(h) - oy * sin(h)) < 9 } }) return@forEach
            if (fwd in 15.0..maxM && side < (if (sp.kind in AREA) 25.0 else 9.0) && fwd < (out?.s ?: Double.MAX_VALUE)) out = Hazard(sp.kind, fwd, id = sp.id, at = listOf(wx(sp)))
        }
        return out
    }

    companion object {
        private const val CELL = 0.01; private const val KY = 111_320.0; private const val NEAR = 4.0; private const val NEAR2 = 9.0
        private const val REACH = 35.0
        /** 넓은 자리(가운데 점만 있음) · 길게 이어지는 구간(점이 여러 개) */
        val AREA = setOf("acc"); val LONG = setOf("ice", "fog", "flood")
        /** 요금소·하이패스 전용 요금소 (kr-toll.tsv). 주의 구간이 아니라 [TollTalk] 이 안내 */
        val TOLL = setOf("toll", "hpgate")
        val LABEL = mapOf("toll" to "요금소", "hpgate" to "하이패스 전용 요금소", "bump" to "과속방지턱", "rail" to "철길 건널목", "curveL" to "왼쪽 급커브", "curveR" to "오른쪽 급커브",
            "acc" to "사고 다발 구간", "flood" to "지하차도 침수 주의", "ice" to "결빙 주의 구간", "fog" to "안개 주의 구간", "rock" to "낙석 주의 구간", "steep" to "급경사 구간", "animal" to "야생동물 주의 구간")
        /** 음성 문장 (거리는 50m 단위) */
        fun say(kind: String, m: Double): String { val d = (Math.round(m / 50) * 50).coerceIn(50, 300); val n = LABEL[kind] ?: "주의 구간"
            return "${d}미터 앞 " + when (kind) { "bump", "rail" -> "${n}이 있습니다."; "curveL", "curveR" -> "${n}에 주의하세요."; "flood" -> "지하차도 침수에 주의하세요."; else -> "${n}입니다." } }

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
    private var said = HashSet<String>(); private var bumpAt = -1_000_000L; private var curveAt = -1_000_000L; private var accAt = -1_000_000L
    fun reset() { said.clear() }
    class Out(val chip: String?, val say: String?)

    /** [list] 경로 위 목록, [at] 지금 경로 거리. [busy] 말하는 중이면 지금은 말하지 않고 다음에 다시 본다 */
    fun step(list: List<Hazard>, at: Double, kmh: Double, now: Long, busy: Boolean, off: Set<String> = emptySet(), quiet: (Hazard) -> Boolean = { false }): Out {
        if (kmh < 10) return Out(null, null)
        val look = (kmh / 3.6 * 8).coerceIn(80.0, 250.0)
        var i = list.binarySearch { it.s.compareTo(at + 8) }.let { if (it < 0) -it - 1 else it }
        var chip: String? = null
        while (i < list.size && list[i].s - at <= look) {
            val h = list[i++]; val d = h.s - at; if (h.kind in off) continue
            if (h.kind.startsWith("curve") && kmh < h.safeKmh + 5) continue
            if (h.kind == "acc" && kmh > 90) continue
            if (chip == null) chip = "${HazardIndex.LABEL[h.kind]} ${Math.round(d / 10) * 10}m"
            val key = "${h.kind}:${h.s.toInt()}"
            if (key in said) continue
            if (h.kind == "bump") { if (kmh < 30) continue; if (now - bumpAt < 40_000) { said += key; continue } }
            if (h.kind.startsWith("curve") && now - curveAt < 45_000 && kmh < h.safeKmh + 25) { said += key; continue }   // 고갯길처럼 굽이가 이어지면 처음과 아주 급한 곳만
            if (h.kind == "acc" && now - accAt < 180_000) { said += key; continue }   // 시내에서 잇따르면 화면으로만
            if (busy || d < 35 || quiet(h)) continue
            said += key; if (h.kind == "bump") bumpAt = now; if (h.kind.startsWith("curve")) curveAt = now; if (h.kind == "acc") accAt = now
            return Out(chip, HazardIndex.say(h.kind, d))
        }
        // 앞에 다른 것이 없고 긴 구간 안이면 남은 길이
        if (chip == null) list.firstOrNull { it.kind in HazardIndex.LONG && it.kind !in off && at >= it.s - 8 && it.end - at > 100 }?.let { val m = it.end - at
            chip = "${HazardIndex.LABEL[it.kind]} · ${if (m < 1000) "${Math.round(m / 50) * 50}m" else "%.1fkm".format(m / 1000)} 남음" }
        return Out(chip, null)
    }

    private val freeIds = HashMap<String, Long>()
    private var freeKind = ""; private var freeAt = -1_000_000L
    /** 목적지 없이 달릴 때 */
    fun free(h: Hazard?, kmh: Double, now: Long, busy: Boolean, off: Set<String> = emptySet(), quiet: (Hazard) -> Boolean = { false }): Out {
        if (h == null || h.kind in off || kmh < 20) return Out(null, null)
        val chip = "${HazardIndex.LABEL[h.kind]} ${Math.round(h.s / 10) * 10}m"
        val id = h.id.removeSuffix("b")   // 반대편 차로에 따로 그려진 같은 구간
        if (id.isNotEmpty() && now - (freeIds[id] ?: -1_000_000L) < 600_000) { freeIds[id] = now; return Out(chip, null) }   // 같은 구간을 달리는 동안은 한 번만
        if (busy || h.s < 35 || quiet(h) || (h.kind == "acc" && (kmh > 90 || now - accAt < 180_000)) || (h.kind == "bump" && kmh < 30) || (freeKind == h.kind && now - freeAt < 40_000)) return Out(chip, null)
        if (id.isNotEmpty()) freeIds[id] = now; freeKind = h.kind; freeAt = now; if (h.kind == "acc") accAt = now; return Out(chip, HazardIndex.say(h.kind, h.s))
    }
}
