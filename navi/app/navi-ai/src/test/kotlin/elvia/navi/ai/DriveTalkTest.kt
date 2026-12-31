package elvia.navi.ai

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DriveTalkTest {
    private fun same(want: DriveAction, vararg s: String) = s.forEach { assertEquals(want, DriveTalk.parse(it), it) }
    @Test fun commands() {
        same(DriveAction.Stop, "안내 종료해 줘", "길 안내 꺼 줘", "안내 그만", "경로 취소해 줘", "목적지 취소")
        same(DriveAction.Options, "경로 다시 찾아 줘", "다른 길로 가자", "다른 경로 보여 줘", "재탐색해 줘", "무료 도로로 가 줘", "통행료 없는 길로 안내해 줘", "안 막히는 길 찾아 줘")
        same(DriveAction.Zoom(1), "지도 확대해 줘", "지도 좀 더 크게 해 줘"); same(DriveAction.Zoom(-1), "지도 축소해 줘", "지도 좀 줄여 줘")
        same(DriveAction.View(ViewMode.DRIVE_3D), "3D로 바꿔 줘", "지도 입체로 보여 줘"); same(DriveAction.View(ViewMode.HEADING_UP_2D), "2D 지도로 바꿔 줘")
        same(DriveAction.Volume(false, level = 0), "내비 소리 꺼 줘", "안내 음성 꺼 줘", "음성 안내 꺼 줘"); same(DriveAction.Volume(false, on = true), "안내 음성 다시 켜 줘")
        same(DriveAction.Volume(false, change = 1), "내비 소리 키워 줘", "안내 음성 좀 크게 해 줘"); same(DriveAction.Volume(true, change = -1), "경고음 줄여 줘")
        same(DriveAction.Volume(false, level = 50), "내비 볼륨 50으로 맞춰 줘")
        same(DriveAction.Ask(Question.REMAINING_TIME), "몇 분 남았어", "얼마나 남았어", "얼마나 더 걸려?"); same(DriveAction.Ask(Question.ARRIVAL_TIME), "언제 도착해", "도착 시간 언제야", "몇 시에 도착해?")
        same(DriveAction.Ask(Question.REMAINING_DISTANCE), "남은 거리 알려 줘", "몇 킬로 남았어"); same(DriveAction.Ask(Question.SPEED_LIMIT), "여기 제한 속도 얼마야"); same(DriveAction.Ask(Question.NEXT_REST_AREA), "다음 휴게소 어디야", "다음 휴게소까지 얼마나 남았어")
        same(DriveAction.Via(""), "경유지 추가해 줘"); same(DriveAction.Via("주유소"), "가는 길에 주유소 들러 줘"); same(DriveAction.Via("서울역"), "중간에 서울역에 들렀다 가자")
    }
    @Test fun stopAndDestination() {
        assertEquals("주유소" to "대전역", DriveTalk.stopThenGo("주유소 들렀다 대전역 가자")); assertEquals("스타벅스" to "강남역", DriveTalk.stopThenGo("가는 길에 스타벅스에 들렀다가 강남역으로 안내해 줘"))
        assertEquals("서울역" to "집", DriveTalk.stopThenGo("서울역 거쳐서 집으로 가자"))
        for (s in listOf("가는 길에 주유소 들렀다 가자", "대전역 가자", "주유소 들렀다 가자", "가는 길에 주유소 들러 줘")) assertNull(DriveTalk.stopThenGo(s), s)
        assertNull(DriveTalk.parse("주유소 들렀다가 대전역 가자")); same(DriveAction.Via("주유소"), "주유소 들렀다 가자")
    }
    @Test fun placesAreNotCommands() {
        for (s in listOf("대전역 안내해 줘", "강남역 가자", "휴게소 어디 있어", "근처 주유소 찾아 줘", "안내견학교 가자", "지도박물관 안내해 줘", "다른세상 카페 가자", "소리박물관 가자", "경유동 가자", "집으로 가자", "대전역까지 얼마나 걸려", "볼링장 찾아 줘", "북쪽마을 가자", "입체파 미술관 안내해 줘", "경로당 가자", "내비게이션 매장 가자", "길동역 가자"))
            assertNull(DriveTalk.parse(s), s)
    }
}
