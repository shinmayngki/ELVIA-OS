package kr.elvia.navi.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** 화면에 보이는 값 (시뮬레이터·실제 GPS가 채운다) */
class NaviState {
    var sign by mutableStateOf(0)                 // GraphHopper 회전 부호
    var distText by mutableStateOf("")            // "1.2"
    var distUnit by mutableStateOf("")            // "km" / "m"
    var street by mutableStateOf("")
    var thenSign by mutableStateOf<Int?>(null)
    var lanes by mutableStateOf<List<elvia.navi.routing.Lane>>(emptyList())   // 다음 회전 차선 (정보 있을 때만)
    var thenDist by mutableStateOf("")
    var thenStreet by mutableStateOf("")
    var progress by mutableStateOf(0f)            // 다음 회전까지 진행 막대 (0..1)
    var speed by mutableStateOf(0)
    var carSpeed by mutableStateOf("")        // 0.2.26 차량 속도 신호 상태(설정 화면)
    var limit by mutableStateOf<Int?>(null)
    var cameraChip by mutableStateOf<String?>(null)
    var warnChip by mutableStateOf<String?>(null)   // 0.2.45 앞쪽 방지턱·급커브·건널목
    var junction by mutableStateOf<elvia.navi.routing.Junction?>(null)   // 0.2.46 복잡한 갈림길 큰 그림
    // 0.2.48
    var jamChip by mutableStateOf<String?>(null)    // 앞쪽 정체·사고·공사
    var faster by mutableStateOf<FasterOffer?>(null)   // 더 빠른 길 비교 카드
    var stops by mutableStateOf<List<StopRow>>(emptyList())   // 고속도로에서 앞으로 나올 곳
    // 0.2.49 장소 확인 · 지도에서 고르기 · 최근 검색 · 경로 정체 막대
    var place by mutableStateOf<PlaceView?>(null)
    var mapPick by mutableStateOf(false); var mapPickName by mutableStateOf("")
    var history by mutableStateOf<List<HistRow>>(emptyList())
    var previewVia by mutableStateOf("")            // 출발 전 경로 보기에 넣은 들를 곳
    var bar by mutableStateOf<List<elvia.navi.guidance.RouteView.Part>>(emptyList())
    var road by mutableStateOf("")                  // 지금 달리는 도로 이름
    @Volatile var headRect = androidx.compose.ui.geometry.Rect.Zero; @Volatile var sheetRect = androidx.compose.ui.geometry.Rect.Zero   // 위·아래 창이 차지한 자리(px)
    var destSky by mutableStateOf("")               // "3° 비" (도착 무렵 목적지)
    var previewSky by mutableStateOf("")            // 출발 전 경로 카드의 날씨 한 줄
    var usual by mutableStateOf<kr.elvia.navi.data.SearchResult?>(null)   // 이 시간에 자주 가는 곳
    var drives by mutableStateOf<List<DriveRow>>(emptyList()); var driveSum by mutableStateOf("")
    var hasIts by mutableStateOf(false); var itsState by mutableStateOf("")
    var cctv by mutableStateOf<CctvView?>(null)
    var floatAsk by mutableStateOf(false)           // 0.2.45 다른 앱 위 작은 안내창을 켤지 묻는 중
    var zoneChip by mutableStateOf<String?>(null)   // "어린이 보호구역" 등 (들어가 있는 동안)
    var cameraAlert by mutableStateOf(false)      // 안내 단계에 들어와 강조
    var eta by mutableStateOf("")
    var remain by mutableStateOf("")
    var remainMin by mutableStateOf("")     // "19분 남음"
    var remainDist by mutableStateOf("")    // "7.0 km"
    var tripProgress by mutableStateOf(0f)  // 출발→도착 진행 0~1
    var guiding by mutableStateOf(false)
    var arrived by mutableStateOf(false)
    var night by mutableStateOf(false)
    var mode3d by mutableStateOf(false)
    var gpsFix by mutableStateOf(false)           // 실제 GPS를 한 번이라도 잡음
    var approx by mutableStateOf(false)           // GPS 전, 대략 위치(Wi-Fi 등)로 표시 중
    var gpsWaiting by mutableStateOf(false)       // 안내는 시작했지만 GPS를 아직 한 번도 못 잡음
    var following by mutableStateOf(true)         // false 면 현위치 버튼 강조
    var northUp by mutableStateOf(false)
    var showLimit by mutableStateOf(true)
    var panelAlpha by mutableStateOf(0.92f)       // 지도 위 창 불투명도(설정: 창 투명도)
    var sortNear by mutableStateOf(false)             // 검색 결과를 가까운 순서로
    var goal by mutableStateOf("")                    // 안내 중인 목적지 이름 (아래 막대에서 지금 위치와 번갈아)
    var menu by mutableStateOf(false)             // 0.2.49 아래 막대 오른쪽 ≡ 메뉴
    @Volatile var dockPx = 0                      // 아래로 비운 높이(px): 지도에서 차 위치도 그만큼 올림
    var dockGap by mutableStateOf("auto")         // 아래 독 여백(설정: 화면 아래 여백)
    var uiScale by mutableStateOf(1.15f)          // 글자·버튼 크기(설정: 화면 글자와 버튼 크기)
    var lastSpeech by mutableStateOf("")
    var rerouting by mutableStateOf(false)
    // 검색·목적지
    var searching by mutableStateOf(false)
    var searchBusy by mutableStateOf(false)
    var results by mutableStateOf<List<kr.elvia.navi.data.SearchResult>>(emptyList())
    var recents by mutableStateOf<List<kr.elvia.navi.data.SearchResult>>(emptyList())
    var searchMsg by mutableStateOf("")
    var savePlace by mutableStateOf("")      // 집·회사·즐겨찾기 저장 중이면 "home"/"work"/"fav" (검색 결과를 고르면 저장)
    var voiceQuery by mutableStateOf("")       // 음성으로 받은 검색어 (검색창에 표시)
    var voice by mutableStateOf(0)              // 0 대기(회색) · 1 듣는 중(불빛) · 2 찾는 중 · 3 답변 표시
    var voiceText by mutableStateOf("")
    var voiceSub by mutableStateOf("")
    var voiceLevel by mutableStateOf(0f)        // 듣는 중 목소리 크기 0~1 (마이크 효과)
    var currentAddr by mutableStateOf("")
    var panelOpen by mutableStateOf(false)    // 목적지 입력 창 (돋보기로 열고 X로 닫음). 닫혀 있고 경로가 없으면 안전운전 모드
    var searchFocus by mutableStateOf(0)      // 늘어나면 입력 칸에 커서·키보드
    var hasKeys by mutableStateOf(false)
    var boot by mutableStateOf(false)              // 부팅 화면 (준비 중)
    var bootDone by mutableStateOf(0)              // 단계 완료 비트: 0 시스템, 1 GPS, 2 지도, 3 경로 엔진, 4 준비 완료
    var bootProgress by mutableStateOf(0f)
    var bootMsg by mutableStateOf("")
    var onboardStep by mutableStateOf(-1)          // 처음 실행 안내 단계 (0~3), -1 이면 안 보임
    var locationOk by mutableStateOf(false)
    var settingsTab = 0   // 설정을 열 때 먼저 보일 칸
    var showKeys by mutableStateOf(false)
    // 첫 실행 지도 데이터 받기
    var needData by mutableStateOf("")
    var dlBusy by mutableStateOf(false)
    var dlText by mutableStateOf("")
    var dlProgress by mutableStateOf(0f)
    var deviceInfo by mutableStateOf("")
    var dataInfo by mutableStateOf("")                // 0.2.11 받아 둔 데이터 날짜·자동 갱신 상태 (설정 > 데이터 출처)
    var ttsWarn by mutableStateOf("")
    // 빠른 메뉴·설정
    var showSettings by mutableStateOf(false)
    var nearbyTitle by mutableStateOf("")                       // "주유소" 등, 비어 있으면 닫힘
    var nearby by mutableStateOf<List<kr.elvia.navi.data.SearchResult>>(emptyList())
    var routeOptions by mutableStateOf<List<RouteChoice>>(emptyList())
    // 0.2.17 출발 전 경로 보기: 목적지 이름(비어 있으면 안 보임) · 후보 · 고른 번호 · 자동 출발까지 남은 초(0 = 자동 출발 안 함)
    var preview by mutableStateOf("")
    var previewOptions by mutableStateOf<List<RouteChoice>>(emptyList())
    var previewSel by mutableStateOf(0)
    var previewLeft by mutableStateOf(0)
    var previewEta by mutableStateOf("")
    var previewBusy by mutableStateOf(false)                    // 다른 경로를 비교하는 중
    var viaMode by mutableStateOf(false)                        // 검색 결과를 경유지로
    var gpsLost by mutableStateOf(false)
    var resume by mutableStateOf("")                            // 앱이 꺼지기 전 안내하던 목적지 이름 ("이어서 안내할까요?"), 비어 있으면 안 보임
    var endAsk by mutableStateOf(false)                         // 안내 종료를 한 번 눌러 확인을 기다리는 중
    var camMuted by mutableStateOf(false)                       // 지금 카메라의 음성을 껐음
    var elviaVoice by mutableStateOf("none")   // 비서 음성 AI 상태: none/wait/slow/failed/ready
    var searchKeys by mutableStateOf(false); var keyTail by mutableStateOf("")
    var keyHead by mutableStateOf("" to 0); var keyLines by mutableStateOf(listOf<String>()); var keyBusy by mutableStateOf(false)   // 네이버 키 작동 확인 결과
    //  // 장소 검색 키 저장됨, 지도 키 ID 끝 네 글자(비밀번호는 보이지 않음)
    var onlineVoice by mutableStateOf(false)   // 음성 엔진에 온라인 한국어 목소리가 있는가
    var voices by mutableStateOf<List<Pair<String, String>>>(emptyList())   // 고를 수 있는 한국어 안내 음성 (이름, 보이는 이름)
    var settingsRev by mutableStateOf(0)                        // 설정이 바뀌면 화면 다시 그림
}

