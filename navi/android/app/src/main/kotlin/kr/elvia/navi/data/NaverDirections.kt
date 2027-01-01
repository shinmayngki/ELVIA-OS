package kr.elvia.navi.data

import android.util.Log
import elvia.navi.guidance.Instruction
import elvia.navi.guidance.LatLon
import elvia.navi.guidance.Route
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** 실시간 교통 구간: 경로 좌표 [from, to] 의 막힘 정도 (0 정보없음, 1 원활, 2 서행, 3 정체) */
data class Traffic(val from: Int, val to: Int, val level: Int)
data class OnlineRoute(val route: Route, val traffic: List<Traffic>, val durationS: Int, val tollFare: Int, val option: String, val fuel: Int = 0)

/**
 * 네이버 클라우드 Maps Directions 5 (실시간 교통 길찾기, 대표 계정 월 6만 건 무료 — 콘솔에서 한도 55,000 설정됨).
 * 아껴 쓰기: 안내 시작·재탐색·다른 경로에서만 호출. 실패하면 null → 기기 안 경로 계산으로.
 */
class NaverDirections(private val keys: ApiKeys, /** 통행료 차종 1~6, 0 이면 보내지 않음(네이버 기본 = 1종) */ private val carType: () -> Int = { 0 }) {
    var lastError: String? = null; private set
    var calls = 0; private set

    /** option: traoptimal(추천) / trafast(빠른) / tracomfort(편한) / traavoidtoll(무료도로) */
    fun route(from: LatLon, to: LatLon, option: String = "traoptimal", via: LatLon? = null): OnlineRoute? =
        routes(from, to, listOf(option), via).firstOrNull()

    /** 여러 경로. 네이버는 한 번에 3개까지만 받으므로 나눠서 부른다 (0.2.48: 전에는 5개를 한꺼번에 보냈음). 같은 길은 하나만 */
    fun routes(from: LatLon, to: LatLon, options: List<String>, via: LatLon? = null): List<OnlineRoute> {
        val all = ArrayList<OnlineRoute>()
        for (part in options.chunked(MAX_OPTIONS)) { for (p in ask(from, to, part, via)) if (all.none { same(it, p) }) all += p; if (all.isEmpty() && lastError != null) break }
        if (all.isNotEmpty()) lastError = null
        return all
    }
    private fun same(a: OnlineRoute, b: OnlineRoute) = Math.abs(a.route.length - b.route.length) < 30 && a.durationS == b.durationS
    private fun ask(from: LatLon, to: LatLon, options: List<String>, via: LatLon?): List<OnlineRoute> {
        if (!keys.hasNaver) { lastError = "키 없음"; return emptyList() }
        val j = runCatching {
            val w = via?.let { "&waypoints=${it.lon},${it.lat}" } ?: ""
            val car = carType().takeIf { it in 1..6 }?.let { "&cartype=$it" } ?: ""
            val c = URL("https://maps.apigw.ntruss.com/map-direction/v1/driving?start=${from.lon},${from.lat}&goal=${to.lon},${to.lat}$w$car&option=${options.joinToString(":")}")
                .openConnection() as HttpURLConnection
            c.connectTimeout = 4000; c.readTimeout = 6000
            c.setRequestProperty("x-ncp-apigw-api-key-id", keys.naverId); c.setRequestProperty("x-ncp-apigw-api-key", keys.naverSecret)
            calls++
            val code = c.responseCode; val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
            if (code !in 200..299) { lastError = "HTTP $code"; Log.w("ELVIA", "directions -> $code ${body.take(160)}"); return emptyList() }
            JSONObject(body)
        }.getOrElse { lastError = it.javaClass.simpleName; return emptyList() }
        if (j.optInt("code", -1) != 0) { lastError = "code ${j.optInt("code")} ${j.optString("message")}"; return emptyList() }
        lastError = null
        val out = ArrayList<OnlineRoute>()
        for (o in options) {
            val r = j.optJSONObject("route")?.optJSONArray(o)?.optJSONObject(0) ?: continue
            val p = runCatching { parse(r, o) }.getOrNull() ?: continue
            if (out.none { same(it, p) }) out += p
        }
        if (out.isEmpty()) lastError = "경로 없음"
        return out
    }

