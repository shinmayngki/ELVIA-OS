package elvia.navi.ai

import kotlin.test.*

class StoreLabelsTest {
    @Test fun `빠르거나 적게면 체인점만`() {
        for (l in listOf("many", "normal", "few")) assertNull(StoreLabels.allZoom(l, true))
        assertNull(StoreLabels.allZoom("few", false)); assertTrue(StoreLabels.allZoom("many", false)!! < StoreLabels.allZoom("normal", false)!!)
    }
    @Test fun `주행 기본 배율에서 일반 가게가 보인다`() {
        val drive = 16.6   // Settings.driveZoom 기본
        assertTrue(drive >= StoreLabels.allZoom("normal", false)!!); assertTrue(StoreLabels.chainZoom("normal") <= drive - 1.1)   // 고속에서 넓게 봐도 체인점은 보임
        assertTrue(StoreLabels.chainZoom("many") < StoreLabels.chainZoom("normal") && StoreLabels.chainZoom("normal") < StoreLabels.chainZoom("few"))
    }
    @Test fun `속도 경계에서 깜빡이지 않는다`() {
        assertFalse(StoreLabels.fast(55.0, false)); assertTrue(StoreLabels.fast(61.0, false)); assertTrue(StoreLabels.fast(55.0, true)); assertFalse(StoreLabels.fast(49.0, true))
    }
}
