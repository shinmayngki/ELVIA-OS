package elvia.navi.guidance

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** 화면(안내 패널·경로선)에 넘길 현재 상태 */
data class GuidanceState(
    val progressM: Double,            // 경로를 따라 온 거리
    val offRouteM: Double,            // 경로에서 옆으로 벗어난 거리
    val next: Instruction?,           // 다음 회전 (도착 포함)
    val distanceToNextM: Int,
    val then: Instruction?,           // 다음 회전 바로 뒤에 이어지는 회전 (150m 안이면)
    val remainingM: Int,
    val remainingS: Int,
    val currentStreet: String,
    val speedLimit: Int?,
    val arrived: Boolean,
    val snapped: LatLon,              // 경로 위로 붙인 내 위치 (화살표 표시용)
    val wrongWay: Boolean = false,    // 경로 위에 있지만 반대 방향으로 달리는 중
)

data class Announcement(val text: String, val stageM: Int, val atM: Int, val instruction: Instruction, val key: String)

/**
 * 길안내 엔진: GPS 위치를 경로에 붙이고(맵매칭), 다음 회전과 남은 거리를 계산하고, 거리 단계마다 음성 문장을 만든다.
 *
 * 안내 단계 (도로·속도별):
 *   고속(시속 80 이상): 2km → 1km → 500m → 잠시 후
 *   일반: 1km(다음 회전이 멀 때만) → 300m → 잠시 후(약 80m)
 *   각 단계는 한 번만 말하고, 속도만큼 미리 말해 늦지 않게 한다 (카메라 안내와 같은 방식).
 */
class GuidanceEngine(private val route: Route, private val leadSeconds: Double = 1.5) {
    private var lastIdx = 0
    private var lastS = 0.0
    /** 제한속도만 따로 바꿔 끼울 수 있게 (좌표는 같은 경로). 네이버 경로는 제한속도를 나중에 채운다. */
    @Volatile var limits: Route = route

    // 0.2.16 남은 시간: 회전 구간마다 정해진 시간을 더함 (전에는 전체 평균 속도로 나눠, 고속도로를 앞두거나 지난 뒤 도착 시각이 크게 틀렸음)
    private val legs = route.instructions.filter { it.toIdx > it.fromIdx }
    private val legAfterS = IntArray(legs.size).also { a -> var t = 0; for (i in legs.indices.reversed()) { a[i] = t; t += legs[i].timeS } }
    private val legsCover = legs.sumOf { route.cum[it.toIdx.coerceIn(0, route.coords.size - 1)] - route.cum[it.fromIdx.coerceIn(0, route.coords.size - 1)] } > route.length * 0.95

    fun remainingSeconds(s: Double): Int {
        if (route.length < 1.0) return 0
        if (!legsCover) return (route.totalTimeS * (route.length - s).coerceAtLeast(0.0) / route.length).roundToInt()
        val k = legs.indexOfFirst { route.cum[it.toIdx.coerceIn(0, route.coords.size - 1)] > s }
        if (k < 0) return 0
        val a = route.cum[legs[k].fromIdx]; val b = route.cum[legs[k].toIdx.coerceIn(0, route.coords.size - 1)]
        val left = ((b - s) / (b - a).coerceAtLeast(0.1)).coerceIn(0.0, 1.0)
        return (legs[k].timeS * left).roundToInt() + legAfterS[k]
    }
    private val spoken = HashSet<String>()
    /** 0.2.40 이 회전에서 다음 차례에 할 말. 목소리를 미리 만들어 두어 제때 나오게 한다. 없으면 null */
    var ahead: String? = null; private set

    private val turnStarts: List<Pair<Instruction, Double>> =
        route.instructions.drop(1).filter { it.isTurn }        // 방향이 안 바뀌는 '직진'은 안내하지 않음
            .map { it to route.cum[it.fromIdx.coerceIn(0, route.coords.size - 1)] }

