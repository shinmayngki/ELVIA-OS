package elvia.navi.ai

/**
 * 0.2.44 미리 만들어 둔 안내 목소리. 안내문(말투를 바꾸기 전 원문)을 소리 조각 이름으로 바꾼다.
 * 조각으로 만들 수 없는 말(검색 결과, 장소 이름이 꼭 필요한 대답 등)은 null → 기기 음성이 읽는다.
 * 조각 만드는 법과 글: navi/sound/studio/phrases.py (이름이 같아야 한다)
 */
object StudioVoice {
    /** named: 도로·목적지·경유지 이름을 빼고 말함. 이름을 듣고 싶은 사람은 이 안내를 기기 음성으로 듣는다 */
    data class Plan(val clips: List<String>, val named: Boolean = false)

    private val ORD = listOf("첫", "두", "세", "네", "다섯", "여섯")
    private val ACT: Map<String, String> = linkedMapOf("유턴" to "uturn", "왼쪽 길" to "keepl", "오른쪽 길" to "keepr", "급좌회전" to "sleft", "좌회전" to "left", "왼쪽 방향" to "sll",
        "직진" to "go", "오른쪽 방향" to "slr", "우회전" to "right", "급우회전" to "sright", "목적지" to "dest", "경유지" to "via", "회전교차로" to "ra") +
        ORD.mapIndexed { i, w -> "회전교차로에서 $w 번째 출구" to "ex${i + 1}" } + (1..12).map { "회전교차로에서 ${it}시 방향" to "ck$it" }
    private val acts = ACT.keys.sortedByDescending { it.length }.joinToString("|")
    private val TURN = Regex("^(잠시 후|[\\d.]+(?:미터|킬로미터) 앞에서) (?:([^.]+?) )??($acts)(?:입니다|로 가세요)\\.(?: 이어서 ($acts)입니다\\.)?$")
    private val CAM = Regex("^(\\d+)미터 앞 (어린이보호구역 )?(.+?)입니다(?:\\. 제한속도 (\\d+)킬로미터)?(\\. 속도를 줄이세요)?$")
    private val KIND = mapOf("구간단속 시작 지점" to "secs", "구간단속 종료 지점" to "sece", "신호 단속 카메라" to "sig", "과속 단속 카메라" to "spd", "버스전용차로·갓길 등 통행위반 단속 구간" to "lane", "주정차 단속 구간" to "park", "단속 카메라" to "cam")
    private val ZONES = mapOf("어린이 보호구역" to "z_child", "노인 보호구역" to "z_senior", "장애인 보호구역" to "z_disabled", "보호구역" to "z_any")
    private val FIXED = mapOf(
        "목적지에 도착했습니다. 안내를 종료합니다." to listOf("arrive", "end", "thanks"), "목적지에 도착했습니다." to listOf("arrive"),
        "GPS가 잠깐 끊겼어요." to listOf("gps_lost"), "GPS가 다시 잡혔어요." to listOf("gps_ok"),
        "안내를 시작합니다." to listOf("start"), "경로를 다시 찾았습니다." to listOf("reroute"), "새 경로를 찾지 못했어요. 잠시 후 다시 찾을게요." to listOf("reroute_no", "again"),
        "경로를 찾지 못했어요." to listOf("noroute"), "경로를 계산할 수 없어요." to listOf("nocalc"), "경로를 계산할 수 없어요. 화면 안내를 봐 주세요." to listOf("nocalc", "see"),
        "내 위치를 잡은 뒤에 안내할게요." to listOf("wait_gps"), "목적지 바로 근처예요." to listOf("nearby"), "도로망을 불러오는 중이에요. 잠시 뒤 바로 안내할게요." to listOf("loading", "soon"),
        "더 빠른 길이 있습니다. 화면에서 골라 주세요." to listOf("q_fast", "q_pick"), "목적지에 비가 옵니다." to listOf("d_rain"), "목적지에 눈이 옵니다." to listOf("d_snow"), "목적지 주변 주차장을 화면에 표시했습니다." to listOf("p_near"),
        "두 시간 넘게 운전하셨습니다. 잠시 쉬었다 가세요." to listOf("rest2", "rest_say"), "잠시 쉬었다 가세요." to listOf("rest_say"),
        "네, 그대로 둘게요." to listOf("keep"), "안내 음량입니다." to listOf("vol"), "이 빠르기로 안내할게요." to listOf("rate"), "이 목소리로 안내할게요." to listOf("thisvoice"), "설정을 처음 상태로 되돌렸어요." to listOf("reset"))

