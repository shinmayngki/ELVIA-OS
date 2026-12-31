package elvia.navi.ai

/** 0.2.28 안내 음성을 사람이 옆에서 말해 주는 말투와 억양으로. 화면 글이나 안내 시점은 바꾸지 않는다. */
object NaviVoice {
    private fun jong(c: Char) = c in '가'..'힣' && (c - '가') % 28 != 0
    private fun be(word: String) = if (word.lastOrNull()?.let { jong(it) } == true) "이에요" else "예요"

    /** 딱딱한 안내문 → 부드러운 말 */
    fun soften(text: String): String {
        var s = text
        s = s.replace(Regex("(좌회전|우회전|유턴|직진|회전)입니다"), "$1하세요")
        s = s.replace("방향입니다", "방향으로 가세요").replace("길입니다", "길로 가세요").replace("출구입니다", "출구로 나가세요")
        s = s.replace(Regex("(카메라)입니다"), "$1가 있어요")
        s = s.replace(Regex("제한속도 (\\d+)킬로미터(?!예요)"), "제한속도는 $1킬로미터예요").replace(Regex("(킬로미터예요), (약 \\d+킬로미터) 구간입니다"), "$1. $2 구간이에요")
        s = s.replace("도착했습니다", "도착했어요").replace("안내를 종료합니다", "안내를 마칠게요. 수고하셨어요")
        s = s.replace("단속을 시작합니다", "단속을 시작해요").replace("시작합니다", "시작할게요").replace("안내합니다", "안내할게요").replace("경유합니다", "들렀다 갈게요").replace("찾았습니다", "찾았어요").replace("줄이세요", "줄여 주세요")
        s = Regex("([가-힣A-Za-z0-9)]+)입니다").replace(s) { it.groupValues[1] + be(it.groupValues[1]) }
        s = s.replace(Regex("^잠시 후 "), "잠시 후, ").replace(Regex("((?:\\d+미터|킬로미터) 앞에서) "), "$1, ")   // 거리 뒤에서 한 번 쉬어 읽음
        return s.replace("·", ", ").trim()
    }

    /** 문장으로 나눔(짧은 문장은 앞말에 붙임). 글자는 빠뜨리지 않는다 */
    fun parts(text: String): List<String> {
        val out = ArrayList<String>()
        for (p in text.trim().split(Regex("(?<=[^\\d][.!?])\\s+")).filter { it.isNotBlank() }) if (out.isNotEmpty() && out.last().length < 8) out[out.size - 1] = out.last() + " " + p else out += p
        return out
    }

    /** (말 빠르기 배율, 높낮이). 급한 말은 또렷하게, 인사는 밝게, 되묻는 말은 끝을 올려서. 안내라서 크게 바꾸지 않음 */
    fun tone(s: String, index: Int): Pair<Float, Float> = when {
        s.endsWith("?") -> 0.99f to 1.04f
        Regex("줄여 주세요|주의|조심|위험").containsMatchIn(s) -> 0.96f to 0.98f
        Regex("도착|수고|시작할게요|반가|좋은|바꿨어요|찾았어요").containsMatchIn(s) -> 1.0f to 1.03f
        s.startsWith("잠시 후") -> 1.0f to 1.01f
        index > 0 -> 0.98f to 0.98f
        else -> 0.98f to 1.0f
    }

    /** 1 여성, 2 남성, 0 모름. 구글 음성 엔진의 이름 규칙 */
    fun gender(name: String): Int { val n = name.lowercase()
        return if ("-x-ism" in n || "-x-kob" in n || "smtf" in n || "female" in n) 1 else if ("-x-koc" in n || "-x-kod" in n || "smtm" in n || Regex("(^|[^a-z])male").containsMatchIn(n)) 2 else 0 }

    /** 고르는 목록: 여성 → 남성 → 기타 */
    fun labels(names: List<String>): List<Pair<String, String>> = listOf(1 to "여성", 2 to "남성", 0 to "목소리").flatMap { (g, t) -> names.filter { gender(it) == g }.sorted().mapIndexed { i, n -> n to "$t ${i + 1}" } }

    /** 같은 사람(없으면 같은 성별)의 온라인 고품질 목소리. 없으면 null */
    fun online(current: String, names: List<String>): String? {
        if (current in names) return current
        val same = current.removeSuffix("-local") + "-network"; if (current.endsWith("-local") && same in names) return same
        val g = gender(current); return labels(names).map { it.first }.firstOrNull { g == 0 || gender(it) == g }
    }
}

/** 온라인 음성이 늦거나 끊기면 기기 음성으로 돌리는 판단. 회전 직전 안내는 최근에 빨랐을 때만 온라인으로 */
class OnlineVoiceGate {
    private var latency = -1.0; private var blockedUntil = 0L
    fun allow(urgent: Boolean, now: Long) = now >= blockedUntil && (!urgent || latency in 0.0..600.0)
    fun started(ms: Long) { latency = if (latency < 0) ms.toDouble() else latency * 0.6 + ms * 0.4 }
    fun failed(now: Long) { blockedUntil = now + 120_000; latency = -1.0 }
    fun waitMs(urgent: Boolean) = if (urgent) 900L else 1800L
}