    /** headingDeg: 실제로 달리면서 얻은 진행 방향. 모르면 NaN */
    fun update(pos: LatLon, speedKmh: Double, headingDeg: Double = Double.NaN): Pair<GuidanceState, List<Announcement>> {
        val sn = snap(pos, headingDeg); val s = sn.s; val off = sn.off; val snapped = sn.at
        val nextPair = turnStarts.firstOrNull { it.second > s + 3 }
        val next = nextPair?.first
        val dNext = nextPair?.let { (it.second - s).roundToInt() } ?: 0
        val then = nextPair?.let { np ->
            val i = turnStarts.indexOf(np)
            turnStarts.getOrNull(i + 1)?.takeIf { it.second - np.second < 300 && it.first.isTurn }?.first   // 0.2.8: 300m 안의 다음 회전은 '이어서'로 함께(Organic Maps는 400m)
        }
        val remaining = (route.length - s).coerceAtLeast(0.0)
        val remainingS = remainingSeconds(s)
        val arrived = remaining < 25 && off < 50 && !sn.wrongWay
        val idx = lastIdx
        val state = GuidanceState(s, off, next, dNext, then, remaining.roundToInt(), remainingS,
            route.streetAt(idx).ifBlank { route.instructions.lastOrNull { it.fromIdx <= idx }?.street ?: "" },
            limits.speedLimitAt(idx), arrived, snapped, sn.wrongWay)

        val out = ArrayList<Announcement>()
        if (next != null && off < 40 && !sn.wrongWay) {
            val highway = speedKmh >= 80
            val stages = if (highway) listOf(2000, 1000, 500, 0) else listOf(1000, 300, 0)
            val eff = dNext - speedKmh / 3.6 * leadSeconds
            // 지금 거리에서 말해야 할 가장 가까운 단계 하나 (지난 단계는 건너뜀)
            val due = stages.filter { st ->
                val limit = if (st == 0) (if (highway) 150.0 else 80.0) else st.toDouble()
                eff <= limit
            }.minOrNull()
            if (due != null) {
                val key = "${next.fromIdx}:$due"
                // 일반도로 1km 안내는 직전 회전에서 1km 넘게 떨어져 있을 때만 (짧은 구간 중복 방지)
                val skip1k = due == 1000 && !highway && dNext < 900
                if (key !in spoken && !skip1k) {
                    // 같은 회전의 더 먼 단계를 이미 지났으면 그 단계들도 말한 것으로 처리
                    stages.filter { it >= due }.forEach { spoken += "${next.fromIdx}:$it" }
                    // 단계 거리보다 한참 가까워진 뒤 처음 안내하게 되면(출발 직후 등) 실제 거리로 말함
                    val late = due > 0 && dNext < due - 60
                    val sayM = if (late) ((dNext + 25) / 50 * 50).coerceAtLeast(50) else due
                    // 늦게 시작했는데 바로 다음 단계(1km·500m·300m)가 300m 안에 곧 나오면, 지금은 말하지 않고 그 단계에서 한 번만 말함
                    val lower = stages.filter { it in 1 until due }.maxOrNull()
                    val soon = late && lower != null && dNext - lower < 300
                    if (!soon) out += Announcement(sentence(next, sayM, then), due, dNext, next, key)
                }
            }
        }
        ahead = if (next == null || off >= 40 || sn.wrongWay) null else (if (speedKmh >= 80) listOf(2000, 1000, 500, 0) else listOf(1000, 300, 0)).firstOrNull { "${next.fromIdx}:$it" !in spoken && it < dNext }?.let { sentence(next, it, then) }
        if (arrived && "arrive" !in spoken) { spoken += "arrive"; route.instructions.last().let { out += Announcement("목적지에 도착했습니다. 안내를 종료합니다.", 0, 0, it, "arrive") } }
        return state to out
    }

    fun sentence(ins: Instruction, stage: Int, then: Instruction?): String {
        val street = ins.street.takeIf { it.isNotBlank() && ins.sign !in listOf(4, 5) }
        val act = ins.levelText?.let { "${it}입니다" } ?: when (ins.sign) {
            4 -> "목적지입니다"; 5 -> "경유지입니다"
            -7, 7 -> (street?.let { "${it} 방향 " } ?: "") + "${ins.action}로 가세요"
            else -> (street?.let { "${it}${ro(it)} " } ?: "") + "${ins.action}입니다"
        }
        val head = when (stage) {
            0 -> "잠시 후 "
            in 1000..Int.MAX_VALUE -> if (stage % 1000 == 0) "${stage / 1000}킬로미터 앞에서 " else "${stage / 1000}.${stage % 1000 / 100}킬로미터 앞에서 "
            else -> "${stage}미터 앞에서 "
        }
        val tail = then?.let { if (stage == 0 || stage <= 300) " 이어서 ${it.action}입니다." else "" } ?: ""
        return "$head$act.$tail".trim()
    }

    private class Snapped(val s: Double, val off: Double, val at: LatLon, val idx: Int, val wrongWay: Boolean = false)

