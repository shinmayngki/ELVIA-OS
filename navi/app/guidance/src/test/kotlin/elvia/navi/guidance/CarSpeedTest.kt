package elvia.navi.guidance
import kotlin.test.*

class CarSpeedTest {
    /** 실제 속도 v(t초). 차량 값은 정수로 바뀔 때만, GPS 는 1초 늦게 1초마다 */
    private fun drive(sec: Int, scale: Double = 1.0, stuck: Boolean = false, v: (Double) -> Double): CarSpeed {
        val c = CarSpeed(); var last = -1
        for (i in 0 until sec * 10) { val t = i / 10.0; val k = if (stuck) 0 else (v(t) * scale * 1.03).toInt(); if (k != last) { last = k; c.car(k.toDouble(), i * 100L) }
            if (i % 10 == 0) c.gps(v((t - 1).coerceAtLeast(0.0)), i * 100L) }
        return c
    }
    @Test fun usedAfterMatchingWhileDriving() { val c = drive(15) { minOf(60.0, it * 8) }; assertTrue(c.trusted); assertEquals(61.0, c.now()) }
    @Test fun survivesHardBraking() { val c = drive(20) { if (it < 12) 80.0 else maxOf(0.0, 80 - (it - 12) * 28) }; assertTrue(c.trusted); assertEquals(0.0, c.now()) }
    @Test fun stuckAtZeroNeverUsed() { val c = drive(20, stuck = true) { 50.0 }; assertNull(c.now()); assertEquals(CarSpeed.State.MISMATCH, c.state()) }
    @Test fun milesNeverUsed() { assertNull(drive(30, scale = 0.62) { 70.0 }.now()) }
    @Test fun parkedIsOnlyChecking() { val c = drive(20) { 0.0 }; assertNull(c.now()); assertEquals(CarSpeed.State.CHECKING, c.state()) }
    @Test fun lostGoesBackToGps() { val c = drive(15) { 50.0 }; c.lost(); assertNull(c.now()); assertEquals(CarSpeed.State.NONE, c.state()) }
    @Test fun unknownValueIgnored() { val c = drive(15) { 50.0 }; c.car(255.0, 15_000); assertEquals(51.0, c.now()) }
    @Test fun dialFollowsCarSmoothly() { val d = SpeedDial(); val s = ArrayList<Int>(); var last = -1
        for (i in 0 until 150) { val v = if (i < 100) minOf(60, i) else maxOf(0, 60 - (i - 100) * 2); if (v != last) { last = v; d.fix(v.toDouble(), i * 100L, direct = true) }; s.add(d.step(i * 100L)) }
        assertTrue(s.zipWithNext().all { (a, b) -> kotlin.math.abs(a - b) <= 2 }); assertEquals(60, s[95]); assertEquals(0, s.last()) }
}
