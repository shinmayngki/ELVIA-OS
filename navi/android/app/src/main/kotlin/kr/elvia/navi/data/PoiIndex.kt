package kr.elvia.navi.data

import android.util.Log
import elvia.navi.guidance.LatLon
import elvia.navi.guidance.Route
import java.io.File
import kotlin.math.cos

/** 오프라인 주유소·충전소·주차장 색인 (kr-poi.tsv: 종류 \t 위도 \t 경도 \t 이름 \t 브랜드) */
class PoiIndex(f: File) {
    data class Poi(val kind: String, val lat: Double, val lon: Double, val name: String, val brand: String)
    val all: List<Poi> = if (!f.exists()) emptyList() else runCatching {
        f.bufferedReader().lineSequence().mapNotNull { l -> val c = l.split('\t'); if (c.size < 4) null else Poi(c[0], c[1].toDouble(), c[2].toDouble(), c[3], c.getOrElse(4) { "" }) }.toList()
    }.getOrElse { Log.w("ELVIA", "poi load: $it"); emptyList() }

    /** 경로 앞쪽 근처(경로에서 400m 안) 우선, 없으면 내 주변. 거리순 최대 n개 */
    fun near(kind: Set<String>, pos: LatLon, route: Route?, progressIdx: Int, n: Int = 6): List<Pair<Poi, Double>> {
        val cand = all.filter { it.kind in kind && Math.abs(it.lat - pos.lat) < 0.3 && Math.abs(it.lon - pos.lon) < 0.35 }
        if (route != null) {
            val ahead = route.coords.subList(progressIdx.coerceIn(0, route.coords.size - 1), route.coords.size).filterIndexed { i, _ -> i % 3 == 0 }
            val onRoute = cand.mapNotNull { p -> val d = ahead.minOfOrNull { dist(it, p) } ?: Double.MAX_VALUE; if (d < 400) p to dist(pos, p) else null }
                .sortedBy { it.second }
            if (onRoute.isNotEmpty()) return onRoute.take(n)
        }
        return cand.map { it to dist(pos, it) }.sortedBy { it.second }.take(n)
    }

    /** 0.2.48 한 곳(목적지) 둘레 [m] 안, 가까운 순 */
    fun around(kind: String, p: LatLon, m: Double, n: Int): List<Pair<Poi, Double>> = all.asSequence().filter { it.kind == kind && Math.abs(it.lat - p.lat) < m / 110_000 && Math.abs(it.lon - p.lon) < m / 85_000 }.map { it to dist(p, it) }.filter { it.second <= m }.sortedBy { it.second }.take(n).toList()

    private fun dist(a: LatLon, p: Poi): Double { val dy = (p.lat - a.lat) * 111_320; val dx = (p.lon - a.lon) * 111_320 * cos(Math.toRadians(a.lat)); return Math.hypot(dx, dy) }
}
