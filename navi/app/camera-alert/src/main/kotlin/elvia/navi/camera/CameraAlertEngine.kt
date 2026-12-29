package elvia.navi.camera

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** 경찰청 표준데이터(kr-cameras.csv) 한 줄 */
data class Camera(
    val id: String,
    val lat: Double,
    val lon: Double,
    /** 제한속도 km/h, 0이면 속도 단속 아님 */
    val limitKmh: Int,
    /** "속도", "신호", "속도+신호", "불법주정차" ... */
    val kind: String,
    val schoolZone: Boolean,
    /** 구간단속: 1 시점, 2 종점, 0 아님 */
    val section: Int = 0,
    /** 구간 길이(m), 모르면 0 */
    val sectionLenM: Double = 0.0,
    val road: String = "",
    /** 설치장소의 "구리→포천" 같은 방향 문구 */
    val direction: String = "",
) {
    /** 자료에 '신호' 단속으로만 적힌 카메라 (제한속도가 함께 적혀 있을 수 있음) */
    val signalOnly get() = "신호" in kind && "속도" !in kind
}

/** GPS 한 번 */
data class Fix(val lat: Double, val lon: Double, val speedKmh: Double, val headingDeg: Double, val timeMs: Long)

/** 화면·음성으로 내보낼 안내 */
data class CameraAlert(
    val camera: Camera,
    val stageMeters: Int,
    val actualMeters: Int,
    val speeding: Boolean,
    val playSound: Boolean,
    val bandName: String,
) {
    /** 음성 안내 문장 */
    val speech: String
        get() = buildString {
            append("${stageMeters}미터 앞 ")
            append(if (camera.schoolZone) "어린이보호구역 " else "")
            append(when {
                camera.section == 1 && camera.limitKmh > 0 -> "구간단속 시작 지점입니다. 제한속도 ${camera.limitKmh}킬로미터"
                camera.section == 2 && camera.limitKmh > 0 -> "구간단속 종료 지점입니다. 제한속도 ${camera.limitKmh}킬로미터"
                camera.signalOnly && camera.limitKmh > 0 -> "신호 단속 카메라입니다. 제한속도 ${camera.limitKmh}킬로미터"
                camera.limitKmh > 0 -> "과속 단속 카메라입니다. 제한속도 ${camera.limitKmh}킬로미터"
                "신호" in camera.kind -> "신호 단속 카메라입니다"
                "통행" in camera.kind -> "버스전용차로·갓길 등 통행위반 단속 구간입니다"
                "주정차" in camera.kind -> "주정차 단속 구간입니다"
                else -> "단속 카메라입니다"
            })
            if (speeding) append(". 속도를 줄이세요")
        }
}

/**
 * 속도별 단속카메라 안내 엔진.
 *
 * 1. 진행 방향 앞쪽(±25°)이면서 진행선에서 옆으로 35m 이내인 카메라만 후보로 본다 (반대 차로·옆 도로 제외).
 * 2. 최근 3초 평균 속도로 속도 구간을 고른다 (신호 대기 출발 등 순간 변화에 흔들리지 않게).
 * 3. 처음 안내 거리에 들어오면 그 카메라의 단계 목록을 고정하고, 단계마다 한 번씩만 안내한다.
 * 4. 카메라를 지나치면(뒤쪽으로 넘어가거나 멀어지면) 기록을 지운다.
 */
