package elvia.navi.guidance

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 0.2.25 현위치를 도로 선 위에서 끊기지 않게 움직인다.
 * 전에는 1초마다 오는 GPS 점까지 직선으로 옮기고 다음 점이 늦으면 멈춰 섰다가 다시 출발했다.
 * 지금은 점 사이에도 현재 속도로 도로(경로)를 따라 계속 나아가고, 새 점과의 차이는 속도를 조금 늘이거나 줄여 메운다.
 * 뒤로는 가지 않으며, 옆으로 벗어난 만큼은 0.6초쯤에 걸쳐 도로 가운데로 붙는다. 시각은 밀리초.
 */
class CarMotion {
    class Pose(val at: LatLon, val bearing: Double, /** 더 움직일 것이 없음(정차) */ val settled: Boolean)

    private var path: List<LatLon> = emptyList(); private var cum = DoubleArray(0)
    private var s = 0.0                 // 지금 그린 위치 (path 를 따라 간 거리)
    private var offX = 0.0; private var offY = 0.0   // 도로 선에서 벗어나 있는 만큼(m)
    private var fixS = 0.0; private var v = 0.0; private var fixAt = 0L; private var stepAt = 0L
    private var brg = Double.NaN; private var rate = 0.0
    var pose: Pose? = null; private set

    fun reset() { path = emptyList(); pose = null; brg = Double.NaN }

    /** 새 위치. [line] 앞으로 갈 도로 선(이 위치를 포함), [along] 그 선을 따라 잰 이 위치의 거리, [speed] m/s */
    fun fix(line: List<LatLon>, along: Double, speed: Double, now: Long) {
        if (line.size < 2) return
        val old = if (pose != null) step(now) else null
        path = line; cum = DoubleArray(line.size).also { for (i in 1 until line.size) it[i] = it[i - 1] + Route.dist(line[i - 1], line[i]) }
        fixS = along.coerceIn(0.0, cum.last()); v = speed.coerceAtLeast(0.0); fixAt = now; stepAt = now
        s = fixS; offX = 0.0; offY = 0.0
        if (old != null) {
            val (ps, d) = project(old.at)
            val p = at(ps); val kx = kx(p.lat)
            if (d + abs(ps - fixS) < JUMP_M) { s = ps; offX = (old.at.lon - p.lon) * kx; offY = (old.at.lat - p.lat) * KY } else { brg = Double.NaN; rate = v }
        } else rate = v
        pose = place(0.0)
    }

    /** 화면 한 장마다 */
    fun step(now: Long): Pose? {
        if (path.isEmpty()) return null
        val dt = ((now - stepAt) / 1000.0).coerceIn(0.0, 0.25); stepAt = now
        val age = (now - fixAt) / 1000.0
        val target = (fixS + v * age.coerceAtMost(COAST_S)).coerceAtMost(cum.last())
        val e = target - s
        val base = if (age < COAST_S) v else 0.0
        // 정차 중 GPS 흔들림은 따라가지 않음. 크게 벌어졌을 때만 옮김
        val aim = if (v < STILL && abs(e) < 12.0) 0.0 else (base + e / PULL_S).coerceIn(0.0, v * 1.6 + 6.0)
        rate += (aim - rate) * (1 - exp(-dt / 0.3))        // 속도가 계단처럼 바뀌지 않게
        if (aim == 0.0 && rate < 0.05) rate = 0.0
        s = (s + rate * dt).coerceIn(0.0, cum.last())
        val k = exp(-dt / 0.6); offX *= k; offY *= k
        if (hypot(offX, offY) < 0.05) { offX = 0.0; offY = 0.0 }
        return place(dt, rate < 0.02)
    }

