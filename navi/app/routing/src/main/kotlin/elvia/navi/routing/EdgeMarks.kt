package elvia.navi.routing

import elvia.navi.guidance.LatLon
import elvia.navi.guidance.Route
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor

/**
 * 0.2.46 길 찾기에서 '이 도로가 표시한 곳에 걸리나'를 물어보는 표. 전국을 미리 훑지 않고 살펴보는 도로만 그때 확인해서 기억한다.
 * [deg] 격자 크기(도), [near] 판정
 */
abstract class EdgeMarks(private val g: RoadGraph) {
    private val seen = ByteArray(g.edgeCount)   // 0 모름, 1 아님, 2 맞음
    fun hit(e: Int): Boolean { val s = seen[e]; if (s != 0.toByte()) return s == 2.toByte(); val h = test(e); seen[e] = if (h) 2 else 1; return h }
    protected abstract fun test(e: Int): Boolean
}

/** 점을 작은 칸으로 묶어 빨리 찾기 */
class PointGrid(val lat: DoubleArray, val lon: DoubleArray, private val deg: Double) {
    private val cells = HashMap<Long, IntArray>()
    init { for (i in lat.indices) { val k = key(row(lat[i]), row(lon[i])); cells[k] = (cells[k] ?: IntArray(0)) + i } }
    private fun row(v: Double) = floor(v / deg).toLong()
    private fun key(y: Long, x: Long) = y * 10_000_000 + x
    /** [m] 미터 안의 점마다 부름 (m 은 칸 크기보다 작아야 함) */
    fun near(la: Double, lo: Double, m: Double, f: (Int, Double) -> Unit) {
        for (y in row(la) - 1..row(la) + 1) for (x in row(lo) - 1..row(lo) + 1) cells[key(y, x)]?.forEach { i -> val d = RoadGraph.meters(la, lo, lat[i], lon[i]); if (d <= m) f(i, d) }
    }
}

/** 어린이 보호구역: 시설에서 [radius] m 안을 지나는 일반도로 (자동차 전용 큰길은 뺌) */
class SchoolZones(private val g: RoadGraph, lat: DoubleArray, lon: DoubleArray, private val radius: Double = 150.0) : EdgeMarks(g) {
    private val grid = PointGrid(lat, lon, 0.004)
    override fun test(e: Int): Boolean { if (g.roadClass(e) <= 2) return false; var h = false
        walk(g.geometry(e), 40.0) { la, lo -> if (!h) grid.near(la, lo, radius) { _, _ -> h = true } }; return h }
    /** 경로가 지나는 보호구역 수. 300m 안에 붙어 있는 시설은 하나로 센다 */
    fun count(r: Route): Int {
        var n = 0; var last = -1e9; var s = 0.0
        for (i in 1 until r.coords.size) { val a = r.coords[i - 1]; val b = r.coords[i]; val l = r.cum[i] - r.cum[i - 1]; val k = (l / 40).toInt() + 1
            for (j in 0 until k) { val t = j / k.toDouble(); s = r.cum[i - 1] + l * t; var h = false; grid.near(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t, radius) { _, _ -> h = true }
                if (h) { if (s - last > 300) n++; last = s } } }
        return n
    }
}

/** 하이패스 전용 요금소를 지나는 도로 */
class HipassGates(private val g: RoadGraph, lat: DoubleArray, lon: DoubleArray) : EdgeMarks(g) {
    private val grid = PointGrid(lat, lon, 0.004)
    override fun test(e: Int): Boolean { if (g.roadClass(e) > 8) return false; var h = false; walk(g.geometry(e), 8.0) { la, lo -> if (!h) grid.near(la, lo, 10.0) { _, _ -> h = true } }; return h }
    /** [tol]: 네이버 경로 선은 도로망과 조금 어긋나므로 넉넉히 */
    fun crosses(r: Route, tol: Double = 18.0): Boolean { var h = false; walk(r.coords.map { doubleArrayOf(it.lat, it.lon) }, 8.0) { la, lo -> if (!h) grid.near(la, lo, tol) { _, _ -> h = true } }; return h }
}

/** 이전에 지나간 길: 같은 방향으로 지나간 도로만 (도로 양 끝과 가운데가 모두 지나간 선에서 [near] m 안) */
class DrivenRoads(private val g: RoadGraph, tracks: List<List<LatLon>>, private val near: Double = 22.0) : EdgeMarks(g) {
    private val grid: PointGrid; private val brg: DoubleArray
    init {
        val la = ArrayList<Double>(); val lo = ArrayList<Double>(); val b = ArrayList<Double>()
        for (t in tracks) for (i in 1 until t.size) { val h = bearing(t[i - 1].lat, t[i - 1].lon, t[i].lat, t[i].lon)
            walk(listOf(doubleArrayOf(t[i - 1].lat, t[i - 1].lon), doubleArrayOf(t[i].lat, t[i].lon)), 15.0) { x, y -> la += x; lo += y; b += h } }
        grid = PointGrid(la.toDoubleArray(), lo.toDoubleArray(), 0.0006); brg = b.toDoubleArray()
    }
    override fun test(e: Int): Boolean { val p = g.geometry(e); var n = 0; var ok = 0
        val l = (1 until p.size).sumOf { RoadGraph.meters(p[it - 1][0], p[it - 1][1], p[it][0], p[it][1]) }
        for (i in 1 until p.size) { val h = bearing(p[i - 1][0], p[i - 1][1], p[i][0], p[i][1]); walk(listOf(p[i - 1], p[i]), 30.0) { la, lo -> n++; var hit = false
            grid.near(la, lo, near) { k, _ -> if (abs(((brg[k] - h + 540) % 360) - 180) < 50) hit = true }; if (hit) ok++ } }
        return l > 0 && ok >= n * 0.8 }
    /** 경로에서 이전에 지나간 길의 비율 (0~1) */
    fun share(r: Route): Double { var n = 0; var ok = 0
        for (i in 1 until r.coords.size) { val a = r.coords[i - 1]; val b = r.coords[i]; val h = bearing(a.lat, a.lon, b.lat, b.lon); walk(listOf(doubleArrayOf(a.lat, a.lon), doubleArrayOf(b.lat, b.lon)), 30.0) { la, lo -> n++; var hit = false
            grid.near(la, lo, near + 5) { k, _ -> if (abs(((brg[k] - h + 540) % 360) - 180) < 50) hit = true }; if (hit) ok++ } }
        return if (n == 0) 0.0 else ok / n.toDouble() }
}

internal fun bearing(aLat: Double, aLon: Double, bLat: Double, bLon: Double) = (Math.toDegrees(atan2((bLon - aLon) * cos(Math.toRadians(aLat)), bLat - aLat)) + 360) % 360
/** 선을 [step] m 마다 짚음 (끝점 포함) */
internal fun walk(p: List<DoubleArray>, step: Double, f: (Double, Double) -> Unit) {
    for (i in 1 until p.size) { val a = p[i - 1]; val b = p[i]; val k = (RoadGraph.meters(a[0], a[1], b[0], b[1]) / step).toInt() + 1; for (j in 0 until k) { val t = j / k.toDouble(); f(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t) } }
    p.lastOrNull()?.let { f(it[0], it[1]) }
}
