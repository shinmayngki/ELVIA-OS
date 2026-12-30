package kr.elvia.navi

/** 음성 목적지 문장 → 검색어. "강남역으로 가자", "서울역 길 안내해 줘", "스타벅스 검색해 줘" → 장소 이름만 남긴다. */
object VoiceDest {
    private val TAIL = Regex(
        "\\s*(까지|으로|로|에)?\\s*(좀\\s*)?(가자|가 줘|가줘|가주세요|가 주세요|갈래|가고 싶어|가는 길|가는길|길\\s*안내(해\\s*줘|해주세요|해 주세요|해줘)?|안내(해\\s*줘|해주세요|해 주세요|해줘|시작)?|경로(\\s*안내)?(\\s*해\\s*줘)?|검색(해\\s*줘|해주세요|해 주세요|해줘)?|찾아(\\s*줘|주세요| 주세요)?|어디(야|있어)?|알려\\s*줘|데려다\\s*(줘|주세요|줄래))\\s*[.?!]*$"
    )
    private val HEAD = Regex("^(엘비아|헤이\\s*엘비아|내비|네비)[,\\s]*")

    /** 0.2.7: 받아쓰기가 끝 '줘'를 '져·죠·조'로 옮긴 경우("편의점 찾아죠", "부산역 가죠") → '줘'로 바로잡은 뒤 꼬리를 뗀다. */
    private val ENDING = Regex("(가|찾아|안내해|해|데려다|검색해|알려)\\s?(져|죠|조)\\s*[.?!]*$")

    private val FILLER = Regex("(?:음+|어+|아+|네+|예|응+|그래|아니|아니야|아니요|저기|그|뭐|글쎄|잠깐만?)")
    fun parse(heard: String): String {
        var s = heard.trim().replace(HEAD, "").replace(ENDING, "$1줘")
        repeat(3) { s = s.replace(TAIL, "").trim() }
        s = s.replace(Regex("(까지|으로)$"), "").trim()
        if (FILLER.matches(s)) return ""   // 0.2.23 "음", "네"를 장소로 찾지 않게
        return s
    }

    /** 0.2.7: '편의점'·'약국'처럼 종류만 찾으면 인터넷 검색이 전국 아무 곳이나 주던 것 → 지금 주소의 시·구를 붙여 근처에서 찾는다("서울 중구 편의점"). */
    private val KIND = Regex("^(?:근처|주변|가까운)?\\s*(편의점|약국|응급실|동물병원|병원|치과|한의원|안과|소아과|카페|커피숍|은행|ATM|대형마트|마트|식당|음식점|맛집|화장실|세차장|정비소|카센터|경찰서|파출소|소방서|우체국|주민센터|호텔|모텔|숙소|공원|빵집|제과점|치킨집|피자집|서점|다이소|올리브영|스타벅스|맥도날드|버거킹|롯데리아|이디야|투썸플레이스|메가커피|빽다방|이마트24|이마트|홈플러스|롯데마트|코스트코|CU|GS25|세븐일레븐|PC방|노래방|미용실|세탁소|꽃집|헬스장|목욕탕|찜질방|전기차충전소|충전소|주유소|주차장|휴게소|졸음쉼터)$", RegexOption.IGNORE_CASE)
    fun kind(query: String): String? = KIND.find(query.trim())?.groupValues?.get(1)
    fun nearbyQuery(query: String, addr: String): String {
        val k = kind(query) ?: return query
        val area = addr.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.take(2).joinToString(" ")
        return if (area.isBlank()) k else "$area $k"
    }

    private val NATIVE = listOf("첫", "두", "세", "네", "다섯", "여섯")
    private val COUNT = listOf("하나", "둘", "셋", "넷", "다섯", "여섯")
    private val SINO = listOf("일", "이", "삼", "사", "오", "육")
    val WORD = listOf("첫 번째", "두 번째", "세 번째", "네 번째", "다섯 번째", "여섯 번째")

    /** "첫 번째", "2번", "세 번째 거", "마지막", 또는 장소 이름 → 0부터 시작하는 번호. 모르면 -1, 취소면 -2. */
    fun choice(heard: String, names: List<String>): Int {
        val s = heard.replace(Regex("[\\s.?!]"), "")
        if (s.isEmpty()) return -1
        if (Regex("취소|그만|아니야|아니요|됐어").containsMatchIn(s)) return -2
        val n = names.size
        fun ok(i: Int) = if (i in 0 until n) i else -1
        if (Regex("^(처음|맨위|맨앞)").containsMatchIn(s)) return ok(0)
        if (s.startsWith("마지막")) return ok(n - 1)
        Regex("^(\\d)").find(s)?.let { return ok(it.value.toInt() - 1) }
        NATIVE.forEachIndexed { i, w -> if (s.startsWith(w + "번째") || s.startsWith(w + "째")) return ok(i) }
        SINO.forEachIndexed { i, w -> if (s.startsWith(w + "번")) return ok(i) }
        COUNT.forEachIndexed { i, w -> if (s == w || s.startsWith(w + "번") || s.startsWith(w + "요")) return ok(i) }
        val byName = names.indexOfFirst { val k = it.replace(" ", ""); k.isNotEmpty() && (s.contains(k) || (s.length >= 2 && k.startsWith(s))) }
        return byName
    }

    /** "강남역" → "강남역으로", "서울" → "서울로" (ㄹ 받침은 "로"). */
    fun towards(name: String): String {
        val c = name.trim().lastOrNull() ?: return name
        if (c !in '가'..'힣') return "$name(으)로"
        val jong = (c - '가') % 28
        return if (jong == 0 || jong == 8) "${name}로" else "${name}으로"
    }

    /** 선택 호출어 "코코"("코코야", "헤이 코코", "COCO"도 받는다. "코코아"·"코코넛"처럼 낱말의 일부면 무시). 없으면 null, 있으면 그 뒤에 이어 말한 부분("" = 호출만).
     *  "내비야"는 비서 호출어 "엘비아"와 끝소리가 같아 서로 잘못 깨울 수 있어 쓰지 않는다. */
    private val WAKE = Regex("(?i)(헤이\\s*)?(코코|coco)(야)?(?![가-힣a-z])")
    fun wake(heard: String): String? {
        val m = WAKE.find(heard) ?: return null
        return heard.substring(m.range.last + 1).trim().trimStart(',', '.', ' ')
    }
}
