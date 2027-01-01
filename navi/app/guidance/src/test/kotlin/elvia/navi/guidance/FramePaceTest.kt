package elvia.navi.guidance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FramePaceTest {
    private val v = 16_666_667L
    /** [n]번의 화면 신호 동안 그린 장수. [can] 기기가 이 장을 그려 냈는가 */
    private fun run(p: FramePace, from: Long, n: Int, can: (Int) -> Boolean): Pair<Long, List<Long>> {
        var t = from; val at = ArrayList<Long>(); repeat(n) { i -> if (p.due(t)) { at += t; if (can(at.size)) p.drawn() }; t += v }; return t to at
    }
    @Test fun fast_device_draws_every_signal() { val (_, at) = run(FramePace(), 0, 600) { true }; assertEquals(600, at.size) }
    @Test fun slow_device_falls_to_even_half() {
        val p = FramePace(); val (t, _) = run(p, 0, 300) { it % 2 == 0 }; assertTrue(p.half)
        val (_, at) = run(p, t, 300) { true }
        assertEquals(150, at.size); assertTrue(at.zipWithNext { a, b -> b - a }.all { it == 2 * v })   // 간격이 모두 같음
    }
    @Test fun tries_full_again_later() { val p = FramePace(); val (t, _) = run(p, 0, 300) { it % 2 == 0 }; run(p, t, 60 * 40) { true }; assertFalse(p.half) }
    @Test fun one_hiccup_keeps_full() { val p = FramePace(); run(p, 0, 900) { it !in 100..140 }; assertFalse(p.half) }
}
