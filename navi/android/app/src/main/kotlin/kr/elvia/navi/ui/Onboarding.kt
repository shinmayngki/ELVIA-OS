package kr.elvia.navi.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 처음 실행 안내 (4단계): 환영 → 권한 설명 → 네이버 키(건너뛰기 가능) → 지도 데이터.
 * 끝나면 MainActivity 가 기록해 두고 다시 보여 주지 않는다. 이미 지도 데이터가 있는 기기(기존 설치)는 건너뛴다.
 */
@Composable
fun Onboarding(st: NaviState, t: Palette, a: NaviActions) {
    val step = st.onboardStep
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF0B8E72), Color(0xFF06403B), Color(0xFF061B22)))).clickable(enabled = false) {},
        contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(0.92f).clip(RoundedCornerShape(28.dp)).background(t.s).border(1.dp, t.ln, RoundedCornerShape(28.dp))
            .verticalScroll(rememberScrollState()).padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(4) { i -> Box(Modifier.height(6.dp).width(if (i == step) 34.dp else 14.dp).clip(RoundedCornerShape(3.dp)).background(if (i <= step) t.a else t.ln)) }
            }
            when (step) {
                0 -> {
                    Title("ELVIA 내비게이션", t)
                    Body("차에서 쓰기 좋게 만든 내비게이션이에요. 몇 가지만 준비하면 바로 출발할 수 있어요.", t)
                    Point(Ic.nav, "인터넷 없이도 길안내", "지도와 도로망을 이 기기에 저장해서 터널·산길에서도 안내해요.", t)
                    Point(Ic.camera, "단속카메라 알림", "과속·신호 단속카메라를 미리 알려 줘요.", t)
                    Point(Ic.route, "실시간 교통 (선택)", "네이버 지도 키를 넣으면 막히는 길을 피해 안내해요.", t)
                    Buttons(t, primary = "시작하기" to { a.onboard("next") })
                }
                1 -> {
                    Title("권한이 필요해요", t)
                    Point(Ic.gps, "위치 (꼭 필요)", "지금 위치를 알아야 길을 안내할 수 있어요. 위치는 이 기기에서만 쓰고, 실시간 교통을 켰을 때만 출발·도착 좌표를 네이버로 보내요.", t,
                        done = st.locationOk)
                    Point(Ic.bt, "알림", "다른 앱을 쓰는 동안에도 안내가 계속된다는 표시를 보여 줘요.", t)
                    Body("다음 화면에서 안드로이드가 허용할지 물어봐요. ‘앱 사용 중에만 허용’을 눌러 주세요.", t)
                    Buttons(t, primary = (if (st.locationOk) "다음" else "권한 허용") to { a.onboard(if (st.locationOk) "next" else "permissions") },
                        secondary = "나중에" to { a.onboard("next") })
                }
                2 -> {
                    Title("네이버 지도 키 (선택)", t)
                    Body("네이버 클라우드 콘솔 → Maps → Application의 Client ID와 Client Secret을 넣으면 주소 검색, 현재 위치 주소, 실시간 교통 길찾기를 쓸 수 있어요.", t)
                    Body("키가 없어도 기기 안 지도와 도로망으로 길안내는 돼요. 나중에 홈 화면의 ‘키 설정’에서 넣어도 돼요.", t)
                    if (st.hasKeys) Point(Ic.pin, "키 저장됨", "이 기기 안에만 암호화해서 저장했어요.", t, done = true)
                    Buttons(t, primary = (if (st.hasKeys) "다음" else "키 넣기") to { a.onboard(if (st.hasKeys) "next" else "keys") },
                        secondary = (if (st.hasKeys) "키 바꾸기" else "건너뛰기") to { a.onboard(if (st.hasKeys) "keys" else "next") })
                }
                else -> {
                    if (st.needData.isNotBlank()) {
                        Title("지도 데이터를 받아요", t)
                        Body("인터넷 없이 안내하려면 지도·가게·단속카메라·도로망(약 650MB)을 이 기기에 저장해야 해요. 와이파이에서 받는 걸 추천해요. 끊겨도 받은 부분부터 이어받아요.", t)
                        Body("필요한 것: ${st.needData}", t)
                        Buttons(t, primary = "지도 데이터 받으러 가기" to { a.onboard("finish") })
                    } else {
                        Title("준비가 끝났어요", t)
                        Body("검색창에 주소나 장소 이름을 넣거나 마이크를 눌러 목적지를 말해 보세요.", t)
                        Buttons(t, primary = "출발하기" to { a.onboard("finish") })
                    }
                }
            }
        }
    }
}

@Composable private fun Title(s: String, t: Palette) = Text(s, color = t.tx, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
@Composable private fun Body(s: String, t: Palette) = Text(s, color = t.sb, fontSize = 16.sp, lineHeight = 23.sp)

@Composable
private fun Point(icon: ImageVector, title: String, text: String, t: Palette, done: Boolean = false) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(t.asoft), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(22.dp), tint = t.at) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(if (done) "$title · 완료" else title, color = t.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(text, color = t.sb, fontSize = 14.sp, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun Buttons(t: Palette, primary: Pair<String, () -> Unit>, secondary: Pair<String, () -> Unit>? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
        secondary?.let { (label, on) ->
            Text(label, color = t.tx, fontSize = 17.sp, modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(t.ch).clickable(onClick = on).padding(horizontal = 22.dp, vertical = 14.dp))
        }
        Text(primary.first, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(t.a).clickable(onClick = primary.second).padding(horizontal = 26.dp, vertical = 14.dp))
    }
}
