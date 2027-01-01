package elvia.navi.routing

import elvia.navi.guidance.Instruction
import elvia.navi.guidance.LatLon
import elvia.navi.guidance.Route
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt

/** 도로 위 한 점: 방향 간선 e 위, 출발 노드에서 along 미터 */
data class Snap(val edge: Int, val along: Double, val edgeLen: Double, val dist: Double, val lat: Double, val lon: Double, val bearing: Double)

/**
 * 기기 안 경로 계산 (인터넷 없이).
 * - 방향 간선 단위 A* → 회전 제한(금지/only)과 유턴 금지를 정확히 지킴
 * - 비용: 이동 시간(초) + 회전 비용 (좌회전 8초, 우회전 3초, 유턴 금지)
 * - 출발점은 진행 방향과 맞는 도로로 붙임 (반대 차로로 잘못 붙지 않게)
 */
/** 경로 종류: 추천(시간) · 큰길 우선 · 거리 우선 · 무료(유료도로 피함) · 고속도로 피함 */
/** own: 기기에서만 계산할 수 있는 종류(네이버에 없음) */
enum class RouteMode(val label: String, val own: Boolean = false) { RECOMMEND("추천"), MAIN_ROAD("큰길 우선"), SHORTEST("거리 우선"), FREE("무료 우선"), NO_HIGHWAY("고속도로 회피"),
    NO_SCHOOL("어린이 보호구역 회피", true), FAMILIAR("이전에 간 길", true) }

class Router(val g: RoadGraph) {
    /** 지금 계산에 쓰는 경로 종류 (route(mode=…) 가 잠깐 바꿨다 되돌림) */
    private var mode = RouteMode.RECOMMEND
    /** 0.2.46 어린이 보호구역 · 이전에 지나간 길 · (하이패스가 없는 차) 하이패스 전용 요금소. 없으면 null */
    @Volatile var schools: SchoolZones? = null; @Volatile var driven: DrivenRoads? = null; @Volatile var noHipass: HipassGates? = null
    // 탐색용 배열은 처음 경로를 찾을 때 만듦 (앱 시작을 빠르게)
    private val dist by lazy { FloatArray(g.edgeCount) }; private val prev by lazy { IntArray(g.edgeCount) }
    private val stamp by lazy { IntArray(g.edgeCount) }; private val done by lazy { IntArray(g.edgeCount) }
    private var gen = 0
    var lastSettled = 0; private set
    // 버전 1 파일이면 시작할 때 계산 (버전 2는 파일에서 바로 읽어 메모리를 쓰지 않음)
    private val srcArr: IntArray? = if (g.hasEdgeTables) null else IntArray(g.edgeCount).also { a -> for (u in 0 until g.nodeCount) for (e in g.firstEdge(u) until g.lastEdge(u)) a[e] = u }
    private val brgArr: FloatArray? = if (g.hasEdgeTables) null else FloatArray(g.edgeCount * 2).also { a -> for (u in 0 until g.nodeCount) for (e in g.firstEdge(u) until g.lastEdge(u)) g.endBearings(e, u, a, e) }
    private fun src(e: Int) = srcArr?.get(e) ?: g.source(e)
    private fun bOut(e: Int) = brgArr?.get(e * 2) ?: g.bearingOut(e)
    private fun bIn(e: Int) = brgArr?.get(e * 2 + 1) ?: g.bearingIn(e)

    companion object {
        /** 거리 비용: 1km 당 20초 더함 → 시간이 비슷하면 짧은 길 (크게 돌아가는 고속도로 우회 방지) */
        const val PER_METER = 0.02f
        const val VMAX = 110 / 3.6
        /** 가장 가까운 도로가 이보다 멀면 도로 밖(단지·주차장)으로 봄 */
        const val OFF_ROAD_M = 30.0
        /** 도로 밖에서 골목으로 나가는 것을 큰길보다 이만큼(초) 불리하게 봄. 큰길 쪽이 이보다 더 오래 걸리면 골목을 고름 */
        const val ALLEY_S = 180.0
        /** 0.2.49 단지·주차장 안 길: 보통 도로보다 이만큼(m) 더 가까워야 그 길 위로 봄 / 출발·도착에서 이 거리(m) 안에서만 씀 */
        const val LOT_M = 10.0; const val LOT_REACH = 1000.0
        /** 이전에 지나간 길은 이만큼 싸게 */
        const val LIKED = 0.45f
    }

