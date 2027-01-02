package kr.elvia.navi

import android.content.Context
import elvia.navi.camera.CameraAlertSettings
import elvia.navi.camera.SpeedBand

/** 사용자 설정 (지도 화면·안내 음성·안전 알림) — 기기에 저장 */
class Settings(ctx: Context) {
    private val p = ctx.getSharedPreferences("elvia_settings", Context.MODE_PRIVATE)
    init { if (!p.getBoolean("locIcon026", false)) p.edit().putString("carIcon", "auto").putBoolean("locIcon026", true).apply() }   // 0.2.6: 새 현위치 표시(삼각 표시 붙은 파란 점)로 한 번 맞춤
    init { if (!p.getBoolean("gilWakeOn025", false)) p.edit().putBoolean("gilWake", true).putBoolean("gilWakeOn025", true).putString("carIcon", "auto").apply() }   // 0.2.5: 예전 화살표 설정이 남아 새 현위치 점이 안 보이던 것도 한 번 되돌림   // 0.2.5: ‘코코’ 호출 기본 켬(한 번) · 설정에서 끌 수 있음
    var theme: String get() = p.getString("theme", "default")!!; set(v) = p.edit().putString("theme", v).apply()
    var routeColor: String get() = p.getString("routeColor", "")!!; set(v) = p.edit().putString("routeColor", v).apply()   // "" = 테마 기본
    var dayNight: String get() = p.getString("dayNight", "auto")!!; set(v) = p.edit().putString("dayNight", v).apply()      // auto/day/night
    var mode3d: Boolean get() = p.getBoolean("mode3d", false); set(v) = p.edit().putBoolean("mode3d", v).apply()
    var guideVolume: Float get() = p.getFloat("guideVolume", 1f); set(v) = p.edit().putFloat("guideVolume", v).apply()
    var warnVolume: Float get() = p.getFloat("warnVolume", 1f); set(v) = p.edit().putFloat("warnVolume", v).apply()
    var effects: Boolean get() = p.getBoolean("effects", true); set(v) = p.edit().putBoolean("effects", v).apply()
    var soundSet: String get() = p.getString("soundSet", "soft") ?: "soft"; set(v) = p.edit().putString("soundSet", v).apply()   // 0.2.37 soft 부드러운 소리 / classic 예전 소리
    /** 0.2.38 상황별 알림: 말만/소리+말/소리만/끄기 */
    fun cue(c: elvia.navi.ai.Cue): String = elvia.navi.ai.SoundPlan.mode(c, p.getString("cue_${c.key}", null))
    fun cue(c: elvia.navi.ai.Cue, v: String) = p.edit().putString("cue_${c.key}", v).apply()
    var micSound: String get() = p.getString("micSound", "mic_a") ?: "mic_a"; set(v) = p.edit().putString("micSound", v).apply()   // 듣기 시작음 mic_a/b/c, mic_open(예전)
    var voiceFeel: String get() = p.getString("voiceFeel", "calm") ?: "calm"; set(v) = p.edit().putString("voiceFeel", v).apply()   // 0.2.39 VoiceMood의 key, normal 목소리 그대로
    var talkStyle: String get() = p.getString("talkStyle", "friendly") ?: "friendly"; set(v) = p.edit().putString("talkStyle", v).apply()   // 0.2.37 friendly 편한 말투 / plain 예전 말투
    var chimeOnly: Boolean get() = p.getBoolean("chimeOnly", false); set(v) = p.edit().putBoolean("chimeOnly", v).apply()  // 말 대신 알림음
    var cameraDistance: String get() = p.getString("cameraDistance", "normal")!!; set(v) = p.edit().putString("cameraDistance", v).apply()  // near/normal/far
    // 0.2.45 차로 음성 · 주의 구간 · 다른 앱 위 작은 안내창
    var laneVoice: Boolean get() = p.getBoolean("laneVoice", true); set(v) = p.edit().putBoolean("laneVoice", v).apply()
    var warnBump: Boolean get() = p.getBoolean("warnBump", true); set(v) = p.edit().putBoolean("warnBump", v).apply()
    var warnCurve: Boolean get() = p.getBoolean("warnCurve", true); set(v) = p.edit().putBoolean("warnCurve", v).apply()
    var warnRail: Boolean get() = p.getBoolean("warnRail", true); set(v) = p.edit().putBoolean("warnRail", v).apply()
    var warnIce: Boolean get() = p.getBoolean("warnIce", true); set(v) = p.edit().putBoolean("warnIce", v).apply()
    var warnAcc: Boolean get() = p.getBoolean("warnAcc", true); set(v) = p.edit().putBoolean("warnAcc", v).apply()
    // 0.2.48 앞쪽 정체 · 더 빠른 길을 물을지 바로 바꿀지 · 가는 길 날씨 · 지하차도 침수 · 목적지 주차장 · 고속도로 목록 · 주행 기록 · 쉬어 가기 · 사고와 공사
    var jamGuide: Boolean get() = p.getBoolean("jamGuide", true); set(v) = p.edit().putBoolean("jamGuide", v).apply()
    var fasterMode: String get() = p.getString("fasterMode", "ask") ?: "ask"; set(v) = p.edit().putString("fasterMode", v).apply()
    var routeSky: Boolean get() = p.getBoolean("routeSky", true); set(v) = p.edit().putBoolean("routeSky", v).apply()
    var warnFlood: Boolean get() = p.getBoolean("warnFlood", true); set(v) = p.edit().putBoolean("warnFlood", v).apply()
    var parkSuggest: Boolean get() = p.getBoolean("parkSuggest", true); set(v) = p.edit().putBoolean("parkSuggest", v).apply()
    var roadStops: Boolean get() = p.getBoolean("roadStops", true); set(v) = p.edit().putBoolean("roadStops", v).apply()
    var driveLog: Boolean get() = p.getBoolean("driveLog", true); set(v) = p.edit().putBoolean("driveLog", v).apply()
    var restAlarm: Boolean get() = p.getBoolean("restAlarm", true); set(v) = p.edit().putBoolean("restAlarm", v).apply()
    var itsGuide: Boolean get() = p.getBoolean("itsGuide", true); set(v) = p.edit().putBoolean("itsGuide", v).apply()
    var floatTurn: Boolean get() = p.getBoolean("floatTurn", true); set(v) = p.edit().putBoolean("floatTurn", v).apply()
    // 0.2.46 갈림길 큰 그림 · 요금소 안내 · 하이패스 단말기(any 모름/yes/no) · 지나간 길 기억(기기 안에만)
    var junctionView: Boolean get() = p.getBoolean("junctionView", true); set(v) = p.edit().putBoolean("junctionView", v).apply()
    var tollGuide: Boolean get() = p.getBoolean("tollGuide", true); set(v) = p.edit().putBoolean("tollGuide", v).apply()
    var hipass: String get() = p.getString("hipass", "any") ?: "any"; set(v) = p.edit().putString("hipass", v).apply()
    /** 통행료 차종 0 등록 안 함, 1~5종, 6 경차 · 전기/수소차 */
    var carType: Int get() = p.getInt("carType", 0); set(v) = p.edit().putInt("carType", v.coerceIn(0, 6)).apply()
    var carEco: Boolean get() = p.getBoolean("carEco", false); set(v) = p.edit().putBoolean("carEco", v).apply()
    var keepTrips: Boolean get() = p.getBoolean("keepTrips", true); set(v) = p.edit().putBoolean("keepTrips", v).apply()
    var floatAsked: Int get() = p.getInt("floatAsked", 0); set(v) = p.edit().putInt("floatAsked", v).apply()
    var floatX: Float get() = p.getFloat("floatX", 0.02f); set(v) = p.edit().putFloat("floatX", v.coerceIn(0f, 1f)).apply()
    var floatY: Float get() = p.getFloat("floatY", 0.1f); set(v) = p.edit().putFloat("floatY", v.coerceIn(0f, 1f)).apply()
    var laneGuide: Boolean get() = p.getBoolean("laneGuide", true); set(v) = p.edit().putBoolean("laneGuide", v).apply()  // 0.2.10 차선 안내
    var speedBeep: Boolean get() = p.getBoolean("speedBeep", true); set(v) = p.edit().putBoolean("speedBeep", v).apply()
    var northUp: Boolean get() = p.getBoolean("northUp", false); set(v) = p.edit().putBoolean("northUp", v).apply()        // 지도 회전 안 함 (북쪽 위)
    var textSize: String get() = p.getString("textSize", "normal")!!; set(v) = p.edit().putString("textSize", v).apply()   // small/normal/large/xlarge
    var showLimit: Boolean get() = p.getBoolean("showLimit", true); set(v) = p.edit().putBoolean("showLimit", v).apply()   // 제한속도 표지
    var carIcon: String get() = p.getString("carIcon", "auto") ?: "auto"; set(v) = p.edit().putString("carIcon", v).apply()   // 내 차 아이콘
    var carIconSize: Float get() = p.getFloat("carIconSize", 1f); set(v) = p.edit().putFloat("carIconSize", v).apply()   // 지도 위 내 차 크기 배율
    var panelAlpha: String get() = p.getString("panelAlpha", "0.92") ?: "0.92"; set(v) = p.edit().putString("panelAlpha", v).apply()   // 지도 위 창 불투명도 1.0/0.85/0.7/0.55
    var cocoSelf: Boolean get() = p.getBoolean("cocoSelf", false); set(v) = p.edit().putBoolean("cocoSelf", v).apply()   // 0.2.25 비서가 꺼졌을 때 내비가 직접 듣기 · 기본 끔(마이크 켜고 끄는 소리)
    var naviWake: Boolean get() = p.getBoolean("gilWake", true); set(v) = p.edit().putBoolean("gilWake", v).apply()      // "코코"로 부르기 · 기본 켬, 사용자가 끌 수 있음
    var autoEnd: Boolean get() = p.getBoolean("autoEnd", true); set(v) = p.edit().putBoolean("autoEnd", v).apply()        // 도착하면 안내 자동 종료 (말과 맞게 기본 켬)
    // 단속카메라 첫 안내 거리: 카메라 제한속도별 (50 미만 / 50~80 / 80 이상)
    var camLow: Int get() = p.getInt("camLow", 300); set(v) = p.edit().putInt("camLow", v).apply()
    var camMid: Int get() = p.getInt("camMid", 600); set(v) = p.edit().putInt("camMid", v).apply()
    var camHigh: Int get() = p.getInt("camHigh", 1000); set(v) = p.edit().putInt("camHigh", v).apply()
    // 안내할 단속 종류
    var camSpeedVoice: Boolean get() = p.getBoolean("camSpeedVoice", true); set(v) = p.edit().putBoolean("camSpeedVoice", v).apply()
    var camSignal: Boolean get() = p.getBoolean("camSignal", true); set(v) = p.edit().putBoolean("camSignal", v).apply()
    var camLane: Boolean get() = p.getBoolean("camLane", true); set(v) = p.edit().putBoolean("camLane", v).apply()
    var camParking: Boolean get() = p.getBoolean("camParking", false); set(v) = p.edit().putBoolean("camParking", v).apply()
    var camSchool: Boolean get() = p.getBoolean("camSchool", true); set(v) = p.edit().putBoolean("camSchool", v).apply()
    var zoneChild: Boolean get() = p.getBoolean("zoneChild", true); set(v) = p.edit().putBoolean("zoneChild", v).apply()
    var zoneSenior: Boolean get() = p.getBoolean("zoneSenior", true); set(v) = p.edit().putBoolean("zoneSenior", v).apply()
    var restServices: Boolean get() = p.getBoolean("restServices", true); set(v) = p.edit().putBoolean("restServices", v).apply()
    var restShelter: Boolean get() = p.getBoolean("restShelter", true); set(v) = p.edit().putBoolean("restShelter", v).apply()
    /** 주행 화면 확대 비율: near 가깝게 / mid 중간 / far 멀리 */
    var zoomLevel: String get() = p.getString("zoomLevel", "mid") ?: "mid"; set(v) = p.edit().putString("zoomLevel", v).apply()
    /** 0.2.16 속도가 빠르면 지도를 조금 넓게, 회전 앞에서는 가깝게 */
    /** 0.2.17 목적지를 고르면 바로 출발하지 않고 경로를 먼저 보여 줌 */
    var destLine: Boolean get() = p.getBoolean("destLine", true); set(v) = p.edit().putBoolean("destLine", v).apply()   // 0.2.51 목적지 방향 점선
    var placeCheck: Boolean get() = p.getBoolean("placeCheck", true); set(v) = p.edit().putBoolean("placeCheck", v).apply()   // 0.2.49 고른 장소를 지도에서 먼저 확인
    var routePreview: Boolean get() = p.getBoolean("routePreview", true); set(v) = p.edit().putBoolean("routePreview", v).apply()
    /** 0.2.17 화면 글자·버튼 크기: 1.0 보통 / 1.15 크게(기본) / 1.25 아주 크게 */
    var carSpeed: Boolean get() = p.getBoolean("carSpeed", true); set(v) = p.edit().putBoolean("carSpeed", v).apply()   // 0.2.26 CAN 차량 속도 함께 쓰기
    var carRatio: Float get() = p.getFloat("carRatio", 1f); set(v) = p.edit().putFloat("carRatio", v).apply()   // 배운 보정값(실제/차량)
    var carLearned: Int get() = p.getInt("carLearned", 0); set(v) = p.edit().putInt("carLearned", v).apply()
    var hideBar: Boolean get() = p.getBoolean("hideBar", true); set(v) = p.edit().putBoolean("hideBar", v).apply()   // 0.2.25 전체화면에서 상단바 숨기기
    var dockGap: String get() = p.getString("dockGap", "auto") ?: "auto"; set(v) = p.edit().putString("dockGap", v).apply()   // 0.2.25 아래 독에 가리지 않게 비울 높이(auto 또는 화면 높이 비율)
    var uiScale: String get() = p.getString("uiScale", "1.15") ?: "1.15"; set(v) = p.edit().putString("uiScale", v).apply()
    var autoZoom: Boolean get() = p.getBoolean("autoZoom", true); set(v) = p.edit().putBoolean("autoZoom", v).apply()
    fun driveZoom(): Double = when (zoomLevel) { "near" -> 17.4; "far" -> 15.6; else -> 16.6 }
    /** 처음 설정으로 (키·즐겨찾기는 그대로) */
    fun reset() = p.edit().clear().apply()
    /** 과속 경고음 기준: 제한속도보다 이만큼(km/h) 넘으면. 0 = 즉시. 어린이보호구역은 항상 즉시 */
    /** 양수 = km/h, 음수 = 퍼센트(-5 → 5% 초과) */
    var speedOver: Int get() = p.getInt("speedOver", 3); set(v) = p.edit().putInt("speedOver", v).apply()
    /** 지도 글자 배율 0.8~1.6 (막대로 조절) */
    var textScaleF: Float get() = p.getFloat("textScaleF", textScaleOld()); set(v) = p.edit().putFloat("textScaleF", v).apply()
    /** 안내 음성 이름("" = 기기 기본), 말 빠르기 0.7~1.5 */
    var voiceName: String get() = p.getString("voiceName", "") ?: ""; set(v) = p.edit().putString("voiceName", v).apply()
    var guideDuck: Boolean get() = p.getBoolean("guideDuck", true); set(v) = p.edit().putBoolean("guideDuck", v).apply()   // 0.2.28 안내할 때 음악 줄이기
    var voiceMoved: Boolean get() = p.getBoolean("voiceMoved43", false); set(v) = p.edit().putBoolean("voiceMoved43", v).apply()   // 0.2.43 구글 목소리로 한 번 옮겼거나 직접 골랐음
    var elviaVoice: Boolean get() = p.getBoolean("elviaVoice", true); set(v) = p.edit().putBoolean("elviaVoice", v).apply()   // 0.2.40 비서에 든 음성 AI로 안내
    var studio: Boolean get() = p.getBoolean("studio44", true); set(v) = p.edit().putBoolean("studio44", v).apply()   // 0.2.44 앱에 든 안내 목소리
    var studioWho: String get() = p.getString("studioWho", "w") ?: "w"; set(v) = p.edit().putString("studioWho", v).apply()   // 목소리 폴더: 여자 w·x·y, 남자 m·n
    var studioNames: Boolean get() = p.getBoolean("studioNames", false); set(v) = p.edit().putBoolean("studioNames", v).apply()   // 켜면 도로·장소 이름이 든 안내는 기기 음성이 이름까지 읽음
    var onlineVoice: Boolean get() = p.getBoolean("onlineVoice", false); set(v) = p.edit().putBoolean("onlineVoice", v).apply()   // 0.2.28 온라인 고품질 음성(글이 엔진 서버로 감 → 기본 꺼짐)
    var speechRate: Float get() = p.getFloat("speechRate", 1f); set(v) = p.edit().putFloat("speechRate", v).apply()
    /** 가게 이름 표시: many / normal / few */
    var storeLevel: String get() = p.getString("storeLevel", "normal")!!; set(v) = p.edit().putString("storeLevel", v).apply()
    var buildings3d: Boolean get() = p.getBoolean("buildings3d", true); set(v) = p.edit().putBoolean("buildings3d", v).apply()
    var showTraffic: Boolean get() = p.getBoolean("showTraffic", true); set(v) = p.edit().putBoolean("showTraffic", v).apply()
    /** 안내 항목: basic = 길 안내 + 단속, cam = 단속 정보만(회전 안내는 말하지 않음) */
    var guideItems: String get() = p.getString("guideItems", "basic") ?: "basic"; set(v) = p.edit().putString("guideItems", v).apply()
    /** 네이버 키가 있을 때 5분마다 실시간 교통으로 더 빠른 길을 찾아 바꿈 */
    var liveReroute: Boolean get() = p.getBoolean("liveReroute", true); set(v) = p.edit().putBoolean("liveReroute", v).apply()
    /** 최근 고른 경로 종류 (기기 안 계산) */
    var routeMode: String get() = p.getString("routeMode", "RECOMMEND") ?: "RECOMMEND"; set(v) = p.edit().putString("routeMode", v).apply()

