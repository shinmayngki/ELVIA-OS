package elvia.navi.camera

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** 0.2.16: 안내 중에는 경로를 따라 잰 거리로 알림, 신호 단속 카메라의 제한속도 */
class RouteCameraTest {
    private fun cam(id: String, lat: Double, lon: Double, kind: String = "속도", lim: Int = 60) = Camera(id, lat, lon, lim, kind, false)
    private val fix = Fix(37.5, 127.0, 60.0, 0.0, 1000)

    @Test fun `굽은 길 앞 카메라도 알리고 경로 밖 카메라는 안 알림`() {
        val bend = cam("bend", 37.501, 127.002)          // 진행선에서 옆으로 약 180m (굽은 길 너머)
        val other = cam("other", 37.502, 127.0)          // 바로 앞이지만 경로는 그 길로 가지 않음
        assertEquals(listOf("other"), CameraAlertEngine(listOf(bend, other)).onFix(fix).map { it.camera.id })
        val a = CameraAlertEngine(listOf(bend, other)).onFix(fix, { c, _ -> if (c.id == "bend") 290.0 else null })
        assertEquals(listOf("bend"), a.map { it.camera.id }); assertEquals(290, a[0].actualMeters)
    }

    @Test fun `신호 단속 카메라는 신호로 말하되 제한속도를 알려 줌`() {
        val c = cam("s", 37.502, 127.0, "신호", 50)
        val a = CameraAlertEngine(listOf(c)).onFix(fix).single()
        assertTrue("신호 단속" in a.speech && "50" in a.speech); assertFalse("과속" in a.speech); assertTrue(a.speeding)
        assertTrue(CameraAlertEngine(listOf(c), CameraAlertSettings(announceSignal = false)).onFix(fix).isEmpty())
    }
}
