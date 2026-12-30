package elvia.navi.camera

import kotlin.math.abs
import kotlin.math.roundToInt

/** 구간단속 한 곳: 시점 하나와 이어질 수 있는 종점들 (자료에 짝 번호가 없어 후보를 남겨 두고, 달리면서 먼저 닿는 종점으로 끝냄) */
data class Section(val start: Camera, val ends: List<Camera>, val limitKmh: Int, val lengthM: Double)

/** 표준데이터 문구·코드 읽기와 시점·종점 짝짓기 */
object SectionData {
    /** 1 시점, 2 종점, 0 구간단속 아님. 코드가 비어 있으면 설치장소의 '시점/종점' 문구로 */
    fun role(code: String, place: String, kind: String): Int {
        when (code.trim().trimStart('0')) { "1" -> return 1; "2" -> return 2 }
        if ("버스" in place || "주정차" in kind || "통행" in kind || "신호" in kind) return 0
        val s = "시점" in place; val e = "종점" in place
        return if (s && !e) 1 else if (e && !s) 2 else 0
    }

    /** 과속단속구간길이: 기관마다 km 또는 m로 적음. 40 이하 = km, 500 이상 = m, 그 사이(45·200 등)는 뜻을 알 수 없어 0 */
    fun lengthM(v: String): Double {
        val x = v.trim().toDoubleOrNull() ?: return 0.0
        return if (x <= 0) 0.0 else if (x <= 40) x * 1000 else if (x >= 500) x else 0.0
    }

    /** 설치장소의 "(구리→포천)" 같은 방향 문구. 없으면 "" */
    fun direction(place: String): String {
        val t = place.replace("->", "→").replace(Regex("\\s"), "")
        return Regex("([가-힣A-Za-z0-9]+)→([가-힣A-Za-z0-9]+)").find(t)?.value?.lowercase() ?: ""
    }

    private fun dist(a: Camera, b: Camera) = CameraAlertEngine.distanceAndBearing(a.lat, a.lon, b.lat, b.lon).first

    fun pair(cameras: List<Camera>): List<Section> {
        val starts = cluster(cameras.filter { it.section == 1 && it.limitKmh > 0 })
        val ends = cluster(cameras.filter { it.section == 2 && it.limitKmh > 0 })
        return starts.mapNotNull { s ->
            var c = ends.filter { it.limitKmh == s.limitKmh }.filter { e ->
                val d = dist(s, e); val len = maxOf(s.sectionLenM, e.sectionLenM)
                when {
                    s.sectionLenM > 0 && e.sectionLenM > 0 && abs(s.sectionLenM - e.sectionLenM) > 60 -> false
                    // 길이는 km로 반올림해 적은 곳이 많음 → 500m 여유
                    len > 0 -> d in 0.5 * len..1.1 * len + 500
                    else -> d in 800.0..25_000.0 && s.road.isNotBlank() && s.road == e.road && s.direction.isNotBlank() && s.direction == e.direction
                }
            }
            // 방향 문구가 서로 같은 종점이 있으면 그것만
            if (s.direction.isNotBlank()) c.filter { it.direction == s.direction }.let { if (it.isNotEmpty()) c = it }
            if (s.road.isNotBlank()) c.filter { it.road == s.road }.let { if (it.isNotEmpty()) c = it }
            if (c.isEmpty()) null else Section(s, c, s.limitKmh, maxOf(s.sectionLenM, c.maxOf { it.sectionLenM }))
        }
    }

    /** 차로마다 한 줄씩 있는 같은 지점을 하나로 */
    private fun cluster(l: List<Camera>): List<Camera> {
        val out = ArrayList<Camera>()
        for (p in l) if (out.none { it.limitKmh == p.limitKmh && it.direction == p.direction && it.sectionLenM == p.sectionLenM && abs(it.lat - p.lat) < 0.002 && dist(it, p) < 120 }) out += p
        return out
    }
}

sealed class SectionEvent {
    data class Enter(val section: Section) : SectionEvent()
    data class Over(val avgKmh: Int, val limitKmh: Int) : SectionEvent()
    data class Exit(val avgKmh: Int, val limitKmh: Int) : SectionEvent()
    /** 중간에 빠져나감 (말하지 않음) */
    object Left : SectionEvent()
}