    /**
     * 경로 위 가장 가까운 지점 찾기 (지난번 위치 근처부터 앞쪽 우선 탐색 → 빠르고 되돌아가지 않음).
     * 0.2.16: 진행 방향이 100° 넘게 다른 구간에는 붙이지 않는다. 전에는 거리만 봐서, 유턴해서 같은 길을 되돌아오는 경로는
     * 유턴하기도 전에 되돌아오는 쪽으로 붙어 유턴·회전 안내를 건너뛰었고, 거꾸로 달려도 '경로 위'로 봤다.
     * 앞으로 300m 안에서 먼저 찾고, 거기 없을 때만 더 멀리 본다 (나란한 뒷부분으로 건너뛰기 방지).
     */
    private fun snap(p: LatLon, heading: Double): Snapped {
        val last = route.coords.size - 2
        val from = (lastIdx - 3).coerceAtLeast(0)
        var near = lastIdx; while (near < last && route.cum[near] < lastS + 300) near++
        val far = maxOf(near, (lastIdx + 400).coerceAtMost(last))
        // 0.2.8: 앞쪽에서 못 찾으면(터널 추정 위치가 실제보다 앞서 간 뒤 GPS가 돌아옴) 뒤쪽 300점도 봄 → 괜한 재탐색 방지
        val back = (lastIdx - 300).coerceAtLeast(0)
        var best = scan(p, heading, from, near, null)
        if (best == null || best.off >= 30) best = scan(p, heading, near + 1, far, best)
        if (best == null || best.off >= 30) best = scan(p, heading, back, from - 1, best)
        if (best != null && best.off < 60) { lastIdx = best.idx; lastS = best.s; return best }
        // 방향이 맞는 구간이 없으면 방향을 빼고 다시 봄: 경로 바로 위인데 방향만 반대면 '거꾸로 달리는 중'(진행 위치는 옮기지 않음)
        if (!heading.isNaN()) {
            val any = scan(p, Double.NaN, back, far, null)
            if (any != null && any.off < 25) return Snapped(lastS, any.off, any.at, lastIdx, wrongWay = true)
        }
        return best ?: scan(p, Double.NaN, back, far, null) ?: Snapped(lastS, Double.MAX_VALUE, p, lastIdx)
    }

    private fun scan(p: LatLon, heading: Double, i0: Int, i1: Int, sofar: Snapped?): Snapped? {
        var best = sofar
        for (i in i0..i1) {
            val a = route.coords[i]; val b = route.coords[i + 1]
            val kx = 111_320.0 * cos(Math.toRadians(a.lat)); val ky = 111_320.0
            val bx = (b.lon - a.lon) * kx; val by = (b.lat - a.lat) * ky
            val l2 = bx * bx + by * by
            if (!heading.isNaN() && l2 > 1.0 && abs(((Math.toDegrees(atan2(bx, by)) - heading + 540) % 360) - 180) > 100) continue
            val px = (p.lon - a.lon) * kx; val py = (p.lat - a.lat) * ky
            val f = if (l2 < 1e-6) 0.0 else ((px * bx + py * by) / l2).coerceIn(0.0, 1.0)
            val dx = px - bx * f; val dy = py - by * f
            val d = sqrt(dx * dx + dy * dy)
            if (best == null || d < best.off - 0.01)
                best = Snapped(route.cum[i] + f * sqrt(l2), d, LatLon(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f), i)
        }
        return best
    }

    /** 앞으로 갈 경로 위의 점이면 거기까지 경로를 따라 남은 거리(m). 경로에서 [lateral]m 넘게 떨어졌거나 지나왔으면 null */
    fun pathDistance(p: LatLon, maxAhead: Double, lateral: Double = 30.0): Double? {
        var bestD = lateral; var bestS: Double? = null
        var i = lastIdx
        while (i <= route.coords.size - 2 && route.cum[i] - lastS <= maxAhead) {
            val a = route.coords[i]; val b = route.coords[i + 1]
            val kx = 111_320.0 * cos(Math.toRadians(a.lat)); val ky = 111_320.0
            val bx = (b.lon - a.lon) * kx; val by = (b.lat - a.lat) * ky; val px = (p.lon - a.lon) * kx; val py = (p.lat - a.lat) * ky
            val l2 = bx * bx + by * by
            val f = if (l2 < 1e-6) 0.0 else ((px * bx + py * by) / l2).coerceIn(0.0, 1.0)
            val d = sqrt((px - bx * f) * (px - bx * f) + (py - by * f) * (py - by * f))
            if (d < bestD) { bestD = d; bestS = route.cum[i] + f * sqrt(l2) }
            i++
        }
        return bestS?.let { it - lastS }?.takeIf { it > 0 }
    }

    companion object {
        /** 받침에 맞는 조사: 받침 없거나 ㄹ받침 → "로", 그 외 받침 → "으로" (숫자·영문은 읽는 소리 기준) */
        fun ro(word: String): String {
            val c = word.trim().lastOrNull() ?: return "로"
            if (c in '가'..'힣') { val jong = (c - '가') % 28; return if (jong == 0 || jong == 8) "로" else "으로" }
            if (c.isDigit()) return if (c in "036") "으로" else "로"   // 영·삼·육. 일·칠·팔은 ㄹ받침이라 "로"
            return if (c.lowercaseChar() in "mn") "으로" else "로"
        }
        fun arrowFor(sign: Int): String = when (sign) {
            -98, -8, 8 -> "uturn"; -7 -> "keep-left"; 7 -> "keep-right"; -3 -> "sharp-left"; -2 -> "left"; -1 -> "slight-left"
            1 -> "slight-right"; 2 -> "right"; 3 -> "sharp-right"; 4 -> "arrive"; 6 -> "roundabout"; else -> "straight"
        }
    }
}
