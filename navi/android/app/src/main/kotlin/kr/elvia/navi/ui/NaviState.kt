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
    var thenDist by mutableStateOf("")
    var thenStreet by mutableStateOf("")
    var progress by mutableStateOf(0f)            // 다음 회전까지 진행 막대 (0..1)
    var speed by mutableStateOf(0)
    var limit by mutableStateOf<Int?>(null)
    var cameraChip by mutableStateOf<String?>(null)
    var cameraAlert by mutableStateOf(false)      // 안내 단계에 들어와 강조
    var eta by mutableStateOf("")
    var remain by mutableStateOf("")
    var guiding by mutableStateOf(false)
    var arrived by mutableStateOf(false)
    var night by mutableStateOf(false)
    var mode3d by mutableStateOf(false)
    var lastSpeech by mutableStateOf("")
    var rerouting by mutableStateOf(false)
    // 검색·목적지
    var searching by mutableStateOf(false)
    var searchBusy by mutableStateOf(false)
    var results by mutableStateOf<List<kr.elvia.navi.data.SearchResult>>(emptyList())
    var recents by mutableStateOf<List<kr.elvia.navi.data.SearchResult>>(emptyList())
    var searchMsg by mutableStateOf("")
    var currentAddr by mutableStateOf("")
    var hasKeys by mutableStateOf(false)
    var showKeys by mutableStateOf(false)
    // 첫 실행 지도 데이터 받기
    var needData by mutableStateOf("")
    var dlBusy by mutableStateOf(false)
    var dlText by mutableStateOf("")
    var dlProgress by mutableStateOf(0f)
    var deviceInfo by mutableStateOf("")
    var ttsWarn by mutableStateOf("")
}
