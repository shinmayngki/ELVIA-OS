package elvia.navi.ai

/** 0.2.23 존댓말 꼬리와 평소 말투를 내비가 아는 문장으로. 전에는 "대전역 갑시다"를 통째로 장소 이름으로 찾았다. */
object Tidy {
    private val HEAD = Regex("^(?:내비|네비|내비게이션|네비게이션)(?:로|에서|에)\\s+")
    private val PLEASE = Regex("주\\s*(?:실래|시겠어|시겠습니까|십시오|시죠|세|셔|실\\s*수\\s*있(?:어|나|을까|습니까))요?$|(?:줄래|줘|줄\\s*수\\s*있(?:어|을까|니|나))요?$")
    private val GO = Regex("^(.{2,30}?)(?:으로|로|까지|에)?\\s*(?:갑시다|가봅시다|가야\\s*(?:돼|되|해|지|겠다|겠어)|가고\\s*싶(?:어|다)|(?<!어떻게\\s)가요|갈까|갈게|찍어(?:\\s*줘)?|찍고\\s*가자|(?:가려면\\s*)?어떻게\\s*가(?:지|요|야\\s*돼)?|(?:가는\\s*)?길\\s*(?:좀\\s*)?(?:찾아|알려|보여)\\s*줘)$")
    private const val PLACE = "(주유소|편의점|카페|약국|병원|마트|휴게소|졸음쉼터|주차장|화장실|충전소|세차장|식당|맛집|은행)"

    fun tidy(heard: String): String {
        var s = heard.trim().replace(Regex("[.!?~]+$"), "").trim()
        if (s.isEmpty()) return heard.trim()
        s = s.replace(Regex("^(?:헤이\\s*)?엘비아[,\\s]+"), "").replace(HEAD, "").replace(PLEASE, "줘")
            .replace(Regex("이에요$"), "이야").replace(Regex("예요$"), "야").replace(Regex("(?<=[어아와해때돼려워나까지])요$"), "")
        val c = s.replace(Regex("\\s"), "")
        if (Regex("(?:지금|나)?(?:기름|주유)(?:을|를)?(?:좀)?(?:넣어야돼|넣어야해|넣자|해야돼|해야해|떨어졌어|없어)").matches(c)) return "주유소 찾아 줘"
        if (Regex("(?:나|지금)?커피(?:를|가|한잔)*(?:마시고싶어|마시고싶다|마시러가자|땡겨)").matches(c)) return "카페 찾아 줘"
        if (Regex("(?:나|지금)?화장실(?:이|에)?(?:좀)?(?:급해|가고싶어|가고싶다|가야돼|어디야|어디있어)").matches(c)) return "화장실 찾아 줘"
        Regex("(?:여기서|제일|가장)*(?:가까운|근처|주변)(?:에)?$PLACE(?:이|가|은|는|에|으로|로)?(?:어디야|어디있어|있어|가자|가줘)").matchEntire(c)?.let { return "${it.groupValues[1]} 찾아 줘" }
        if (!Regex("(?:어디|언제|집에)\\s*갔다").containsMatchIn(s)) s = s.replace(Regex("^(.{2,20}?)(?:에|을|를)?\\s*갔다가?\\s+(?=.+(?:가자|가\\s*줘|안내해\\s*줘)$)"), "$1 들렀다 ")
        s = s.replace(Regex("(?:들르자|들리자|들를래|들러야\\s*돼)$"), "들러 줘")
        val m = GO.matchEntire(s) ?: return s
        val to = m.groupValues[1].trim()
        Regex("(?:이제|그만|얼른|빨리|나|우리|저희|내|\\s)*(집|회사|직장)").matchEntire(to)?.let { return if (it.groupValues[1] == "집") "집으로 가자" else "회사로 가자" }
        // "얼마나 더 가야 돼", "다른 길로 가야지"는 목적지가 아니다
        if (Regex(".*(?:얼마나|몇|언제|어디|다른|딴|빠른|막히|무료|유료|통행료|들렀다|들렸다|가는\\s*길에|안내|경로).*").matches(to)) return s
        return "$to 안내해 줘"
    }
}
