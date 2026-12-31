package elvia.navi.ai
import kotlin.test.*

class NaviVoiceTest {
    private fun eq(a: String, b: String) = assertEquals(b, NaviVoice.soften(a))
    @Test fun turns() {
        eq("300미터 앞에서 대학로로 우회전입니다. 이어서 좌회전입니다.", "300미터 앞에서, 대학로로 우회전하세요. 이어서 좌회전하세요.")
        eq("잠시 후 회전교차로에서 두 번째 출구입니다. 이어서 왼쪽 길입니다.", "잠시 후, 회전교차로에서 두 번째 출구로 나가세요. 이어서 왼쪽 길로 가세요.")
        eq("잠시 후 유턴입니다.", "잠시 후, 유턴하세요.")
        eq("1.5킬로미터 앞에서 목적지입니다.", "1.5킬로미터 앞에서, 목적지예요.")
        eq("목적지에 도착했습니다. 안내를 종료합니다.", "목적지에 도착했어요. 안내를 마칠게요. 수고하셨어요.")
    }
    @Test fun cameras() {
        eq("500미터 앞 과속 단속 카메라입니다. 제한속도 60킬로미터. 속도를 줄이세요", "500미터 앞 과속 단속 카메라가 있어요. 제한속도는 60킬로미터예요. 속도를 줄여 주세요")
        eq("300미터 앞 주정차 단속 구간입니다", "300미터 앞 주정차 단속 구간이에요")
        eq("구간단속을 시작합니다. 제한속도 100킬로미터, 약 8킬로미터 구간입니다.", "구간단속을 시작할게요. 제한속도는 100킬로미터예요. 약 8킬로미터 구간이에요.".replace("시작할게요", "시작해요"))
        eq("어린이 보호구역입니다. 속도를 줄여 주세요.", "어린이 보호구역이에요. 속도를 줄여 주세요.")
    }
    @Test fun others() { eq("대전역까지 안내를 시작합니다.", "대전역까지 안내를 시작할게요."); eq("경로를 다시 찾았습니다.", "경로를 다시 찾았어요."); eq("추천 경로로 안내합니다.", "추천 경로로 안내할게요."); eq("이 목소리로 안내할게요.", "이 목소리로 안내할게요.") }
    @Test fun splitting() { assertEquals(3, NaviVoice.parts("목적지에 도착했어요. 안내를 마칠게요. 수고하셨어요.").size); assertEquals(1, NaviVoice.parts("1.5킬로미터 앞에서, 목적지예요.").size)
        assertEquals(1, NaviVoice.parts("네. 알겠어요.").size); assertTrue(NaviVoice.parts("").isEmpty()) }
    @Test fun toneIsSmall() { for (t in listOf("잠시 후, 우회전하세요.", "어디로 갈까요?", "속도를 줄여 주세요.", "도착했어요.")) { val (r, p) = NaviVoice.tone(t, 0); assertTrue(r in 0.95f..1.02f && p in 0.97f..1.05f) } }
    @Test fun voices() { val net = listOf("ko-kr-x-ism-network", "ko-kr-x-koc-network")
        assertEquals("ko-kr-x-koc-network", NaviVoice.online("ko-kr-x-koc-local", net)); assertEquals("ko-kr-x-koc-network", NaviVoice.online("ko-kr-x-kod-local", net)); assertEquals("ko-kr-x-ism-network", NaviVoice.online("", net)); assertNull(NaviVoice.online("a", emptyList()))
        assertEquals(listOf("여성 1", "남성 1", "목소리 1"), NaviVoice.labels(listOf("zz", "ko-kr-x-koc-local", "ko-kr-x-ism-local")).map { it.second }) }
    @Test fun gate() { val g = OnlineVoiceGate(); assertTrue(g.allow(false, 0)); assertFalse(g.allow(true, 0)); g.started(300); assertTrue(g.allow(true, 0)); g.started(2000); assertFalse(g.allow(true, 0)); g.failed(1000); assertFalse(g.allow(false, 60_000)); assertTrue(g.allow(false, 121_001)) }
}
