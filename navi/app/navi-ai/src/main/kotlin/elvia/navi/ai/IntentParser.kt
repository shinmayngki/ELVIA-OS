package elvia.navi.ai

/**
 * 인터넷 없이 동작하는 한국어 내비 명령 해석기 (규칙 기반).
 * 해석하지 못한 말은 Unknown으로 돌려 ELVIA AI Master(외부 AI)에 넘길지 결정한다.
 */
object IntentParser {

    private val categoryWords: List<Pair<PlaceCategory, List<String>>> = listOf(
        PlaceCategory.CHARGING to listOf("충전소", "충전기", "전기차 충전", "충전"),
        PlaceCategory.FUEL to listOf("주유소", "기름", "주유", "lpg", "엘피지"),
        PlaceCategory.PARKING to listOf("주차장", "주차"),
        PlaceCategory.REST_AREA to listOf("휴게소", "졸음쉼터", "쉼터"),
        PlaceCategory.CAFE to listOf("카페", "커피"),
        PlaceCategory.RESTAURANT to listOf("음식점", "식당", "밥집", "맛집", "밥 먹을"),
        PlaceCategory.CONVENIENCE to listOf("편의점"),
        PlaceCategory.PHARMACY to listOf("약국"),
        PlaceCategory.HOSPITAL to listOf("병원", "응급실"),
        PlaceCategory.TOILET to listOf("화장실"),
        PlaceCategory.CAR_WASH to listOf("세차장", "세차"),
    )

    private val goWords = listOf("가자", "가 줘", "가줘", "가고 싶", "안내해", "안내 해", "길 찾아", "길찾아", "가는 길", "로 가", "으로 가", "출발")
    private val findWords = listOf("찾아", "검색", "어디", "알려", "있어", "보여")

    fun parse(raw: String): NaviCommand {
        val t = normalize(raw)
        if (t.isBlank()) return NaviCommand.Unknown(raw)

        // 안내 종료 / 재탐색
        if (has(t, "안내 종료", "안내 꺼", "안내 그만", "길안내 종료", "안내 취소", "내비 꺼", "안내 중지", "그만 안내")) return NaviCommand.CancelGuidance
        if (has(t, "다시 탐색", "재탐색", "경로 다시", "다른 길", "다른 경로", "경로 바꿔", "빠른 길")) return NaviCommand.Reroute

        // 보기 모드
        if (has(t, "3d", "쓰리디", "입체")) return NaviCommand.SetViewMode(ViewMode.DRIVE_3D)
        if (has(t, "북쪽", "정북")) return NaviCommand.SetViewMode(ViewMode.NORTH_UP_2D)
        if (has(t, "2d", "투디", "평면", "진행 방향")) return NaviCommand.SetViewMode(ViewMode.HEADING_UP_2D)

        // 카메라 안내 거리: "고속에서 카메라 700미터 앞에서 알려 줘", "카메라 안내 오백 미터로"
        if (has(t, "카메라", "단속")) {
            val m = meters(t)
            if (m != null) {
                val band = when { has(t, "저속", "천천히") -> "저속"; has(t, "고속", "빠를") -> "고속"; has(t, "보통", "중속") -> "보통"; else -> null }
                return NaviCommand.SetCameraDistance(band, m)
            }
        }

        // 볼륨
        if (has(t, "소리", "볼륨", "음량", "목소리", "경고음", "안내음")) {
            val target = if (has(t, "경고")) VolumeTarget.WARNING else VolumeTarget.GUIDANCE
            val level = Regex("(\\d+)\\s*(%|퍼센트|단계)?").find(t)?.groupValues?.get(1)?.toIntOrNull()
            val change = when { has(t, "키워", "크게", "올려", "높여") -> +1; has(t, "줄여", "작게", "낮춰", "내려") -> -1; else -> null }
            if (level != null || change != null) return NaviCommand.SetVolume(target, change, level)
        }

        // 질문
        if (has(t, "얼마나 남", "몇 분", "남은 시간", "언제 도착", "도착 시간", "몇 시에 도착")) {
            return NaviCommand.Ask(if (has(t, "몇 시", "도착 시간", "언제")) Question.ARRIVAL_TIME else Question.REMAINING_TIME)
        }
        if (has(t, "몇 킬로", "남은 거리", "얼마나 멀")) return NaviCommand.Ask(Question.REMAINING_DISTANCE)
        if (has(t, "다음 휴게소")) return NaviCommand.Ask(Question.NEXT_REST_AREA)
        if (has(t, "여기 어디", "지금 어디", "현재 위치")) return NaviCommand.Ask(Question.CURRENT_LOCATION)
        if (has(t, "제한 속도", "제한속도", "몇 킬로까지")) return NaviCommand.Ask(Question.SPEED_LIMIT)

        // 즐겨찾기 저장: "여기 즐겨찾기 해 줘", "여기를 회사로 저장"
        if (has(t, "저장", "즐겨찾기 해", "즐겨찾기 추가", "등록해")) {
            val name = when { has(t, "집") -> "집"; has(t, "회사", "직장") -> "회사"; else -> Regex("여기\\s*(를|을)?\\s*(.+?)(으로|로)\\s*(저장|등록)").find(t)?.groupValues?.get(2)?.trim() ?: "즐겨찾기" }
            return NaviCommand.SaveCurrentAs(name)
        }

        val cat = categoryWords.firstOrNull { (_, ws) -> ws.any { it in t } }?.first

        // 경유지: "가는 길에 주유소 들러 줘"
        if (has(t, "경유", "들렀다", "들러", "중간에", "가는 길에", "들렸다")) {
            return NaviCommand.AddWaypoint(cat, if (cat == null) stripCommand(t) else null)
        }

        // 집·회사
        if (Regex("(^|\\s)(우리\\s*)?집(으로|에)?(\\s|$)").containsMatchIn(t) && (goWords.any { it in t } || t.endsWith("집"))) return NaviCommand.GoHome
        if (has(t, "회사", "직장", "출근") && (goWords.any { it in t } || has(t, "출근"))) return NaviCommand.GoWork

        // 주변 검색
        if (cat != null && (findWords.any { it in t } || goWords.any { it in t } || has(t, "가까운", "근처", "주변", "제일 싼", "싼"))) {
            return NaviCommand.SearchNearby(cat)
        }

        // 즐겨찾기 이름으로 가기: "즐겨찾기 엄마집 가자"
        Regex("즐겨찾기\\s*(.+?)\\s*(으로|로|에)?\\s*(가자|가 줘|가줘|안내)").find(t)?.let { return NaviCommand.GoFavorite(it.groupValues[1].trim()) }

        // 일반 목적지: "서울역 가자", "강남역으로 안내해 줘"
        if (goWords.any { it in t }) {
            val q = stripCommand(t)
            if (q.isNotBlank()) return NaviCommand.SearchPlace(q)
        }
        return NaviCommand.Unknown(raw)
    }

