package elvia.navi.guidance

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/** 0.2.48 국가교통정보센터(ITS) 공개 API. 인증키가 있을 때만. kind: acc 사고, work 공사, etc 그 밖(행사·기상·재난 등) */
data class RoadEvent(val kind: String, val at: LatLon, val text: String, val s: Double = 0.0)
data class RoadCctv(val name: String, val url: String, val at: LatLon, val s: Double = 0.0)

object ItsData {
    private const val BASE = "https://openapi.its.go.kr:9443"
    private fun box(a: LatLon, b: LatLon) = "&minX=%.4f&maxX=%.4f&minY=%.4f&maxY=%.4f&getType=json".format(java.util.Locale.US, minOf(a.lon, b.lon), maxOf(a.lon, b.lon), minOf(a.lat, b.lat), maxOf(a.lat, b.lat))
    fun events(key: String, a: LatLon, b: LatLon) = "$BASE/eventInfo?apiKey=$key&type=all&eventType=all" + box(a, b)
    /** [type] 도로 종류 ex 고속도로 / its 국도, [https] 암호화된 영상 주소로 받을지 */
    fun cctv(key: String, type: String, https: Boolean, a: LatLon, b: LatLon) = "$BASE/cctvInfo?apiKey=$key&type=$type&cctvType=${if (https) 4 else 1}" + box(a, b)

    /** 응답 안에서 좌표가 있는 항목만 모음 (감싼 이름이 response.data, body.items 등으로 달라도) */
    private fun rows(json: String): List<Map<*, *>> { val o = ArrayList<Map<*, *>>()
        fun walk(v: Any?) { when (v) { is List<*> -> v.forEach { walk(it) }; is Map<*, *> -> if (v.keys.any { "$it".equals("coordx", true) }) o += v else v.values.forEach { walk(it) } } }
        walk(MiniJson(json).value()); return o }
    private fun Map<*, *>.t(k: String) = entries.firstOrNull { "${it.key}".equals(k, true) }?.value?.toString()?.trim().orEmpty()
    private fun Map<*, *>.at(): LatLon? { val x = t("coordX").toDoubleOrNull(); val y = t("coordY").toDoubleOrNull(); return if (x == null || y == null || x !in 124.0..132.0 || y !in 33.0..39.0) null else LatLon(y, x) }
    fun parseEvents(json: String) = rows(json).mapNotNull { r -> val k = r.t("eventType"); r.at()?.let { RoadEvent(if ("사고" in k) "acc" else if ("공사" in k) "work" else "etc", it, r.t("message").ifEmpty { listOf(k, r.t("eventDetailType")).filter { it.isNotEmpty() }.joinToString(" ") }) } }
    fun parseCctv(json: String) = rows(json).mapNotNull { r -> val u = r.t("cctvurl"); r.at()?.takeIf { u.startsWith("http") }?.let { RoadCctv(r.t("cctvname").ifEmpty { "도로 CCTV" }, u, it) } }

    /** 경로에서 [near]m 안의 것만 거리를 붙여 가까운 순으로. [right] 길 왼쪽(반대 차로)은 12m 까지만 */
    fun <T> along(r: Route, l: List<T>, at: (T) -> LatLon, near: Double, right: Boolean, from: Double = 0.0, to: Double = Double.MAX_VALUE): List<Pair<T, Double>> = l.mapNotNull { x -> val p = at(x); val kx = 111_320.0 * cos(Math.toRadians(p.lat)); val ky = 111_320.0; var best = near; var s = -1.0; var side = 0.0
        for (i in 1 until r.coords.size) { if (r.cum[i] < from) continue; if (r.cum[i - 1] > to) break; val a = r.coords[i - 1]; val b = r.coords[i]; if (abs(a.lat - p.lat) * ky > near + 2000 && abs(b.lat - p.lat) * ky > near + 2000) continue
            val dx = (b.lon - a.lon) * kx; val dy = (b.lat - a.lat) * ky; val px = (p.lon - a.lon) * kx; val py = (p.lat - a.lat) * ky; val k = ((px * dx + py * dy) / (dx * dx + dy * dy).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0); val d = hypot(px - dx * k, py - dy * k)
            if (d <= best) { best = d; s = r.cum[i - 1] + (r.cum[i] - r.cum[i - 1]) * k; side = dx * py - dy * px } }
        if (s < 0 || (right && side > 0 && best > 12)) null else x to s }.sortedBy { it.second }
}

/** 앞쪽 사고·공사를 한 번씩. 사고·공사가 아닌 것은 화면으로만 */
class EventTalk {
    private val said = HashSet<String>(); class Out(val chip: String?, val say: String?)
    fun reset() { said.clear() }
    fun step(l: List<RoadEvent>, at: Double, kmh: Double, busy: Boolean): Out {
        val reach = if (kmh >= 65) 3000.0 else 1000.0; val e = l.firstOrNull { it.s > at + 30 && it.s - at <= reach + 60 } ?: return Out(null, null); val d = e.s - at
        val m = if (d < 1000) "${(d / 50).roundToInt().coerceAtLeast(1) * 50}m" else "%.1fkm".format(java.util.Locale.US, d / 1000)
        val chip = "${when (e.kind) { "acc" -> "사고"; "work" -> "공사"; else -> e.text.take(14).ifEmpty { "돌발 상황" } }} $m 앞"; val key = "${e.kind}:${RoadWeather.key(e.at)}"
        if (busy || d < 150 || e.kind == "etc" || key in said) return Out(chip, null)
        said += key; val v = if (d >= 950) "${(d / 1000).roundToInt()}킬로미터" else "${(d / 50).roundToInt() * 50}미터"
        return Out(chip, "$v 앞 " + if (e.kind == "acc") "사고 처리 중인 곳이 있습니다." else "도로 공사 구간이 있습니다.")
    }
}