    /** 위치·진행방향으로 도로에 붙이기. heading<0 이면 방향 무시 */
    fun snap(lat: Double, lon: Double, heading: Double = -1.0, maxDist: Double = 60.0, lots: Boolean = true): Snap? {
        var best: Snap? = null; var bestScore = Double.MAX_VALUE
        for (e0 in g.edgesNear(lat, lon)) for (e in listOf(e0, reverseOf(e0))) {
            if (e < 0) continue
            val lot = g.isLot(e); if (lot && !lots) continue
            val src = g.source(e); val geo = g.geometry(e, src)
            var acc = 0.0
            for (i in 0 until geo.size - 1) {
                val a = geo[i]; val b = geo[i + 1]
                val kx = 111_320.0 * cos(Math.toRadians(a[0])); val ky = 111_320.0
                val bx = (b[1] - a[1]) * kx; val by = (b[0] - a[0]) * ky; val px = (lon - a[1]) * kx; val py = (lat - a[0]) * ky
                val l2 = bx * bx + by * by; val t = if (l2 > 0) ((px * bx + py * by) / l2).coerceIn(0.0, 1.0) else 0.0
                val d = Math.hypot(px - bx * t, py - by * t); val segLen = Math.sqrt(l2)
                if (d <= maxDist) {
                    val brg = (Math.toDegrees(atan2(bx, by)) + 360) % 360
                    val diff = if (heading < 0) 0.0 else abs(((brg - heading + 540) % 360) - 180)
                    val score = d + (if (diff > 100) 1000.0 else diff * 0.3) + if (lot) LOT_M else 0.0
                    if (score < bestScore) { bestScore = score; best = Snap(e, acc + segLen * t, g.lengthM(e), d, a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, brg) }
                }
                acc += segLen
            }
        }
        return best
    }

    fun snapWide(lat: Double, lon: Double, heading: Double = -1.0, lots: Boolean = true): Snap? =
        snap(lat, lon, heading, 60.0, lots) ?: snap(lat, lon, heading, 200.0, lots) ?: snap(lat, lon, -1.0, 500.0, lots)
    /** 0.2.49 지금 자리가 단지·주차장 안 길 위인가 */
    fun inLot(lat: Double, lon: Double): Boolean = snap(lat, lon, -1.0, OFF_ROAD_M)?.let { g.isLot(it.edge) } == true

    /**
     * 0.2.24 도로에서 떨어진 곳(아파트 단지·주차장)에서 나갈 만한 도로들과 그 비용(초). 도로 위([OFF_ROAD_M] 안)면 빈 목록.
     * 전에는 몇 m라도 가까운 도로 하나만 골라서, 큰길이 비슷한 거리에 있어도 담장 너머 골목에서 출발하라고 했다.
     * 출입구 위치는 도로 자료에 없으므로 어림이다: 비슷한 거리면 골목([ALLEY_S] 더함)보다 이름 있는 큰길로 나간다고 본다.
     */
    fun exits(lat: Double, lon: Double): List<Pair<Snap, Float>> {
        val near = snap(lat, lon, -1.0, 150.0) ?: return emptyList()
        if (near.dist <= OFF_ROAD_M) return emptyList()
        val limit = minOf(near.dist + 50.0, 150.0); val kx = 111_320.0 * cos(Math.toRadians(lat)); val ky = 111_320.0
        class C(val e: Int, val d: Double, val along: Double, val x: Double, val y: Double, val brg: Double, val pts: List<DoubleArray>)
        val all = g.edgesNear(lat, lon).toList().mapNotNull { e ->
            val pts = g.geometry(e).map { doubleArrayOf((it[1] - lon) * kx, (it[0] - lat) * ky) }
            var acc = 0.0; var c: C? = null
            for (i in 0 until pts.size - 1) {
                val a = pts[i]; val bx = pts[i + 1][0] - a[0]; val by = pts[i + 1][1] - a[1]; val l2 = bx * bx + by * by
                val t = if (l2 > 0) (-(a[0] * bx + a[1] * by) / l2).coerceIn(0.0, 1.0) else 0.0
                val x = a[0] + bx * t; val y = a[1] + by * t; val d = Math.hypot(x, y)
                if (d <= limit && d < (c?.d ?: Double.MAX_VALUE)) c = C(e, d, acc + Math.sqrt(l2) * t, x, y, (Math.toDegrees(atan2(bx, by)) + 360) % 360, pts)
                acc += Math.sqrt(l2)
            }
            c
        }
        // 다른 도로를 건너야 닿는 도로(중앙분리대 건너편 차로 등)는 출구가 아님. 끝점에서 만나는 도로는 건너는 것으로 보지 않음
        fun crosses(c: C, o: C): Boolean {
            val ex = c.x * 0.97; val ey = c.y * 0.97
            for (i in 0 until o.pts.size - 1) {
                val a = o.pts[i]; val b = o.pts[i + 1]
                val s1 = ex * a[1] - ey * a[0]; val s2 = ex * b[1] - ey * b[0]; if (s1 * s2 >= 0) continue
                val dx = b[0] - a[0]; val dy = b[1] - a[1]
                if ((dx * -a[1] - dy * -a[0]) * (dx * (ey - a[1]) - dy * (ex - a[0])) < 0) return true
            }
            return false
        }
        return all.filter { c -> val k = g.roadClass(c.e); k > 4 && !isRamp(c.e) && g.flags(c.e) and 3 == 0 && all.none { it.d < c.d && crosses(c, it) } }
            .flatMap { c ->
                val s = Snap(c.e, c.along, g.lengthM(c.e), c.d, lat + c.y / ky, lon + c.x / kx, c.brg); val k = g.roadClass(c.e)
                val w = (c.d * 0.36 + if (k in 11..13 || k == 15) ALLEY_S else 0.0).toFloat()   // 단지 안은 시속 10km쯤
                // edgesNear는 양방향 간선을 다 주기도 하므로 아래에서 간선 번호로 하나씩만 남김
                both(s).map { it to w }
            }.distinctBy { it.first.edge }
    }

