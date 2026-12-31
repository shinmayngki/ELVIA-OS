package elvia.navi.ai

/**
 * ELVIA 내비 AI 구조 (요구사항 11장: "상위 ELVIA AI Master 아래 내비 Supervisor AI와 Executor AI의 2계층")
 *
 *   ELVIA AI Master (AI 비서)
 *        │  사용자 발화 / 외부 AI 요청 위임
 *        ▼
 *   NaviAi (입구) ── IntentParser: 인터넷 없이 한국어 명령 해석
 *        ├── Executor AI   : 명령을 실제로 실행하고 결과를 확인 (성공 여부 검증)
 *        └── Supervisor AI : 주행 상황을 지켜보며 판단 (재탐색, 휴식·주유 제안, 안내 음성 우선순위)
 */
sealed class NaviCommand {
    data object GoHome : NaviCommand()
    data object GoWork : NaviCommand()
    data class GoFavorite(val name: String) : NaviCommand()
    data class SearchNearby(val category: PlaceCategory) : NaviCommand()
    data class SearchPlace(val query: String) : NaviCommand()
    data class AddWaypoint(val category: PlaceCategory?, val query: String?) : NaviCommand()
    data object CancelGuidance : NaviCommand()
    data object Reroute : NaviCommand()
    data class SetViewMode(val mode: ViewMode) : NaviCommand()
    data class SetCameraDistance(val band: String?, val meters: Int) : NaviCommand()
    data class SetVolume(val target: VolumeTarget, val change: Int?, val level: Int?) : NaviCommand()
    data class Ask(val what: Question) : NaviCommand()
    data class SaveCurrentAs(val name: String) : NaviCommand()
    data class Unknown(val text: String) : NaviCommand()
}

enum class PlaceCategory(val korean: String) {
    FUEL("주유소"), CHARGING("충전소"), PARKING("주차장"), REST_AREA("휴게소"), CAFE("카페"),
    RESTAURANT("음식점"), CONVENIENCE("편의점"), HOSPITAL("병원"), PHARMACY("약국"), TOILET("화장실"), CAR_WASH("세차장")
}

enum class ViewMode(val korean: String) { NORTH_UP_2D("2D 북쪽 고정"), HEADING_UP_2D("2D 진행 방향"), DRIVE_3D("3D 주행") }
enum class VolumeTarget(val korean: String) { GUIDANCE("안내 음성"), WARNING("경고음") }
enum class Question { REMAINING_TIME, REMAINING_DISTANCE, ARRIVAL_TIME, NEXT_REST_AREA, CURRENT_LOCATION, SPEED_LIMIT, NEXT_TURN }

/** 안내 음성 우선순위 (높을수록 먼저, 낮은 것은 높은 것을 끊지 못함) */
enum class SpeechPriority(val rank: Int) { INFO(1), SUGGESTION(2), TURN(3), CAMERA(4), WARNING(5) }

data class Speech(val text: String, val priority: SpeechPriority, val key: String = text)
