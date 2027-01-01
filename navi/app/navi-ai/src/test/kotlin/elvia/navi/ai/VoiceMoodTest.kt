package elvia.navi.ai
import kotlin.test.*

class VoiceMoodTest {
    @Test fun heard() {
        for ((q, m) in listOf("귀여운 목소리로 말해 줘" to VoiceMood.CUTE, "안내 목소리 도도하게 해 줘" to VoiceMood.COOL, "차분한 음성으로 안내해 줘" to VoiceMood.CALM, "친근한 목소리로 바꿔 줘" to VoiceMood.WARM, "섹시한 목소리로 바꿔줘" to VoiceMood.SEXY, "목소리 더 이쁘게 해 줘" to VoiceMood.PRETTY)) {
            assertEquals(m, VoiceMood.heard(q), q); assertEquals(m, VoiceMood.heard(Tidy.tidy(q)), "다듬은 뒤 $q → ${Tidy.tidy(q)}") }
        for (q in listOf("귀여운 카페 찾아 줘", "조용한 카페로 가자", "안내 소리 크게 해 줘", "예쁜 목소리 노래방", "")) assertNull(VoiceMood.heard(q), q)
    }
    @Test fun urgentIsNotSlow() { for (m in VoiceMood.entries) for (t in listOf("곧 우회전이에요.", "속도를 조금 줄여 주세요.", "300미터 앞에서, 좌회전하세요.", "어디로 갈까요?")) { val x = NaviVoice.tone(t, 0)
        val (r, p) = m.apply(x, true); assertTrue(r >= 0.97f && r < 1.2f && p in 0.92f..1.10f, "$m $r $p"); assertTrue(NaviVoice.feel(x, m.key, false).first >= 0.82f) } }
    @Test fun different() { val v = VoiceMood.entries.map { it.apply(1f to 1f, false) }; assertEquals(v.size, v.toSet().size); assertEquals(1f to 1f, NaviVoice.feel(1f to 1f, "normal")) }
    @Test fun picksVoice() { val n = listOf("ko-kr-x-kob-local", "ko-kr-x-ism-local", "ko-kr-x-koc-local")
        assertEquals("ko-kr-x-ism-local", NaviVoice.forMood(VoiceMood.CUTE, n, "")); assertEquals("ko-kr-x-kob-local", NaviVoice.forMood(VoiceMood.SEXY, n, "")); assertEquals("ko-kr-x-kob-local", NaviVoice.forMood(VoiceMood.SEXY, n, "ko-kr-x-koc-local")); assertEquals("ko-kr-x-ism-local", NaviVoice.spare("cute", n, "ko-kr-x-koc-local")); assertEquals("ko-kr-x-koc-local", NaviVoice.spare("man1", n, "ko-kr-x-ism-local")); assertEquals("abc", NaviVoice.spare("man1", listOf("abc"), "abc")); assertEquals("", NaviVoice.forMood(VoiceMood.COOL, listOf("abc"), "")) }
    @Test fun elviaVoices() { val v = VoiceMood.elviaChoices.map { NaviVoice.elvia(it.first) }; assertEquals(8, v.toSet().size); assertEquals("elvia-clear-female", NaviVoice.elvia("normal")); assertTrue(NaviVoice.elviaRate("sexy", true) >= 0.97f) }
    @Test fun notLowered() { for (m in VoiceMood.entries) assertTrue(NaviVoice.clean(m.pitch) in 1f..1.04f); assertEquals("300미터 앞에서 좌회전하세요. 그리고 바로 우회전이에요.", NaviVoice.flow("300미터 앞에서, 좌회전하세요. 그리고 바로 우회전이에요.")) }
    @Test fun gate() { val g = OnlineVoiceGate(1300.0, 1700, 3200, true); assertTrue(g.allow(true, 0)); g.started(2500); assertFalse(g.allow(true, 0)); assertTrue(g.allow(false, 0)); g.failed(0); assertFalse(g.allow(false, 1000)); assertFalse(OnlineVoiceGate().allow(true, 0)) }
}
