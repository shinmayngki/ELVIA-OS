package kr.elvia.navi.data

import android.util.Log
import elvia.navi.guidance.LatLon
import java.io.File
import kotlin.math.cos

/**
 * 오프라인 장소 이름 색인 (kr-places.tsv: 종류 \t 위도 \t 경도 \t 이름, OSM).
 * 인터넷·키가 없어도 '대전역', '인천국제공항', '충남대학교'를 정확히 찾는다.
 * 전에는 기기 주소 검색(지오코더)만 있어 '대전역'이 엉뚱한 '대전'으로 바뀌어 안내되었음.
 */
class PlaceIndex(f: File) {
    data class Place(val kind: String, val lat: Double, val lon: Double, val name: String, val key: String)
    data class Hit(val result: SearchResult, val score: Int, val exact: Boolean)
    private val all: List<Place> = if (!f.exists()) emptyList() else runCatching {
        f.bufferedReader().lineSequence().mapNotNull { l -> val c = l.split('\t'); if (c.size < 4) null else Place(c[0], c[1].toDouble(), c[2].toDouble(), c[3], norm(c[3])) }.toList()
    }.getOrElse { Log.w("ELVIA", "places load: $it"); emptyList() }
    val size get() = all.size

    fun find(query: String, near: LatLon, n: Int = 8): List<Hit> {
        val q = norm(query); if (q.length < 2 || all.isEmpty()) return emptyList()
        val hits = ArrayList<Hit>()
        for (p in all) {
            val k = p.key
            val base = when {
                k == q -> 100
                k.startsWith(q) -> 70 - (k.length - q.length).coerceAtMost(25)
                q.length >= 3 && k.contains(q) -> 50 - (k.length - q.length).coerceAtMost(20)
                else -> continue
            }
            val d = dist(near, p)
            val score = base + BONUS.getOrDefault(p.kind, 0) - (d / 50_000).toInt().coerceAtMost(12)
            hits += Hit(SearchResult(p.name, LABEL[p.kind] ?: "", p.lat, p.lon, d, kind = LABEL[p.kind] ?: ""), score, base == 100)
        }
        return hits.sortedByDescending { it.score }.take(n)
    }

    /** 0.2.49 이 자리에서 가장 가까운 이름 있는 곳 ([m] 안). 지역 이름은 뺌 */
    fun nearest(p: LatLon, m: Double = 300.0): Pair<String, Double>? = all.asSequence().filter { it.kind != "area" && Math.abs(it.lat - p.lat) < m / 110_000 && Math.abs(it.lon - p.lon) < m / 85_000 }.map { it.name to dist(p, it) }.filter { it.second <= m }.minByOrNull { it.second }

    companion object {
        fun norm(s: String) = s.replace(" ", "").replace("·", "").lowercase()
        private val BONUS = mapOf("rail" to 8, "airport" to 8, "terminal" to 5, "subway" to 4, "univ" to 3, "hospital" to 3, "office" to 3, "area" to 2, "tour" to 2, "mall" to 2, "stadium" to 2)
        val LABEL = mapOf("rail" to "기차역", "subway" to "지하철역", "airport" to "공항", "terminal" to "버스터미널", "ferry" to "여객터미널", "univ" to "대학교",
            "hospital" to "병원", "office" to "관공서", "school" to "학교", "tour" to "관광지", "stadium" to "경기장", "park" to "공원", "mall" to "쇼핑", "area" to "지역")
        private fun dist(a: LatLon, p: Place): Double { val dy = (p.lat - a.lat) * 111_320; val dx = (p.lon - a.lon) * 111_320 * cos(Math.toRadians(a.lat)); return Math.hypot(dx, dy) }
    }
}