    /** 같은 도로의 반대 방향 간선 (일방통행이면 -1) */
    fun reverseOf(e: Int): Int {
        val s = g.source(e); val t = g.target(e); val w = g.wayId(e); val len = g.lengthM(e)
        for (r in g.firstEdge(t) until g.lastEdge(t)) if (g.target(r) == s && g.wayId(r) == w && abs(g.lengthM(r) - len) < 0.5) return r
        return -1
    }

    private fun cost(e: Int): Float = baseCost(e) * (if (g.isLot(e)) 2f else 1f) + if (noHipass?.hit(e) == true) 3600f else 0f   // 막지는 않고 아주 비싸게: 다른 길이 전혀 없으면 그래도 안내
    private fun baseCost(e: Int): Float {
        val l = g.lengthM(e); val t = (l / (g.speedKmh(e).coerceAtLeast(5) / 3.6)).toFloat(); val c = g.roadClass(e)
        return when (mode) {
            RouteMode.RECOMMEND -> t + PER_METER * l.toFloat()
            // 거리 우선: 거의 거리만 (1m = 0.1, 시간은 조금만 섞어 골목 지름길 남발을 막음)
            RouteMode.SHORTEST -> 0.1f * l.toFloat() + 0.15f * t
            // 큰길 우선: 2차로 이하 생활도로(등급 9 이상)는 시간을 2.5배로 봄
            RouteMode.MAIN_ROAD -> t * (if (c >= 11) 3f else if (c >= 9) 1.8f else 1f) + PER_METER * l.toFloat()
            // 무료 우선: 유료 구간은 아주 비싸게 (다른 길이 없으면 그래도 지남)
            RouteMode.FREE -> t * (if (g.flags(e) and 4 != 0) 20f else 1f) + PER_METER * l.toFloat()
            RouteMode.NO_HIGHWAY -> t * (if (c <= 2) 20f else 1f) + PER_METER * l.toFloat()
            // 보호구역 안은 시간을 5배로: 조금 돌아서 피할 수 있으면 피하고, 목적지가 그 안이면 들어감
            RouteMode.NO_SCHOOL -> t * (if (schools?.hit(e) == true) 5f else 1f) + PER_METER * l.toFloat()
            RouteMode.FAMILIAR -> (t + PER_METER * l.toFloat()) * (if (driven?.hit(e) == true) LIKED else 1f)
        }
    }
    /** A* 추정값: 남은 직선거리 × 1m 당 최소 비용 (실제보다 크지 않게) */
    private fun hPerM(): Float = if (mode == RouteMode.SHORTEST) 0.1f else ((1 / VMAX).toFloat() + PER_METER) * (if (mode == RouteMode.FAMILIAR) LIKED else 1f)
    private fun bearingOut(e: Int): Double { val geo = g.geometry(e); val a = geo[0]; val b = geo[1]; return brg(a, b) }
    private fun bearingIn(e: Int): Double { val geo = g.geometry(e); val a = geo[geo.size - 2]; val b = geo[geo.size - 1]; return brg(a, b) }
    private fun brg(a: DoubleArray, b: DoubleArray) = (Math.toDegrees(atan2((b[1] - a[1]) * cos(Math.toRadians(a[0])), b[0] - a[0])) + 360) % 360
    private fun turnDelta(ein: Int, eout: Int): Double = ((bOut(eout) - bIn(ein) + 540.0) % 360) - 180

