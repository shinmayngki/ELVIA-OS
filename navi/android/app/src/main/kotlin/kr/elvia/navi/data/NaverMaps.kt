package kr.elvia.navi.data

import android.content.Context
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** 네이버 클라우드 Maps 키 (Client ID / Client Secret) — 기기 안에만 암호화 저장, 채팅·코드에 넣지 않음 */
class ApiKeys(ctx: Context) {
    private val prefs = runCatching {
        EncryptedSharedPreferences.create(ctx, "elvia_keys", MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV, EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    }.getOrElse { ctx.getSharedPreferences("elvia_keys_plain", Context.MODE_PRIVATE) }
    // 매 GPS 갱신마다 암호를 풀지 않게 메모리에 한 번만 읽어 둠
    private var idC: String? = null; private var secC: String? = null
    var naverId: String get() = idC ?: (prefs.getString("naver_id", "") ?: "").also { idC = it }; set(v) { idC = v.trim(); prefs.edit().putString("naver_id", v.trim()).apply() }
    var naverSecret: String get() = secC ?: (prefs.getString("naver_secret", "") ?: "").also { secC = it }; set(v) { secC = v.trim(); prefs.edit().putString("naver_secret", v.trim()).apply() }
    val hasNaver get() = naverId.isNotBlank() && naverSecret.isNotBlank()
    /** 장소 이름 검색용 — 네이버 개발자센터 검색 API 키 (선택, Maps 키와 다름) */
    var searchId: String get() = prefs.getString("search_id", "") ?: ""; set(v) { prefs.edit().putString("search_id", v.trim()).apply() }
    var searchSecret: String get() = prefs.getString("search_secret", "") ?: ""; set(v) { prefs.edit().putString("search_secret", v.trim()).apply() }
    /** 국가교통정보센터(its.go.kr) 인증키: 사고·공사, 도로 CCTV (선택) */
    var its: String get() = prefs.getString("its_key", "") ?: ""; set(v) { prefs.edit().putString("its_key", v.trim()).apply(); hasItsC = null }
    private var hasItsC: Boolean? = null; val hasIts get() = hasItsC ?: its.isNotBlank().also { hasItsC = it }
    val hasSearch get() = searchId.isNotBlank() && searchSecret.isNotBlank()
}

data class SearchResult(val name: String, val address: String, val lat: Double, val lon: Double, val distanceM: Double? = null, val guessedName: Boolean = false, val kind: String = "")

/**
 * 네이버 클라우드 Maps 무료 API (대표 계정 월 300만 건 무료):
 *  - Geocoding: 주소 → 위치 (목적지 주소 검색)
 *  - Reverse Geocoding: 위치 → 주소 (현재 위치 표시)
 * 키가 없거나 인터넷이 없으면 null/빈 결과 → 앱은 오프라인 기능으로 계속 동작.
 */
class NaverMaps(private val keys: ApiKeys) {
    private val base = "https://maps.apigw.ntruss.com"
    var lastError: String? = null; private set

    private fun get(path: String): JSONObject? {
        if (!keys.hasNaver) { lastError = "키 없음"; return null }
        return runCatching {
            val c = URL(base + path).openConnection() as HttpURLConnection
            c.connectTimeout = 4000; c.readTimeout = 5000
            c.setRequestProperty("x-ncp-apigw-api-key-id", keys.naverId)
            c.setRequestProperty("x-ncp-apigw-api-key", keys.naverSecret)
            c.setRequestProperty("Accept", "application/json")
            val code = c.responseCode
            val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
            if (code !in 200..299) { lastError = "HTTP $code"; Log.w("ELVIA", "naver $path -> $code ${body.take(200)}"); null } else { lastError = null; JSONObject(body) }
        }.getOrElse { lastError = it.javaClass.simpleName; Log.w("ELVIA", "naver error: $it"); null }
    }

    /** 주소 검색. near 를 주면 가까운 결과부터 */
    fun geocode(query: String, nearLat: Double? = null, nearLon: Double? = null): List<SearchResult> {
        val q = URLEncoder.encode(query, "UTF-8")
        val coord = if (nearLat != null && nearLon != null) "&coordinate=$nearLon,$nearLat" else ""
        val j = get("/map-geocode/v2/geocode?query=$q$coord&count=10") ?: return emptyList()
        val arr = j.optJSONArray("addresses") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val a = arr.getJSONObject(i)
            val road = a.optString("roadAddress"); val jibun = a.optString("jibunAddress")
            val lon = a.optString("x").toDoubleOrNull() ?: return@mapNotNull null; val lat = a.optString("y").toDoubleOrNull() ?: return@mapNotNull null
            SearchResult(road.ifBlank { jibun }, if (road.isNotBlank()) jibun else "", lat, lon, a.optDouble("distance").takeIf { !it.isNaN() })
        }
    }

    /** 위치 → "서울 중구 세종대로 110" 같은 짧은 주소 */
    fun reverse(lat: Double, lon: Double): String? {
        val j = get("/map-reversegeocode/v2/gc?coords=$lon,$lat&orders=roadaddr,addr&output=json") ?: return null
        val res = j.optJSONArray("results") ?: return null
        for (i in 0 until res.length()) {
            val r = res.getJSONObject(i); val reg = r.optJSONObject("region") ?: continue; val land = r.optJSONObject("land")
            fun area(n: Int) = reg.optJSONObject("area$n")?.optString("name").orEmpty()
            val a1 = reg.optJSONObject("area1")?.let { it.optString("alias").ifBlank { it.optString("name") } }.orEmpty()
            val head = listOf(a1, area(2)).filter { it.isNotBlank() }.joinToString(" ")
            return when (r.optString("name")) {
                "roadaddr" -> land?.let { "$head ${it.optString("name")} ${it.optString("number1")}${it.optString("number2").let { n -> if (n.isNotBlank()) "-$n" else "" }}".trim() }
                "addr" -> land?.let { "$head ${area(3)} ${it.optString("number1")}${it.optString("number2").let { n -> if (n.isNotBlank()) "-$n" else "" }}".trim() }
                else -> null
            } ?: continue
        }
        return null
    }
}
