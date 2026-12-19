package kr.elvia.navi

import android.content.Context
import elvia.navi.camera.CameraAlertSettings
import elvia.navi.camera.SpeedBand

/** 사용자 설정 (지도 화면·안내 음성·안전 알림) — 기기에 저장 */
class Settings(ctx: Context) {
    private val p = ctx.getSharedPreferences("elvia_settings", Context.MODE_PRIVATE)
    var theme: String get() = p.getString("theme", "default")!!; set(v) = p.edit().putString("theme", v).apply()
    var routeColor: String get() = p.getString("routeColor", "")!!; set(v) = p.edit().putString("routeColor", v).apply()   // "" = 테마 기본
    var dayNight: String get() = p.getString("dayNight", "auto")!!; set(v) = p.edit().putString("dayNight", v).apply()      // auto/day/night
    var mode3d: Boolean get() = p.getBoolean("mode3d", false); set(v) = p.edit().putBoolean("mode3d", v).apply()
    var guideVolume: Float get() = p.getFloat("guideVolume", 1f); set(v) = p.edit().putFloat("guideVolume", v).apply()
    var warnVolume: Float get() = p.getFloat("warnVolume", 1f); set(v) = p.edit().putFloat("warnVolume", v).apply()
    var effects: Boolean get() = p.getBoolean("effects", true); set(v) = p.edit().putBoolean("effects", v).apply()
    var chimeOnly: Boolean get() = p.getBoolean("chimeOnly", false); set(v) = p.edit().putBoolean("chimeOnly", v).apply()  // 말 대신 알림음
    var cameraDistance: String get() = p.getString("cameraDistance", "normal")!!; set(v) = p.edit().putString("cameraDistance", v).apply()  // near/normal/far
    var speedBeep: Boolean get() = p.getBoolean("speedBeep", true); set(v) = p.edit().putBoolean("speedBeep", v).apply()
    var northUp: Boolean get() = p.getBoolean("northUp", false); set(v) = p.edit().putBoolean("northUp", v).apply()        // 지도 회전 안 함 (북쪽 위)
    var textSize: String get() = p.getString("textSize", "normal")!!; set(v) = p.edit().putString("textSize", v).apply()   // small/normal/large/xlarge
    var showLimit: Boolean get() = p.getBoolean("showLimit", true); set(v) = p.edit().putBoolean("showLimit", v).apply()   // 제한속도 표지
    var panelAlpha: String get() = p.getString("panelAlpha", "0.7") ?: "0.7"; set(v) = p.edit().putString("panelAlpha", v).apply()   // 지도 위 창 불투명도 1.0/0.85/0.7/0.55
    var naviWake: Boolean get() = p.getBoolean("gilWake", false); set(v) = p.edit().putBoolean("gilWake", v).apply()      // 선택: "코코"로 부르기 (기본은 비서 "엘비아"로 통일)
    var autoEnd: Boolean get() = p.getBoolean("autoEnd", false); set(v) = p.edit().putBoolean("autoEnd", v).apply()       // 도착하면 안내 자동 종료

    fun textScale(): Float = when (textSize) { "small" -> 0.85f; "large" -> 1.2f; "xlarge" -> 1.4f; else -> 1f }

    fun cameraSettings(): CameraAlertSettings = when (cameraDistance) {
        "near" -> CameraAlertSettings(bands = listOf(SpeedBand("저속", 40.0, 100), SpeedBand("보통", 80.0, 200), SpeedBand("고속", Double.POSITIVE_INFINITY, 300)))
        "far" -> CameraAlertSettings(bands = listOf(SpeedBand("저속", 40.0, 300), SpeedBand("보통", 80.0, 500), SpeedBand("고속", Double.POSITIVE_INFINITY, 1000)))
        else -> CameraAlertSettings()   // 100 / 300 / 500 m (사용자와 정한 기본)
    }

    companion object {
        val THEMES = listOf("default" to "ELVIA 기본", "contrast" to "고대비", "simple" to "단순하게", "warm" to "따뜻한 색", "oem" to "순정", "blue" to "블루")
        val ROUTE_COLORS = listOf("" to "기본", "#19D195" to "초록", "#3B82F6" to "파랑", "#8B5CF6" to "보라", "#F59E0B" to "주황", "#22D3EE" to "하늘")
    }
}