    private val WARN = mapOf("과속방지턱이 있습니다" to "w_bump", "철길 건널목이 있습니다" to "w_rail", "왼쪽 급커브에 주의하세요" to "w_curvel", "오른쪽 급커브에 주의하세요" to "w_curver", "사고 다발 구간입니다" to "w_acc",
        "결빙 주의 구간입니다" to "w_ice", "안개 주의 구간입니다" to "w_fog", "낙석 주의 구간입니다" to "w_rock", "급경사 구간입니다" to "w_steep", "야생동물 주의 구간입니다" to "w_animal",
        // 0.2.48
        "정체 구간이 있습니다" to "w_jam", "서행 구간이 있습니다" to "w_slow", "사고 처리 중인 곳이 있습니다" to "w_inc", "도로 공사 구간이 있습니다" to "w_work", "지하차도 침수에 주의하세요" to "w_flood",
        "비가 많이 오는 구간입니다" to "w_rain", "눈이 오는 구간입니다" to "w_snow", "강풍 주의 구간입니다" to "w_wind")

    /** 0.2.46 지하차도·고가도로 */
    private val LEVEL = mapOf("지하차도로 진입" to "u_in", "지하차도 옆길" to "u_side", "고가도로로 진입" to "o_in", "고가도로 옆길" to "o_side")

    /** 있는 조각 전부 */
    val ids: Set<String> = buildSet {
        add("h0"); for (m in 50..950 step 50) add("h$m"); for (m in 1000..2000 step 100) add("h$m"); for (k in 3..10) add("h${k}000")
        for (a in ACT.values) { add("a_$a"); if (a != "dest" && a != "via") add("t_$a") }
        for (k in KIND.values) { add("c_$k"); add("cs_$k") }
        for (n in 10..120 step 10) add("l$n"); for (n in 1..30) add("k$n"); for (n in 30..130 step 5) add("v$n"); for (n in 3..20) add("m$n")
        addAll(ZONES.values); FIXED.values.forEach { addAll(it) }
        addAll(listOf("slow", "sec_in", "sec_over", "sec_out", "start_live", "pre", "pre2", "faster", "via_on", "via_chg", "via_no", "route_chg", "r_rest", "r_shelter", "lnL", "lnR", "lnC", "w_toll", "w_hpg", "tg_hp", "tg_no")); addAll(LEVEL.values); for (n in 1..8) add("ln$n"); for (n in 1..6) add("ln$n${n + 1}"); addAll(WARN.values)
    }

    private fun metres(s: String): Int? = Regex("([\\d.]+)(미터|킬로미터)").find(s)?.let { m -> m.groupValues[1].toDoubleOrNull()?.let { Math.round(if (m.groupValues[2] == "미터") it else it * 1000).toInt() } }

    fun plan(raw: String): Plan? = make(raw.trim())?.takeIf { p -> p.clips.isNotEmpty() && p.clips.all { it in ids } }