/**
 * 구간 평균 속도 계산. 시점을 지난 시각부터 달린 거리 ÷ 걸린 시간.
 * GPS로 잰 추정값이며 실제 단속 장비가 잰 값과 다를 수 있다.
 */
class SectionEngine(val sections: List<Section>) {
    private class Pass(var min: Double, var at: Fix, var hit: Boolean = false)
    private class Active(val s: Section, val t0: Long) { var m = 0.0; var minEnd = Double.MAX_VALUE; var overAt = 0L; var lost = 0; val near = HashMap<String, Pass>() }
    private val byId: Map<String, Section> = sections.associateBy { it.start.id }
    private val approach = HashMap<String, Pass>()
    private var act: Active? = null
    private var last: Fix? = null; private var lastProgress: Double? = null; private var lastRoute: Any? = null
    /** 지금까지 달린 거리와, 구간 종점을 지난 때의 그 거리. 종점부터 지나왔으면 그 구간을 거꾸로 달리는 중 */
    private var odo = 0.0; private val endAt = HashMap<String, Double>()
    private val endCams = sections.flatMap { it.ends }.distinctBy { it.id }

    val active: Section? get() = act?.s
    var avgKmh = 0; private set
    var remainingM = 0.0; private set
    val over: Boolean get() = act?.let { avgKmh > it.s.limitKmh } ?: false

    fun reset() { act = null; approach.clear(); last = null; lastProgress = null; lastRoute = null; endAt.clear(); avgKmh = 0 }

    private fun gap(a: Fix, c: Camera) = CameraAlertEngine.distanceAndBearing(a.lat, a.lon, c.lat, c.lon).first
    private fun toward(f: Fix, from: Camera, to: Camera) =
        CameraAlertEngine.angleDiff(CameraAlertEngine.distanceAndBearing(from.lat, from.lon, to.lat, to.lon).second, f.headingDeg) <= 75.0

    /** 60m 안으로 들어왔다가 멀어지기 시작하면 '지남'. 가장 가까웠던 때를 돌려줌 */
    private fun passed(map: HashMap<String, Pass>, f: Fix, c: Camera): Fix? {
        val d = gap(f, c); val p = map[c.id]
        if (p == null) { if (d < 60) map[c.id] = Pass(d, f); return null }
        if (d < p.min) { p.min = d; p.at = f; return null }
        if (d > 200) { map.remove(c.id); return null }
        if (!p.hit && d > p.min + 5) { p.hit = true; return p.at }
        return null
    }

    /** 이 카메라 안내가 지금 가는 방향의 것인지. 반대 방향 구간의 시점·종점이면 false. 짝을 모르면 막지 않음 */
    fun relevant(c: Camera, f: Fix, onRoute: ((Camera) -> Double?)?): Boolean {
        if (c.section == 0) return true
        val list = sections.filter { s -> if (c.section == 1) near(s.start, c) else s.ends.any { near(it, c) } }
        if (list.isEmpty()) return true
        act?.let { a -> if (c.section == 2 && a.s.ends.any { near(it, c) }) return true }
        return list.any { s -> if (c.section == 1) s.ends.any { ok(f, s.start, it, onRoute) } else s.ends.any { near(it, c) && toward(f, s.start, it) } }
    }
    private fun cameFrom(s: Section, e: Camera) = endAt[e.id]?.let { odo - it in 300.0..(if (s.lengthM > 0) s.lengthM else gapOf(s.start, e)) * 1.3 + 1500 } ?: false
    private fun gapOf(a: Camera, b: Camera) = CameraAlertEngine.distanceAndBearing(a.lat, a.lon, b.lat, b.lon).first
    private fun near(a: Camera, b: Camera) = a.id == b.id || (a.limitKmh == b.limitKmh && a.direction == b.direction && abs(a.lat - b.lat) < 0.002 && CameraAlertEngine.distanceAndBearing(a.lat, a.lon, b.lat, b.lon).first < 120)
    private fun ok(f: Fix, s: Camera, e: Camera, onRoute: ((Camera) -> Double?)?) = if (onRoute != null) onRoute(e) != null else toward(f, s, e)

