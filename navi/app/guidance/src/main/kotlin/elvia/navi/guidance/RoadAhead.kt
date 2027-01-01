package elvia.navi.guidance

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot

/** 0.2.48 고속도로에서 앞으로 나올 곳: ic 나들목, jc 분기점, services 휴게소, shelter 졸음쉼터, toll 요금소 */
data class RoadStop(val kind: String, val name: String, val s: Double, /** 여기서 나가거나 갈아탐 */ val exit: Boolean = false)

/** 나들목·분기점(kr-ic.tsv: 위도·경도·이름, OpenStreetMap motorway_junction)과 휴게소를 경로 위에서 찾는다 */
class RoadStops(lines: Sequence<String>) {
    class Spot(val kind: String, val at: LatLon, val name: String)
    private val grid = HashMap<Long, ArrayList<Spot>>(); var size = 0; private set
    init { for (l in lines) { val c = l.split('\t'); val a = c.getOrNull(0)?.toDoubleOrNull() ?: continue; val b = c.getOrNull(1)?.toDoubleOrNull() ?: continue; val n = c.getOrNull(2)?.trim().orEmpty(); if (n.isEmpty()) continue
        val k = if ("분기점" in n || n.endsWith("JC") || n.endsWith("JCT")) "jc" else "ic"; put(grid, Spot(k, LatLon(a, b), label(n, k))); size++ } }
    private fun put(g: HashMap<Long, ArrayList<Spot>>, s: Spot) { g.getOrPut(row(s.at.lat) * 1_000_000 + row(s.at.lon)) { ArrayList(2) } += s }
    private fun row(v: Double) = Math.floor(v / CELL).toLong()

    /** [rest] 휴게소·쉼터 (종류, 자리, 이름), [tolls] 이미 경로에서 찾은 요금소 거리와 이름 */
    fun along(r: Route, rest: List<Spot>, tolls: List<Pair<Double, String>>): List<RoadStop> {
        val g = HashMap(grid.mapValues { ArrayList(it.value) }); rest.forEach { put(g, it) }
        val best = HashMap<Spot, DoubleArray>()
        for (i in 1 until r.coords.size) { val a = r.coords[i - 1]; val b = r.coords[i]; val m = REST / 80_000
            for (y in row(minOf(a.lat, b.lat) - m)..row(maxOf(a.lat, b.lat) + m)) for (x in row(minOf(a.lon, b.lon) - m)..row(maxOf(a.lon, b.lon) + m)) g[y * 1_000_000 + x]?.forEach { sp ->
                val kx = 111_320.0 * cos(Math.toRadians(sp.at.lat)); val ky = 111_320.0
                val dx = (b.lon - a.lon) * kx; val dy = (b.lat - a.lat) * ky; val px = (sp.at.lon - a.lon) * kx; val py = (sp.at.lat - a.lat) * ky
                val k = ((px * dx + py * dy) / (dx * dx + dy * dy).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0); val d = hypot(px - dx * k, py - dy * k)
                if (d <= (if (sp.kind == "ic" || sp.kind == "jc") IC else REST) && d < (best[sp]?.get(0) ?: Double.MAX_VALUE)) best[sp] = doubleArrayOf(d, r.cum[i - 1] + (r.cum[i] - r.cum[i - 1]) * k, dx * py - dy * px) } }
        val turns = r.instructions.filter { it.sign != 0 && it.sign != 4 && it.sign != 5 }.map { r.cum[it.fromIdx.coerceIn(0, r.coords.size - 1)] }
        val out = ArrayList<RoadStop>()
        for ((sp, v) in best.entries.sortedBy { it.value[1] }) { val road = sp.kind == "ic" || sp.kind == "jc"
            if (!road && v[2] > 0 && v[0] > 25) continue                                    // 길 왼쪽: 반대 방향 휴게소
            val p = out.lastOrNull { it.name == sp.name && it.kind == sp.kind }; if (p != null && v[1] - p.s < 4000) { if (road && turns.any { abs(it - v[1]) < 250 } && !p.exit) out[out.indexOf(p)] = p.copy(exit = true); continue }
            out += RoadStop(sp.kind, sp.name, v[1], road && turns.any { abs(it - v[1]) < 250 }) }
        tolls.forEach { (s, n) -> out += RoadStop("toll", if (n.isBlank()) "요금소" else if (n.endsWith("요금소") || n.endsWith("영업소") || n.endsWith("TG")) n else "$n 요금소", s) }
        return out.sortedBy { it.s }
    }

    companion object {
        private const val CELL = 0.01; private const val IC = 12.0; private const val REST = 250.0
        fun label(n: String, kind: String): String { val t = n.replace(Regex("\\s*\\(.*?\\)$"), "").trim(); return when { t.endsWith("IC") || t.endsWith("JC") || t.endsWith("JCT") || t.endsWith("나들목") || t.endsWith("분기점") || t.endsWith("교차로") || kind == "jc" -> t; else -> "$t 나들목" } }
    }
}

/** 지금 고속도로처럼 달리는 중인가: 시속 75km를 넘긴 지 10분이 안 됐고, 앞 30km 안에 나올 곳이 있을 때만 목록을 보인다 */
class RoadStopView {
    private var fastAt = -1_000_000_000L
    fun step(all: List<RoadStop>, at: Double, kmh: Double, now: Long, n: Int = 4): List<RoadStop> {
        if (kmh >= 75) fastAt = now
        if (now - fastAt > 10 * 60_000) return emptyList()
        return all.filter { it.s > at + 30 && it.s < at + 30_000 }.take(n)
    }
}
