package elvia.navi.guidance

import java.util.Locale

/**
 * 0.2.47 주의 구간의 날씨 (Open-Meteo 시간별 자료, 키 없음). 상습 결빙·안개 구간이라도 그럴 날씨가 아니면 알리지 않는다.
 * 실제로 얼었는지를 아는 것은 아니고, 얼 수 있는 조건인지만 본다.
 */
class RoadWeather(private val t: LongArray, private val temp: DoubleArray, private val wet: DoubleArray, private val rh: DoubleArray, private val snowM: DoubleArray, private val vis: DoubleArray, private val code: DoubleArray, private val gust: DoubleArray = DoubleArray(t.size) { Double.NaN }) {
    private fun hour(now: Long) = t.indexOfLast { it <= now }.takeIf { it >= 0 && now - t[it] < 3600 && !temp[it].isNaN() } ?: -1
    /** 이 시각의 자료가 있는가. 없으면(인터넷이 오래 끊김) 모르는 것 */
    fun knows(now: Long) = hour(now) >= 0

    /** 얼 수 있나: 3도 이하이면서 길에 물기가 있을 때. 마른 추위에는 아니다 */
    fun ice(now: Long): Boolean {
        val i = hour(now); if (i < 0 || temp[i] > 3.0) return false
        if (wet.getOrElse(i + 1) { 0.0 } >= 0.1) return true                                   // 곧 비나 눈
        val from = (i - 24).coerceAtLeast(0)
        val last = (from..i).lastOrNull { wet[it] >= 0.1 }                                      // 하루 안에 비나 눈이 왔고, 그 뒤 따뜻한 시간이 짧아 마르지 않음
        if (last != null && (last + 1..i).count { temp[it] > 3 } < 4) return true
        if (snowM[i] >= 0.01 && temp[i] <= 1 && ((i - 12).coerceAtLeast(0)..i).any { temp[it] > 1 }) return true   // 쌓인 눈이 낮에 녹아 다시 얾
        return temp[i] <= 0 && rh[i] >= 95                                                      // 서리·얼어붙는 안개
    }
    /** 안개: 보이는 거리 1km 이하이거나 안개 예보 */
    fun fog(now: Long): Boolean { val i = hour(now); return i >= 0 && (vis[i] <= 1000 || code[i] == 45.0 || code[i] == 48.0) }

    /** 0.2.48 지하차도가 잠길 만큼 많은 비: 한 시간 15mm, 세 시간 30mm, 열두 시간 80mm 이상 */
    fun flood(now: Long): Boolean { val i = hour(now); if (i < 0) return false; fun sum(n: Int) = ((i - n + 1).coerceAtLeast(0)..i).sumOf { wet[it].takeIf { v -> v > 0 } ?: 0.0 }
        return maxOf(wet[i].takeIf { it > 0 } ?: 0.0, wet.getOrElse(i + 1) { 0.0 }) >= 15 || sum(3) >= 30 || sum(12) >= 80 }
    /** 달리기 나쁜 날씨: snow 눈, rain 시간당 5mm 넘는 비, fog 안개, wind 순간 시속 72km(초속 20m) 넘는 바람 */
    fun road(at: Long): String? { val i = hour(at); if (i < 0) return null
        return when { snow(i) -> "snow"; wet.getOrElse(i + 1) { 0.0 } >= 5 -> "rain"; fog(at) -> "fog"; gust[i] >= 72 -> "wind"; else -> null } }
    private fun snow(i: Int) = code[i].toInt().let { it in 71..77 || it == 85 || it == 86 }
    class Sky(val temp: Int, val kind: String, val word: String)
    /** 그 시각의 기온과 하늘 */
    fun sky(at: Long): Sky? { val i = hour(at); if (i < 0) return null; val c = code[i].toInt()
        val (k, w) = when { snow(i) -> "snow" to "눈"; c in 95..99 -> "rain" to "천둥번개와 비"; c in 61..67 || c in 80..82 -> "rain" to "비"; c in 51..57 -> "drizzle" to "이슬비"; c == 45 || c == 48 -> "fog" to "안개"; c == 2 || c == 3 -> "cloud" to "흐림"; else -> "clear" to "맑음" }
        return Sky(Math.round(temp[i]).toInt(), k, w) }

    companion object {
        fun key(p: LatLon) = "%.2f,%.2f".format(Locale.US, p.lat, p.lon)
        /** 자료에 공개된 구간의 좌표만 보낸다. 내 위치는 보내지 않는다 */
        fun url(keys: List<String>) = "https://api.open-meteo.com/v1/forecast?latitude=${keys.joinToString(",") { it.substringBefore(',') }}&longitude=${keys.joinToString(",") { it.substringAfter(',') }}" +
            "&hourly=temperature_2m,precipitation,relative_humidity_2m,snow_depth,visibility,weather_code,wind_gusts_10m&past_hours=24&forecast_hours=14&timeformat=unixtime&timezone=GMT"
        /** 한 곳이면 객체, 여러 곳이면 배열. 물은 순서대로 */
        fun parse(json: String): List<RoadWeather> { val root = MiniJson(json).value()
            return (root as? List<*> ?: listOf(root)).map { o -> val h = (o as Map<*, *>)["hourly"] as Map<*, *>; val t = (h["time"] as List<*>).map { (it as Number).toLong() }.toLongArray()
                fun col(k: String) = (h[k] as? List<*>).let { l -> DoubleArray(t.size) { (l?.getOrNull(it) as? Number)?.toDouble() ?: Double.NaN } }
                RoadWeather(t, col("temperature_2m"), col("precipitation"), col("relative_humidity_2m"), col("snow_depth"), col("visibility"), col("weather_code"), col("wind_gusts_10m")) } }
    }
}

/** 구간별 날씨를 모아 두고, 지금 알릴지 정한다 */
class SpotWeather {
    private val got = HashMap<String, RoadWeather>(); private val at = HashMap<String, Long>()
    enum class Say { YES, /** 날씨를 모름: 화면에만 */ SCREEN, NO }
    @Synchronized fun put(keys: List<String>, w: List<RoadWeather>, now: Long) { if (got.size > 400) { got.clear(); at.clear() }; keys.zip(w).forEach { (k, v) -> got[k] = v; at[k] = now } }
    /** 물어볼 곳: 없거나 40분 지난 것 */
    @Synchronized fun stale(points: List<LatLon>, now: Long, max: Int = 20) = points.map { RoadWeather.key(it) }.distinct().filter { now - (at[it] ?: 0) > 2400 }.take(max)
    @Synchronized fun say(h: Hazard, now: Long): Say {
        if (h.kind !in HazardIndex.LONG) return Say.YES
        val l = h.at.mapNotNull { got[RoadWeather.key(it)] }.filter { it.knows(now) }
        return if (l.any { when (h.kind) { "ice" -> it.ice(now); "flood" -> it.flood(now); else -> it.fog(now) } }) Say.YES else if (l.isEmpty() && h.kind != "flood") Say.SCREEN else Say.NO   // 지하차도는 비가 많이 온 것을 알 때만
    }
}
