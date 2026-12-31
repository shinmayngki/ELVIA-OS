package elvia.navi.ai
import kotlin.test.Test
import kotlin.test.assertEquals

class SpeedWarnTest {
    @Test fun zoneWithoutCameraIsSilent() { assertEquals(null, SpeedWarn.limit(null, false, null, 30, true)); assertEquals(null, SpeedWarn.limit(null, false, null, null, true)) }
    @Test fun zoneSignalCameraIsSilent() = assertEquals(null, SpeedWarn.limit(30, true, null, 30, true))
    @Test fun zoneSpeedCameraWarns() = assertEquals(30, SpeedWarn.limit(30, false, null, 30, true))
    @Test fun sectionWarns() = assertEquals(50, SpeedWarn.limit(null, false, 50, null, true))
    @Test fun outsideZoneAsBefore() { assertEquals(60, SpeedWarn.limit(null, false, null, 60, false)); assertEquals(50, SpeedWarn.limit(50, false, null, 60, false)); assertEquals(null, SpeedWarn.limit(0, false, null, null, false)) }
}
