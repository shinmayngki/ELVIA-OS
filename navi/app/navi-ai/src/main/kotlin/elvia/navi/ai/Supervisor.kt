package elvia.navi.ai

/** Supervisor가 받는 주행 상황 */
sealed class NaviEvent {
    abstract val timeMs: Long
    data class Tick(override val timeMs: Long, val speedKmh: Double, val offRouteMeters: Double, val guiding: Boolean,
                    val fuelPercent: Int? = null, val evBatteryPercent: Int? = null, val inTunnel: Boolean = false,
                    /** 도로망 맵매칭 결과: 경로에 없는 다른 도로에 올라탐 (갈림길에서 잘못 들어섬) */
                    val onOtherRoad: Boolean = false,
                    /** GPS 정확도(m). 정확도가 나쁠수록 이탈 판단 거리를 넓힘(MapLibre Navigation 방식 참고, 직접 구현) */
                    val accuracyM: Double = 0.0) : NaviEvent()
    data class SpeechRequest(override val timeMs: Long, val speech: Speech) : NaviEvent()
    data class AssistantListening(override val timeMs: Long, val listening: Boolean) : NaviEvent()
    data class ExternalNaviGuiding(override val timeMs: Long, val guiding: Boolean) : NaviEvent()
    data class IgnitionOn(override val timeMs: Long, val weekday: Int, val hour: Int) : NaviEvent()
}

/** Supervisor의 결정 */
sealed class Decision {
    data class Say(val speech: Speech) : Decision()
    data object DoReroute : Decision()
    data class Suggest(val text: String, val command: NaviCommand) : Decision()
}

/**
 * Supervisor AI: 주행 상황을 지켜보며 판단한다. (실행은 Executor 몫)
 *  - 경로 이탈: 다른 도로에 올라타면 1초 안, 그 밖엔 25m 넘게 2초 이어지면 재탐색 (터널·GPS 튐은 기다림)
 *  - 2시간 연속 주행 → 휴게소 제안, 연료·배터리 15% 이하 → 주유소·충전소 제안 (같은 제안은 쿨다운 동안 한 번만)
 *  - 안내 음성 중재: 우선순위 높은 것 먼저, 같은 안내 반복 방지, 비서가 듣는 중이면 잠시 보류
 *  - 시동 시 습관 기반 목적지 제안
 * 요구사항 27장: "같은 조건이 반복 수신되어도 동작이 무한 반복되지 않도록"
 */
class Supervisor(private val habits: HabitModel? = null) {
    private var offRouteSince: Long? = null
    private var lastReroute = Long.MIN_VALUE / 2
    private var drivingSince: Long? = null
    private var stoppedSince: Long? = null
    private val lastSuggest = HashMap<String, Long>()
    private val lastSpoken = HashMap<String, Long>()
    private var listening = false
    private var externalGuiding = false
    private val queue = ArrayList<Speech>()

    fun on(e: NaviEvent): List<Decision> {
        val out = ArrayList<Decision>()
        when (e) {
            is NaviEvent.Tick -> tick(e, out)
            is NaviEvent.SpeechRequest -> { queue += e.speech }
            is NaviEvent.AssistantListening -> listening = e.listening
            is NaviEvent.ExternalNaviGuiding -> externalGuiding = e.guiding
            is NaviEvent.IgnitionOn -> habits?.suggest(e.weekday, e.hour)?.let { p ->
                if (cool("habit", e.timeMs, 6 * 3600_000L)) out += Decision.Suggest("${p.name}(으)로 안내할까요?", NaviCommand.GoFavorite(p.name))
            }
        }
        flushSpeech(e.timeMs, out)
        return out
    }

    private fun tick(t: NaviEvent.Tick, out: MutableList<Decision>) {
        // 경로 이탈
        val off = t.onOtherRoad || t.offRouteMeters > maxOf(25.0, t.accuracyM)
        if (t.guiding && !t.inTunnel && off && t.speedKmh > 3) {
            if (offRouteSince == null) offRouteSince = t.timeMs
            val need = if (t.onOtherRoad) 1000 else 2000
            if (t.timeMs - offRouteSince!! >= need && t.timeMs - lastReroute > 8_000) {
                out += Decision.DoReroute; lastReroute = t.timeMs; offRouteSince = null
                queue += Speech("경로를 다시 찾았습니다.", SpeechPriority.TURN, "reroute")
            }
        } else offRouteSince = null

        // 연속 주행 시간 (10분 이상 정차하면 초기화)
        if (t.speedKmh > 5) { if (drivingSince == null) drivingSince = t.timeMs; stoppedSince = null }
        else { if (stoppedSince == null) stoppedSince = t.timeMs; if (t.timeMs - stoppedSince!! > 10 * 60_000) drivingSince = null }
        drivingSince?.let {
            if (t.timeMs - it >= 2 * 3600_000L && cool("rest", t.timeMs, 30 * 60_000L)) {
                out += Decision.Suggest("2시간째 운전 중이에요. 가까운 휴게소에 들를까요?", NaviCommand.AddWaypoint(PlaceCategory.REST_AREA, null))
            }
        }
        // 연료·배터리
        t.fuelPercent?.let { if (it <= 15 && cool("fuel", t.timeMs, 20 * 60_000L))
            out += Decision.Suggest("연료가 ${it}% 남았어요. 가까운 주유소로 안내할까요?", NaviCommand.AddWaypoint(PlaceCategory.FUEL, null)) }
        t.evBatteryPercent?.let { if (it <= 15 && cool("ev", t.timeMs, 20 * 60_000L))
            out += Decision.Suggest("배터리가 ${it}% 남았어요. 가까운 충전소로 안내할까요?", NaviCommand.AddWaypoint(PlaceCategory.CHARGING, null)) }
    }

    private fun flushSpeech(now: Long, out: MutableList<Decision>) {
        if (queue.isEmpty()) return
        if (listening) {          // 비서가 사용자 말을 듣는 중: 경고만 통과, 나머지는 보류 (자기 목소리 재인식 방지)
            val urgent = queue.filter { it.priority == SpeechPriority.WARNING }
            queue.removeAll(urgent.toSet()); urgent.forEach { emit(it, now, out) }
            return
        }
        queue.sortByDescending { it.priority.rank }
        val batch = queue.toList(); queue.clear()
        batch.forEach { emit(it, now, out) }
    }

    private fun emit(s: Speech, now: Long, out: MutableList<Decision>) {
        if (externalGuiding && (s.priority == SpeechPriority.CAMERA || s.priority == SpeechPriority.TURN)) return  // 외부 내비와 중복 방지
        val last = lastSpoken[s.key]
        if (last != null && now - last < 15_000) return                     // 같은 안내 15초 안 반복 금지
        lastSpoken[s.key] = now
        out += Decision.Say(s)
    }

    private fun cool(key: String, now: Long, ms: Long): Boolean {
        val l = lastSuggest[key]
        if (l != null && now - l < ms) return false
        lastSuggest[key] = now; return true
    }
}
