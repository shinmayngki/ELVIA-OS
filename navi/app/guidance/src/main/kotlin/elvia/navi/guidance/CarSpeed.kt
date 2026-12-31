package elvia.navi.guidance

/**
 * 0.2.26 차량(CAN 박스)이 알려 주는 속도를 써도 되는지 GPS 와 맞춰 보고 정한다.
 * 차종 설정이 틀리면 0 에 멈추거나 단위가 다른 값이 올 수 있어, 달리면서 GPS 와 세 번 맞아야 쓰고 네 번 연속 어긋나면 그만 쓴다.
 * 차량 값은 바뀔 때만 오므로 오래 그대로인 것은 고장이 아니다(정속 주행·정차).
 * 계기 속도는 실제보다 몇 % 높게 나오므로, 정속으로 달릴 때 GPS 와의 비율을 배워 보정한다(반응은 차량, 크기는 GPS).
 */
class CarSpeed(ratio: Double = 1.0, private var learned: Int = 0) {
    /** 실제 속도 / 차량 값 */
    var ratio = ratio.takeIf { it in LOW..HIGH } ?: 1.0; private set
    val samples get() = learned
    enum class State { NONE, CHECKING, USING, MISMATCH }
    private val seen = ArrayDeque<Pair<Long, Double>>()
    private var good = 0; private var bad = 0
    var trusted = false; private set

    fun car(kmh: Double, now: Long) {
        if (kmh < 0 || kmh > 250) return            // 255 는 '모름'
        seen.addLast(now to kmh); while (seen.size > 2 && now - seen[1].first > WINDOW_MS) seen.removeFirst()
    }
    /** 연결이 끊김 → GPS 로 */
    fun lost() { seen.clear(); good = 0; bad = 0; trusted = false }

    /** GPS 속도와 비교. GPS 는 1초쯤 늦으므로 최근 2.5초 동안의 차량 속도 범위와 견준다 */
    fun gps(kmh: Double, now: Long) {
        if (seen.isEmpty() || kmh < 10 && seen.last().second < 10) return   // 느릴 때는 둘 다 부정확
        while (seen.size > 1 && now - seen[1].first > WINDOW_MS) seen.removeFirst()
        val lo = seen.minOf { it.second } * ratio; val hi = seen.maxOf { it.second } * ratio; val slack = maxOf(6.0, kmh * 0.12)
        if (kmh in lo - slack..hi + slack) { bad = 0; if (++good >= 3) trusted = true
            // 정속(2.5초 넘게 ±1km/h)일 때만 배움. 가속·감속 중에는 GPS 가 늦어 비율이 틀어짐
            val v = seen.last().second
            if (trusted && kmh >= 30 && v >= 30 && hi - lo <= 2.2 && now - seen.first().first >= WINDOW_MS) {
                learned = (learned + 1).coerceAtMost(200); ratio = (ratio + (kmh / v - ratio) / learned.coerceIn(5, 40)).coerceIn(LOW, HIGH) } }
        else { good = 0; if (++bad >= 4) trusted = false }
    }
    /** 써도 되는 차량 속도 */
    fun now(): Double? = if (trusted) seen.lastOrNull()?.let { it.second * ratio } else null
    fun state() = when { seen.isEmpty() -> State.NONE; trusted -> State.USING; bad >= 4 -> State.MISMATCH; else -> State.CHECKING }
    private companion object { const val WINDOW_MS = 2500L; const val LOW = 0.88; const val HIGH = 1.08 }
}
