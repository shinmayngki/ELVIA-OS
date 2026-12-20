package elvia.navi.camera

/**
 * 속도별 단속카메라 안내 설정 (사용자가 설정 화면에서 바꿀 수 있는 값).
 *
 * 기본값: 시속 40km 미만은 100m 앞, 40~80km는 300m 앞, 80km 이상은 500m 앞에서 처음 안내.
 * 처음 안내 뒤에는 더 가까운 단계(300m, 100m)를 차례로 한 번씩 더 알려 준다.
 */
data class CameraAlertSettings(
    /** 속도 구간. 낮은 속도부터 순서대로, 마지막 구간은 그 이상 전부. */
    val bands: List<SpeedBand> = listOf(
        SpeedBand(name = "저속", belowKmh = 40.0, firstAlertMeters = 100),
        SpeedBand(name = "보통", belowKmh = 80.0, firstAlertMeters = 300),
        SpeedBand(name = "고속", belowKmh = Double.POSITIVE_INFINITY, firstAlertMeters = 500),
    ),
    /** 단계 안내 거리. 처음 안내 거리보다 가까운 것만 이어서 안내한다. */
    val stepMeters: List<Int> = listOf(1000, 700, 500, 300, 100),
    /** false면 처음 한 번만 안내 */
    val stepAnnouncements: Boolean = true,
    /** 제한속도를 넘었을 때만 소리 경고 (false면 매 안내마다 소리) */
    val soundOnlyWhenSpeeding: Boolean = false,
    /** 제한속도 초과로 볼 여유값 (km/h). 예: 3이면 50 구간에서 54부터 초과 */
    val speedingToleranceKmh: Double = 3.0,
    /** 0보다 크면 제한속도의 이 비율(%)을 허용 폭으로 씀 (예: 5 → 100km/h 구간에서 5km/h) */
    val speedingTolerancePct: Double = 0.0,
    /** 안내할 카메라 종류 */
    val announceSpeed: Boolean = true,
    val announceSignal: Boolean = true,
    val announceSchoolZone: Boolean = true,
    /** 통행위반(버스전용차로·갓길·끼어들기 등) 단속 카메라 */
    val announceLane: Boolean = false,
    /** 불법 주정차 단속 카메라 (주행 중엔 대개 필요 없어 기본 끔) */
    val announceParking: Boolean = false,
    /** GPS 간격·음성 출력 시간을 감안해 이만큼(초) 앞당겨 안내. 100km/h면 약 33m 일찍 */
    val leadSeconds: Double = 1.2,
    /** 다른 내비 앱이 길안내 중이면 ELVIA 카메라 안내를 끈다 (중복 방지) */
    val muteWhileExternalNaviGuiding: Boolean = true,
    /** true면 카메라 제한속도로 구간을 고름(제한속도별 안내 거리). 제한속도가 없는 카메라는 지금 속도로 */
    val bandByLimit: Boolean = false,
    /**
     * 처음 안내는 지금 속도로 최소 이만큼(초) 앞에서 (0이면 끔). 정해 둔 거리가 짧아도 빠르게 달리면 더 일찍 알림.
     * 예: 12초 → 시속 90km면 300m, 시속 120km면 400m(100m 단위로 올림, 최대 1000m). 다른 내비들의 '시간 기준 안내' 개념을 직접 구현.
     */
    val minWarnSeconds: Double = 12.0,
) {
    init {
        require(bands.isNotEmpty()) { "속도 구간이 하나 이상 필요해요" }
        require(bands.zipWithNext().all { (a, b) -> a.belowKmh < b.belowKmh }) { "속도 구간은 낮은 속도부터 순서대로" }
        require(bands.all { it.firstAlertMeters in 50..3000 }) { "안내 거리는 50~2000m" }
    }

    fun bandFor(speedKmh: Double): SpeedBand = bands.first { speedKmh < it.belowKmh }

    /** 정해 둔 처음 안내 거리와 '속도 × 최소 시간' 중 먼 쪽 (100m 단위 올림, 1000m 넘지 않음) */
    fun firstAlertFor(bandMeters: Int, speedKmh: Double): Int {
        if (minWarnSeconds <= 0 || speedKmh <= 0) return bandMeters
        val bySpeed = speedKmh / 3.6 * minWarnSeconds
        if (bySpeed <= bandMeters) return bandMeters
        return maxOf(bandMeters, minOf(1000, (Math.ceil(bySpeed / 100.0) * 100).toInt()))
    }

    /** 처음 안내 거리부터 시작하는 단계 목록, 예: 500 -> [500, 300, 100] */
    fun stagesFrom(firstMeters: Int): List<Int> =
        if (!stepAnnouncements) listOf(firstMeters)
        else (listOf(firstMeters) + stepMeters.filter { it < firstMeters }).distinct().sortedDescending()

    companion object {
        /** 설정 화면에서 고를 수 있는 거리 */
        val DISTANCE_CHOICES = listOf(100, 200, 300, 500, 700, 1000)
    }
}

data class SpeedBand(val name: String, val belowKmh: Double, val firstAlertMeters: Int)