    private fun turnCost(ein: Int, eout: Int): Float {
        val d = turnDelta(ein, eout)
        return when { abs(d) < 30 -> 0f; d > 0 -> 3f; else -> 8f }   // 오른쪽 + / 왼쪽 -
    }

    /** from → to 경로 (간선 목록). 못 찾으면 null */
    fun searchEdges(from: Snap, to: Snap, maxSettled: Int = 4_000_000): List<Int>? = searchEdges(from, listOf(to), maxSettled)?.first

    /**
     * 0.2.16 목적지 도로의 양방향을 함께 목표로 둔다 (tos = 같은 지점의 방향별 간선). 전에는 가까운 한 방향으로만 도착하게 해서
     * 목적지를 지나쳤다가 되돌아오는 경로가 나왔다. 돌려주는 값: (간선 목록, 도착한 쪽)
     */
    fun searchEdges(from: Snap, tos: List<Snap>, maxSettled: Int = 4_000_000): Pair<List<Int>, Snap>? = searchFrom(listOf(from to 0f), tos, maxSettled)

    /** 출발 간선이 여럿일 때(간선, 더할 비용): 한 번의 탐색으로 가장 좋은 출발을 함께 고름. 고른 출발은 결과의 첫 간선 */
    private fun searchFrom(froms: List<Pair<Snap, Float>>, tos: List<Snap>, maxSettled: Int = 4_000_000): Pair<List<Int>, Snap>? {
        val from = froms.first().first
        for ((f, _) in froms.sortedBy { it.second }) tos.firstOrNull { f.edge == it.edge && it.along >= f.along }?.let { return listOf(f.edge) to it }
        val to = tos.first()
        val goalPrev = IntArray(tos.size) { -1 }; val goalCost = FloatArray(tos.size) { Float.MAX_VALUE }
        gen++; if (gen == Int.MAX_VALUE) { stamp.fill(0); done.fill(0); gen = 1 }
        val tLat = to.lat; val tLon = to.lon
        val fLat = g.lat(g.target(from.edge)); val fLon = g.lon(g.target(from.edge))
        // 먼 길(40km 넘음)은 출발·도착에서 먼 곳일수록 큰 도로만 살펴봄 → 장거리 계산이 빨라짐
        val longTrip = RoadGraph.meters(fLat, fLon, tLat, tLon) > 40_000
        val heap = Heap(1 shl 16)
        for ((f, add) in froms) {
            val startCost = add + ((f.edgeLen - f.along) / (g.speedKmh(f.edge).coerceAtLeast(5) / 3.6)).toFloat() + PER_METER * (f.edgeLen - f.along).toFloat()
            dist[f.edge] = startCost; prev[f.edge] = -1; stamp[f.edge] = gen
            // 출발이 여럿이면 남은 거리도 더해야 공평하게 비교됨
            heap.push(f.edge, if (froms.size == 1) startCost else startCost + hPerM() * RoadGraph.meters(g.lat(g.target(f.edge)), g.lon(g.target(f.edge)), tLat, tLon).toFloat())
        }
        var settled = 0
        while (heap.size > 0) {
            val e = heap.popId()
            if (e < 0) {                       // 목적지 지점에 도착 (-1-방향번호)
                val k = -1 - e; val path = ArrayList<Int>(); var x = goalPrev[k]; while (x >= 0) { path += x; x = prev[x] }
                path.reverse(); path += tos[k].edge; lastSettled = settled; return path to tos[k]
            }
            val de = dist[e]
            if (++settled > maxSettled) break
            val v = g.target(e)
            if (done[e] == gen) continue; done[e] = gen          // 이미 처리한 간선은 건너뜀
            val onlyNext = g.only[e]; val ban = g.banned[e]; val back = src(e); val wayE = g.wayId(e)
            val maxCls = if (!longTrip) 99 else {
                val near = minOf(RoadGraph.meters(g.lat(v), g.lon(v), fLat, fLon), RoadGraph.meters(g.lat(v), g.lon(v), tLat, tLon))
                when { near > 15_000 -> 6; near > 5_000 -> 10; else -> 99 }
            }
            for (f in g.firstEdge(v) until g.lastEdge(v)) {
                if (onlyNext != null && f != onlyNext) continue
                if (ban != null && ban.contains(f)) continue
                val tf = g.target(f)
                if (g.isLot(f) && minOf(RoadGraph.meters(g.lat(tf), g.lon(tf), tLat, tLon), RoadGraph.meters(g.lat(tf), g.lon(tf), fLat, fLon)) > LOT_REACH) continue   // 남의 단지를 지름길로 쓰지 않음
                if (tf == back && g.wayId(f) == wayE && g.lastEdge(v) - g.firstEdge(v) > 1) continue
                if (g.roadClass(f) > maxCls && g.roadClass(e) <= maxCls) continue   // 유턴 금지 (막다른 길 제외)
                for (k in tos.indices) if (tos[k].edge == f) {
                    val gc = de + turnCost(e, f) + cost(f) * (tos[k].along / tos[k].edgeLen.coerceAtLeast(0.1)).coerceIn(0.0, 1.0).toFloat()
                    if (gc < goalCost[k]) { goalCost[k] = gc; goalPrev[k] = e; heap.push(-1 - k, gc) }
                }
                val nd = de + cost(f) + turnCost(e, f)
                if (stamp[f] != gen || nd < dist[f]) {
                    dist[f] = nd; prev[f] = e; stamp[f] = gen
                    val dT = RoadGraph.meters(g.lat(tf), g.lon(tf), tLat, tLon)
                    val h = hPerM() * dT.toFloat()
                    heap.push(f, nd + h)
                }
            }
        }
        lastSettled = settled; return null
    }