    /**
     * onRoute: 길안내 중이면 경로를 따라 그 카메라까지 남은 거리(경로에 없으면 null).
     * route: 그 경로를 가리키는 것 (다시 찾으면 바뀜). progressM: 길안내 중이면 경로 진행 거리 (굽은 길·터널에서 직선거리보다 정확)
     */
    fun onFix(f: Fix, onRoute: ((Camera) -> Double?)? = null, progressM: Double? = null, route: Any? = null): List<SectionEvent> {
        val out = ArrayList<SectionEvent>()
        val prev = last; last = f; val pp = lastProgress.takeIf { route === lastRoute }; lastProgress = progressM; lastRoute = route
        if (prev != null) odo += (prev.speedKmh + f.speedKmh) / 7.2 * ((f.timeMs - prev.timeMs) / 1000.0).coerceIn(0.0, 600.0)
        for (e in endCams) if (abs(e.lat - f.lat) < 0.0015 && gap(f, e) < 150) endAt[e.id] = odo
        val a = act
        if (a != null && prev != null) {
            val dt = (f.timeMs - prev.timeMs) / 1000.0
            if (dt > 0) {
                val direct = CameraAlertEngine.distanceAndBearing(prev.lat, prev.lon, f.lat, f.lon).first
                // 같은 경로 안에서는 진행 거리의 차이를 그대로 더함. 터널에서 추정한 위치가 틀렸어도 나오면서 바로잡힌 만큼(앞·뒤로) 거리도 바로잡힘
                val byRoute = if (pp != null && progressM != null) progressM - pp else null
                // GPS가 끊기지 않았으면 속도×시간 (위치 점을 이으면 흔들림만큼 거리가 늘어 평균이 높게 나옴)
                a.m += byRoute ?: if (dt <= 2) (prev.speedKmh + f.speedKmh) / 7.2 * dt else if (f.speedKmh < 3 && dt < 5) 0.0 else direct
                a.m = a.m.coerceAtLeast(0.0)
            }
            val sec = (f.timeMs - a.t0) / 1000.0
            if (sec > 1) avgKmh = (a.m / sec * 3.6).roundToInt()
            val straight = a.s.ends.minOf { gap(f, it) }; a.minEnd = minOf(a.minEnd, straight)
            val along = onRoute?.let { g -> a.s.ends.mapNotNull { g(it) }.minOrNull() }
            remainingM = along ?: maxOf(straight, a.s.lengthM - a.m)
            val end = a.s.ends.firstOrNull { passed(a.near, f, it) != null }
            if (end != null && a.m >= if (a.s.lengthM > 0) a.s.lengthM * 0.5 else 500.0) {
                out += SectionEvent.Exit(avgKmh, a.s.limitKmh); act = null; approach.clear()
            } else {
                a.lost = if (onRoute != null && along == null && straight > 300) a.lost + 1 else 0
                val tooFar = a.m > if (a.s.lengthM > 0) a.s.lengthM * 1.3 + 1500 else 35_000.0
                if (a.lost >= 5 || tooFar || straight > a.minEnd + 1000) { out += SectionEvent.Left; act = null; approach.clear() }
                else if (sec >= 20 && a.m >= 300 && avgKmh > a.s.limitKmh && f.timeMs - a.overAt >= 30_000) { a.overAt = f.timeMs; out += SectionEvent.Over(avgKmh, a.s.limitKmh) }
            }
        }
        if (act == null) for (s in sections) {
            if (abs(s.start.lat - f.lat) > 0.003 || abs(s.start.lon - f.lon) > 0.004) { if (approach.isNotEmpty()) approach.remove(s.start.id); continue }
            val at = passed(approach, f, s.start) ?: continue
            if (f.speedKmh < 10) continue
            // 종점 후보가 여럿이면 가는 쪽에 있는 것만 남김 (뒤쪽 후보에서 멀어지는 것을 '벗어남'으로 보던 것)
            val ahead = s.ends.filter { ok(f, s.start, it, onRoute) && !cameFrom(s, it) }
            if (ahead.isEmpty()) continue
            act = Active(s.copy(ends = ahead), at.timeMs).also { it.m = CameraAlertEngine.distanceAndBearing(at.lat, at.lon, f.lat, f.lon).first }
            avgKmh = f.speedKmh.roundToInt(); remainingM = s.lengthM
            out += SectionEvent.Enter(s); break
        }
        return out
    }
}
