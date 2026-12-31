package elvia.navi.guidance

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * 0.2.26 화면에 보여 줄 속도. GPS 속도는 1초에 한 번쯤 뚝뚝 바뀌므로 그 사이를 계기판처럼 이어 준다.
 * 가속·감속 중이면 그 추세를 조금 앞서 따라가고, 새 값이 안 오면 마지막 값에 머문다. 경고음 판단에는 쓰지 않는다(원래 값 사용).
 */
class SpeedDial {
    private var shown = 0.0; private var target = 0.0; private var trend = 0.0; private var fixAt = -1L; private var stepAt = 0L

    fun reset() { shown = 0.0; target = 0.0; trend = 0.0; fixAt = -1L }

    /** direct: 차량 신호. 자주 오고 정확하므로 앞서 짐작하지 않고 그대로 따라감 */
    fun fix(kmh: Double, now: Long, direct: Boolean = false) {
        val v = if (kmh < 2.0) 0.0 else kmh            // 서 있을 때 GPS 가 1km/h 안팎으로 흔들리는 것
        val dt = (now - fixAt) / 1000.0
        val fresh = fixAt < 0 || (dt > 4.0 && !direct)
        if (fresh) { shown = v; trend = 0.0 } else if (direct) trend = 0.0
        else if (dt > 0.05) trend = if (v == 0.0) 0.0 else (trend * 0.4 + (v - target) / dt * 0.6).coerceIn(-25.0, 15.0)
        if (fresh) stepAt = now
        target = v; fixAt = now
    }

    fun step(now: Long): Int {
        val dt = ((now - stepAt) / 1000.0).coerceIn(0.0, 0.5); stepAt = now
        val age = ((now - fixAt) / 1000.0).coerceAtLeast(0.0)
        val lead = if (abs(trend) < 1.5) 0.0 else trend * 0.6 * (if (age <= 1.0) age else (1.0 - (age - 1.0)).coerceAtLeast(0.0))
        val goal = (target + lead).coerceAtLeast(0.0)
        shown += (goal - shown) * (1 - exp(-dt / 0.4))
        if (goal == 0.0 && shown < 0.8) shown = 0.0
        return shown.roundToInt()
    }
    /** 새 값이 없으면 더 바뀔 것이 없음 */
    fun settled(now: Long) = now - fixAt > 2500 && abs(shown - target) < 0.3
}
