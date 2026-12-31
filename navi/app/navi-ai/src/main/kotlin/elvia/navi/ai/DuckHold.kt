package elvia.navi.ai

/** 0.2.28 안내하는 동안 음악을 줄여 두는 시간. 끝났다는 신호를 놓쳐도 정한 시간이 지나면 반드시 돌려준다. */
class DuckHold {
    private var speaking = false; private var until = 0L
    /** 음악을 돌려줄 시각 */
    val releaseAt get() = until
    fun speech(now: Long) { speaking = true; until = now + MAX_MS }
    fun speechEnd(now: Long) { speaking = false; until = now + 600 }
    /** repeats: 과속 경고음처럼 되풀이되는 소리. 다음 소리까지 이어서 줄여 둬 음악이 커졌다 작아졌다 하지 않게 */
    fun effect(now: Long, repeats: Boolean = false) { if (!speaking || now >= until) { speaking = false; until = maxOf(until, now + if (repeats) 3000 else 1800) } }
    fun release() { speaking = false; until = 0 }
    fun holding(now: Long) = now < until
    companion object { const val MAX_MS = 15_000L }
}
