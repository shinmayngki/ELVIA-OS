package elvia.navi.ai
import kotlin.test.Test
import kotlin.test.assertEquals

class DockGapTest {
    private fun auto(w: Int, h: Int, @Suppress("UNUSED_PARAMETER") top: Int, bottom: Int, @Suppress("UNUSED_PARAMETER") it: Int, ib: Int) = DockGap.px("auto", w, h, bottom, ib)
    @Test fun fourteenInchFullScreen() = assertEquals(120, auto(1920, 1200, 0, 1200, 95, 0))
    @Test fun windowBelowStatusBar() = assertEquals(120, auto(1920, 1200, 95, 1200, 0, 0))
    @Test fun systemAlreadyReportsBar() = assertEquals(0, auto(1920, 1200, 0, 1200, 72, 96))
    @Test fun splitWindowAboveBottom() { assertEquals(0, auto(1920, 1200, 95, 1080, 0, 0)); assertEquals(0, DockGap.px("0.1", 1920, 1200, 1080, 0)) }
    @Test fun topBarHidden() = assertEquals(120, auto(1920, 1200, 0, 1200, 0, 0))
    @Test fun otherScreensUnchanged() { assertEquals(0, auto(1280, 720, 0, 720, 56, 0)); assertEquals(0, auto(1920, 720, 0, 720, 56, 0)); assertEquals(0, auto(1200, 1920, 0, 1920, 60, 0)) }
    @Test fun chosenByUser() {
        assertEquals(0, DockGap.px("0", 1920, 1200, 1200, 0)); assertEquals(180, DockGap.px("0.15", 1920, 1200, 1200, 0))
        assertEquals(72, DockGap.px("0.1", 1280, 720, 720, 0)); assertEquals(24, DockGap.px("0.1", 1920, 1200, 1200, 96))
        assertEquals(0, DockGap.px("??", 1920, 1200, 1200, 0))
    }
}
