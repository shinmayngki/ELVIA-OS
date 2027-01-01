package kr.elvia.navi.data

import android.content.Context
import android.location.Geocoder
import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * 장소 이름 검색 ("강남역", "스타벅스 강남점", "롯데월드").
 *  1) 네이버 개발자센터 검색 API(지역) — 검색 키(Maps 키와 다름)가 있을 때만. 결과 최대 5개.
 *  2) 기기 Geocoder — 키가 없거나 결과가 없을 때 (무료, 구글 서비스가 있는 기기에서 잘 됨).
 * 결과는 지금 위치에서 가까운 순. 검색어만 보내고 현재 좌표는 보내지 않는다.
 */
class NaverPlaces(private val ctx: Context, private val keys: ApiKeys) {
    var lastError: String? = null; private set

    fun search(query: String, nearLat: Double, nearLon: Double): List<SearchResult> {
        lastError = null
        val out = ArrayList<SearchResult>()
        if (keys.hasSearch) out += local(query, nearLat, nearLon)
        if (out.isEmpty()) out += device(query, nearLat, nearLon)
        return out.distinctBy { "%.4f,%.4f".format(Locale.US, it.lat, it.lon) }.sortedBy { it.distanceM ?: Double.MAX_VALUE }
    }

    /** 키가 작동하는지만 봄. 문제없으면 null */
    fun probe(): String? { lastError = null; local("서울역", 37.5547, 126.9707); return lastError }

    private fun local(query: String, lat: Double, lon: Double): List<SearchResult> = runCatching {
        val c = URL("https://openapi.naver.com/v1/search/local.json?query=${URLEncoder.encode(query, "UTF-8")}&display=5&sort=random")
            .openConnection() as HttpURLConnection
        c.connectTimeout = 4000; c.readTimeout = 5000
        c.setRequestProperty("X-Naver-Client-Id", keys.searchId); c.setRequestProperty("X-Naver-Client-Secret", keys.searchSecret)
        val code = c.responseCode
        if (code !in 200..299) { lastError = "검색 HTTP $code"; Log.w("ELVIA", "local search -> $code"); return emptyList() }
        parseLocal(c.inputStream.bufferedReader().readText(), lat, lon)
    }.getOrElse { lastError = it.javaClass.simpleName; emptyList() }

    @Suppress("DEPRECATION")
    private fun device(query: String, lat: Double, lon: Double): List<SearchResult> = runCatching {
        if (!Geocoder.isPresent()) return emptyList()
        Geocoder(ctx, Locale.KOREA).getFromLocationName(query, 5).orEmpty().filter { it.hasLatitude() && it.hasLongitude() }.map { a ->
            val real = a.featureName?.takeIf { !it.matches(Regex("[0-9-]+")) }
            val line = a.getAddressLine(0)?.removePrefix("대한민국")?.trim().orEmpty()
            // 이름이 없으면 검색어를 이름으로 붙이지만, 진짜 이름이 아니므로 음성 '바로 안내'에서는 믿지 않음
            SearchResult(real ?: query, line, a.latitude, a.longitude, meters(lat, lon, a.latitude, a.longitude), guessedName = real == null)
        }
    }.getOrElse { emptyList() }

    companion object {
        /** 네이버 지역 검색 응답 → 결과 (mapx·mapy 는 2023년 이후 WGS84 × 10^7). 대한민국 밖 좌표는 버린다. */
        fun parseLocal(body: String, lat: Double, lon: Double): List<SearchResult> {
            val items = JSONObject(body).optJSONArray("items") ?: return emptyList()
            return (0 until items.length()).mapNotNull { i ->
                val it = items.getJSONObject(i)
                val x = scaled(it.optString("mapx"), true) ?: return@mapNotNull null
                val y = scaled(it.optString("mapy"), false) ?: return@mapNotNull null
                val road = it.optString("roadAddress"); val jibun = it.optString("address")
                SearchResult(plain(it.optString("title")), road.ifBlank { jibun }, y, x, meters(lat, lon, y, x), kind = plain(it.optString("category")).substringAfterLast('>').trim())
            }
        }

        fun scaled(v: String, lon: Boolean): Double? {
            var d = v.trim().toDoubleOrNull() ?: return null
            if (kotlin.math.abs(d) > 1000) d /= 1e7
            return d.takeIf { if (lon) it > 120 && it < 135 else it > 30 && it < 45 }
        }

        fun plain(html: String) = html.replace(Regex("<[^>]*>"), "").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&#39;", "'").trim()

        /** "판교역로 235", "역삼동 737" 같은 주소 모양이면 true → 주소 검색(Geocoding)을 먼저 */
        fun addressLike(q: String): Boolean {
            val s = q.replace(" ", "")
            return Regex(".*(?:로|길)\\d+(?:번길)?\\d*(?:-\\d+)?.*").matches(s) || Regex(".*(?:동|리|가)\\d+(?:-\\d+)?(?:번지)?$").matches(s) ||
                Regex(".*(?:특별시|광역시|특별자치시|도|시|군|구).*(?:로|길|동|읍|면|리)$").matches(s)
        }

        fun meters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6371000.0; val p = Math.toRadians((lat1 + lat2) / 2)
            val dx = Math.toRadians(lon2 - lon1) * cos(p) * r; val dy = Math.toRadians(lat2 - lat1) * r
            return sqrt(dx * dx + dy * dy)
        }
    }
}
