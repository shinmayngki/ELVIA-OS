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
    private fun talk(a: String, b: String) = assertEquals(b, NaviVoice.friendly(NaviVoice.soften(a)))
    @Test fun friendlyTurns() {
        talk("300미터 앞에서 대학로로 우회전입니다. 이어서 좌회전입니다.", "300미터 앞에서, 대학로로 우회전하세요. 그리고 바로 좌회전이에요.")
        talk("2킬로미터 앞에서 대학로로 우회전입니다.", "2킬로미터 앞에서, 대학로로 우회전할 거예요.")
        talk("1.5킬로미터 앞에서 유턴입니다.", "1.5킬로미터 앞에서, 유턴할 거예요.")
        talk("잠시 후 대학로로 우회전입니다.", "곧 대학로로 우회전이에요."); talk("잠시 후 유턴입니다.", "곧 유턴이에요.")
        talk("잠시 후 회전교차로에서 두 번째 출구입니다. 이어서 왼쪽 길입니다.", "곧 회전교차로예요. 두 번째 출구로 나가세요. 그리고 바로 왼쪽 길로 가세요.")
        talk("300미터 앞에서 회전교차로에서 두 번째 출구입니다.", "300미터 앞 회전교차로에서, 두 번째 출구로 나가세요.")
        talk("300미터 앞에서 목적지입니다.", "목적지까지 300미터 남았어요."); talk("잠시 후 경유지입니다.", "곧 경유지예요.")
        talk("목적지에 도착했습니다. 안내를 종료합니다.", "목적지에 도착했어요. 안내는 여기까지예요. 운전하느라 고생 많으셨어요.")
        talk("500미터 앞에서 세종 방향 오른쪽 길로 가세요.", "500미터 앞에서, 세종 방향 오른쪽 길로 가세요.")
    }
    @Test fun friendlyCameras() {
        talk("500미터 앞 과속 단속 카메라입니다. 제한속도 60킬로미터. 속도를 줄이세요", "500미터 앞에 과속 단속 카메라가 있어요. 제한속도 60이에요. 속도를 조금 줄여 주세요")
        talk("300미터 앞 주정차 단속 구간입니다", "300미터 앞부터 주정차 단속 구간이에요")
        talk("구간단속을 시작합니다. 제한속도 100킬로미터, 약 8킬로미터 구간입니다.", "여기부터 구간단속이에요. 제한속도 100이에요. 약 8킬로미터 구간이에요.")
        talk("경로를 다시 찾았습니다.", "새 길로 안내할게요."); talk("커피를 마실까요?", "커피를 마실까요?")
    }
    /** 말투를 바꿔도 숫자와 방향은 하나도 빠지지 않는다 */
    @Test fun friendlyKeepsFacts() {
        for (d in listOf("잠시 후 ", "300미터 앞에서 ", "500미터 앞에서 ", "1킬로미터 앞에서 ", "1.5킬로미터 앞에서 ")) for (st in listOf("", "대학로로 ", "3·1로로 ")) for (a in listOf("좌회전", "우회전", "유턴", "직진", "왼쪽 길")) for (t in listOf("", " 이어서 우회전입니다.")) {
            val raw = "$d$st${a}입니다.$t"; val out = NaviVoice.friendly(NaviVoice.soften(raw))
            for (w in Regex("[\\d.]*\\d").findAll(d).map { it.value } + listOf(a) + (if (t.isEmpty()) emptyList() else listOf("우회전"))) assertTrue(w in out, "$raw → $out")
        }
    }
    @Test fun others() { eq("대전역까지 안내를 시작합니다.", "대전역까지 안내를 시작할게요."); eq("경로를 다시 찾았습니다.", "경로를 다시 찾았어요."); eq("추천 경로로 안내합니다.", "추천 경로로 안내할게요."); eq("이 목소리로 안내할게요.", "이 목소리로 안내할게요.") }
    @Test fun splitting() { assertEquals(3, NaviVoice.parts("목적지에 도착했어요. 안내를 마칠게요. 수고하셨어요.").size); assertEquals(1, NaviVoice.parts("1.5킬로미터 앞에서, 목적지예요.").size)
        assertEquals(1, NaviVoice.parts("네. 알겠어요.").size); assertTrue(NaviVoice.parts("").isEmpty()) }
    @Test fun toneIsSmall() { for (t in listOf("잠시 후, 우회전하세요.", "어디로 갈까요?", "속도를 줄여 주세요.", "도착했어요.")) { val (r, p) = NaviVoice.tone(t, 0); assertTrue(r in 0.95f..1.02f && p in 0.97f..1.05f) } }
    @Test fun voices() { val net = listOf("ko-kr-x-ism-network", "ko-kr-x-koc-network")
        assertEquals("ko-kr-x-koc-network", NaviVoice.online("ko-kr-x-koc-local", net)); assertEquals("ko-kr-x-koc-network", NaviVoice.online("ko-kr-x-kod-local", net)); assertEquals("ko-kr-x-ism-network", NaviVoice.online("", net)); assertNull(NaviVoice.online("a", emptyList()))
        assertEquals(listOf("여성 1", "남성 1", "목소리 1"), NaviVoice.labels(listOf("zz", "ko-kr-x-koc-local", "ko-kr-x-ism-local")).map { it.second }) }
    @Test fun gate() { val g = OnlineVoiceGate(); assertTrue(g.allow(false, 0)); assertFalse(g.allow(true, 0)); g.started(300); assertTrue(g.allow(true, 0)); g.started(2000); assertFalse(g.allow(true, 0)); g.failed(1000); assertFalse(g.allow(false, 60_000)); assertTrue(g.allow(false, 121_001)) }

    /** 0.2.43 구글 목소리로 옮겨도 쓰던 성별과 느낌은 그대로 */
    @Test fun movesToGoogle() {
        val g = listOf("ism", "kob", "koc", "kod").map { "ko-kr-x-$it-local" } + "ko-KR-language"
        assertNull(NaviVoice.toGoogle("calm", emptyList()))
        for (m in VoiceMood.entries) { val v = NaviVoice.toGoogle(m.key, g)!!; assertEquals(1, NaviVoice.gender(v), m.key); assertEquals(NaviVoice.forMood(m, g, ""), v) }
        assertEquals("ko-kr-x-koc-local", NaviVoice.toGoogle("man1", g)); assertEquals("ko-kr-x-kod-local", NaviVoice.toGoogle("man2", g))
        assertEquals("ko-KR-language", NaviVoice.toGoogle("calm", listOf("ko-KR-language"))); assertEquals(1, NaviVoice.gender(NaviVoice.toGoogle("normal", g)!!))
    }
}