    private fun textScaleOld(): Float = when (textSize) { "small" -> 0.85f; "large" -> 1.2f; "xlarge" -> 1.4f; else -> 1f }
    fun textScale(): Float = textScaleF.coerceIn(0.8f, 1.6f)

    /** 카메라 제한속도별 첫 안내 거리 (제한속도를 모르면 지금 속도로 구간을 고름) */
    fun cameraSettings(): CameraAlertSettings = CameraAlertSettings(
        bands = listOf(SpeedBand("50 미만", 50.0, camLow), SpeedBand("50~80", 80.0, camMid), SpeedBand("80 이상", Double.POSITIVE_INFINITY, camHigh)),
        stepMeters = listOf(1000, 600, 300, 100), speedingToleranceKmh = if (speedOver < 0) 0.0 else speedOver.toDouble(),
        speedingTolerancePct = if (speedOver < 0) -speedOver.toDouble() else 0.0, bandByLimit = true,
        // 과속 카메라는 늘 잡고(칩·띵동·제한속도), '과속 단속 음성'이 꺼져 있으면 말만 안 함 (MainActivity.camTick)
        announceSpeed = true, announceSignal = camSignal, announceLane = camLane, announceParking = camParking, announceSchoolZone = camSchool)

    companion object {
        val THEMES = listOf("default" to "ELVIA 기본", "contrast" to "고대비", "simple" to "단순하게", "warm" to "따뜻한 색", "oem" to "순정", "vivid" to "선명하게", "violet" to "보라", "blue" to "블루")
        val CAR_ICONS = listOf("auto" to "자동(파란 점 · 안내 중 화살촉)", "loc-arrow" to "화살표(흰 원)", "loc-dot" to "파란 점", "loc-dot-nav" to "파란 점(화살촉)", "car-arrow-glow" to "화살표(빛)", "car-arrow-beam" to "화살표(빔)", "car-arrow-ring" to "화살표(링)", "car-sedan" to "세단", "car-suv" to "SUV", "car-mpv" to "MPV", "car-sports" to "스포츠카")
        val CAM_HIGH = listOf("2000" to "2km 전", "1000" to "1km 전", "500" to "500m 전")
        val CAM_MID = listOf("1000" to "1km 전", "600" to "600m 전", "300" to "300m 전")
        val CAM_LOW = listOf("1000" to "1km 전", "600" to "600m 전", "300" to "300m 전")
        val SPEED_OVER = listOf("0" to "즉시", "3" to "3km/h 초과", "5" to "5km/h 초과", "10" to "10km/h 초과", "15" to "15km/h 초과", "20" to "20km/h 초과", "-5" to "5% 초과", "-10" to "10% 초과")
        val ROUTE_COLORS = listOf("" to "기본", "#19D195" to "초록", "#3B82F6" to "파랑", "#8B5CF6" to "보라", "#F59E0B" to "주황", "#22D3EE" to "하늘")
    }
}