    /** 위치 → 위치 경로를 길안내용 Route 로 */
    @Synchronized   // 탐색 배열을 함께 쓰므로 한 번에 하나만 (재탐색·경유지·경로 선택이 겹쳐도 안전)
    fun route(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, heading: Double = -1.0, mode: RouteMode = RouteMode.RECOMMEND, leaving: Boolean = false): Route? {
        if (mode == RouteMode.NO_SCHOOL && schools == null || mode == RouteMode.FAMILIAR && driven == null) return null   // 자료가 없으면 계산하지 않음
        val old = this.mode; this.mode = mode
        try { return routeNow(fromLat, fromLon, toLat, toLon, heading, leaving) } finally { this.mode = old }
    }

    /** 여러 종류를 한 번에. 같은 길이 나오면 하나로 합침 */
    fun routes(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, heading: Double = -1.0, modes: List<RouteMode> = RouteMode.values().toList()): List<Pair<RouteMode, Route>> {
        val out = ArrayList<Pair<RouteMode, Route>>()
        for (m in modes) {
            val r = runCatching { route(fromLat, fromLon, toLat, toLon, heading, m) }.getOrNull() ?: continue
            out += m to r
        }
        return out
    }

    private fun routeNow(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, heading: Double, leaving: Boolean): Route? =
        routeOn(fromLat, fromLon, toLat, toLon, heading, leaving, true) ?: if (!inLot(fromLat, fromLon) && snapWide(toLat, toLon)?.let { g.isLot(it.edge) } != true) null
        else routeOn(fromLat, fromLon, toLat, toLon, heading, leaving, false)   // 단지 안 길로 길이 안 이어지면 보통 도로끼리 다시
    private fun routeOn(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, heading: Double, leaving: Boolean, lots: Boolean): Route? {
        // 도로에서 조금 떨어진 곳(건물 안, 광장)도 가까운 도로로: 60m → 200m → 500m 넓혀 가며
        val b = snapWide(toLat, toLon, lots = lots) ?: return null
        if (leaving) exits(fromLat, fromLon).takeIf { it.isNotEmpty() }?.let { ex ->
            val ends = if (g.roadClass(b.edge) >= 7) both(b) else listOf(b)
            searchFrom(ex, ends)?.let { (path, end) -> return toRoute(path, ex.first { it.first.edge == path[0] }.first, end) }
        }
        val a = snapWide(fromLat, fromLon, heading, lots) ?: return null
        // 진행 방향을 모를 때(처음 출발)는 붙은 도로의 양방향을 다 해보고 빠른 쪽
        val starts = if (heading < 0 || g.isLot(a.edge)) both(a) else listOf(a)
        // 목적지 도로가 양방향이면 반대 방향 도착도 허용. 간선도로(primary 이상)는 건너편에 내려 주지 않게 한 방향만
        val ends = if (g.roadClass(b.edge) >= 7) both(b) else listOf(b)
        return starts.mapNotNull { s0 -> searchEdges(s0, ends)?.let { (path, end) -> toRoute(path, s0, end) } }.minByOrNull { it.totalTimeS }
    }

