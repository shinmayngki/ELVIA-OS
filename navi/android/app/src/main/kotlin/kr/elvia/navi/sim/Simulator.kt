package kr.elvia.navi.sim

import elvia.navi.guidance.LatLon
import elvia.navi.guidance.Route
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.max

/**
 * 가상 주행: 실제 경로를 따라 차를 움직인다 (가상 기기 테스트용).
 * 제한속도의 90~95%로 달리고, 회전 앞에서는 속도를 줄인다.
 */
class Simulator(private var route: Route, private val speedup: Double = 4.0, private val over: Double = 0.93) {
    var s = 0.0; private set                 // 경로를 따라 온 거리 (m)
    var v = 0.0; private set                 // m/s
    var simMs = 0L; private set
    private var turns = route.instructions.drop(1).filter { it.sign != 0 }.map { route.cum[it.fromIdx.coerceIn(0, route.coords.size - 1)] }
    val done get() = s >= route.length - 1

    /** 다른 경로(우회로·재탐색 경로)로 갈아타기: 그 경로의 처음부터 이어 달림 */
    fun follow(r: Route) {
        route = r; s = 0.0
        turns = r.instructions.drop(1).filter { it.sign != 0 }.map { r.cum[it.fromIdx.coerceIn(0, r.coords.size - 1)] }
    }
    val current get() = route

    data class SimFix(val pos: LatLon, val speedKmh: Double, val headingDeg: Double, val timeMs: Long, val idx: Int)

    fun step(dtRealS: Double): SimFix {
        val dt = dtRealS * speedup
        val idx = indexAt(s)
        val limit = (route.speedLimitAt(idx) ?: 50).toDouble()
        val dTurn = turns.firstOrNull { it > s + 1 }?.minus(s) ?: (route.length - s)
        val target = min(limit * over, 18.0 + dTurn * 0.35) / 3.6          // km/h → m/s
        v = if (v < target) min(target, v + 2.2 * dt) else max(target, v - 3.0 * dt)
        s = min(route.length, s + v * dt)
        simMs += (dt * 1000).toLong()
        val i = indexAt(s)
        val a = route.coords[i]; val b = route.coords[min(i + 1, route.coords.size - 1)]
        val seg = (route.cum[min(i + 1, route.coords.size - 1)] - route.cum[i]).coerceAtLeast(0.01)
        val f = ((s - route.cum[i]) / seg).coerceIn(0.0, 1.0)
        val pos = LatLon(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)
        val hd = Math.toDegrees(atan2((b.lon - a.lon) * cos(Math.toRadians(a.lat)), b.lat - a.lat))
        return SimFix(pos, v * 3.6, (hd + 360) % 360, simMs, i)
    }

    fun indexAt(d: Double): Int {
        var lo = 0; var hi = route.cum.size - 1
        while (lo < hi) { val mid = (lo + hi + 1) / 2; if (route.cum[mid] <= d) lo = mid else hi = mid - 1 }
        return lo.coerceAtMost(route.coords.size - 2).coerceAtLeast(0)
    }
}
