package elvia.navi.ai

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Dead Reckoning: GPS가 끊기거나 튈 때(터널·지하차도·고층 빌딩) 차량 속도와 회전(자이로)으로 위치를 이어서 추정한다.
 * 요구사항 11장: "자체 내비는 GPS·차량 신호 융합과 Dead Reckoning을 직접 지원"
 *
 *  - GPS 정상: GPS 위치에 수렴 (정확도에 따라 가중 평균)
 *  - GPS 끊김: 마지막 위치 + 속도·방향으로 적분
 *  - 경로가 있으면 추정 위치를 경로 선 위로 끌어당겨(경로 고정) 오차가 쌓이지 않게 함
 *  - GPS 복귀: 순간이동 없이 몇 초에 걸쳐 부드럽게 보정
 */
class DeadReckoning(private val route: List<Pair<Double, Double>>? = null) {
    var lat = 0.0; private set
    var lon = 0.0; private set
    var heading = 0.0; private set   // 도, 북=0 시계방향
    var gpsLostMs = 0L; private set
    private var init = false
    private var lastMs = 0L
    private var routeT = 0.0          // 경로를 따라 진행한 거리 (m)

    val usingDr get() = gpsLostMs > 1500

    fun gps(lat: Double, lon: Double, accuracyM: Double, headingDeg: Double?, timeMs: Long) {
        if (!init) { this.lat = lat; this.lon = lon; heading = headingDeg ?: 0.0; init = true; lastMs = timeMs; projectToRoute(); return }
        if (accuracyM > 50) return                       // 너무 부정확한 GPS는 버림 (터널 입구 튐)
        val w = when { gpsLostMs > 1500 -> 0.25; accuracyM < 10 -> 0.85; else -> 0.6 }   // 복귀 직후엔 천천히 보정
        this.lat += (lat - this.lat) * w
        this.lon += (lon - this.lon) * w
        headingDeg?.let { heading = blendAngle(heading, it, 0.5) }
        gpsLostMs = 0
        projectToRoute()
    }

    /** 차량 속도(OBD·휠속도, 없으면 마지막 GPS 속도)와 자이로 회전속도(도/초)로 이동 */
    fun sensors(speedKmh: Double, yawRateDegS: Double, timeMs: Long, gpsAvailable: Boolean) {
        if (!init) return
        val dt = ((timeMs - lastMs).coerceIn(0, 2000)) / 1000.0
        lastMs = timeMs
        if (!gpsAvailable) gpsLostMs += (dt * 1000).toLong()
        if (gpsAvailable) return                        // GPS가 있으면 gps()가 위치를 잡음
        heading = (heading + yawRateDegS * dt + 360) % 360
        val d = speedKmh / 3.6 * dt
        if (route != null && route.size >= 2) {          // 경로 고정: 경로를 따라 d만큼 전진
            routeT += d
            val (p, h) = pointAt(routeT)
            lat = p.first; lon = p.second; heading = blendAngle(heading, h, 0.7)
        } else {
            val r = Math.toRadians(heading)
            lat += d * cos(r) / 111_320.0
            lon += d * sin(r) / (111_320.0 * cos(Math.toRadians(lat)))
        }
    }

    // ---- 경로 계산 도우미 ----
    private fun segLen(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
        val dy = (b.first - a.first) * 111_320.0
        val dx = (b.second - a.second) * 111_320.0 * cos(Math.toRadians(a.first))
        return sqrt(dx * dx + dy * dy)
    }

    private fun pointAt(t: Double): Pair<Pair<Double, Double>, Double> {
        val r = route!!
        var acc = 0.0
        for (i in 0 until r.size - 1) {
            val l = segLen(r[i], r[i + 1])
            if (acc + l >= t) {
                val f = ((t - acc) / l).coerceIn(0.0, 1.0)
                val p = r[i].first + (r[i + 1].first - r[i].first) * f to r[i].second + (r[i + 1].second - r[i].second) * f
                return p to bearing(r[i], r[i + 1])
            }
            acc += l
        }
        return r.last() to bearing(r[r.size - 2], r.last())
    }

    private fun projectToRoute() {
        val r = route ?: return
        if (r.size < 2) return
        var best = Double.MAX_VALUE; var bestT = 0.0; var acc = 0.0
        for (i in 0 until r.size - 1) {
            val a = r[i]; val b = r[i + 1]; val l = segLen(a, b)
            val ky = 111_320.0; val kx = 111_320.0 * cos(Math.toRadians(a.first))
            val bx = (b.second - a.second) * kx; val by = (b.first - a.first) * ky
            val px = (lon - a.second) * kx; val py = (lat - a.first) * ky
            val f = ((px * bx + py * by) / (l * l)).coerceIn(0.0, 1.0)
            val dx = px - bx * f; val dy = py - by * f
            val dist = sqrt(dx * dx + dy * dy)
            if (dist < best) { best = dist; bestT = acc + f * l }
            acc += l
        }
        routeT = bestT
    }

    companion object {
        fun bearing(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
            val dy = b.first - a.first
            val dx = (b.second - a.second) * cos(Math.toRadians(a.first))
            return (Math.toDegrees(atan2(dx, dy)) + 360) % 360
        }
        fun blendAngle(a: Double, b: Double, w: Double): Double {
            var d = ((b - a + 540) % 360) - 180
            return (a + d * w + 360) % 360
        }
        fun meters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val dy = (lat2 - lat1) * 111_320.0
            val dx = (lon2 - lon1) * 111_320.0 * cos(Math.toRadians(lat1))
            return sqrt(dx * dx + dy * dy)
        }
    }
}
