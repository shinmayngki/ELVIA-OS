package kr.elvia.navi

import elvia.navi.guidance.LatLon
import elvia.navi.guidance.Route
import elvia.navi.routing.Router
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

/**
 * 경로 이탈 판단 보조 + 재탐색 + (가상 주행용) 일부러 길을 벗어나는 우회로 만들기.
 * 판단 기준(사용자와 정함): 갈림길에서 경로에 없는 도로에 올라타면 바로(1초), 그 밖엔 25m 넘게 2초.
 */
class Rerouter(val router: Router) {
    private val g = router.g

    /** 점에서 경로까지 거리 (진행 위치 근처 구간만 확인) */
    fun distToRoute(p: LatLon, r: Route, aroundIdx: Int = 0): Double {
        val a0 = (aroundIdx - 40).coerceAtLeast(0); val a1 = (aroundIdx + 400).coerceAtMost(r.coords.size - 1)
        var best = Double.MAX_VALUE
        for (i in a0 until a1) best = minOf(best, segDist(p, r.coords[i], r.coords[i + 1]))
        return best
    }

    private fun segDist(p: LatLon, a: LatLon, b: LatLon): Double {
        val kx = 111_320.0 * cos(Math.toRadians(a.lat)); val ky = 111_320.0
        val bx = (b.lon - a.lon) * kx; val by = (b.lat - a.lat) * ky; val px = (p.lon - a.lon) * kx; val py = (p.lat - a.lat) * ky
        val l2 = bx * bx + by * by; val t = if (l2 > 0) ((px * bx + py * by) / l2).coerceIn(0.0, 1.0) else 0.0
        return hypot(px - bx * t, py - by * t)
    }

    /** 0.2.24 아파트 단지·주차장처럼 도로에서 떨어진 곳에 (거의) 서 있는가 → 나갈 도로를 여럿 비교해서 고름 */
    fun offRoad(pos: LatLon, speedKmh: Double): Boolean = speedKmh < 15 && runCatching { router.exits(pos.lat, pos.lon).isNotEmpty() }.getOrDefault(false)

    /** 최근 GPS 몇 개로 도로를 고르는 맵매칭 (갈림길·평행 도로에서 한 점만 보고 옆 도로로 잘못 붙는 것 방지) */
    private val matcher = elvia.navi.routing.MapMatcher(router)
    @Volatile var lastMatchedOff = -1.0; private set
    fun track(pos: LatLon, heading: Double, timeMs: Long) = synchronized(matcher) { matcher.add(pos.lat, pos.lon, heading, timeMs) }
    fun resetTrack() = synchronized(matcher) { matcher.reset() }

    /** 진행 방향으로 붙인 도로가 경로에 없는 도로인가 (갈림길에서 잘못 들어섬) */
    fun onOtherRoad(pos: LatLon, heading: Double, r: Route, idx: Int): Boolean {
        val m = synchronized(matcher) { if (matcher.size >= 3) matcher.match() else null }
        if (m != null && m.dist <= 25.0) {   // 점 여러 개로 고른 도로가 있으면 그것으로 판단
            val off = distToRoute(LatLon(m.lat, m.lon), r, idx); lastMatchedOff = off
            return off > 15.0
        }
        val s = router.snap(pos.lat, pos.lon, heading, 12.0) ?: return false
        return distToRoute(LatLon(s.lat, s.lon), r, idx) > 15.0
    }

    /** 사용자가 고른 경로 종류 (재탐색도 같은 종류로) */
    @Volatile var mode: elvia.navi.routing.RouteMode = elvia.navi.routing.RouteMode.RECOMMEND
    fun reroute(pos: LatLon, heading: Double, dest: LatLon): Route? = router.route(pos.lat, pos.lon, dest.lat, dest.lon, heading, mode)