    private fun place(dt: Double, still: Boolean = false): Pose {
        val p = at(s); val a = at((s - 3.0).coerceAtLeast(0.0)); val b = at((s + 6.0).coerceAtMost(cum.last()))
        val kx = kx(p.lat); val dx = (b.lon - a.lon) * kx; val dy = (b.lat - a.lat) * KY
        val want = if (hypot(dx, dy) > 0.5) (Math.toDegrees(atan2(dx, dy)) + 360) % 360 else if (brg.isNaN()) 0.0 else brg
        val db = if (brg.isNaN()) 0.0 else ((want - brg + 540) % 360) - 180
        brg = if (brg.isNaN()) want else (brg + db * (1 - exp(-dt / 0.25)) + 360) % 360
        return Pose(LatLon(p.lat + offY / KY, p.lon + offX / kx), brg, still && offX == 0.0 && offY == 0.0 && abs(db) < 0.3).also { pose = it }
    }

    private fun at(d: Double): LatLon {
        var i = cum.binarySearch(d).let { if (it >= 0) it else -it - 2 }.coerceIn(0, path.size - 2)
        while (i < path.size - 2 && cum[i + 1] - cum[i] < 1e-6) i++
        val k = ((d - cum[i]) / (cum[i + 1] - cum[i]).coerceAtLeast(1e-6)).coerceIn(0.0, 1.0); val a = path[i]; val b = path[i + 1]
        return LatLon(a.lat + (b.lat - a.lat) * k, a.lon + (b.lon - a.lon) * k)
    }

    /** 그려 둔 위치를 새 선에 이어 붙일 자리. 겹쳐 지나가는 길이면 새 GPS 쪽에 가까운 곳 */
    private fun project(p: LatLon): Pair<Double, Double> {
        var best = fixS; var bd = Double.MAX_VALUE; var score = Double.MAX_VALUE; val kx = kx(p.lat)
        for (i in 0 until path.size - 1) {
            val a = path[i]; val b = path[i + 1]
            val bx = (b.lon - a.lon) * kx; val by = (b.lat - a.lat) * KY; val px = (p.lon - a.lon) * kx; val py = (p.lat - a.lat) * KY
            val l2 = bx * bx + by * by; val t = if (l2 > 0) ((px * bx + py * by) / l2).coerceIn(0.0, 1.0) else 0.0
            val d = hypot(px - bx * t, py - by * t); val at = cum[i] + (cum[i + 1] - cum[i]) * t; val sc = d + 0.2 * abs(at - fixS)
            if (sc < score) { score = sc; best = at; bd = d }
        }
        return best to bd
    }

    companion object {
        private const val KY = 111_320.0
        private const val COAST_S = 2.6      // 새 점이 안 오면 이만큼만 이어 감 (그 뒤엔 부드럽게 멈춤)
        private const val PULL_S = 2.0       // 새 점과의 앞뒤 차이를 메우는 시간
        private const val STILL = 0.7        // m/s 아래는 정차로 봄
        private const val JUMP_M = 80.0      // 이보다 멀면(위치 튐·경로 재설정) 바로 옮김
        private fun kx(lat: Double) = KY * cos(Math.toRadians(lat))

        /** 경로에서 지금 자리 앞뒤만 잘라 냄 → (선, 그 선에서의 거리) */
        fun cut(r: Route, progress: Double, speed: Double): Pair<List<LatLon>, Double> {
            fun idx(d: Double) = r.cum.binarySearch(d).let { if (it >= 0) it else -it - 2 }.coerceIn(0, r.coords.size - 2)
            val i = idx((progress - 80).coerceAtLeast(0.0)); val j = idx((progress + maxOf(150.0, speed * 4)).coerceAtMost(r.length))
            return r.coords.subList(i, j + 2) to progress - r.cum[i]
        }

        /** 붙일 도로가 없을 때(주차장·새 길): 진행 방향으로 곧은 선 */
        fun straight(p: LatLon, bearing: Double, speed: Double): Pair<List<LatLon>, Double> {
            val b = Math.toRadians(bearing); val ahead = maxOf(20.0, speed * 3); val back = 20.0; val kx = kx(p.lat)
            fun go(m: Double) = LatLon(p.lat + cos(b) * m / KY, p.lon + sin(b) * m / kx)
            return listOf(go(-back), p, go(ahead)) to back
        }
    }
}