    /** 같은 지점을 그 도로의 양방향으로 (일방통행이면 하나) */
    private fun both(s: Snap): List<Snap> = listOfNotNull(s, reverseOf(s.edge).takeIf { it >= 0 }?.let { r -> s.copy(edge = r, along = g.lengthM(r) - s.along, edgeLen = g.lengthM(r)) })

    fun toRoute(edges: List<Int>, a: Snap, b: Snap): Route {
        val coords = ArrayList<LatLon>(); val edgeStartIdx = IntArray(edges.size)
        val maxSpeed = ArrayList<Triple<Int, Int, Int?>>(); val streets = ArrayList<Triple<Int, Int, String>>(); val travel = ArrayList<Triple<Int, Int, Int>>()
        for ((k, e) in edges.withIndex()) {
            val geo = g.geometry(e)
            var pts = geo.map { LatLon(it[0], it[1]) }
            // 첫 간선은 출발점부터, 마지막 간선은 도착점까지 자르기
            if (k == 0) pts = cut(pts, a.along, Double.MAX_VALUE, LatLon(a.lat, a.lon), null)
            if (k == edges.size - 1) pts = cut(pts, if (k == 0) 0.0 else 0.0, if (k == 0) b.along - a.along else b.along, null, LatLon(b.lat, b.lon))
            val start = if (coords.isEmpty()) 0 else coords.size - 1
            if (coords.isNotEmpty()) pts = pts.drop(1)
            edgeStartIdx[k] = start; coords += pts
            val end = coords.size - 1
            travel += Triple(start, end, g.speedKmh(e)); maxSpeed += Triple(start, end, if (g.speedTagged(e)) g.speedKmh(e) else null); streets += Triple(start, end, g.displayName(e))
        }
        val ins = ArrayList<Instruction>()
        var curStart = 0; var curSign = 0; var curStreet = g.displayName(edges[0]); var curExit: Int? = null
        fun close(endIdx: Int) {
            val d = segLen(coords, curStart, endIdx)
            var t = 0.0   // 구간별 도로 속도로 시간 계산
            for (i in curStart until endIdx) { val sp = travel.firstOrNull { i >= it.first && i < it.second }?.third ?: 40; t += Route.dist(coords[i], coords[i + 1]) / (sp.coerceAtLeast(5) / 3.6) }
            ins += Instruction(curSign, text(curSign, curStreet, curExit), curStreet, d.roundToInt(), t.roundToInt(), curStart, endIdx, curExit)
        }
        var k = 1
        while (k < edges.size) {
            val ein = edges[k - 1]; val eout = edges[k]; val v = g.source(eout)
            val degree = g.lastEdge(v) - g.firstEdge(v)
            val delta = turnDelta(ein, eout)
            val name = g.displayName(eout)
            if (g.isRoundabout(eout) && !g.isRoundabout(ein)) {          // 회전교차로: 나가는 출구 수 세기
                var exits = 0; var j = k
                while (j < edges.size && g.isRoundabout(edges[j])) { val n = g.target(edges[j]); if (g.lastEdge(n) - g.firstEdge(n) > 1) exits++; j++ }
                close(edgeStartIdx[k]); curStart = edgeStartIdx[k]; curSign = 6; curExit = exits.coerceAtLeast(1)
                curStreet = if (j < edges.size) g.displayName(edges[j]) else name; k = j.coerceAtLeast(k + 1); continue
            }
            val alternatives = (g.firstEdge(v) until g.lastEdge(v)).filter { it != eout && g.target(it) != g.source(ein) && (!g.isLot(it) || g.isLot(ein)) }   // 큰길 옆 주차장 입구는 갈림길로 세지 않음
            var sign = signFor(delta, alternatives.map { turnDelta(ein, it) }, g.roadClass(ein) <= 4 || g.roadClass(eout) <= 4 || isRamp(ein) || isRamp(eout))
            // 고속도로 본선을 그대로 타고 가면(이름·등급 같음) 나들목마다 '왼쪽 길'이라고 하지 않음
            // 0.2.16: 이름 없는 연결로(램프)끼리 갈라지는 곳은 꼭 말함 (전에는 등급·이름이 같다고 빠졌음)
            if (abs(sign) == 7 && !isRamp(eout) && g.roadClass(eout) == g.roadClass(ein) && (name == curStreet || name.isBlank())) sign = 0
            val nameChanged = name.isNotBlank() && name != curStreet
            if (degree > 1 && (sign != 0 || nameChanged) || curSign == 6) {
                if (sign != 0 || nameChanged || curSign == 6) {
                    close(edgeStartIdx[k]); curStart = edgeStartIdx[k]; curSign = sign; curStreet = name; curExit = null
                }
            }
            k++
        }
        close(coords.size - 1)
        ins += Instruction(4, "도착", "", 0, 0, coords.size - 1, coords.size - 1)
        return Route(coords, ins, maxSpeed, streets)
    }

