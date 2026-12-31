package elvia.navi.guidance
import kotlin.math.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpeedDialTest {
    /** 1초마다 GPS, 0.1초마다 화면 → 화면 숫자 */
    private fun run(sec: Int, gps: (Int) -> Double): List<Int> { val d = SpeedDial(); return (0 until sec * 10).map { i -> if (i % 10 == 0) d.fix(gps(i / 10), i * 100L); d.step(i * 100L) } }
    private fun jump(v: List<Int>) = v.zipWithNext().maxOf { (a, b) -> abs(b - a) }
    @Test fun acceleratesInSmallSteps() { val v = run(12) { min(80.0, it * 10.0) }; assertTrue(jump(v) <= 2, "${jump(v)}"); assertTrue(v.max() <= 84); assertEquals(80, v.last()) }
    @Test fun hardBraking() { val v = run(12) { max(0.0, 80.0 - it * 16.0) }; assertTrue(jump(v.drop(5)) <= 4, "${jump(v)}"); assertTrue(v.min() >= 0); assertEquals(0, v.last()); assertTrue(v[60] <= 6, "멈춘 뒤 남은 숫자 ${v[60]}") }
    @Test fun followsClosely() { val v = run(20) { min(80.0, it * 5.0) }; for (s in 4..14) assertTrue(abs(v[s * 10 + 9] - min(80.0, s * 5.0 + 4.5)) <= 4.0, "$s ${v[s * 10 + 9]}") }
    @Test fun parkedShowsZero() { val r = java.util.Random(2); assertEquals(0, run(20) { r.nextDouble() * 1.8 }.max()) }
    @Test fun steadyNoiseIsCalm() { val r = java.util.Random(4); val v = run(40) { 60 + r.nextGaussian() }.drop(30); assertTrue(v.max() - v.min() <= 6 && jump(v) <= 1, "${v.min()}..${v.max()} ${jump(v)}") }
    @Test fun lostSignalHoldsThenRestarts() { val d = SpeedDial(); d.fix(50.0, 0); d.fix(55.0, 1000); var x = 0; for (t in 1000L..6000L step 100) x = d.step(t); assertEquals(55, x); assertTrue(d.settled(6000)); d.fix(20.0, 9000); assertEquals(20, d.step(9000)) }
}
