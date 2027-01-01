package elvia.navi.ai
import elvia.navi.ai.KeyCheck.Result.*
import kotlin.test.*

class KeyCheckTest {
    @Test fun results() { for ((e, r) in listOf(null to OK, "HTTP 401" to REFUSED, "검색 HTTP 403" to REFUSED, "HTTP 429" to LIMIT, "HTTP 500" to ERROR, "code 1 x" to ERROR, "UnknownHostException" to OFFLINE, "SocketTimeoutException" to OFFLINE)) assertEquals(r, KeyCheck.of(e), "$e") }
    @Test fun head() {
        assertEquals("아직 키를 넣지 않았어요" to 0, KeyCheck.head(false, false, emptyList())); assertEquals("설정 완료 · 잘 작동해요" to 1, KeyCheck.head(true, false, listOf(OK, OK)))
        assertEquals(-1, KeyCheck.head(true, false, listOf(OK, REFUSED)).second); assertEquals("저장은 됐지만 작동하지 않아요" to -1, KeyCheck.head(true, false, listOf(REFUSED, REFUSED)))
        assertEquals(0, KeyCheck.head(true, false, listOf(OFFLINE, OFFLINE)).second); assertTrue("확인하는 중" in KeyCheck.head(true, true, emptyList()).first)
    }
}
