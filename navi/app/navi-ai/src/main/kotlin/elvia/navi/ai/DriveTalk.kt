package elvia.navi.ai

/** 달리면서 내비에 하는 말 (목적지 검색이 아닌 것). 비서가 넘겨준 말과 내비 마이크로 들은 말에 똑같이 쓴다. */
sealed class DriveAction {
    data object Stop : DriveAction()
    /** 다른 경로 비교 화면 */
    data object Options : DriveAction()
    /** 0.2.48 앞쪽 도로 CCTV 보기·닫기 */
    data class Cctv(val on: Boolean) : DriveAction()
    /** 가는 길과 목적지의 날씨 */
    data object Sky : DriveAction()
    data class Zoom(val steps: Int) : DriveAction()
    data class View(val mode: ViewMode) : DriveAction()
    /** level 0~100, change는 한 단계 위아래, on은 껐다가 다시 켜기 */
    data class Volume(val warning: Boolean, val change: Int? = null, val level: Int? = null, val on: Boolean = false) : DriveAction()
    data class Ask(val what: Question) : DriveAction()
    /** 가는 길에 들르기. query가 비면 검색창만 엶 */
    data class Via(val query: String) : DriveAction()
}

object DriveTalk {
    private const val P = "(?:을|를|은|는|이|가|좀|더|조금|조금만|만)*"
    private const val END = "(?:해|해줘|해주세요|줘|주세요|줄래|요|봐)*"
    private val MAP = "(?:지도|화면|내비|네비)?"

    /** "주유소 들렀다 대전역 가자" → (주유소, 대전역). 목적지까지 함께 말한 게 아니면 null. */
    fun stopThenGo(heard: String): Pair<String, String>? {
        val s = Tidy.tidy(heard).replace(Regex("^(?:헤이\\s*)?엘비아[,\\s]*"), "")
        val m = Regex("^(?:가는\\s*길에|가다가|중간에|먼저)?\\s*(.{2,20}?)(?:에|을|를)?\\s*(?:들렀다가?|들렸다가?|들러서|거쳐서?|경유해서)\\s+(.{1,30}?)(?:으로|로|까지|에)?\\s*(?:가자|가\\s*줘|갈래|(?:길\\s*)?안내해\\s*(?:줘|주세요)?|출발|데려다\\s*줘)[.!?]*$").find(s) ?: return null
        val stop = m.groupValues[1].trim(); val to = m.groupValues[2].trim()
        return if (stop.isEmpty() || to.isEmpty()) null else stop to to
    }

