package elvia.navi.ai

import kotlin.test.Test
import kotlin.test.assertEquals

class SayTest {
    @Test fun particles() {
        assertEquals("대전역을", Say.eul("대전역")); assertEquals("스타벅스를", Say.eul("스타벅스")); assertEquals("이마트(본점)을", Say.eul("이마트(본점)"))
        assertEquals("기흥이", Say.i("기흥")); assertEquals("기흥 휴게소가", Say.i("기흥 휴게소")); assertEquals("GS25는", Say.eun("GS25")); assertEquals("우리집은", Say.eun("우리집"))
        assertEquals("10을", Say.eul("10")); assertEquals("를", Say.eul(""))
    }
    @Test fun clock() {
        assertEquals("오후 3시 5분", Say.clock("오후 3:05")); assertEquals("오전 12시", Say.clock("오전 12:00")); assertEquals("오후 11시 40분", Say.clock("오후 11:40"))
    }
    @Test fun duration() { assertEquals("7분", Say.duration(7)); assertEquals("1시간", Say.duration(60)); assertEquals("2시간 5분", Say.duration(125)) }
    @Test fun left() { assertEquals("35분 남았어요", Say.left("35분 남음")); assertEquals("1시간 2분 남았어요", Say.left("1시간 2분 남음")) }
    @Test fun turn() {
        assertEquals("300미터 앞에서 대학로로 우회전이에요.", Say.turn(304, "우회전", "대학로")); assertEquals("1.2킬로미터 앞에서 유턴이에요.", Say.turn(1200, "유턴", ""))
        assertEquals("50미터 앞 회전교차로에서 2번째 출구예요.", Say.turn(50, "회전교차로에서 2번째 출구", "")); assertEquals("2킬로미터 앞이 목적지예요.", Say.turn(2000, "목적지", "대전역"))
        for (t in listOf("다음 신호에서 어디로 가", "다음에 어디로 가야 돼", "이번에 어디로 가", "여기서 어디로 가야 해?", "다음 안내 뭐야")) assertEquals(DriveAction.Ask(Question.NEXT_TURN), DriveTalk.parse(t), t)
        for (t in listOf("다음 휴게소 어디야", "다음 주에 어디로 가지", "대전역 어떻게 가")) assert(DriveTalk.parse(t) != DriveAction.Ask(Question.NEXT_TURN)) { t }
    }
}