    /** 가상 주행 테스트: 현재 위치에서 다음 갈림길 중 경로가 아닌 쪽으로 빠져 600m 달리는 우회로 */
    fun detour(pos: LatLon, heading: Double, main: Route, idx: Int): Route? {
        val st = router.snap(pos.lat, pos.lon, heading, 40.0) ?: return null
        val pts = ArrayList<LatLon>(); pts += LatLon(st.lat, st.lon)
        var e = st.edge; var diverged = false; var after = 0.0; var junctions = 0
        g.geometry(e).forEach { if (it !== g.geometry(e).first()) pts += LatLon(it[0], it[1]) }
        repeat(200) {
            val v = g.target(e); val back = g.source(e)
            val outs = (g.firstEdge(v) until g.lastEdge(v)).filter { g.target(it) != back }
            if (outs.isEmpty()) return@repeat
            val inBrg = bearing(g.geometry(e).let { it[it.size - 2] }, g.geometry(e).last())
            fun delta(f: Int) = abs(((bearing(g.geometry(f)[0], g.geometry(f)[1]) - inBrg + 540) % 360) - 180)
            val next = if (!diverged && outs.size >= 2) {
                junctions++
                val off = outs.filter { f -> val m = g.geometry(f).let { it[it.size / 2] }; distToRoute(LatLon(m[0], m[1]), main, idx) > 25 }
                if (off.isNotEmpty()) { diverged = true; off.minBy { delta(it) } } else outs.minBy { delta(it) }
            } else outs.minBy { delta(it) }
            e = next
            val geo = g.geometry(e)
            for (k in 1 until geo.size) { val p = LatLon(geo[k][0], geo[k][1]); if (diverged) after += Route.dist(pts.last(), p); pts += p }
            if (diverged && after > 600) return Route(pts, emptyList())
            if (junctions > 8 && !diverged) return null
        }
        return if (diverged) Route(pts, emptyList()) else null
    }

    private fun bearing(a: DoubleArray, b: DoubleArray) = (Math.toDegrees(atan2((b[1] - a[1]) * cos(Math.toRadians(a[0])), b[0] - a[0])) + 360) % 360

    /** 경유지: 두 경로 잇기 (앞 경로의 '도착'을 '경유지' 안내로 바꿈) */
    fun join(a: Route, b: Route): Route {
        val off = a.coords.size - 1
        val ia = a.instructions.map { if (it.sign == 4) it.copy(sign = 5, text = "경유지") else it }
        val ib = b.instructions.map { it.copy(fromIdx = it.fromIdx + off, toIdx = it.toIdx + off) }
        return Route(a.coords + b.coords.drop(1), ia + ib,
            a.maxSpeed + b.maxSpeed.map { Triple(it.first + off, it.second + off, it.third) },
            a.streets + b.streets.map { Triple(it.first + off, it.second + off, it.third) })
    }

    private val exits by lazy { elvia.navi.routing.RoundaboutExits(router.g) }
    /** 네이버 경로의 회전교차로에 '몇 번째 출구'를 붙임. 모르면 그대로(시계 방향으로 말함) */
    fun annotateExits(r: Route): Route = runCatching { exits.annotate(r) }.getOrDefault(r)

    /**
     * 네이버 경로에 제한속도 붙이기: 경로 점을 기기 도로망에 맞춰 보고 OSM 에 제한속도가 적힌 도로만 채움
     * (적히지 않은 도로는 표시하지 않음 — 틀린 숫자를 보여 주지 않으려고)
     */
    fun annotateLimits(r0: Route): Route {
        val r = annotateExits(r0)
        if (r.maxSpeed.any { it.third != null }) return r
        val g = router.g; val out = ArrayList<Triple<Int, Int, Int?>>()
        var i = 0
        while (i < r.coords.size - 1) {
            val a = r.coords[i]; val b = r.coords[i + 1]
            val hd = (Math.toDegrees(atan2((b.lon - a.lon) * cos(Math.toRadians(a.lat)), b.lat - a.lat)) + 360) % 360
            val m = LatLon((a.lat + b.lat) / 2, (a.lon + b.lon) / 2)
            val s = router.snap(m.lat, m.lon, hd, 15.0)
            val lim = s?.takeIf { g.speedTagged(it.edge) }?.let { g.speedKmh(it.edge) }
            if (out.isNotEmpty() && out.last().third == lim && out.last().second == i) out[out.size - 1] = Triple(out.last().first, i + 1, lim)
            else out += Triple(i, i + 1, lim)
            i++
        }
        return r.copy(maxSpeed = out)
    }
}