    fun parse(said: String): DriveAction? {
        val heard = Tidy.tidy(said)
        val c = heard.lowercase().replace(Regex("[\\s?!.,~]"), "").replace(Regex("^(?:헤이)?(?:엘비아|코코야?)"), "").replace(Regex("^음성안내(?:소리)?"), "안내음성")   // 0.2.33 "음성 안내 꺼 줘"
        if (c.isEmpty() || c.length > 40) return null
        fun m(r: String) = Regex("^(?:$r)$").matches(c)

        if (m("(?:지금|이제|현재)?(?:길안내|경로안내|안내|경로|내비|네비|목적지)$P(?:취소|종료|중지|그만|꺼|끄|멈춰|끝내)(?:하기|기|해)?$END")) return DriveAction.Stop
        if (m("(?:경로|길)${P}다시(?:찾아|탐색|검색|안내)$END") || m("(?:경로)?재탐색$END") ||
            m("(?:다른|딴|빠른|더빠른|안막히는)(?:길|경로|도로)(?:로|으로)?$P(?:가|가자|안내|찾아|알려|보여|바꿔|탐색|없어|있어)?$END") ||
            m("(?:무료도로|무료길|통행료없는(?:길|도로)|유료도로(?:말고|피해서))(?:로|으로)?(?:가|가자|안내|바꿔|찾아)?$END")) return DriveAction.Options

        if (m("(?:앞쪽|앞에|앞|도로|주변|근처)*(?:도로)?(?:cctv|씨씨티비|시시티비|씨씨티브이)$P(?:영상|화면)?$P(?:보여|켜|틀어|봐|보기|열어)?$END")) return DriveAction.Cctv(true)
        if (m("(?:도로)?(?:cctv|씨씨티비|시시티비|씨씨티브이)$P(?:영상|화면)?$P(?:꺼|닫아|그만|치워)$END")) return DriveAction.Cctv(false)
        if (m("(?:목적지|도착지|가는길|거기)(?:에|의)?${P}날씨${P}(?:어때|어떄|어떤가|알려|말해|어떻게돼|어떨까)?(?:요)?$END")) return DriveAction.Sky
        if (m("지도$P(?:확대|크게|키워|가까이)$END") || m("확대$END")) return DriveAction.Zoom(1)
        if (m("지도$P(?:축소|작게|줄여|멀리)$END") || m("축소$END")) return DriveAction.Zoom(-1)
        val view = "(?:지도|모드|화면)?$P(?:로|으로)?(?:바꿔|보여|변경|전환|켜|봐|보기|고정)?$END"
        if (m("$MAP$P(?:3d|삼디|쓰리디|입체)$view")) return DriveAction.View(ViewMode.DRIVE_3D)
        if (m("$MAP$P(?:2d|이디|투디|평면)$view")) return DriveAction.View(ViewMode.HEADING_UP_2D)
        if (m("$MAP$P(?:정북|북쪽(?:이|을)?(?:위|위로|고정))$view")) return DriveAction.View(ViewMode.NORTH_UP_2D)

        Regex("^(?:내비|네비|코코)?(안내|경고)?(?:음성|소리|음량|볼륨|목소리|음)$P(.+)$").find(c)?.takeIf { Regex("^(?:내비|네비|코코|안내|경고|소리|볼륨|음량)").containsMatchIn(c) }?.let { r ->
            val warn = r.groupValues[1] == "경고"; val a = r.groupValues[2]
            fun t(x: String) = Regex("^(?:$x)$END$").matches(a)
            Regex("^(\\d{1,3})(?:%|퍼센트)?(?:로|으로)?(?:맞춰|설정|올려|내려)?$END$").find(a)?.let { return DriveAction.Volume(warn, level = it.groupValues[1].toInt().coerceIn(0, 100)) }
            if (t("꺼|끄기|음소거|없애")) return DriveAction.Volume(warn, level = 0)
            if (t("켜|켜기|다시켜")) return DriveAction.Volume(warn, on = true)
            if (t("키워|크게|올려|높여")) return DriveAction.Volume(warn, change = 1)
            if (t("줄여|작게|낮춰|내려")) return DriveAction.Volume(warn, change = -1)
        }

        val tail = "(?:야|이야|예요|이에요|인가요|지|알려|말해|돼|되|어|아|나|요)*$END"
        if (m("(?:앞으로|목적지까지|도착까지|지금)?(?:얼마나|몇분|몇시간|시간얼마나|시간이얼마나)(?:더)?(?:남았|걸려|걸리|가야)$tail") || m("(?:남은|걸리는)시간$P(?:얼마|몇분)?$tail")) return DriveAction.Ask(Question.REMAINING_TIME)
        if (m("(?:언제|몇시에|몇시쯤)(?:쯤)?도착$P(?:해|하|할까|예정)?$tail") || m("도착(?:예정)?시간$P(?:언제|몇시|얼마)?$tail")) return DriveAction.Ask(Question.ARRIVAL_TIME)
        if (m("남은거리$P(?:얼마|몇(?:키로|킬로|km))?$tail") || m("(?:앞으로|목적지까지)?몇(?:키로|킬로|킬로미터|km)(?:나|더)?(?:남았|가야)$tail")) return DriveAction.Ask(Question.REMAINING_DISTANCE)
        if (m("(?:지금|여기|이도로|이길)?제한속도$P(?:얼마|몇(?:키로|킬로|km)?)?$tail")) return DriveAction.Ask(Question.SPEED_LIMIT)
        if (m("(?:다음|가까운)휴게소(?:까지)?$P(?:얼마나|몇(?:키로|킬로|km|분)|어디)?(?:남았|걸려|있)?$tail")) return DriveAction.Ask(Question.NEXT_REST_AREA)

        if (m("(?:이번|다음)(?:에|에는|엔|신호|신호등|교차로|사거리)*(?:에서|은|는)?(?:어디로|어느쪽으로)가(?:야)?$tail") || m("다음안내$P(?:뭐)?$tail") ||
            m("(?:이제|여기서)(?:어디로|어느쪽으로)가(?:야)?$tail")) return DriveAction.Ask(Question.NEXT_TURN)

        if (m("(?:경유지|들를곳|경유)$P(?:추가|넣어|검색)?$END")) return DriveAction.Via("")
        // "가는 길에 주유소 들러 줘", "중간에 서울역 들렀다 가자"
        val via = Regex("^(?:가는\\s*길에|중간에|가다가)\\s*(.+?)(?:을|를|에|에서)?\\s*(?:좀\\s*)?(?:들러|들렀다|들렸다|들려|경유)\\s*(?:해|가자|가|줘|주세요|\\s)*[.!?]*$").find(heard.trim().replace(Regex("^(?:헤이\\s*)?엘비아[,\\s]*"), ""))
            ?: Regex("^(.+?)(?:을|를|에)?\\s*(?:경유해|경유지로|들렀다|들렸다)\\s*(?:해|추가해|가자|가|줘|주세요|\\s)*[.!?]*$").find(heard.trim())?.takeIf { !Regex("집|회사").containsMatchIn(heard) }
        return via?.let { DriveAction.Via(it.groupValues[1].trim()) }
    }
}
