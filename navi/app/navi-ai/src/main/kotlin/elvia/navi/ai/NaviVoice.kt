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

    /**
     * 0.2.37 옆자리에서 말해 주듯: soften을 거친 말을 더 짧고 편하게. 거리·방향·길 이름·제한속도는 그대로 두고 말투만 바꾼다.
     * 모르는 모양의 문장은 그대로 돌려준다.
     */
    fun friendly(soft: String): String {
        var s = soft
        // 목적지·경유지: "300미터 앞에서, 목적지예요" → "목적지까지 300미터 남았어요"
        s = s.replace(Regex("^([\\d.]+(?:미터|킬로미터)) 앞에서, (목적지|경유지)예요"), "$2까지 $1 남았어요")
        // 회전교차로: "잠시 후, 회전교차로에서 두 번째 출구로" → "곧 회전교차로예요. 두 번째 출구로"
        s = s.replace(Regex("^잠시 후, 회전교차로에서 "), "곧 회전교차로예요. ").replace(Regex("^([\\d.]+(?:미터|킬로미터)) 앞에서, 회전교차로에서 "), "$1 앞 회전교차로에서, ")
        // 멀리서는 미리 귀띔, 가까우면 또렷하게
        s = s.replace(Regex("^([\\d.]+킬로미터 앞에서, [^.]*?)(좌회전|우회전|유턴)하세요"), "$1$2할 거예요")
        s = s.replace(Regex("^잠시 후, ([^.]*?)(좌회전|우회전|유턴)하세요"), "곧 $1$2이에요").replace(Regex("^잠시 후, "), "곧 ")
        s = s.replace(Regex("이어서 ([^.]*?)(좌회전|우회전|유턴)하세요"), "그리고 바로 $1$2이에요").replace("이어서 ", "그리고 바로 ")
        // 단속·주의
        s = s.replace(Regex("^(\\d+미터) 앞 (?=[^.]*카메라가 있어요)"), "$1 앞에 ").replace(Regex("^(\\d+미터) 앞 (?=[^.]*구간이에요)"), "$1 앞부터 ")
        s = s.replace(Regex("제한속도는 (\\d*0)킬로미터예요"), "제한속도 $1이에요").replace("속도를 줄여 주세요", "속도를 조금 줄여 주세요")
        s = s.replace("구간단속을 시작해요", "여기부터 구간단속이에요").replace(Regex("구간 평균 속도가 약 (\\d+)킬로미터예요"), "지금 평균 속도가 $1킬로미터 정도예요")
        s = s.replace("경로를 다시 찾았어요", "새 길로 안내할게요").replace("안내를 마칠게요. 수고하셨어요", "안내는 여기까지예요. 운전하느라 고생 많으셨어요")
        return s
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
        Regex("도착|수고|고생|시작할게요|반가|좋은|바꿨어요|찾았어요").containsMatchIn(s) -> 1.0f to 1.03f
        s.startsWith("잠시 후") || s.startsWith("곧 ") -> 1.0f to 1.01f
        index > 0 -> 0.98f to 0.98f
        else -> 0.98f to 1.0f
    }

    /** 목소리 느낌 적용. "bright"는 0.2.38에서 고른 값, 모르는 값은 목소리 그대로 */
    fun feel(t: Pair<Float, Float>, feel: String, quick: Boolean = false): Pair<Float, Float> =
        VoiceMood.of(feel)?.apply(t, quick) ?: if (feel == "bright") t.first * 1.02f to t.second * 1.04f else t

    /** 느낌에 맞는 기기 목소리. 여성이 둘이면 나눠 씀. 0.2.41 남성을 골랐던 사람도 여자 느낌을 누르면 여자로(그대로 두면 무엇을 눌러도 남자였음) */
    fun forMood(m: VoiceMood, names: List<String>, current: String): String {
        val women = labels(names).map { it.first }.filter { gender(it) == 1 }
        return if (women.isEmpty()) current else women[if (m.second && women.size > 1) 1 else 0]
    }
    /** 엘비아 목소리가 늦어 기기 음성으로 대신 읽을 때: 같은 성별로. 없으면 지금 것 */
    fun spare(feel: String, names: List<String>, current: String): String { val want = if (feel.startsWith("man")) 2 else 1
        return if (gender(current) == want) current else labels(names).map { it.first }.firstOrNull { gender(it) == want } ?: current }

    /** 0.2.43 엘비아 목소리에서 구글 목소리로 옮길 때: 쓰던 느낌·성별과 같은 것. 구글 한국어 목소리가 없으면 null(옮기지 않음) */
    fun toGoogle(feel: String, names: List<String>): String? {
        if (names.isEmpty()) return null
        if (feel.startsWith("man")) labels(names).map { it.first }.filter { gender(it) == 2 }.let { m -> if (m.isNotEmpty()) return m[if (feel == "man2" && m.size > 1) 1 else 0] }
        return forMood(VoiceMood.of(feel) ?: VoiceMood.CALM, names, names.sorted().first())
    }

    /** 0.2.40 말할 때만: 거리 뒤에서 뚝 끊지 않고 이어 읽음. 화면 글은 그대로 */
    fun flow(s: String) = s.replace("앞에서, ", "앞에서 ").replace("회전교차로에서, ", "회전교차로에서 ").replace("잠시 후, ", "잠시 후 ")
    /** 0.2.40 기기 음성은 낮추지 않음. 낮추면 굵고 탁하게 들린다 */
    fun clean(pitch: Float) = pitch.coerceIn(1f, 1.04f)

    /** ELVIA 비서에 든 음성 AI의 목소리(비서 UI432와 같은 이름). 느낌마다 다른 사람 목소리 */
    private val ELVIA = mapOf("pretty" to "elvia-clear-female", "cute" to "elvia-cute-female", "cool" to "elvia-cool-female", "calm" to "elvia-calm-female", "warm" to "elvia-warm-female", "sexy" to "elvia-deep-female", "man1" to "elvia-bright-male", "man2" to "elvia-low-male")
    fun elvia(feel: String) = ELVIA[feel] ?: "elvia-clear-female"
    fun elviaRate(feel: String, quick: Boolean) = (VoiceMood.of(feel)?.rate ?: 1f).let { if (quick) it.coerceAtLeast(VoiceMood.MIN_QUICK) else it }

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
class OnlineVoiceGate(private val urgentMax: Double = 600.0, private val urgentWait: Long = 900, private val wait: Long = 1800, private val trust: Boolean = false) {
    private var latency = -1.0; private var blockedUntil = 0L
    fun allow(urgent: Boolean, now: Long) = now >= blockedUntil && (!urgent || latency in 0.0..urgentMax || (trust && latency < 0))
    fun started(ms: Long) { latency = if (latency < 0) ms.toDouble() else latency * 0.6 + ms * 0.4 }
    fun failed(now: Long) { blockedUntil = now + 120_000; latency = -1.0 }
    fun waitMs(urgent: Boolean) = if (urgent) urgentWait else wait
}