    fun parse(r: JSONObject, option: String): OnlineRoute {
        val path = r.getJSONArray("path")
        val coords = (0 until path.length()).map { val p = path.getJSONArray(it); LatLon(p.getDouble(1), p.getDouble(0)) }
        val last = coords.size - 1
        val sections = r.optJSONArray("section")
        val streets = ArrayList<Triple<Int, Int, String>>(); val traffic = ArrayList<Traffic>()
        if (sections != null) for (i in 0 until sections.length()) {
            val s = sections.getJSONObject(i); val a = s.optInt("pointIndex"); val b = (a + s.optInt("pointCount")).coerceAtMost(last)
            streets += Triple(a, b, s.optString("name")); traffic += Traffic(a, b, s.optInt("congestion"))
        }
        val guides = r.optJSONArray("guide")
        val ins = ArrayList<Instruction>()
        val firstName = streets.firstOrNull { it.first == 0 }?.third ?: ""
        var prevIdx = 0; var prevSign = 0; var prevStreet = firstName; var prevText = "출발"; var prevClock: Int? = null; var prevLevel: String? = null
        val gl = guides?.length() ?: 0
        for (i in 0 until gl) {
            val g = guides!!.getJSONObject(i)
            val idx = g.optInt("pointIndex").coerceIn(0, last)
            val text = g.optString("instructions"); val type = g.optInt("type")
            val distToHere = g.optInt("distance"); val durToHere = g.optInt("duration") / 1000
            // 앞 구간(이전 안내 지점 → 이번 지점)을 이전 안내로 닫음
            ins += Instruction(prevSign, prevText, prevStreet, distToHere, durToHere, prevIdx, idx, clock = prevClock, level = prevLevel)
            prevIdx = idx; prevSign = signOf(type, text); prevStreet = streetOf(text); prevText = text; prevClock = if (prevSign == 6) clockOf(type, text) else null; prevLevel = levelOf(type, text)
        }
        // 마지막 구간 + 도착
        if (prevSign != 4) ins += Instruction(prevSign, prevText, prevStreet, 0, 0, prevIdx, last, clock = prevClock, level = prevLevel)
        if (ins.lastOrNull()?.sign != 4) ins += Instruction(4, "도착", "", 0, 0, last, last)
        val summary = r.optJSONObject("summary")
        return OnlineRoute(Route(coords, ins, emptyList(), streets), traffic, (summary?.optLong("duration") ?: 0L).div(1000).toInt(),
            summary?.optInt("tollFare") ?: 0, option, summary?.optInt("fuelPrice") ?: 0)
    }

    companion object {
        const val MAX_OPTIONS = 3
        /** 네이버 안내 종류 → 길안내 엔진 회전 부호 (+ 오른쪽 / - 왼쪽), 모르면 문구로 판단 */
        fun signOf(type: Int, text: String): Int = when (type) {
            1 -> 0; 2, 8 -> -2; 3 -> 2; 4 -> -1; 5 -> 1; 6 -> -98
            in 21..34, in 91..104 -> 6; 41 -> -1; 42 -> 1; 87 -> 5; 88 -> 4
            else -> when {
                "회전교차로" in text || "로터리" in text -> 6
                "유턴" in text -> -98
                "좌회전" in text -> -2; "우회전" in text -> 2
                "왼쪽" in text -> if (type in 50..82) -7 else -1
                "오른쪽" in text -> if (type in 50..82) 7 else 1
                "도착" in text || "목적지" in text -> 4
                else -> 0
            }
        }

        /** 지하차도·고가도로로 들어가는지, 옆길로 가는지. 문구가 먼저, 문구에 없으면 안내 종류 번호로 */
        fun levelOf(type: Int, text: String): String? {
            val under = "지하차도" in text || "지하 차도" in text || "지하도로" in text; val over = "고가" in text
            if (under != over) return (if (under) "u_" else "o_") + (if ("옆" in text) "side" else "in")
            return when (type) { 55, 62, 71 -> "o_in"; 56, 64, 73 -> "u_in"; 63, 72 -> "o_side"; 65, 74 -> "u_side"; else -> null }
        }

        /**
         * 회전교차로에서 나가는 시계 방향. 문구의 "3시 방향"이 먼저, 없으면 코드로:
         * 91 직진 · 92 유턴 · 93~104 = 7시부터 시계 방향으로 한 시간씩 (98 = 12시, 104 = 6시)
         */
        fun clockOf(type: Int, text: String): Int? {
            Regex("(\\d{1,2})\\s*시\\s*방향").find(text)?.let { m -> m.groupValues[1].toInt().takeIf { it in 1..12 }?.let { return it } }
            return when (type) { 91 -> 12; 92 -> 6; in 93..104 -> (type - 93 + 6) % 12 + 1; else -> null }
        }

        /** "'청계천로' 방면으로 우회전" → "청계천로 방면", "서울역 방면 오른쪽" → "서울역 방면" */
        fun streetOf(text: String): String {
            Regex("'([^']+)'").find(text)?.let { val n = it.groupValues[1]; return if ("방면" in text) "$n 방면" else n }
            val i = text.indexOf("방면"); if (i > 0) return text.substring(0, i).trim().split(' ').takeLast(2).joinToString(" ") + " 방면"
            return ""
        }
    }
}
