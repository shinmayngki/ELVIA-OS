package elvia.navi.ai

/** 0.2.31 말로 읽어 줄 문장을 자연스럽게: 받침에 맞는 조사, 시각, 걸리는 시간. 순수 Kotlin. */
object Say {
    /** 받침이 있으면 true. 숫자·영문은 읽는 소리 기준 */
    private fun closed(word: String): Boolean {
        val c = word.trimEnd { !it.isLetterOrDigit() }.lastOrNull() ?: return false
        if (c in '가'..'힣') return (c - '가') % 28 != 0
        if (c.isDigit()) return c in "013678"          // 영·일·삼·육·칠·팔
        return c.lowercaseChar() in "lmnr"
    }
    fun eul(w: String) = w + if (closed(w)) "을" else "를"
    fun i(w: String) = w + if (closed(w)) "이" else "가"
    fun eun(w: String) = w + if (closed(w)) "은" else "는"
    /** "오후 3:05" → "오후 3시 5분", "오후 3:00" → "오후 3시" */
    fun clock(t: String): String {
        val m = Regex("(\\d{1,2}):(\\d{2})").find(t) ?: return t
        val min = m.groupValues[2].toInt()
        return t.replaceRange(m.range, "${m.groupValues[1]}시" + if (min == 0) "" else " ${min}분")
    }
    /** 60 → "1시간", 65 → "1시간 5분", 7 → "7분" */
    fun duration(mins: Int): String = if (mins < 60) "${mins}분" else "${mins / 60}시간" + if (mins % 60 == 0) "" else " ${mins % 60}분"
    /** 다음 안내: (30, "우회전", "대학로") → "30미터 앞에서 대학로로 우회전이에요" */
    fun turn(meters: Int, action: String, street: String): String {
        val far = if (meters >= 1000) "${"%.1f".format(meters / 1000.0).removeSuffix(".0")}킬로미터" else "${(meters / 10).coerceAtLeast(1) * 10}미터"
        if (action == "목적지" || action == "경유지") return "$far 앞이 ${action}예요."
        if (action.startsWith("회전교차로")) return "$far 앞 $action${if (closed(action)) "이에요" else "예요"}."
        val to = street.trim().takeIf { it.isNotEmpty() && it.last() in '가'..'힣' && it != action }?.let { val j = (it.last() - '가') % 28; "$it${if (j == 0 || j == 8) "로" else "으로"} " } ?: ""
        return "$far 앞에서 $to$action${if (closed(action)) "이에요" else "예요"}."
    }
    /** 화면 글 "35분 남음" → 말 "35분 남았어요" */
    fun left(shown: String): String = shown.trim().removeSuffix("남음").trim() + " 남았어요"
}
