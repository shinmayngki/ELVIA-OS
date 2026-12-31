package elvia.navi.guidance
import kotlin.math.*
import kotlin.test.Test
import kotlin.test.assertTrue

class CarMotionTest {
    private val lat0 = 36.32; private val lon0 = 127.37; private val ky = 111_320.0; private val kx = ky * cos(Math.toRadians(lat0))
    private fun p(x: Double, y: Double) = LatLon(lat0 + y / ky, lon0 + x / kx)
    private fun xy(q: LatLon) = (q.lon - lon0) * kx to (q.lat - lat0) * ky

    /** 1초(±지연)마다 GPS, 33ms마다 화면. 화면 한 장당 이동 거리(m/s 로 환산)를 모음 */
    private fun drive(speed: (Double) -> Double, late: (Int) -> Int = { 0 }, noise: (Int) -> Double = { 0.0 }, sec: Int = 30): List<Double> {
        val line = listOf(p(0.0, -100.0), p(0.0, 2000.0)); val m = CarMotion(); val out = ArrayList<Double>()
        var y = 0.0; var t = 0L; var n = 0; var next = 0L; var last: LatLon? = null
        while (t < sec * 1000L) {
            y += speed(t / 1000.0) * 0.033
            if (t >= next) { m.fix(line, 100 + y + noise(n), speed(t / 1000.0), t); n++; next = n * 1000L + late(n) }
            val q = m.step(t)!!.at; last?.let { out += (xy(q).second - xy(it).second) / 0.033 }; last = q; t += 33
        }
        return out
    }
    @Test fun steadySpeedNeverStalls() {
        val v = drive({ 14.0 }, late = { if (it % 3 == 0) 350 else 0 }).drop(60)
        assertTrue(v.min() > 12.0 && v.max() < 16.0, "${v.min()}..${v.max()}")
    }
    @Test fun noisyGpsStaysSmooth() {
        val r = java.util.Random(3); val e = DoubleArray(99) { r.nextGaussian() * 3 }
        val v = drive({ 14.0 }, noise = { e[it] }).drop(60)
        assertTrue(v.min() > 7.0 && v.max() < 21.0, "${v.min()}..${v.max()}")
    }
    @Test fun brakingDoesNotGoBack() {
        val v = drive({ t -> if (t < 10) 14.0 else max(0.0, 14.0 - (t - 10) * 4) })
        assertTrue(v.min() >= -1e-6, "${v.min()}"); assertTrue(v.takeLast(200).max() < 0.05)
    }
    @Test fun parkedJitterIgnored() {
        val r = java.util.Random(5); val e = DoubleArray(99) { r.nextGaussian() * 3 }
        assertTrue(drive({ 0.0 }, noise = { e[it] }).max() < 0.01)
    }
    @Test fun followsCornerOnRoad() {   // 직각 모퉁이에서도 도로 선에서 벗어나지 않음
        val line = listOf(p(0.0, 0.0), p(0.0, 100.0), p(200.0, 100.0)); val m = CarMotion(); var s = 0.0; var t = 0L; var worst = 0.0; var turn = 0.0; var pb = Double.NaN
        while (s < 180) { if (t % 990 == 0L) m.fix(line, s, 8.0, t); val o = m.step(t)!!; val (x, y) = xy(o.at)
            worst = max(worst, min(abs(x), abs(y - 100))); if (!pb.isNaN()) turn = max(turn, abs(((o.bearing - pb + 540) % 360) - 180)); pb = o.bearing; s += 8 * 0.033; t += 33 }
        assertTrue(worst < 0.1, "off road $worst"); assertTrue(turn < 12, "turn $turn")
    }
    @Test fun sidewaysErrorMergesToCentre() {
        val m = CarMotion(); val (l, a) = CarMotion.straight(p(9.0, 0.0), 0.0, 10.0); m.fix(l, a, 10.0, 0)
        m.fix(listOf(p(0.0, -50.0), p(0.0, 500.0)), 60.0, 10.0, 1000)
        var t = 1000L; var px = xy(m.pose!!.at).first; assertTrue(px > 8.0)
        repeat(90) { t += 33; if (it == 30 || it == 60) m.fix(listOf(p(0.0, -50.0), p(0.0, 500.0)), 60.0 + it / 3.0, 10.0, t); val x = xy(m.step(t)!!.at).first; assertTrue(px - x < 0.6 && x > -0.1); px = x }
        assertTrue(px < 0.2, "$px")
    }
    @Test fun signalLossCoastsThenStops() {
        val m = CarMotion(); m.fix(listOf(p(0.0, 0.0), p(0.0, 900.0)), 0.0, 20.0, 0); var t = 0L
        repeat(200) { t += 33; m.step(t) }; assertTrue(xy(m.pose!!.at).second in 45.0..60.0, "${xy(m.pose!!.at)}"); assertTrue(m.pose!!.settled)
    }
    @Test fun farJumpMovesAtOnce() {
        val m = CarMotion(); m.fix(listOf(p(0.0, 0.0), p(0.0, 900.0)), 0.0, 5.0, 0); m.fix(listOf(p(500.0, 0.0), p(500.0, 900.0)), 10.0, 5.0, 1000)
        assertTrue(abs(xy(m.pose!!.at).first - 500) < 0.5)
    }
}
