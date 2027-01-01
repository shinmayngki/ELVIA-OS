package elvia.navi.guidance
import kotlin.test.*

class TripsTest {
    private fun line(n: Int, lat0: Double = 36.3) = (0 until n).map { LatLon(lat0 + it * 0.0002, 127.4 + if (it > n / 2) (it - n / 2) * 0.0002 else 0.0) }
    @Test fun savesAndLoads() {
        val t = Trips(); val p = line(300); t.start(); p.forEach { t.add(it) }
        assertTrue(t.finish(p.last(), 1000)); assertEquals(1, t.size)
        val u = Trips(t.lines().asSequence()); assertEquals(1, u.size); val g = u.to(p.last(), p.first()); assertEquals(1, g.size); assertTrue(g[0].size < 20, "${g[0].size}")
        assertTrue(Math.abs(g[0].last().lat - p.last().lat) < 2e-5)
        assertTrue(u.to(p.last(), LatLon(36.5, 127.9)).isEmpty(), "지나간 길에서 먼 곳"); assertTrue(u.to(p.first(), p.last()).isEmpty(), "다른 목적지")
        u.clear(); assertEquals(0, u.size); assertTrue(u.lines().isEmpty())
    }
    @Test fun skipsShortOrUnfinished() {
        val t = Trips(); t.start(); line(30).forEach { t.add(it) }; assertFalse(t.finish(line(30).last(), 1))
        t.start(); line(300).forEach { t.add(it) }; assertFalse(t.finish(LatLon(36.0, 127.0), 1)); assertEquals(0, Trips(sequenceOf("깨진 줄", "1\t2")).size)
    }
    @Test fun keepsNewest() { val t = Trips(); repeat(45) { k -> t.start(); line(300).forEach { t.add(it) }; t.finish(line(300).last(), k.toLong()) }; assertEquals(Trips.MAX, t.size) }
    @Test fun toll() {
        val l = TollTalk.merge(listOf(Hazard("hpgate", 3000.0), Hazard("toll", 3010.0), Hazard("toll", 3020.0), Hazard("hpgate", 9000.0))); assertEquals(listOf("toll", "hpgate"), l.map { it.kind })
        val t = TollTalk(); val said = (0..10000 step 20).mapNotNull { t.step(l, it.toDouble(), 90.0, "no", false).say }
        assertEquals(listOf("1킬로미터 앞 요금소가 있습니다. 일반 차로를 이용하세요.", "1킬로미터 앞 하이패스 전용 요금소가 있습니다."), said)
        assertEquals("500미터 앞 요금소가 있습니다. 하이패스 차로를 이용하세요.", TollTalk().step(l, 2500.0, 40.0, "yes", false).say); assertNull(TollTalk().step(l, 1000.0, 90.0, "", false).chip)
    }
}
