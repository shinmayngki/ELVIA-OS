package elvia.navi.guidance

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
    private val spoken = HashSet<String>()

    private val turnStarts: List<Pair<Instruction, Double>> =
        route.instructions.drop(1).filter { it.sign != 0 }        // 방향이 안 바뀌는 '직진'은 안내하지 않음
            .map { it to route.cum[it.fromIdx.coerceIn(0, route.coords.size - 1)] }

    fun update(pos: LatLon, speedKmh: Double): Pair<GuidanceState, List<Announcement>> {
        val (s, off, snapped) = snap(pos)
        val nextPair = turnStarts.firstOrNull { it.second > s + 3 }
        val next = nextPair?.first
        val dNext = nextPair?.let { (it.second - s).roundToInt() } ?: 0
        val then = nextPair?.let { np ->
            val i = turnStarts.indexOf(np)
            turnStarts.getOrNull(i + 1)?.takeIf { it.second - np.second < 300 && it.first.isTurn }?.first   // 0.2.8: 300m 안의 다음 회전은 '이어서'로 함께(Organic Maps는 400m)
        }
        val remaining = (route.length - s).coerceAtLeast(0.0)
        val remainingS = if (route.length < 1.0) 0 else (route.totalTimeS * remaining / route.length).roundToInt()   // 길이 0 경로(바로 옆 목적지)에서 NaN 예외 방지
        val arrived = remaining < 25 && off < 50
        val idx = lastIdx
        val state = GuidanceState(s, off, next, dNext, then, remaining.roundToInt(), remainingS,
            route.streetAt(idx).ifBlank { route.instructions.lastOrNull { it.fromIdx <= idx }?.street ?: "" },
            route.speedLimitAt(idx), arrived, snapped)

        val out = ArrayList<Announcement>()
        if (next != null && off < 40) {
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
        if (arrived && "arrive" !in spoken) { spoken += "arrive"; route.instructions.last().let { out += Announcement("목적지에 도착했습니다. 안내를 종료합니다.", 0, 0, it, "arrive") } }
        return state to out
    }

    fun sentence(ins: Instruction, stage: Int, then: Instruction?): String {
        val street = ins.street.takeIf { it.isNotBlank() && ins.sign !in listOf(4, 5) }
        val act = when (ins.sign) {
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

    /** 경로 위 가장 가까운 지점 찾기 (지난번 위치 근처부터 앞쪽 우선 탐색 → 빠르고 되돌아가지 않음) */
    private fun snap(p: LatLon): Triple<Double, Double, LatLon> {
        var best = Double.MAX_VALUE; var bestS = 0.0; var bestI = lastIdx; var bestP = p
        val from = (lastIdx - 3).coerceAtLeast(0)
        val to = (lastIdx + 400).coerceAtMost(route.coords.size - 2)
        // 0.2.8: 앞쪽에서 못 찾으면(터널 추정 위치가 실제보다 앞서 간 뒤 GPS가 돌아옴) 뒤쪽 300점도 봄 → 괜한 재탐색 방지
        val range = (from..to).asSequence() + (if (from > 0) ((from - 1) downTo (lastIdx - 300).coerceAtLeast(0)).asSequence() else emptySequence())
        for (i in range) {
            if (i < from && best < 30) break
            val a = route.coords[i]; val b = route.coords[i + 1]
            val kx = 111_320.0 * cos(Math.toRadians(a.lat)); val ky = 111_320.0
            val bx = (b.lon - a.lon) * kx; val by = (b.lat - a.lat) * ky
            val px = (p.lon - a.lon) * kx; val py = (p.lat - a.lat) * ky
            val l2 = bx * bx + by * by
            val f = if (l2 < 1e-6) 0.0 else ((px * bx + py * by) / l2).coerceIn(0.0, 1.0)
            val dx = px - bx * f; val dy = py - by * f
            val d = sqrt(dx * dx + dy * dy)
            if (d < best - 0.01) {
                best = d; bestI = i; bestS = route.cum[i] + f * sqrt(l2)
                bestP = LatLon(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)
            }
        }
        if (best < 60) lastIdx = bestI
        return Triple(bestS, best, bestP)
    }

    companion object {
        /** 받침에 맞는 조사: 받침 없거나 ㄹ받침 → "로", 그 외 받침 → "으로" (숫자·영문은 읽는 소리 기준) */
        fun ro(word: String): String {
            val c = word.trim().lastOrNull() ?: return "로"
            if (c in '가'..'힣') { val jong = (c - '가') % 28; return if (jong == 0 || jong == 8) "로" else "으로" }
            if (c.isDigit()) return if (c in "136780") "으로" else "로"   // 일·삼·육·칠·팔·영 → 받침
            return if (c.lowercaseChar() in "lmnr") "으로" else "로"
        }
        fun arrowFor(sign: Int): String = when (sign) {
            -98, -8, 8 -> "uturn"; -7 -> "keep-left"; 7 -> "keep-right"; -3 -> "sharp-left"; -2 -> "left"; -1 -> "slight-left"
            1 -> "slight-right"; 2 -> "right"; 3 -> "sharp-right"; 4 -> "arrive"; 6 -> "roundabout"; else -> "straight"
        }
    }
}
