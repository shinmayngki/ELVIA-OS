package elvia.navi.ai

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CocoPolicyTest {
    @Test fun neverPollsTheMicUnlessAsked() {
        for (a in listOf(true, false)) for (w in listOf(true, false)) assertFalse(CocoPolicy.selfListen(w, false, a))
        for (w in listOf(true, false)) assertFalse(CocoPolicy.selfListen(w, true, assistantListening = true))   // 비서와 마이크를 다투지 않음
        assertFalse(CocoPolicy.selfListen(false, true, false)); assertTrue(CocoPolicy.selfListen(true, true, false))
        assertEquals("비서가 듣는 중", CocoPolicy.status(true, false, true, true)); assertEquals("꺼짐", CocoPolicy.status(false, true, true, true))
    }
}
