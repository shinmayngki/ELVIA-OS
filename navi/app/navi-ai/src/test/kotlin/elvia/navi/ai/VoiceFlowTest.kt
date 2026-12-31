package elvia.navi.ai

import elvia.navi.ai.VoiceFlow.Step
import kotlin.test.*

class VoiceFlowTest {
    private val memory = HashMap<Pair<String, String>, Boolean>()
    private val ai = mapOf(
        "지도 좀 크게" to Triple("zoom_in", "", .95f), "소리가 좀 거슬리네" to Triple("guide_down", "", .75f), "이제 됐어 안내 그만" to Triple("nav_end", "", .97f),
        "가다가 성심당 좀" to Triple("via", "성심당", .95f), "어제 먹은 우동 맛있었는데" to Triple("none", "", .96f), "신나는 노래 틀어" to Triple("play_query", "", .95f),
        "안네 은성 줄려" to Triple("guide_down", "", .7f), "지금 배가 좀 이상한데 뭐지" to Triple("none", "", .93f), "국립 중앙 박물관" to Triple("place", "", .97f), "배고파 죽겠네 스타벅스나" to Triple("near_cafe", "", .8f))
    private val flow = VoiceFlow({ s -> ai[s]?.let { (l, slot, p) -> Understood.of(l, slot, p, s) } }, { s, l -> memory[s to l] }, { s, l, y -> memory[s to l] = y })

    @Test fun `확실하면 바로 애매하면 묻고 배운다`() {
        assertEquals(Step.Run("지도 확대해 줘"), flow.heard("지도 좀 크게", "지도좀크게")); assertFalse(flow.asking)
        assertEquals(Step.Ask("‘안내 음성 줄여 줘’, 이 말씀이세요?"), flow.heard("소리가 좀 거슬리네", "x")); assertTrue(flow.asking)
        assertEquals(Step.Run("안내 음성 줄여 줘"), flow.answered("응 맞아")); assertFalse(flow.asking)
        assertEquals(Step.Run("안내 음성 줄여 줘"), flow.heard("소리가 좀 거슬리네", "x"))          // 배웠으니 다시 묻지 않음
        assertEquals(Step.Find("가"), flow.heard("모르는 말", "가"))
    }
    @Test fun `아니라고 하면 다시 권하지 않는다`() {
        flow.heard("소리가 좀 거슬리네", "x"); assertEquals(Step.Refused, flow.answered("아니")); assertEquals(Step.Find("x"), flow.heard("소리가 좀 거슬리네", "x"))
        flow.heard("이제 됐어 안내 그만", "x"); assertEquals(Step.Again("대전역 가자"), flow.answered("대전역 가자")); assertFalse(flow.asking)
    }
    @Test fun `안내 끝내기는 배워도 늘 먼저 묻는다`() {
        repeat(2) { assertTrue(flow.heard("이제 됐어 안내 그만", "x") is Step.Ask); assertEquals(Step.Run("안내 종료해 줘"), flow.answered("네")) }
    }
    @Test fun `잡담은 바로 검색하지 않고 장소 이름은 그대로 찾는다`() {
        assertEquals(Step.Ask("‘어제먹은우동맛있었는데’, 장소를 찾을까요?"), flow.heard("어제 먹은 우동 맛있었는데", "어제먹은우동맛있었는데"))
        assertEquals(Step.Find("어제먹은우동맛있었는데"), flow.answered("응")); assertEquals(Step.Find("국립 중앙 박물관"), flow.heard("국립 중앙 박물관", "국립 중앙 박물관"))
        assertEquals(Step.Find("스타벅스"), flow.heard("배고파 죽겠네 스타벅스나", "x")); assertEquals(Step.ToAssistant, flow.heard("신나는 노래 틀어", "x"))
        assertEquals(Step.Run("가는 길에 성심당 들러 줘", "성심당"), flow.heard("가다가 성심당 좀", "x"))
    }
    @Test fun `첫 후보가 말이 안 되면 다른 후보를 묻는다`() {
        assertEquals(Step.Ask("‘지도 확대해 줘’, 이 말씀이세요?"), flow.heard("지금 배가 좀 이상한데 뭐지", "x", listOf("", "지도 좀 크게"))); assertEquals(Step.Run("지도 확대해 줘"), flow.answered("어"))
        assertEquals(Step.Run("지도 확대해 줘"), flow.heard("지금 배가 좀 이상한데 뭐지", "x", listOf("지도 좀 크게")))   // 같은 실수가 또 오면 바로 실행
        assertEquals(Step.Find("국립 중앙 박물관"), flow.heard("국립 중앙 박물관", "국립 중앙 박물관", listOf("지도 좀 크게")))   // 장소 이름은 다른 후보로 바꾸지 않음
    }
}
