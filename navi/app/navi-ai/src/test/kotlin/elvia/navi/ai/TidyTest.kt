package elvia.navi.ai

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class TidyTest {
    @Test fun politeAndEveryday() {
        for ((a, b) in listOf("대전역으로 안내해 주실래요" to "대전역으로 안내해 줘", "대전역 갑시다" to "대전역 안내해 줘", "대전역 가야 돼" to "대전역 안내해 줘", "대전역 찍어" to "대전역 안내해 줘", "대전역 길 찾아 줘" to "대전역 안내해 줘",
            "대전역 어떻게 가요" to "대전역 안내해 줘", "내비로 대전역 가 줘" to "대전역 가 줘", "이제 집에 가야지" to "집으로 가자", "회사로 갑시다" to "회사로 가자", "우리 집으로 가요" to "집으로 가자", "기름 넣어야 돼" to "주유소 찾아 줘",
            "가까운 주유소 어디예요" to "주유소 찾아 줘", "화장실 가고 싶어요" to "화장실 찾아 줘", "주유소 갔다가 대전역 가자" to "주유소 들렀다 대전역 가자")) assertEquals(b, Tidy.tidy(a), a)
        for (s in listOf("대전역 안내해 줘", "집에 가자", "얼마나 더 가야 돼", "다른 길로 가 줘", "안내 종료해 줘", "3D 지도 보여 줘", "주유소 들렀다 가자")) assertEquals(s, Tidy.tidy(s), s)
    }
    @Test fun driveTalk() {
        assertIs<DriveAction.Stop>(DriveTalk.parse("안내 종료해 주실래요")); assertIs<DriveAction.Zoom>(DriveTalk.parse("지도 확대해 주실래요")); assertIs<DriveAction.Options>(DriveTalk.parse("다른 길로 가 주실래요"))
        assertEquals("편의점", (DriveTalk.parse("가는 길에 편의점 들러 주실래요") as DriveAction.Via).query); assertEquals("카페", (DriveTalk.parse("가는 길에 카페 들르자") as DriveAction.Via).query)
        assertEquals("주유소" to "대전역", DriveTalk.stopThenGo("주유소 갔다가 대전역 가 주세요")); assertEquals(null, DriveTalk.parse("대전역 갑시다"))
    }
}
