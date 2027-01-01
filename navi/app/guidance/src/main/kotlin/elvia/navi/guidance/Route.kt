package elvia.navi.guidance

import kotlin.math.cos
import kotlin.math.sqrt

/** GraphHopper 경로 한 개 (navi/guidance/routes.py 가 만든 JSON 구조) */
data class Route(
    val coords: List<LatLon>,
    val instructions: List<Instruction>,
    val maxSpeed: List<Triple<Int, Int, Int?>> = emptyList(),   // [시작점, 끝점) 제한속도
    val streets: List<Triple<Int, Int, String>> = emptyList(),
) {
    /** 각 점까지 경로를 따라 간 누적 거리 (m) */
    val cum: DoubleArray = DoubleArray(coords.size).also { c ->
        for (i in 1 until coords.size) c[i] = c[i - 1] + dist(coords[i - 1], coords[i])
    }
    val length get() = cum.last()
    val totalTimeS: Int = instructions.sumOf { it.timeS }

    fun speedLimitAt(idx: Int): Int? = maxSpeed.firstOrNull { idx >= it.first && idx < it.second }?.third
    fun streetAt(idx: Int): String = streets.firstOrNull { idx >= it.first && idx < it.second }?.third ?: ""

    companion object {
        fun dist(a: LatLon, b: LatLon): Double {
            val dy = (b.lat - a.lat) * 111_320.0
            val dx = (b.lon - a.lon) * 111_320.0 * cos(Math.toRadians((a.lat + b.lat) / 2))
            return sqrt(dx * dx + dy * dy)
        }
    }
}

data class LatLon(val lat: Double, val lon: Double)

/**
 * 회전 안내 한 개. GraphHopper sign 값:
 * -98 유턴, -8 왼쪽 유턴, -7 왼쪽 유지, -3 급좌회전, -2 좌회전, -1 왼쪽 방향, 0 직진,
 * 1 오른쪽 방향, 2 우회전, 3 급우회전, 4 도착, 5 경유지, 6 회전교차로, 7 오른쪽 유지, 8 오른쪽 유턴
 */
data class Instruction(val sign: Int, val text: String, val street: String, val distanceM: Int, val timeS: Int,
                       val fromIdx: Int, val toIdx: Int, val exit: Int? = null,
                       /** 회전교차로에서 나가는 쪽 (12 = 똑바로, 3 = 오른쪽). 출구 번호를 모를 때 씀 */
                       val clock: Int? = null,
                       /** 0.2.46 지하차도·고가도로: u_in 지하차도로, u_side 그 옆길, o_in 고가도로로, o_side 그 옆길 */
                       val level: String? = null) {
    val levelText: String? get() = when (level) { "u_in" -> "지하차도로 진입"; "u_side" -> "지하차도 옆길"; "o_in" -> "고가도로로 진입"; "o_side" -> "고가도로 옆길"; else -> null }
    /** 음성용 동작 이름 */
    val action: String get() = when (sign) {
        -98, -8, 8 -> "유턴"; -7 -> "왼쪽 길"; 7 -> "오른쪽 길"; -3 -> "급좌회전"; -2 -> "좌회전"; -1 -> "왼쪽 방향"
        0 -> "직진"; 1 -> "오른쪽 방향"; 2 -> "우회전"; 3 -> "급우회전"; 4 -> "목적지"; 5 -> "경유지"
        6 -> exit?.let { "회전교차로에서 ${ORDER.getOrNull(it) ?: "$it"}번째 출구" } ?: clock?.let { "회전교차로에서 ${it}시 방향" } ?: "회전교차로"; else -> "직진"
    }
    val isTurn get() = sign != 0 || level != null
    private companion object { val ORDER = listOf(null, "첫 ", "두 ", "세 ", "네 ", "다섯 ", "여섯 ") }
}

/** 의존성 없는 아주 작은 JSON 읽기 (routes.py 형식 전용) */
object RouteJson {
    fun parse(json: String): Route {
        val root = MiniJson(json).value() as Map<*, *>
        val coords = (root["coordinates"] as List<*>).map { val p = it as List<*>; LatLon((p[1] as Number).toDouble(), (p[0] as Number).toDouble()) }
        val ins = (root["instructions"] as List<*>).map {
            val m = it as Map<*, *>; val iv = m["interval"] as List<*>
            Instruction((m["sign"] as Number).toInt(), m["text"] as String, (m["street"] as? String) ?: "",
                (m["distance_m"] as Number).toInt(), (m["time_s"] as Number).toInt(),
                (iv[0] as Number).toInt(), (iv[1] as Number).toInt(), (m["exit"] as? Number)?.toInt())
        }
        val det = root["details"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val ms = (det["max_speed"] as? List<*>)?.map { val r = it as List<*>; Triple((r[0] as Number).toInt(), (r[1] as Number).toInt(), (r[2] as? Number)?.toInt()) } ?: emptyList()
        val st = (det["street_name"] as? List<*>)?.map { val r = it as List<*>; Triple((r[0] as Number).toInt(), (r[1] as Number).toInt(), (r[2] as? String) ?: "") } ?: emptyList()
        return Route(coords, ins, ms, st)
    }
}

class MiniJson(private val s: String) {
    private var i = 0
    fun value(): Any? {
        ws()
        return when (s[i]) {
            '{' -> obj(); '[' -> arr(); '"' -> str()
            't' -> { i += 4; true }; 'f' -> { i += 5; false }; 'n' -> { i += 4; null }
            else -> num()
        }
    }
    private fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
    private fun obj(): Map<String, Any?> { val m = LinkedHashMap<String, Any?>(); i++; ws()
        if (s[i] == '}') { i++; return m }
        while (true) { ws(); val k = str(); ws(); i++; m[k] = value(); ws(); if (s[i++] == '}') return m } }
    private fun arr(): List<Any?> { val l = ArrayList<Any?>(); i++; ws()
        if (s[i] == ']') { i++; return l }
        while (true) { l += value(); ws(); if (s[i++] == ']') return l } }
    private fun str(): String { val sb = StringBuilder(); i++
        while (s[i] != '"') { if (s[i] == '\\') { i++; when (s[i]) { 'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'u' -> { sb.append(s.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }; else -> sb.append(s[i]) } } else sb.append(s[i]); i++ }
        i++; return sb.toString() }
    private fun num(): Number { val st = i; while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++; return s.substring(st, i).toDouble() }
}