    /** 연결로(…_link): 도로 등급 2·4·6·8·10 */
    private fun isRamp(e: Int) = g.roadClass(e).let { it in 2..10 && it % 2 == 0 }

    /** 회전 각도 → GraphHopper 방식 부호 (+ 오른쪽 / - 왼쪽) */
    private fun signFor(delta: Double, others: List<Double>, major: Boolean): Int {
        val a = abs(delta)
        if (a < 25) {
            // 갈림길에서 비슷한 방향 길이 또 있으면 '오른쪽/왼쪽 길 유지'
            val close = others.filter { abs(it) < 50 }
            if (close.isNotEmpty() && major) return if (close.all { it < delta }) 7 else if (close.all { it > delta }) -7 else 0
            return 0
        }
        val s = when { a < 60 -> 1; a < 135 -> 2; else -> 3 }
        return if (delta > 0) s else -s
    }

    private fun text(sign: Int, street: String, exit: Int?): String {
        val act = Instruction(sign, "", street, 0, 0, 0, 0, exit).action
        return if (street.isBlank()) act else "$street 방면 $act"
    }

    private fun segLen(c: List<LatLon>, a: Int, b: Int): Double { var d = 0.0; for (i in a until b) d += Route.dist(c[i], c[i + 1]); return d }

    /** 점 목록을 [from, to] 미터 구간으로 자름 */
    private fun cut(pts: List<LatLon>, from: Double, to: Double, startPt: LatLon?, endPt: LatLon?): List<LatLon> {
        val out = ArrayList<LatLon>(); var acc = 0.0
        if (startPt != null) out += startPt
        for (i in 0 until pts.size - 1) {
            val l = Route.dist(pts[i], pts[i + 1]); val s0 = acc; val s1 = acc + l
            if (s1 > from && s0 < to) { if (s1 <= to) out += pts[i + 1] else break }
            acc = s1
        }
        if (endPt != null) out += endPt
        if (out.size < 2) return listOf(startPt ?: pts.first(), endPt ?: pts.last())
        return out
    }

    /** 최소 힙 (간선번호, 우선순위) */
    private class Heap(cap: Int) {
        var ids = IntArray(cap); var keys = FloatArray(cap); var size = 0
        fun push(id: Int, k: Float) {
            if (size == ids.size) { ids = ids.copyOf(size * 2); keys = keys.copyOf(size * 2) }
            var i = size++; while (i > 0) { val p = (i - 1) / 2; if (keys[p] <= k) break; ids[i] = ids[p]; keys[i] = keys[p]; i = p }
            ids[i] = id; keys[i] = k
        }
        fun popId(): Int {
            val top = ids[0]; size--; if (size == 0) return top
            val id = ids[size]; val k = keys[size]; var i = 0
            while (true) { var c = 2 * i + 1; if (c >= size) break; if (c + 1 < size && keys[c + 1] < keys[c]) c++; if (keys[c] >= k) break; ids[i] = ids[c]; keys[i] = keys[c]; i = c }
            ids[i] = id; keys[i] = k; return top
        }
    }
}
