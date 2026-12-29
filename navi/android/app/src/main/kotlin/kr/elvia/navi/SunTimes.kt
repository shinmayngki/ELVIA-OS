package kr.elvia.navi

import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** 해 뜨는·지는 시각 (간단한 천문식, 오차 몇 분) — 지도 주야간 '자동'에 씀 */
object SunTimes {
    /** timeMs 에 그곳이 밤인가 (해가 진 뒤 ~ 뜨기 전). 해가 지평선 0.83° 아래면 진 것으로 봄 */
    fun isNight(timeMs: Long, lat: Double, lon: Double): Boolean {
        val day = Math.floorMod(timeMs / 86_400_000L, 365L * 4 + 1).let { it % 365.25 }   // 해마다 되풀이되는 날 수 (1970-01-01 = 0)
        val g = 2 * Math.PI * day / 365.25
        val eq = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))   // 분
        val dec = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) + 0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val phi = Math.toRadians(lat.coerceIn(-65.0, 65.0))
        val h = cos(Math.toRadians(90.833)) / (cos(phi) * cos(dec)) - tan(phi) * tan(dec)
        val half = Math.toDegrees(acos(h.coerceIn(-1.0, 1.0))) * 4                         // 정오 앞뒤로 해가 떠 있는 분
        val sun = Math.floorMod((timeMs / 60_000L % 1440) + (lon * 4 + eq).toLong(), 1440L) // 그곳의 태양시(분)
        return kotlin.math.abs(sun - 720) > half
    }
}