    private fun stripCommand(t: String): String {
        var q = t
        listOf("엘비아", "elvia", "가는 길에", "중간에", "경유지로", "경유해서", "들렀다 가", "들러 줘", "들러줘", "들렀다가",
            "으로 안내해 줘", "로 안내해 줘", "안내해 줘", "안내해줘", "안내 해 줘", "으로 가자", "로 가자", "에 가자", "가자",
            "으로 가 줘", "로 가 줘", "가 줘", "가줘", "길 찾아 줘", "길찾아줘", "가는 길", "출발", "좀", "추가해 줘", "추가").forEach { q = q.replace(it, " ") }
        return q.replace(Regex("\\s+"), " ").trim().removeSuffix("으로").removeSuffix("로").trim()
    }

    private fun has(t: String, vararg ws: String) = ws.any { it in t }

    fun normalize(s: String): String = s.lowercase().replace(Regex("[?!.,~]"), " ")
        .replace("주세요", "줘").replace("줄래", "줘").replace("해줘", "해 줘").replace(Regex("\\s+"), " ").trim()

    /** "500미터", "오백 미터", "1킬로", "1.5km", "천 미터" → 미터 */
    fun meters(t: String): Int? {
        Regex("(\\d+(?:\\.\\d+)?)\\s*(km|킬로)").find(t)?.let { return (it.groupValues[1].toDouble() * 1000).toInt() }
        Regex("(\\d+)\\s*(m|미터)").find(t)?.let { return it.groupValues[1].toInt() }
        Regex("([일이삼사오육칠팔구십백천]+)\\s*(미터|m)").find(t)?.let { return koreanNumber(it.groupValues[1]) }
        Regex("([일이삼사오육칠팔구]?)\\s*킬로").find(t)?.let { val n = koreanNumber(it.groupValues[1].ifEmpty { "일" }); if (n != null) return n * 1000 }
        return null
    }

    fun koreanNumber(s: String): Int? {
        val digit = mapOf('일' to 1, '이' to 2, '삼' to 3, '사' to 4, '오' to 5, '육' to 6, '칠' to 7, '팔' to 8, '구' to 9)
        val unit = mapOf('십' to 10, '백' to 100, '천' to 1000)
        var total = 0; var cur = 0
        for (c in s) {
            when (c) {
                in digit -> cur = digit[c]!!
                in unit -> { total += (if (cur == 0) 1 else cur) * unit[c]!!; cur = 0 }
                else -> return null
            }
        }
        return (total + cur).takeIf { it > 0 }
    }
}