/** 0.2.48 더 빠른 길: 줄어드는 시간(분), 지금 길과 새 길의 (시간, 거리·요금), 새로 지나는 길 이름, 남은 초 */
data class FasterOffer(val gainMin: Int, val nowTime: String, val nowDetail: String, val newTime: String, val newDetail: String, val by: String, val left: Int)
/** 고속도로 목록 한 줄. kind: ic jc services shelter toll */
data class StopRow(val kind: String, val name: String, val dist: String, val exit: Boolean)
data class DriveRow(val title: String, val sub: String)
/** 도로 CCTV: 이름, 거리, 영상 주소(비어 있으면 상태 글만) */
data class CctvView(val name: String, val dist: String, val url: String, val msg: String = "", val count: Int = 0)

/** 지도에서 확인하는 장소. back: 검색 결과 목록으로 돌아갈 수 있음 */
data class PlaceView(val r: kr.elvia.navi.data.SearchResult, val kind: String, val addr: String, val dist: String, val fav: Boolean, val back: Boolean)
/** 최근 검색 한 줄: 장소이거나(place) 검색어(word) */
data class HistRow(val place: kr.elvia.navi.data.SearchResult?, val word: String, val date: String)

/** 경로 고르기 카드: 이름 · 걸리는 시간 · 거리(통행료) · 첫 경로와 비교 */
data class RouteChoice(val label: String, val detail: String, val time: String = "", val compare: String = "", val live: Boolean = false, val note: String = "", val tags: List<String> = emptyList(), val road: String = "", val eta: String = "")
