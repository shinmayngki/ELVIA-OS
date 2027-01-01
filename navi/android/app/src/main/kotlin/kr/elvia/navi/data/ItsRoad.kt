package kr.elvia.navi.data

import android.util.Log
import elvia.navi.guidance.ItsData
import elvia.navi.guidance.LatLon
import elvia.navi.guidance.RoadCctv
import elvia.navi.guidance.RoadEvent
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** 국가교통정보센터 공개 API: 사고·공사와 도로 CCTV (무료 인증키). 키는 기록에 남기지 않는다 */
class ItsRoad(private val keys: ApiKeys) {
    @Volatile var lastError: String? = null; private set
    private fun get(url: String): String? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection; c.connectTimeout = 6000; c.readTimeout = 9000
        try { val code = c.responseCode; if (code !in 200..299) { lastError = "HTTP $code"; return null }
            val b = c.inputStream.bufferedReader().readText(); if (!b.trimStart().startsWith("{") && !b.trimStart().startsWith("[")) { lastError = "키를 확인해 주세요"; return null }   // 키가 틀리면 XML 이나 글로 답함
            lastError = null; b } finally { c.disconnect() } }.getOrElse { lastError = it.javaClass.simpleName; Log.w("ELVIA", "its: $lastError"); null }
    private val key get() = URLEncoder.encode(keys.its, "UTF-8")
    fun events(a: LatLon, b: LatLon): List<RoadEvent>? = if (!keys.hasIts) null else get(ItsData.events(key, a, b))?.let { j -> runCatching { ItsData.parseEvents(j) }.onFailure { lastError = "응답을 읽지 못함" }.getOrNull() }
    /** 고속도로와 국도. 암호화된 주소를 먼저, 없으면 예전 주소 */
    fun cctv(a: LatLon, b: LatLon): List<RoadCctv>? { if (!keys.hasIts) return null; var any = false
        for (https in listOf(true, false)) { val l = listOf("ex", "its").flatMap { t -> get(ItsData.cctv(key, t, https, a, b))?.let { j -> any = true; runCatching { ItsData.parseCctv(j) }.getOrDefault(emptyList()) } ?: emptyList() }; if (l.isNotEmpty()) return l; if (!any) return null }
        return emptyList() }
}
