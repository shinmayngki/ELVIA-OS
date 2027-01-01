package elvia.navi.ai

/** 0.2.39 안내 목소리의 느낌. 값과 이름은 ELVIA 비서 UI430(VoiceMood430)과 같다. swing: 문장마다 억양을 움직이는 크기, second: 여성 목소리가 둘이면 두 번째 */
enum class VoiceMood(val key: String, val label: String, val rate: Float, val pitch: Float, val swing: Float, val second: Boolean, of: String, how: String) {
    PRETTY("pretty", "예쁘게", 0.97f, 1.05f, 1f, false, "예쁜|이쁜|고운", "예쁘게|이쁘게|곱게"),
    CUTE("cute", "귀엽게", 1.07f, 1.07f, 1.5f, false, "귀여운|애교있는|깜찍한", "귀엽게|깜찍하게|애교있게"),
    COOL("cool", "도도하게", 1.01f, 0.97f, 0.4f, true, "도도한|시크한", "도도하게|시크하게"),
    CALM("calm", "차분하게", 0.91f, 0.98f, 0.6f, true, "차분한|조용한|잔잔한", "차분하게|조용하게|잔잔하게"),
    WARM("warm", "친근하게", 1.03f, 1.02f, 1.4f, false, "친근한|다정한|친절한|따뜻한", "친근하게|다정하게|친절하게|따뜻하게"),
    SEXY("sexy", "섹시하게", 0.86f, 0.94f, 0.55f, true, "섹시한|매혹적인|매력적인", "섹시하게|매혹적으로|매력있게");

    private val ask = "(?:안내|내비)?(?:목소리|음성)".let { v -> Regex("(?:더|좀)*(?:$of)(?:여자|여성)?$v(?:로|으로)?(?:좀)?(?:말해|안내해|바꿔|해|변경해|설정해)(?:줘|봐)|$v(?:를|을|가|좀|더)*(?:$how)(?:좀)?(?:(?:말|안내)?해|바꿔)(?:줘|봐)") }

    /** (빠르기, 높낮이). quick: 곧 회전·감속처럼 급한 말은 느낌 때문에 늦어지지 않게 */
    fun apply(t: Pair<Float, Float>, quick: Boolean): Pair<Float, Float> {
        val r = rate * (1f + (t.first - 1f) * swing)
        return (if (quick) r.coerceAtLeast(MIN_QUICK) else r) to (pitch * (1f + (t.second - 1f) * swing)).coerceIn(0.92f, 1.10f)
    }

    companion object {
        const val MIN_QUICK = 0.97f
        fun of(key: String) = entries.firstOrNull { it.key == key }
        /** "귀여운 목소리로 말해 줘", "안내 목소리 도도하게 해 줘". 아니면 null */
        fun heard(s: String): VoiceMood? { val c = s.replace(Regex("[\\s\\p{Punct}？！。…]"), ""); return entries.firstOrNull { it.ask.matches(c) } }
        /** 설정 목록 */
        val choices: List<Pair<String, String>> get() = entries.map { it.key to it.label } + ("normal" to "목소리 그대로")
        /** 엘비아 목소리를 쓸 때의 목록 */
        val elviaChoices: List<Pair<String, String>> get() = entries.map { it.key to it.label } + listOf("man1" to "남자 · 밝게", "man2" to "남자 · 낮게")
    }
}
