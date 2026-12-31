package elvia.navi.ai

/** 0.2.38 상황마다 말로 알릴지 소리로 알릴지. 말과 소리가 겹치지 않게 기본은 말만 */
enum class Cue(val key: String, val label: String, val default: String, val options: List<String>) {
    CAMERA("camera", "단속 카메라", "voice", SoundPlan.ALL),
    SCHOOL_CAMERA("schoolCamera", "어린이보호구역 카메라", "voice", SoundPlan.ALL),
    ZONE("zone", "보호구역에 들어갈 때", "voice", SoundPlan.ALL),
    SECTION("section", "구간단속 시작", "voice", SoundPlan.ALL),
    SECTION_OVER("sectionOver", "구간단속 평균속도 초과", "voice", SoundPlan.ALL),
    SPEED("speed", "제한속도를 넘을 때", "first", listOf("first", "sound", "off")),
    TURN("turn", "회전 직전", "voice", listOf("voice", "both")),
    REROUTE("reroute", "경로를 다시 찾을 때", "voice", SoundPlan.ALL),
    ARRIVE("arrive", "목적지 도착", "voice", listOf("voice", "both")),
    GPS_LOST("gpsLost", "GPS가 끊겼을 때", "off", SoundPlan.QUIET),
    GPS_BACK("gpsBack", "GPS가 돌아왔을 때", "off", SoundPlan.QUIET),
    MIC("mic", "마이크가 듣기 시작할 때", "sound", listOf("sound", "off"));
    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } }
}

object SoundPlan {
    val ALL = listOf("voice", "both", "sound", "off"); val QUIET = listOf("off", "voice", "sound")
    fun name(mode: String) = when (mode) { "voice" -> "말만"; "both" -> "소리+말"; "sound" -> "소리만"; "first" -> "처음엔 말, 계속 넘으면 소리"; else -> "끄기" }
    /** 저장된 값이 그 항목에 없는 값이면 기본값 */
    fun mode(cue: Cue, saved: String?) = saved?.takeIf { it in cue.options } ?: cue.default
    fun speaks(mode: String) = mode == "voice" || mode == "both"
    /** canTalk: 지금 말이 나올 수 있는가. 말로 알리기로 했는데 음소거·음성 없음이면 소리로 대신해 아무 안내도 없는 일을 막음 */
    fun sounds(mode: String, canTalk: Boolean) = mode == "sound" || mode == "both" || (mode == "voice" && !canTalk)
}

/** 제한속도 초과: 처음 한 번은 말, 계속 넘으면 소리. 많이(20% 넘게) 넘으면 말을 기다리지 않고 바로 소리 */
class SpeedCue {
    enum class Act { NONE, SAY, BEEP, BEEP_HI }
    private var lastOver = FAR; private var lastSay = FAR; private var lastBeep = FAR; private var hold = FAR; private var said = false
    /** over: 제한속도를 넘은 비율(안 넘으면 null), lastSlow: 다른 안내가 '속도를 줄여 주세요'를 말한 시각 */
    fun step(now: Long, over: Double?, mode: String, canTalk: Boolean, lastSlow: Long): Act {
        if (over == null || mode == "off") return Act.NONE
        if (now - lastOver > 5000) said = false
        lastOver = now; val hi = over > 0.2
        if (!hi && mode == "first" && canTalk && !said) { said = true
            if (now - lastSlow < 8000) hold = lastSlow + TALK_MS
            else if (now - lastSay > 60_000) { lastSay = now; hold = now + TALK_MS; return Act.SAY } }
        if (!hi && now < hold) return Act.NONE
        if (now - lastBeep <= (1800 - over * 6000).toLong().coerceIn(500, 1800)) return Act.NONE
        lastBeep = now; return if (hi) Act.BEEP_HI else Act.BEEP
    }
    companion object { const val FAR = -1_000_000L; const val TALK_MS = 5000L }
}
