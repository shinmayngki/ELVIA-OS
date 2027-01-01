package elvia.navi.guidance

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

/**
 * 0.2.46 손을 뗀 뒤 지도가 미끄러지는 움직임. 손의 속도 그대로 이어받아 서서히 느려진다.
 * 속도는 화면 점(px)/초, 시각은 밀리초. [density] 화면 밀도
 */
class Fling private constructor(private val vx: Double, private val vy: Double, private val density: Double, private val from: Long) {
    private var last = 0.0
    private val end = TAU * ln(hypot(vx, vy) / (STOP * density)).coerceAtLeast(0.0)
    var done = false; private set

    /** 지난 장면부터 지금까지 옮길 만큼 (x, y) */
    fun step(now: Long): Pair<Double, Double> {
        val t = ((now - from) / 1000.0).coerceIn(last, end.coerceAtLeast(last))
        val k = TAU * (exp(-last / TAU) - exp(-t / TAU)); last = t
        if (t >= end) done = true
        return vx * k to vy * k
    }

    companion object {
        /** 느려지는 빠르기(초): 처음 속도로 이 시간만큼 간 거리에서 멈춤 */
        const val TAU = 0.4
        private const val MIN = 90.0; private const val MAX = 5200.0; private const val STOP = 14.0   // dp/초
        /** 살짝 놓은 것이면 null (그 자리에 섬) */
        fun of(vx: Double, vy: Double, density: Double, now: Long): Fling? {
            val v = hypot(vx, vy) / density; if (v.isNaN() || v < MIN) return null
            val k = if (v > MAX) MAX / v else 1.0
            return Fling(vx * k, vy * k, density, now)
        }
    }
}

/** 지도 시점. pl·pt 는 왼쪽·위 여백(px) */
data class Cam(val lat: Double, val lon: Double, val zoom: Double, val tilt: Double, val bearing: Double, val pl: Double = 0.0, val pt: Double = 0.0)

/**
 * 0.2.46 시점 바꾸기(현위치로·2D/3D·확대). 도착할 곳이 달리는 차처럼 계속 움직여도 그쪽으로 이어진다.
 * 전에는 떠날 때의 차 자리로 옮긴 뒤, 그 사이 차가 간 만큼 툭 튀었다.
 */
class Glide(from: Cam, to: Cam, private val start: Long, private val ms: Int, viewW: Double, viewH: Double, density: Double) {
    private val a: Cam
    init {   // 아주 먼 곳에서 돌아올 때는 화면 하나 거리까지 당겨 놓고 시작 (사이의 지도를 전부 읽지 않게)
        val z = from.zoom.coerceIn(to.zoom - 3, to.zoom + 3); val size = 512.0 * density * 2.0.pow(minOf(z, to.zoom))
        val dx = (x(from.lon) - x(to.lon)) * size; val dy = (y(from.lat) - y(to.lat)) * size
        val far = hypot(dx, dy); val max = hypot(viewW, viewH)
        val k = if (far > max && far > 0) max / far else 1.0
        a = from.copy(lat = lat(y(to.lat) + dy * k / size), lon = lon(x(to.lon) + dx * k / size), zoom = z)
    }
    fun done(now: Long) = now - start >= ms

    fun at(to: Cam, now: Long): Cam {
        val t = ((now - start).toDouble() / ms).coerceIn(0.0, 1.0); if (t >= 1) return to
        val k = 1 - (1 - t).pow(3)                         // 누르자마자 움직이고 끝에서 부드럽게 섬
        fun m(p: Double, q: Double) = p + (q - p) * k
        val turn = ((to.bearing - a.bearing + 540) % 360 + 360) % 360 - 180
        return Cam(lat(m(y(a.lat), y(to.lat))), lon(m(x(a.lon), x(to.lon))), m(a.zoom, to.zoom), m(a.tilt, to.tilt), (a.bearing + turn * k + 360) % 360, m(a.pl, to.pl), m(a.pt, to.pt))
    }

    private companion object {
        fun x(lon: Double) = lon / 360 + 0.5
        fun lon(x: Double) = (x - 0.5) * 360
        fun y(lat: Double) = 0.5 - ln(tan(PI / 4 + Math.toRadians(lat) / 2)) / (2 * PI)
        fun lat(y: Double) = Math.toDegrees(2 * atan(exp((0.5 - y) * 2 * PI)) - PI / 2)
    }
}
