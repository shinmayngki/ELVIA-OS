package elvia.navi.guidance

import java.util.Locale
import kotlin.math.roundToInt

/**
 * 0.2.48 가는 길과 목적지의 날씨 (Open-Meteo 시간별 예보, 키 없음). 지날 시각에 맞춰 본다.
 * 좌표는 0.1도(약 10km)로 뭉뚱그려 보낸다. 정확한 내 위치와 목적지는 보내지 않는다.
 */
object RouteSky {
    class Stop(val s: Double, val key: String, /** 지날 시각(초) */ val at: Long)
    data class Span(val kind: String, val s: Double, val end: Double)
    val LABEL = mapOf("snow" to "눈", "rain" to "많은 비", "fog" to "안개", "wind" to "강풍")

    fun key(p: LatLon) = "%.1f,%.1f".format(Locale.US, p.lat, p.lon)
    /** 지금 자리부터 목적지까지 약 20km마다, 많아도 [max]곳. 마지막은 늘 목적지 */
    fun stops(r: Route, fromM: Double, remainS: Int, now: Long, max: Int = 14): List<Stop> {
        val left = (r.length - fromM).coerceAtLeast(0.0); val n = (left / 20_000).roundToInt().coerceIn(1, max - 1); var i = 0
        return (0..n).map { k -> val s = fromM + left * k / n; while (i < r.coords.size - 1 && r.cum[i] < s) i++
            Stop(s, key(r.coords[if (k == n) r.coords.size - 1 else i]), now + (remainS.toDouble() * k / n).toLong()) }
    }
    /** 이어지는 같은 날씨를 한 구간으로 */
    fun spans(stops: List<Stop>, w: Map<String, RoadWeather>): List<Span> { val out = ArrayList<Span>()
        for ((i, t) in stops.withIndex()) { val k = w[t.key]?.road(t.at) ?: continue
            val a = if (i == 0) t.s else (stops[i - 1].s + t.s) / 2; val b = if (i == stops.size - 1) t.s else (t.s + stops[i + 1].s) / 2
            val p = out.lastOrNull(); if (p != null && p.kind == k && a - p.end < 1) out[out.size - 1] = p.copy(end = b) else out += Span(k, a, b) }
        return out }
    /** 경로 카드 한 줄: "도착 무렵 3° 비 · 가는 길 42km쯤부터 눈" */
    fun line(stops: List<Stop>, w: Map<String, RoadWeather>, from: Double = 0.0): String? { val d = stops.lastOrNull() ?: return null; val at = w[d.key]?.sky(d.at)
        val a = at?.let { "도착 무렵 ${it.temp}° ${it.word}" }; val sp = spans(stops, w).firstOrNull { it.end > from }
        val b = sp?.let { val km = ((it.s - from) / 1000).roundToInt(); if (km < 5) "지금 지나는 곳 ${LABEL[it.kind]}" else "가는 길 ${km}km쯤부터 ${LABEL[it.kind]}" }
        return listOfNotNull(a, b).joinToString(" · ").ifEmpty { null } }
    /** 목적지 날씨를 말할 만할 때만 (비·눈) */
    fun destSay(stops: List<Stop>, w: Map<String, RoadWeather>): String? { val d = stops.lastOrNull() ?: return null
        return when (w[d.key]?.sky(d.at)?.kind) { "rain" -> "목적지에 비가 옵니다."; "snow" -> "목적지에 눈이 옵니다."; else -> null } }
}

/** 앞쪽 날씨 구간을 5km 앞에서 한 번. 같은 날씨는 40분 안에 다시 말하지 않는다 */
class SkyTalk {
    private val saidAt = HashMap<String, Long>()
    fun step(spans: List<RouteSky.Span>, at: Double, now: Long, busy: Boolean): String? {
        if (busy) return null
        val s = spans.firstOrNull { it.s > at + 500 && it.s - at < 5200 } ?: return null; if (now - (saidAt[s.kind] ?: -1_000_000_000L) < 40 * 60_000) return null
        saidAt[s.kind] = now
        return "${((s.s - at) / 1000).roundToInt().coerceAtLeast(1)}킬로미터 앞 " + when (s.kind) { "snow" -> "눈이 오는 구간입니다."; "rain" -> "비가 많이 오는 구간입니다."; "fog" -> "안개 주의 구간입니다."; else -> "강풍 주의 구간입니다." }
    }
}
