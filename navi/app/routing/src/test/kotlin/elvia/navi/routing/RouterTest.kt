package elvia.navi.routing

import elvia.navi.guidance.GuidanceEngine
import elvia.navi.guidance.LatLon
import elvia.navi.guidance.Route
import elvia.navi.guidance.RouteJson
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.math.roundToInt
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 실제 한국 도로망으로 기기 안 경로 계산 검증:
 *  - GraphHopper 기준 경로와 거리 비교, 계산 시간
 *  - 경로에서 벗어난 곳에서 재탐색
 *  - 만든 경로로 길안내 엔진이 끝까지 안내하는지
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RouterTest {
    private lateinit var router: Router
    private val report = StringBuilder()
    private val routesDir = File(System.getProperty("routes").ifBlank { "routes" })

    @BeforeAll fun load() {
        val f = File(System.getProperty("graph").ifBlank { "graph/seoul.elvg" })
        assumeTrue(f.exists(), "graph missing: $f")
        val t = System.nanoTime(); router = Router(RoadGraph(f))
        log("graph ${f.name}: nodes ${router.g.nodeCount} edges ${router.g.edgeCount} restrictions ${router.g.banned.size + router.g.only.size}, load ${(System.nanoTime() - t) / 1_000_000} ms")
    }

    private fun log(s: String) { println(s); report.appendLine(s); File("build/routing-report.txt").apply { parentFile.mkdirs(); writeText(report.toString()) } }
    private fun gh(name: String): Route = RouteJson.parse(File(routesDir, "$name.json").readText())

    private fun compare(name: String) {
        val ref = gh(name); val a = ref.coords.first(); val b = ref.coords.last()
        val t = System.nanoTime()
        val r = router.route(a.lat, a.lon, b.lat, b.lon)
        val ms = (System.nanoTime() - t) / 1_000_000
        assertNotNull(r, "$name: 경로 없음")
        val ratio = r.length / ref.length
        log("$name: ELVIA ${r.length.roundToInt()} m vs GraphHopper ${ref.length.roundToInt()} m (x${"%.2f".format(ratio)}), ${r.totalTimeS / 60} min, ${ms} ms, settled ${router.lastSettled}")
        r.instructions.forEach { log("   ${it.sign}\t${it.distanceM} m\t${it.text}") }
        assertTrue(ratio in 0.8..1.3, "$name: 거리 차이가 큼 x$ratio")
        assertTrue(ms < 5000, "$name: 너무 느림 $ms ms")
        drive(name, r)
    }

    /** 만든 경로를 길안내 엔진으로 끝까지 달려보기 */
    private fun drive(name: String, r: Route) {
        val g = GuidanceEngine(r); var s = 0.0; var spoken = 0; var arrived = false
        while (s <= r.length + 30) {
            val i = r.cum.indexOfLast { it <= s }.coerceAtMost(r.coords.size - 2).coerceAtLeast(0)
            val a = r.coords[i]; val b = r.coords[i + 1]; val seg = (r.cum[i + 1] - r.cum[i]).coerceAtLeast(0.01)
            val f = ((s - r.cum[i]) / seg).coerceIn(0.0, 1.0)
            val (st, anns) = g.update(LatLon(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f), 45.0)
            anns.forEach { spoken++; if (spoken <= 12) log("   🔊 ${it.text}") }
            if (st.arrived) { arrived = true; break }
            s += 12.5
        }
        log("   $name 안내 ${spoken}회, 도착 $arrived")
        assertTrue(arrived, "$name: 도착 안내 없음"); assertTrue(spoken >= 2, "$name: 안내가 너무 적음")
    }

    @Test fun cityRoute() = compare("city_cityhall_to_gangnam")
    @Test fun residentialRoute() = compare("residential_suwon_school_to_station")
    @Test fun highwayRoute() = compare("highway_pangyo_to_yeongtong")

    /** 경로 중간에서 다른 길로 빠졌다고 보고, 그 자리에서 목적지까지 다시 찾기 */
    @Test fun rerouteFromOffRoute() {
        val ref = gh("city_cityhall_to_gangnam"); val dest = ref.coords.last()
        var tested = 0; var ok = 0
        for (sM in listOf(800.0, 2500.0, 5000.0)) {
            val i = ref.cum.indexOfLast { it <= sM }; val p = ref.coords[i]
            // 경로 근처의 '다른 도로' 위 점 찾기 (경로에서 40m 이상 떨어진 도로)
            val near = router.g.edgesNear(p.lat, p.lon).firstOrNull { e ->
                val geo = router.g.geometry(e); val m = geo[geo.size / 2]
                val d = ref.coords.minOf { Route.dist(it, LatLon(m[0], m[1])) }
                d in 40.0..400.0
            } ?: continue
            val geo = router.g.geometry(near); val m = geo[geo.size / 2]
            tested++
            val t = System.nanoTime(); val r = router.route(m[0], m[1], dest.lat, dest.lon)
            val ms = (System.nanoTime() - t) / 1_000_000
            log("reroute at ${sM.toInt()} m (${router.g.displayName(near)}): ${r?.length?.roundToInt()} m, $ms ms")
            if (r != null) ok++
            assertTrue(ms < 3000, "재탐색 느림 $ms ms")
        }
        assertTrue(tested > 0 && ok == tested, "재탐색 실패 $ok/$tested")
    }

    /** 진행 방향을 반영해 붙이기: 반대 방향이면 다른 간선 */
    @Test fun headingAwareSnap() {
        val ref = gh("city_cityhall_to_gangnam"); val i = ref.coords.size / 3; val a = ref.coords[i]; val b = ref.coords[i + 1]
        val hd = (Math.toDegrees(Math.atan2((b.lon - a.lon) * Math.cos(Math.toRadians(a.lat)), b.lat - a.lat)) + 360) % 360
        val fwd = router.snap(a.lat, a.lon, hd); val back = router.snap(a.lat, a.lon, (hd + 180) % 360)
        assertNotNull(fwd); assertNotNull(back)
        log("snap forward edge ${fwd.edge} (${fwd.bearing.roundToInt()}°) / backward edge ${back.edge} (${back.bearing.roundToInt()}°), heading ${hd.roundToInt()}°")
        assertTrue(Math.abs(((fwd.bearing - hd + 540) % 360) - 180) < 60)
    }

    /** 전국 도로망이면 서울→부산 시간 측정 */
    @Test fun longRoute() {
        assumeTrue(router.g.nodeCount > 1_500_000, "전국 도로망 아님")
        val t = System.nanoTime(); val r = router.route(37.5663, 126.9779, 35.1798, 129.0750)
        val ms = (System.nanoTime() - t) / 1_000_000
        log("Seoul→Busan: ${r?.length?.div(1000)?.roundToInt()} km, ${r?.totalTimeS?.div(60)} min, $ms ms, settled ${router.lastSettled}")
        assertNotNull(r)
    }
}
