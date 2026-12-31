package elvia.navi.ai

import kotlin.test.*

class UnderstoodTest {
    private fun say(l: String, slot: String = "", sure: Float = 0.95f, heard: String = "안내 어쩌고") = Understood.of(l, slot, sure, heard)

    @Test fun `AI가 고른 문장은 모두 내비 규칙이 알아듣는다`() {
        for (c in Understood.commands) {
            val ok = DriveTalk.parse(c) != null || IntentParser.parse(c).let { it is NaviCommand.GoHome || it is NaviCommand.GoWork || it is NaviCommand.CancelGuidance }
            assertTrue(ok, c)
        }
        assertEquals(DriveAction.Volume(true, change = -1), DriveTalk.parse((say("warn_down") as Understood.Say).command))
        assertEquals(DriveAction.Volume(false, level = 0), DriveTalk.parse((say("guide_off") as Understood.Say).command))
        assertEquals(DriveAction.Ask(Question.REMAINING_DISTANCE), DriveTalk.parse((say("ask_dist") as Understood.Say).command))
        assertEquals(DriveAction.Ask(Question.NEXT_REST_AREA), DriveTalk.parse((say("ask_rest") as Understood.Say).command))
        assertEquals(DriveAction.Ask(Question.NEXT_TURN), DriveTalk.parse((say("ask_turn") as Understood.Say).command))
        assertEquals(DriveAction.View(ViewMode.NORTH_UP_2D), DriveTalk.parse((say("view_north") as Understood.Say).command))
        assertEquals(DriveAction.Via("성심당"), DriveTalk.parse((say("via", "성심당") as Understood.Say).command))
    }
    @Test fun `확신이 낮으면 하지 않는다`() {
        assertEquals(Understood.Ask("다른 경로로 가자", "reroute"), say("reroute", sure = 0.8f)); assertNull(say("reroute", sure = 0.45f)); assertNull(say("play", sure = 0.8f))
        assertEquals(true, Understood.answer("응 맞아")); assertEquals(false, Understood.answer("아니요")); assertNull(Understood.answer("대전역 가자")); assertEquals(Understood.same("지도 좀 키워!"), Understood.same("지도좀 키워"))
        assertNull(say("none")); assertEquals(Understood.CHAT, (say("none", heard = "어제 비가 많이 왔지") as Understood.Ask).label); assertNull(say("place", heard = "국립 중앙 박물관")); assertNull(say("via")); assertNull(say("near_gas", sure = 0.5f))
        assertNull(say("nav_end", heard = "이제 그만하자")); assertTrue(say("nav_end", heard = "여기부턴 아는 길이야") is Understood.Ask)
        assertEquals(Understood.Find("졸음쉼터"), say("near_rest", heard = "쉼터 없나")); assertEquals(Understood.Find("성심당 본점"), say("nav_to", "성심당 본점"))
        assertEquals(Understood.Find("스타벅스"), say("near_cafe", heard = "스타벅스 들르자")); assertNull(say("near_repair", heard = "엔진오일 언제 갈아야 돼")); assertNull(say("go_home", heard = "어머니 집으로 가자")); assertNotNull(say("go_home", heard = "피곤하다 우리 집 가자"))
        assertEquals(Understood.Find("테헤란로 백오십이"), say("nav_to", "테헤란로 백오십", heard = "테헤란로 백오십이로 안내 부탁드려요"))
        assertEquals(Understood.Keep, say("guide_off", sure = 0.6f, heard = "안내 음성 끄지 말고 놔둬")); assertEquals(Understood.Keep, say("none", heard = "길 바꾸지 말고 이대로 가자")); assertEquals(Understood.Say("안내 음성 줄여 줘", "guide_down"), say("guide_down", heard = "안내 끄지 말고 조금만 줄여"))
        assertEquals(Understood.Assistant, say("play")); assertNull(say("nav_to", ""))
    }
    @Test fun `낱말 조각 나누기`() {
        val w = WordPiece(sequenceOf("[PAD]", "[UNK]", "[CLS]", "[SEP]", "대전", "##역", "가자", "."))
        val t = w.encode("대전역 가자. 꽥")
        assertContentEquals(intArrayOf(2, 4, 5, 6, 7, 1, 3), t.ids); assertEquals("대전역", "대전역 가자. 꽥".substring(t.from[1], t.to[2]))
        assertEquals("대전역", WordPiece.slot("대전역 가자", w.encode("대전역 가자"), arrayOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 2f, 0f), floatArrayOf(0f, 0f, 2f), floatArrayOf(1f, 0f, 0f), floatArrayOf(1f, 0f, 0f))))
    }
}