    private fun make(s: String): Plan? {
        FIXED[s]?.let { return Plan(it) }
        TURN.matchEntire(s)?.let { m ->
            val (head, street, act, then) = m.destructured
            return Plan(listOfNotNull(if (head == "잠시 후") "h0" else "h${metres(head)}", "a_${ACT[act]}", then.takeIf { it.isNotEmpty() }?.let { "t_${ACT[it]}" }), street.isNotBlank())
        }
        Regex("^(잠시 후|[\\d.]+(?:미터|킬로미터) 앞에서) (${LEVEL.keys.joinToString("|")})입니다\\.(?: 이어서 ($acts)입니다\\.)?$").matchEntire(s)?.let { m -> val (head, what, then) = m.destructured
            return Plan(listOfNotNull(if (head == "잠시 후") "h0" else "h${metres(head)}", LEVEL[what], then.takeIf { it.isNotEmpty() }?.let { "t_${ACT[it]}" })) }
        // 0.2.45 차로와 주의 구간
        Regex("^(?:(\\d), )?(\\d|왼쪽 |오른쪽 |가운데 )차로로 주행하세요\\.$").matchEntire(s)?.let { m -> val (a, b) = m.destructured
            return Plan(listOf("ln" + a + when (b) { "왼쪽 " -> "L"; "오른쪽 " -> "R"; "가운데 " -> "C"; else -> b })) }
        Regex("^(\\d+(?:미터|킬로미터)) 앞 ([^.]+)\\.(?: 약 (\\d+)킬로미터 구간입니다\\.)?$").matchEntire(s)?.let { m -> WARN[m.groupValues[2]]?.let { return Plan(listOfNotNull("h${metres(m.groupValues[1])}", it, m.groupValues[3].takeIf { k -> k.isNotEmpty() && "k$k" in ids }?.let { k -> "k$k" })) } }
        // 0.2.46 요금소
        Regex("^(\\d+(?:미터|킬로미터)) 앞 (하이패스 전용 )?요금소가 있습니다\\.(?: (하이패스|일반) 차로를 이용하세요\\.)?$").matchEntire(s)?.let { m -> val (d, only, lane) = m.destructured
            return Plan(listOfNotNull("h${metres(d)}", if (only.isEmpty()) "w_toll" else "w_hpg", when (lane) { "하이패스" -> "tg_hp"; "일반" -> "tg_no"; else -> null })) }
        CAM.matchEntire(s)?.let { m ->
            val (d, school, kind, limit, slow) = m.destructured
            return Plan(listOfNotNull("h$d", (if (school.isEmpty()) "c_" else "cs_") + (KIND[kind] ?: return null), limit.takeIf { it.isNotEmpty() }?.let { "l$it" }, "slow".takeIf { slow.isNotEmpty() }))
        }
        Regex("^제한속도 (\\d+)킬로미터\\. 속도를 줄이세요\\.$").matchEntire(s)?.let { return Plan(listOf("l${it.groupValues[1]}", "slow")) }
        Regex("^(.*보호구역)입니다\\. 속도를 줄여 주세요\\.$").matchEntire(s)?.let { m -> return Plan(listOf(ZONES[m.groupValues[1]] ?: return null, "slow")) }
        Regex("^구간단속을 시작합니다\\. 제한속도 (\\d+)킬로미터(?:, 약 (\\d+)킬로미터 구간입니다\\.)?$").matchEntire(s)?.let { m ->
            val k = m.groupValues[2]; return Plan(listOfNotNull("sec_in", "l${m.groupValues[1]}", if (k.isEmpty() || "k$k" !in ids) null else "k$k")) }   // 30km가 넘는 구간은 길이를 화면으로만
        Regex("^구간 평균 속도가 약 \\d+킬로미터예요\\. 속도를 줄여 주세요\\.$").matchEntire(s)?.let { return Plan(listOf("sec_over", "slow")) }   // 정확한 숫자는 화면에
        Regex("^구간단속이 끝났어요\\. 평균 속도는 약 (\\d+)킬로미터예요\\.$").matchEntire(s)?.let { m ->
            val v = "v${Math.round(m.groupValues[1].toInt() / 5.0) * 5}"; return Plan(listOfNotNull("sec_out", v.takeIf { it in ids })) }
        Regex("^교통 상황이 바뀌어 (\\d+)분 빠른 길로 바꿨어요\\.$").matchEntire(s)?.let { m -> return Plan(listOf("m${m.groupValues[1]}".takeIf { it in ids } ?: "faster")) }
        Regex("^(\\d+(?:미터|킬로미터)) 앞에 (.+?)[이가] 있어요\\.$").matchEntire(s)?.let { m ->
            val what = if ("쉼터" in m.groupValues[2]) "r_shelter" else if ("휴게소" in m.groupValues[2]) "r_rest" else return null
            return Plan(listOf("h${metres(m.groupValues[1])}", what), true) }
        if (Regex("^.+까지 실시간 교통 정보로 안내를 시작합니다\\.$").matches(s)) return Plan(listOf("start_live"), true)
        if (Regex("^.+까지 안내를 시작합니다\\.$").matches(s)) return Plan(listOf("start"), true)
        if (Regex("^.+까지 .+ 걸려요\\. 잠시 뒤 안내를 시작할게요\\.$").matches(s)) return Plan(listOf("pre", "pre2"), true)
        if (Regex("^.+[을를] 경유하는 경로를 찾지 못했어요\\.$").matches(s)) return Plan(listOf("via_no"), true)
        if (Regex("^.+[을를] 경유합니다\\.$").matches(s)) return Plan(listOf("via_on"), true)
        if (Regex("^들를 곳을 .+ 바꿨어요\\.$").matches(s)) return Plan(listOf("via_chg"), true)
        if (Regex("^.+ 경로로 안내합니다\\.$").matches(s)) return Plan(listOf("route_chg"))
        return null
    }

    /** 이 조각 뒤에서 쉬는 시간(ms): "300미터 앞," 뒤는 짧게, 문장 사이는 조금 길게 */
    fun restAfter(id: String) = if (id.length > 1 && id[0] == 'h' && id[1].isDigit()) 110 else 260
}
