package elvia.navi.camera

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class SectionControlTest {
    private val lon = 127.0; private fun lat(m: Double) = 37.0 + m / 111_195.0
    private fun cam(id: String, m: Double, role: Int, len: Double = 5000.0, dir: String = "", limit: Int = 100) = Camera(id, lat(m), lon, limit, "기타", false, role, len, "시험로", dir)
    private val north = listOf(cam("S", 1000.0, 1), cam("S2", 1010.0, 1), cam("E", 6000.0, 2))
    private fun drive(e: SectionEngine, from: Double, to: Double, kmh: (Double) -> Double, skip: (Double) -> Boolean = { false }): List<SectionEvent> {
        val out = ArrayList<SectionEvent>(); var x = from; var t = 0L; val dir = if (to > from) 1 else -1
        while ((to - x) * dir > 0) { val v = kmh(x); if (!skip(x)) out += e.onFix(Fix(lat(x), lon + 0.0001, v, if (dir > 0) 0.0 else 180.0, t)); x += dir * v / 3.6; t += 1000 }
        return out
    }

    @Test fun `시점과 종점 읽기`() {
        assertEquals(1, SectionData.role("1", "", "기타")); assertEquals(2, SectionData.role("02", "", "기타"))
        assertEquals(1, SectionData.role("", "제2자유로 시점 3차로", "기타")); assertEquals(0, SectionData.role("", "버스종점사거리", "기타")); assertEquals(0, SectionData.role("", "시점", "신호"))
        assertEquals(7970.0, SectionData.lengthM("7.97"), 0.1); assertEquals(5000.0, SectionData.lengthM("5000")); assertEquals(0.0, SectionData.lengthM("200")); assertEquals(0.0, SectionData.lengthM(""))
        assertEquals("구리→포천", SectionData.direction("10.5km 시점 1, 2차로(구리->포천)"))
    }

    @Test fun `차로별 카메라는 한 구간`() { val s = SectionData.pair(north); assertEquals(1, s.size); assertEquals(5000.0, s[0].lengthM) }

    @Test fun `평균 속도와 시작·끝`() {
        val e = SectionEngine(SectionData.pair(north))
        val ev = drive(e, 0.0, 7000.0, { 90.0 })
        assertTrue(ev.first() is SectionEvent.Enter); val x = ev.last() as SectionEvent.Exit
        assertEquals(90.0, x.avgKmh.toDouble(), 2.0); assertEquals(2, ev.size); assertNull(e.active)
    }

    @Test fun `앞에서 빨리 달리면 평균 초과를 되풀이해 알림`() {
        val ev = drive(SectionEngine(SectionData.pair(north)), 0.0, 7000.0, { if (it < 3500) 125.0 else 80.0 })
        assertTrue(ev.count { it is SectionEvent.Over } in 2..6); assertTrue(ev.last() is SectionEvent.Exit)
    }

    @Test fun `반대로 달리면 시작하지 않음`() {
        val e = SectionEngine(SectionData.pair(north)); assertTrue(drive(e, 7000.0, 0.0, { 90.0 }).isEmpty())
        val f = Fix(lat(6400.0), lon, 90.0, 180.0, 0); assertFalse(e.relevant(north[2], f, null)); assertFalse(e.relevant(north[0], f, null))
        assertTrue(e.relevant(north[0], Fix(lat(600.0), lon, 90.0, 0.0, 0), null))
    }

    @Test fun `경로가 종점으로 가지 않으면 시작하지 않음`() {
        val e = SectionEngine(SectionData.pair(north)); var n = 0
        for (i in 0..80) n += e.onFix(Fix(lat(i * 25.0), lon, 90.0, 0.0, i * 1000L), { null }).size
        assertEquals(0, n)
    }

    @Test fun `중간에 되돌아가면 조용히 끝냄`() {
        val e = SectionEngine(SectionData.pair(north)); var t = 0L; val ev = ArrayList<SectionEvent>()
        for (i in 0..120) ev += e.onFix(Fix(lat(i * 25.0), lon, 90.0, 0.0, (t++) * 1000))
        for (i in 120 downTo 0) ev += e.onFix(Fix(lat(i * 25.0), lon + 0.0002, 90.0, 180.0, (t++) * 1000))
        assertTrue(ev[0] is SectionEvent.Enter); assertTrue(ev.last() is SectionEvent.Left); assertEquals(1, ev.count { it is SectionEvent.Left }); assertEquals(0, ev.count { it is SectionEvent.Exit })
    }

    @Test fun `터널에서 GPS가 끊겨도 평균이 크게 틀리지 않음`() {
        val ev = drive(SectionEngine(SectionData.pair(north)), 0.0, 7000.0, { 95.0 }, { it in 2000.0..4500.0 })
        assertEquals(95.0, (ev.last() as SectionEvent.Exit).avgKmh.toDouble(), 3.0)
    }

    @Test fun `정체로 멈춰 있던 시간도 평균에 들어감`() {
        val e = SectionEngine(SectionData.pair(north)); var t = 0L; var x = 0.0; val ev = ArrayList<SectionEvent>()
        while (x < 6500) { val stop = x in 3000.0..3025.0 && t < 300_000; val v = if (stop) 0.0 else 90.0; ev += e.onFix(Fix(lat(x), lon, v, 0.0, t)); x += v / 3.6; t += 1000 }
        assertTrue((ev.last() as SectionEvent.Exit).avgKmh in 45..70)
    }

    @Test fun `터널에서 추정 위치가 뒤처졌다가 나오면서 바로잡힘`() {
        for (guess in listOf(60.0, 130.0)) {
            val e = SectionEngine(SectionData.pair(north)); val route = Any(); val ev = ArrayList<SectionEvent>(); var x = 0.0; var shown = 0.0; var t = 0L
            while (x < 7000) {
                x += 95 / 3.6; t += 1000; val inside = x in 2000.0..4500.0
                shown = if (inside) shown + guess / 3.6 else x
                ev += e.onFix(Fix(lat(shown), lon, if (inside) guess else 95.0, 0.0, t), { c -> ((c.lat - 37.0) * 111_195.0 - shown).takeIf { it >= 0 } }, shown, route)
            }
            assertEquals(95.0, (ev.last() as SectionEvent.Exit).avgKmh.toDouble(), 2.0)
        }
    }

    @Test fun `종점부터 지나왔으면 굽은 길이라 방향이 맞아 보여도 시작하지 않음`() {
        val e = SectionEngine(SectionData.pair(north)); var t = 0L; val ev = ArrayList<SectionEvent>()
        for (i in 0..260) { val m = 6500.0 - i * 25; ev += e.onFix(Fix(lat(m), lon, 90.0, if (m < 1500) 60.0 else 180.0, (t++) * 1000)) }
        assertEquals(0, ev.size)
    }
}