class CameraAlertEngine(
    cameras: List<Camera>,
    private var settings: CameraAlertSettings = CameraAlertSettings(),
) {
    private val index = GridIndex(cameras)
    private val speedHistory = ArrayDeque<Pair<Long, Double>>()
    private val active = HashMap<String, ActiveCamera>()
    var externalNaviGuiding: Boolean = false

    private class ActiveCamera(val stages: List<Int>, val band: String, var nextStage: Int = 0, var lastDist: Double = Double.MAX_VALUE)

    fun updateSettings(newSettings: CameraAlertSettings) { settings = newSettings }

    /**
     * GPS가 들어올 때마다 호출. 이번에 새로 말해야 할 안내만 돌려준다.
     * onRoute(카메라, 살펴볼 거리): 길안내 중이면 경로를 따라 카메라까지 남은 거리, 경로 위에 없으면 null.
     * 0.2.16: 안내 중에는 직선 방향 대신 이 거리를 쓴다 → 굽은 길에서도 제때 알리고, 가지 않을 옆 도로 카메라는 알리지 않음
     */
    fun onFix(fix: Fix, onRoute: ((Camera, Double) -> Double?)? = null): List<CameraAlert> {
        speedHistory.addLast(fix.timeMs to fix.speedKmh)
        while (speedHistory.isNotEmpty() && fix.timeMs - speedHistory.first().first > 3000) speedHistory.removeFirst()
        val avgSpeed = speedHistory.map { it.second }.average()

        if (settings.muteWhileExternalNaviGuiding && externalNaviGuiding) return emptyList()

        val maxReach = (maxOf(settings.bands.maxOf { it.firstAlertMeters }, settings.firstAlertFor(0, maxOf(avgSpeed, fix.speedKmh))) + 100).toDouble()
        val out = mutableListOf<CameraAlert>()
        val seen = HashSet<String>()

        for (cam in index.near(fix.lat, fix.lon, maxReach)) {
            if (!wanted(cam)) continue
            val (direct, bearing) = distanceAndBearing(fix.lat, fix.lon, cam.lat, cam.lon)
            val along = onRoute?.invoke(cam, maxReach + 100)
            val dist = along ?: direct
            val ahead = if (onRoute != null) along != null else {
                val diff = angleDiff(bearing, fix.headingDeg)
                diff <= 25.0 && abs(direct * sin(Math.toRadians(diff))) <= 35.0
            }
            seen += cam.id

            val st = active[cam.id]
            if (st == null) {
                if (!ahead || fix.speedKmh < 3.0) continue  // 정차 중엔 새로 시작하지 않음
                val band = if (settings.bandByLimit && cam.limitKmh > 0) settings.bandFor(cam.limitKmh.toDouble()) else settings.bandFor(avgSpeed)
                val first = settings.firstAlertFor(band.firstAlertMeters, avgSpeed)   // 빠르면 더 일찍 (최소 몇 초 앞)
                if (dist - lead(fix) > first) continue
                // 처음 안내 거리 안으로 들어온 순간: 이미 지난 단계는 건너뛴다
                val stages = settings.stagesFrom(first)
                val s = ActiveCamera(stages, band.name)   // announceDue가 지금 거리에 맞는 단계부터 고른다
                active[cam.id] = s
                announceDue(cam, s, dist, fix, out)
            } else {
                val passed = (!ahead && dist < 60.0) || (dist > st.lastDist + 40.0) || dist < 8.0
                if (passed) { active.remove(cam.id); continue }
                if (ahead) announceDue(cam, st, dist, fix, out)
            }
        }
        active.keys.retainAll(seen)
        return out
    }

    private fun announceDue(cam: Camera, s: ActiveCamera, dist: Double, fix: Fix, out: MutableList<CameraAlert>) {
        s.lastDist = minOf(s.lastDist, dist)
        // 지금 거리에서 말해야 하는 가장 가까운 단계 하나만 (여러 단계를 한꺼번에 말하지 않게)
        val eff = dist - lead(fix)   // 다음 GPS가 오기 전에 지나칠 거리만큼 미리
        var due = -1
        while (s.nextStage < s.stages.size && eff <= s.stages[s.nextStage]) { due = s.nextStage; s.nextStage++ }
        if (due == -1) return
        val speeding = cam.limitKmh > 0 && fix.speedKmh > cam.limitKmh + (if (settings.speedingTolerancePct > 0) cam.limitKmh * settings.speedingTolerancePct / 100.0 else settings.speedingToleranceKmh)
        out += CameraAlert(
            camera = cam, stageMeters = s.stages[due], actualMeters = dist.roundToInt(), speeding = speeding,
            playSound = !settings.soundOnlyWhenSpeeding || speeding, bandName = s.band,
        )
    }

    private fun lead(fix: Fix) = fix.speedKmh / 3.6 * settings.leadSeconds

    private fun wanted(c: Camera): Boolean = when {
        c.schoolZone && !settings.announceSchoolZone -> false
        c.signalOnly -> settings.announceSignal || (c.schoolZone && settings.announceSchoolZone)
        c.limitKmh > 0 -> settings.announceSpeed || (c.schoolZone && settings.announceSchoolZone)
        "신호" in c.kind -> settings.announceSignal
        "통행" in c.kind -> settings.announceLane
        "주정차" in c.kind -> settings.announceParking
        else -> false
    }

    companion object {
        private const val R = 6_371_000.0

        fun distanceAndBearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Pair<Double, Double> {
            val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2)
            val dp = p2 - p1; val dl = Math.toRadians(lon2 - lon1)
            val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
            val d = 2 * R * atan2(sqrt(a), sqrt(1 - a))
            val y = sin(dl) * cos(p2); val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
            val b = (Math.toDegrees(atan2(y, x)) + 360) % 360
            return d to b
        }

        fun angleDiff(a: Double, b: Double): Double { val d = abs(a - b) % 360; return if (d > 180) 360 - d else d }
    }
}

/** 약 1km 격자로 나눠 가까운 카메라만 빠르게 찾는다 (전국 4.4만 대) */
internal class GridIndex(cameras: List<Camera>) {
    private val cell = 0.01
    private val map = cameras.groupBy { key(it.lat, it.lon) }
    private fun key(lat: Double, lon: Double) = Math.floorDiv((lat / cell).toLong(), 1L) * 100_000 + (lon / cell).toLong()

    fun near(lat: Double, lon: Double, meters: Double): List<Camera> {
        val r = (meters / 1000.0).toInt() + 1
        val cy = (lat / cell).toLong(); val cx = (lon / cell).toLong()
        val res = ArrayList<Camera>()
        for (dy in -r..r) for (dx in -r..r) map[(cy + dy) * 100_000 + (cx + dx)]?.let { res += it }
        return res
    }
}
