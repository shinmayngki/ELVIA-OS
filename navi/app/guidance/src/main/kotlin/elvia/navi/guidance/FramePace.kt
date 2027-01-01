package elvia.navi.guidance

/**
 * 0.2.42 달리는 지도를 초당 몇 장 그릴지. 기본은 화면이 낼 수 있는 만큼(초당 60장)이고, 기기가 실제로 그만큼 그려 내지 못하면
 * 들쭉날쭉한 60장보다 고른 30장이 부드러우므로 낮춘다. 잠시 뒤 다시 올려 본다. 시각은 화면 신호 시각(나노초).
 */
class FramePace {
    var half = false; private set
    private var last = Long.MIN_VALUE; private var from = 0L; private var asked = 0; private var drawn = 0
    private var bad = 0; private var until = 0L; private var hold = HOLD_NS

    /** 이번 화면 신호에 지도를 옮길 차례인가. 처리한 시각이 아니라 신호 시각으로 재야 간격이 고르다(전에는 조금만 늦어도 한 장을 건너뛰었음) */
    fun due(ns: Long): Boolean {
        if (last != Long.MIN_VALUE && ns - last < (if (half) 29_000_000L else 12_000_000L)) return false
        if (last == Long.MIN_VALUE || ns - last > 200_000_000L) { from = ns; asked = 0; drawn = 0 }   // 쉬었다가 다시 움직임: 처음부터 셈
        last = ns; asked++
        if (ns - from >= WINDOW_NS) {
            if (half) { if (ns >= until) { half = false; bad = 0 } }
            else if (drawn < asked * 0.8) { if (++bad >= 2) { half = true; until = ns + hold; hold = minOf(hold * 2, HOLD_MAX_NS) } }
            else bad = 0
            from = ns; asked = 0; drawn = 0
        }
        return true
    }
    /** 지도 엔진이 한 장을 다 그림 */
    fun drawn() { drawn++ }
    fun reset() { last = Long.MIN_VALUE }

    private companion object { const val WINDOW_NS = 1_500_000_000L; const val HOLD_NS = 30_000_000_000L; const val HOLD_MAX_NS = 300_000_000_000L }
}
