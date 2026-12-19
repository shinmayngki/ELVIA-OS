package kr.elvia.navi.data

import android.util.Log
import elvia.navi.guidance.LatLon
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * 주의 안내 데이터 (공공 데이터, 없어도 앱은 동작):
 *  kr-rest.tsv  휴게소·졸음쉼터 (OSM)       종류(services/shelter) \t 위도 \t 경도 \t 이름
 *  kr-zones.tsv 보호구역 시설 (공공데이터포털) 종류(child/senior/disabled) \t 위도 \t 경도 \t 이름
 */
class SafetyIndex(dir: File) {
    data class Spot(val kind: String, val lat: Double, val lon: Double, val name: String) { val id get() = "$kind:$lat:$lon" }

    private fun load(f: File): List<Spot> = if (!f.exists()) emptyList() else runCatching {
        f.bufferedReader().lineSequence().mapNotNull { l -> val c = l.split('\t'); if (c.size < 3) null else Spot(c[0], c[1].toDouble(), c[2].toDouble(), c.getOrElse(3) { "" }) }.toList()
    }.getOrElse { Log.w("ELVIA", "safety load ${f.name}: $it"); emptyList() }

    val rest = load(File(dir, "kr-rest.tsv"))
    val zones = load(File(dir, "kr-zones.tsv"))
    // 0.02° 격자 (약 2km) 로 묶어 주행 중 빠르게 찾기
    private fun cell(lat: Double, lon: Double) = Math.floor(lat / 0.02).toLong() * 100_000 + Math.floor(lon / 0.02).toLong()
    private fun grid(l: List<Spot>) = l.groupBy { cell(it.lat, it.lon) }
    private val restGrid = grid(rest); private val zoneGrid = grid(zones)
    init { Log.i("ELVIA", "safety data: rest=${rest.size} zones=${zones.size}") }

    private fun around(g: Map<Long, List<Spot>>, p: LatLon, r: Int): List<Spot> {
        val out = ArrayList<Spot>(); val cy = Math.floor(p.lat / 0.02).toLong(); val cx = Math.floor(p.lon / 0.02).toLong()
        for (dy in -r..r) for (dx in -r..r) g[(cy + dy) * 100_000 + (cx + dx)]?.let { out += it }
        return out
    }

    /** 지금 들어와 있는 보호구역(시설 반경 m 안) 중 가장 가까운 것 */
    fun zoneAt(p: LatLon, radius: Double = 300.0, kinds: Set<String>): Pair<Spot, Double>? =
        around(zoneGrid, p, 1).filter { it.kind in kinds }.map { it to dist(p, it) }.filter { it.second <= radius }.minByOrNull { it.second }

    /** 진행 방향 앞쪽(±20°, 옆으로 300m 안) maxM 안의 휴게소·쉼터 중 가장 가까운 것 */
    fun restAhead(p: LatLon, heading: Double, maxM: Double = 2200.0, kinds: Set<String>): Pair<Spot, Double>? {
        if (heading.isNaN()) return null
        return around(restGrid, p, 2).filter { it.kind in kinds }.mapNotNull { s ->
            val d = dist(p, s); if (d > maxM || d < 150) return@mapNotNull null
            val b = bearing(p, s); val diff = abs(((b - heading + 540) % 360) - 180)
            if (diff > 20 || abs(d * sin(Math.toRadians(diff))) > 120) null else s to d   // 옆 도로(평행한 국도) 쉼터는 빼고
        }.minByOrNull { it.second }
    }

    /** 주변 휴게소·쉼터 (빠른 메뉴·음성용), 거리순 */
    fun restNear(p: LatLon, n: Int = 6): List<Pair<Spot, Double>> = around(restGrid, p, 8).map { it to dist(p, it) }.sortedBy { it.second }.take(n)

    companion object {
        fun dist(a: LatLon, s: Spot): Double { val dy = (s.lat - a.lat) * 111_320; val dx = (s.lon - a.lon) * 111_320 * cos(Math.toRadians(a.lat)); return Math.hypot(dx, dy) }
        fun bearing(a: LatLon, s: Spot): Double = (Math.toDegrees(atan2((s.lon - a.lon) * cos(Math.toRadians(a.lat)), s.lat - a.lat)) + 360) % 360
        fun zoneLabel(kind: String) = when (kind) { "child" -> "어린이 보호구역"; "senior" -> "노인 보호구역"; "disabled" -> "장애인 보호구역"; else -> "보호구역" }
    }
}
