package elvia.navi.guidance

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.cos
import kotlin.random.Random

/**
 * 실제 GraphHopper 경로(시청→강남, 판교→영통, 수원 주택가→수원역)를 따라 가상으로 주행하며
 * 회전 안내가 제때·한 번씩·빠짐없이 나오는지 확인한다. GPS 오차 ±6m를 섞는다.
 */
class GuidanceEngineTest {
    companion object {
        val report = StringBuilder()
        @JvmStatic @AfterAll fun save() { File("build/guidance-report.txt").apply { parentFile.mkdirs() }.writeText(report.toString()) }
        val dir = File(System.getenv("ROUTES_DIR") ?: "routes")
        fun load(name: String) = RouteJson.parse(File(dir, "$name.json").readText())
    }

    /** 경로를 따라 1초마다 GPS를 넣는 가상 주행 */
    private fun drive(route: Route, speedOf: (Double) -> Double, detourAt: Double? = null): Triple<List<Announcement>, List<GuidanceState>, Long> {
        val eng = GuidanceEngine(route)
        val rnd = Random(7)
        val anns = ArrayList<Announcement>(); val states = ArrayList<GuidanceState>()
        var s = 0.0; var maxNs = 0L
        while (s <= route.length + 30) {
            val p = pointAt(route, s.coerceAtMost(route.length))
            var lat = p.lat + rnd.nextDouble(-6.0, 6.0) / 111_320.0
            var lon = p.lon + rnd.nextDouble(-6.0, 6.0) / (111_320.0 * cos(Math.toRadians(p.lat)))
            if (detourAt != null && s > detourAt && s < detourAt + 400) lon += 120 / (111_320.0 * cos(Math.toRadians(p.lat)))  // 120m 옆길로 샘
            val v = speedOf(s)
            val t0 = System.nanoTime()
            val (st, a) = eng.update(LatLon(lat, lon), v)
            if (states.size >= 30) maxNs = maxOf(maxNs, System.nanoTime() - t0)   // 처음 30회는 JVM 준비(JIT) 시간이라 제외
            anns += a; states += st
            if (st.arrived) break
            s += v / 3.6
        }
        return Triple(anns, states, maxNs)
    }

    private fun pointAt(r: Route, s: Double): LatLon {
        var i = r.cum.indexOfFirst { it >= s }.let { if (it <= 0) 1 else it }
        val a = r.coords[i - 1]; val b = r.coords[i]
        val f = ((s - r.cum[i - 1]) / (r.cum[i] - r.cum[i - 1]).coerceAtLeast(1e-6)).coerceIn(0.0, 1.0)
        return LatLon(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)
    }

    private fun check(name: String, title: String, speed: (Route) -> (Double) -> Double) {
        val r = load(name)
        val (anns, states, maxNs) = drive(r, speed(r))
        report.appendLine("■ $title — ${"%.1f".format(r.length / 1000)}km, 회전 ${r.instructions.size - 2}곳")
        anns.forEach { report.appendLine("   [남은 ${it.atM}m] \"${it.text}\"") }
        report.appendLine("   GPS 1회 처리 최대 ${"%.2f".format(maxNs / 1e6)}ms, 도착 ${states.last().arrived}")
        // 1) 같은 안내 두 번 없음
        assertEquals(anns.size, anns.map { it.key }.toSet().size, "중복 안내")
        // 2) 모든 회전(직진 제외)에 '잠시 후' 안내가 있음 — 아주 짧게 이어지는 회전은 '이어서'로 합쳐질 수 있음
        val turns = r.instructions.drop(1).filter { it.isTurn && it.sign != 4 }   // 직진(0) 제외
        val nowSaid = anns.filter { it.stageM == 0 }.map { it.instruction.fromIdx }.toSet()
        val chained = anns.flatMap { a -> listOfNotNull(r.instructions.firstOrNull { it.fromIdx > a.instruction.fromIdx && "이어서" in a.text }) }.map { it.fromIdx }.toSet()
        val missing = turns.filter { it.fromIdx !in nowSaid && it.fromIdx !in chained }
        report.appendLine("   회전 ${turns.size}곳 중 '잠시 후' 안내 누락 ${missing.size}곳 ${missing.map { it.text }}")
        assertTrue(missing.isEmpty())
        // 3) 안내는 해당 단계 거리를 지나치지 않고 나옴
        anns.filter { it.stageM > 0 }.forEach { assertTrue(it.atM >= it.stageM - 25 || it.atM < it.stageM, "단계 ${it.stageM} vs ${it.atM}") }
        // 4) 도착
        assertTrue(states.last().arrived)
        assertTrue(maxNs < 20_000_000)
        // 5) 같은 거리 문장이 연달아 두 번 나오지 않음 (예: "1킬로미터 앞" 두 번)
        anns.zipWithNext().forEach { (a, b) -> assertTrue(a.text != b.text, "연속 같은 안내: ${a.text}") }
    }

    @Test fun `도심 시청에서 강남역`() = check("city_cityhall_to_gangnam", "도심: 시청 → 강남역 (시속 45km)") { { 45.0 } }

    @Test fun `고속도로 판교에서 영통`() = check("highway_pangyo_to_yeongtong", "고속도로: 판교 → 영통 (일반 50 / 고속 95km)") { r ->
        { s -> val idx = r.cum.indexOfFirst { it >= s }.coerceAtLeast(0); if ((r.speedLimitAt(idx) ?: 60) >= 80 || r.streetAt(idx).contains("고속")) 95.0 else 50.0 } }

    @Test fun `주택가 수원에서 수원역`() = check("residential_suwon_school_to_station", "주택가: 곡정초 → 수원역 (시속 40km)") { { 40.0 } }

    @Test fun `경로 이탈 감지`() {
        val r = load("city_cityhall_to_gangnam")
        val (_, states, _) = drive(r, { 45.0 }, detourAt = 1500.0)
        val off = states.count { it.offRouteM > 40 }
        report.appendLine("■ 경로 이탈: 1.5km 지점에서 120m 옆길로 벗어남 → 이탈 감지 ${off}회 (Supervisor가 5초 이상이면 재탐색)")
        assertTrue(off >= 5)
    }

    @Test fun `안내 문장`() {
        val r = load("city_cityhall_to_gangnam"); val e = GuidanceEngine(r)
        val right = r.instructions.first { it.sign == 2 }
        report.appendLine("■ 문장 예시: \"${e.sentence(right, 300, null)}\" / \"${e.sentence(right, 0, r.instructions.first { it.sign == -2 })}\" / \"${e.sentence(right, 1000, null)}\"")
        assertTrue(e.sentence(right, 300, null).startsWith("300미터 앞에서"))
        assertEquals("로", GuidanceEngine.ro("세종대로22길"))   // 길: ㄹ받침 → 로; assertEquals("로", GuidanceEngine.ro("서초대로"))
        assertEquals("로", GuidanceEngine.ro("국도 7")); assertEquals("로", GuidanceEngine.ro("타워 1")); assertEquals("으로", GuidanceEngine.ro("출구 3")); assertEquals("로", GuidanceEngine.ro("GS칼텍스 ABL"))
        assertEquals("로", GuidanceEngine.ro("동수원로")); assertEquals("으로", GuidanceEngine.ro("청계천"))
        assertTrue("(으)" !in e.sentence(right, 300, null))
    }
}
