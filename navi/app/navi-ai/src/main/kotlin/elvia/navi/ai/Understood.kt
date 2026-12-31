package elvia.navi.ai

/** 0.2.34 명령 이해 AI의 결과를 내비가 할 일로. 규칙(DriveTalk·IntentParser)이 모르는 말에만 쓴다. */
sealed class Understood {
    /** 내비가 이미 아는 문장으로 바꿔 실행 */
    data class Say(val command: String, val label: String = "", val place: String = "") : Understood()
    /** 애매함: "이 말씀이세요?"라고 묻고 "응"이면 실행 */
    data class Ask(val command: String, val label: String) : Understood()
    /** 이 이름(종류)으로 장소 찾기 */
    data class Find(val query: String) : Understood()
    /** 음악·날씨처럼 비서가 할 일 */
    data object Assistant : Understood()
    /** "안내 음성 끄지 말고 놔둬": 아무것도 하지 않음 */
    data object Keep : Understood()

    companion object {
        const val RUN = 0.90f; const val FIND = 0.60f; const val ASK = 0.50f
        /** 장소 이름도 명령도 아닌 말: 바로 검색하지 않고 묻는다 */
        const val CHAT = "none"
        private val SAY = mapOf("reroute" to "다른 경로로 가자", "zoom_in" to "지도 확대해 줘", "zoom_out" to "지도 축소해 줘", "view_3d" to "지도 3D로 바꿔 줘", "view_2d" to "지도 2D로 바꿔 줘", "view_north" to "지도 북쪽이 위로 고정해 줘",
            "guide_up" to "안내 음성 키워 줘", "guide_down" to "안내 음성 줄여 줘", "guide_off" to "안내 음성 꺼 줘", "guide_on" to "안내 음성 켜 줘", "warn_up" to "경고음 키워 줘", "warn_down" to "경고음 줄여 줘", "warn_off" to "경고음 꺼 줘", "warn_on" to "경고음 켜 줘",
            "ask_time" to "얼마나 남았어", "ask_eta" to "언제 도착해", "ask_dist" to "몇 킬로 남았어", "ask_limit" to "제한속도 얼마야", "ask_rest" to "다음 휴게소 얼마나 남았어", "ask_turn" to "다음 안내 뭐야",
            "go_home" to "집으로 가자", "go_work" to "회사로 가자", "nav_end" to "안내 종료해 줘")
        private val FIND_KIND = mapOf("near_food" to "식당", "near_cafe" to "카페", "near_gas" to "주유소", "near_toilet" to "화장실", "near_pharmacy" to "약국", "near_parking" to "주차장", "near_repair" to "정비소", "near_hospital" to "병원",
            "near_charge" to "충전소", "near_store" to "편의점", "near_rest" to "휴게소", "near_wash" to "세차장")
        private val OTHERS = setOf("vol_up", "vol_down", "mute", "next", "prev", "play", "stop", "what_song", "play_query", "weather_today", "weather_tomorrow", "dust", "schedule", "news", "memo_add", "memo_show", "alarm", "timer", "call", "open_app", "youtube", "screen_dark", "screen_bright")
        private val ASKING = Regex("얼마나|얼마(?!\\s?(?:없|안|못|전|남지))|언제|몇\\s?(?:시|분|킬로|키로)|왜 |어떻게|뭐가")
        private val OTHERS_HOME = Regex("(?:엄마|아빠|어머니|어머님|아버지|아버님|부모님|할머니|할아버지|장모님|장인|처가|시댁|친정|친구|누나|언니|오빠|동생|이모|삼촌|고모|선생님|사장님|형|[가-힣]{1,3}네)\\s?(?:네\\s?)?집")
        /** 넓은 종류로 바꾸면 잃는 이름은 그대로 */
        private val NAMED = Regex("스타벅스|투썸(?:플레이스)?|이디야|메가\\s?커피|빽다방|컴포즈|할리스|파리바게[뜨트]|뚜레쥬르|맥도날드|버거킹|롯데리아|맛집|국밥집|고깃집|중국집|분식집|칼국수집|냉면집|횟집|초밥집|빵집|이마트|홈플러스|롯데마트|코스트코|다이소|마트|시장|응급실|소아과|치과|안과|내과|이비인후과|피부과|정형외과|한의원|동물\\s?병원|졸음\\s?쉼터|공영\\s?주차장|셀프\\s?세차장|전기차\\s?충전소|블루핸즈|오토큐|타이어\\s?(?:가게|집)|카센터|셀프\\s?주유소")
        private val LEAVE = Regex("[가-힣]지\\s?(?:마|말고|말아|마요|마세요|말아요|말라)(?:\\s|$|[요줘])")
        private val SWITCH = Regex("(?:끄|바꾸|줄이|키우|올리|내리|멈추|종료하|취소하|없애|건드리)지\\s?(?:마|말)")
        private val BUT = Regex("말고 .*(?:켜|꺼|키워|올려|내려|줄여|바꿔|낮춰|높여)")
        private fun keep(label: String, sure: Float, heard: String) = label == CHAT && sure >= RUN && LEAVE.containsMatchIn(heard) ||
            Regex("nav_end|guide_.*|warn_.*|reroute|zoom_.*|view_.*").matches(label) && SWITCH.containsMatchIn(heard) && !BUT.containsMatchIn(heard)
        val commands: Collection<String> get() = SAY.values

        /** null이면 원래대로 장소 검색 */
        fun of(label: String, slot: String, sure: Float, heard: String): Understood? {
            var s = slot.replace(Regex("[^가-힣A-Za-z0-9 .&'()-]"), "").trim()
            if (label == "nav_to" && Regex(".*[일이삼사오육칠팔구십백]").matches(s) && (slot + "이로") in heard) s += "이"   // "테헤란로 백오십이로": 번지 끝의 이
            if (keep(label, sure, heard)) return Keep
            FIND_KIND[label]?.let { k ->
                if (sure < FIND) return null
                if (ASKING.containsMatchIn(heard)) return null   // "엔진오일 언제 갈아야 돼"는 장소가 아니라 물음
                return Find(NAMED.find(heard)?.value?.replace(" ", "") ?: if ("쉼터" in heard) "졸음쉼터" else k)
            }
            if (label == "go_home" && OTHERS_HOME.containsMatchIn(heard)) return null   // "어머니 집으로 가자"는 우리 집이 아님
            if (label == "nav_to") return if (!ASKING.containsMatchIn(heard) && sure >= FIND && s.length >= 2) Find(s) else null
            if (sure < ASK) return null
            if (label == CHAT) return if (sure >= RUN && heard.trim().split(Regex("\\s+")).size >= 3) Ask("", CHAT) else null
            fun go(c: String) = if (sure >= RUN && label != "nav_end") Say(c, label, if (label == "via") s else "") else Ask(c, label)   // 안내 끝내기는 늘 먼저 묻는다
            if (label == "via") return if (s.isEmpty()) null else go("가는 길에 $s 들러 줘")
            // 안내를 끝내는 것은 안내 이야기일 때만
            if (label == "nav_end" && !Regex("안내|내비|네비|경로|목적지|길|도착|다 왔").containsMatchIn(heard)) return null
            SAY[label]?.let { return go(it) }
            return if (label in OTHERS && sure >= RUN) Assistant else null
        }
        /** 되물은 뒤의 대답: true 맞음, false 아님, null 다른 말 */
        fun answer(heard: String): Boolean? {
            val c = heard.replace(Regex("[^가-힣]"), "")
            return if (Regex("(?:응|어|네|예|넵|맞아|맞아요|맞습니다|그래|그래요|좋아|해|해줘|그렇게해줘|응맞아|네맞아요|응해줘|네해주세요|오케이)+").matches(c)) true
            else if (Regex("(?:아니|아니야|아니요|아냐|아뇨|됐어|취소|그만|아니됐어|하지마)+").matches(c)) false else null
        }
        /** 띄어쓰기·부호만 다른 같은 말은 같게 */
        fun same(s: String) = s.lowercase().replace(Regex("[^가-힣a-z0-9]"), "")

    }
}
