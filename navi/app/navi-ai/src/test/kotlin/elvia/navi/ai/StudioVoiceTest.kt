package elvia.navi.ai
import kotlin.test.*

class StudioVoiceTest {
    private fun eq(raw: String, clips: String, named: Boolean = false) { val p = assertNotNull(StudioVoice.plan(raw), raw); assertEquals(clips, p.clips.joinToString(" "), raw); assertEquals(named, p.named, raw) }
    @Test fun turns() {
        eq("300미터 앞에서 대학로로 우회전입니다. 이어서 좌회전입니다.", "h300 a_right t_left", true)
        eq("잠시 후 유턴입니다.", "h0 a_uturn"); eq("잠시 후 급좌회전입니다.", "h0 a_sleft"); eq("1.5킬로미터 앞에서 좌회전입니다.", "h1500 a_left"); eq("1.0킬로미터 앞에서 목적지입니다.", "h1000 a_dest")
        eq("500미터 앞에서 세종 방향 오른쪽 길로 가세요.", "h500 a_keepr", true); eq("2킬로미터 앞에서 왼쪽 길로 가세요.", "h2000 a_keepl"); eq("잠시 후 중앙로로 왼쪽 방향입니다.", "h0 a_sll", true)
        eq("잠시 후 회전교차로에서 두 번째 출구입니다. 이어서 왼쪽 길입니다.", "h0 a_ex2 t_keepl"); eq("300미터 앞에서 한밭대로로 회전교차로에서 3시 방향입니다.", "h300 a_ck3", true); eq("잠시 후 경유지입니다.", "h0 a_via")
        assertNull(StudioVoice.plan("잠시 후 회전교차로에서 7번째 출구입니다."))
        // 길 이름에 방향 낱말이 들어 있어도 실제 방향만
        eq("300미터 앞에서 우회전길로 좌회전입니다.", "h300 a_left", true); eq("잠시 후 직진로로 우회전입니다.", "h0 a_right", true)
    }
    @Test fun cameras() {
        eq("500미터 앞 과속 단속 카메라입니다. 제한속도 60킬로미터. 속도를 줄이세요", "h500 c_spd l60 slow"); eq("300미터 앞 어린이보호구역 신호 단속 카메라입니다. 제한속도 30킬로미터", "h300 cs_sig l30")
        eq("1000미터 앞 구간단속 시작 지점입니다. 제한속도 100킬로미터", "h1000 c_secs l100"); eq("300미터 앞 주정차 단속 구간입니다", "h300 c_park"); eq("600미터 앞 버스전용차로·갓길 등 통행위반 단속 구간입니다", "h600 c_lane"); eq("100미터 앞 단속 카메라입니다. 속도를 줄이세요", "h100 c_cam slow")
        eq("제한속도 50킬로미터. 속도를 줄이세요.", "l50 slow"); eq("어린이 보호구역입니다. 속도를 줄여 주세요.", "z_child slow")
        eq("구간단속을 시작합니다. 제한속도 100킬로미터, 약 8킬로미터 구간입니다.", "sec_in l100 k8"); eq("구간단속을 시작합니다. 제한속도 80킬로미터", "sec_in l80"); eq("구간 평균 속도가 약 104킬로미터예요. 속도를 줄여 주세요.", "sec_over slow"); eq("구간단속이 끝났어요. 평균 속도는 약 97킬로미터예요.", "sec_out v95")
        assertNull(StudioVoice.plan("500미터 앞 과속 단속 카메라입니다. 제한속도 45킬로미터"))   // 없는 숫자를 다른 숫자로 말하지 않음
    }
    @Test fun others() {
        eq("대전역까지 안내를 시작합니다.", "start", true); eq("대전역까지 실시간 교통 정보로 안내를 시작합니다.", "start_live", true); eq("안내를 시작합니다.", "start"); eq("목적지에 도착했습니다. 안내를 종료합니다.", "arrive end thanks")
        eq("3킬로미터 앞에 신탄진휴게소가 있어요.", "h3000 r_rest", true); eq("800미터 앞에 옥천 졸음쉼터가 있어요.", "h800 r_shelter", true); eq("교통 상황이 바뀌어 7분 빠른 길로 바꿨어요.", "m7"); eq("교통 상황이 바뀌어 45분 빠른 길로 바꿨어요.", "faster")
        eq("성심당을 경유합니다.", "via_on", true); eq("집까지 25분 걸려요. 잠시 뒤 안내를 시작할게요.", "pre pre2", true); eq("추천 경로로 안내합니다.", "route_chg")
        for (t in listOf("몇 번째 장소로 안내할까요?", "이 도로의 제한속도는 60킬로미터예요.", "집을 즐겨찾기에 넣었어요.", "")) assertNull(StudioVoice.plan(t), t)
    }
    @Test fun tolls() {
        assertEquals(listOf("h1000", "w_toll", "tg_hp"), StudioVoice.plan("1킬로미터 앞 요금소가 있습니다. 하이패스 차로를 이용하세요.")?.clips)
        assertEquals(listOf("h450", "w_toll", "tg_no"), StudioVoice.plan("450미터 앞 요금소가 있습니다. 일반 차로를 이용하세요.")?.clips); assertEquals(listOf("h1000", "w_toll"), StudioVoice.plan("1킬로미터 앞 요금소가 있습니다.")?.clips)
        assertEquals(listOf("h1000", "w_hpg"), StudioVoice.plan("1킬로미터 앞 하이패스 전용 요금소가 있습니다.")?.clips)
    }
    @Test fun lanesAndWarnings() {
        eq("2차로로 주행하세요.", "ln2"); eq("3, 4차로로 주행하세요.", "ln34"); eq("왼쪽 차로로 주행하세요.", "lnL"); eq("가운데 차로로 주행하세요.", "lnC"); assertNull(StudioVoice.plan("1, 3차로로 주행하세요."))
        eq("150미터 앞 과속방지턱이 있습니다.", "h150 w_bump"); eq("100미터 앞 왼쪽 급커브에 주의하세요.", "h100 w_curvel"); eq("200미터 앞 철길 건널목이 있습니다.", "h200 w_rail"); eq("300미터 앞 사고 다발 구간입니다.", "h300 w_acc")
    }
    /** 내비가 말할 수 있는 모든 거리 × 방향이 빠짐없이, 거리와 방향이 바뀌지 않고 나오는지 */
    @Test fun everyTurn() {
        val acts = listOf("유턴" to "uturn", "급좌회전" to "sleft", "좌회전" to "left", "왼쪽 방향" to "sll", "직진" to "go", "오른쪽 방향" to "slr", "우회전" to "right", "급우회전" to "sright", "목적지" to "dest", "경유지" to "via", "회전교차로" to "ra")
        for (m in listOf(0) + (50..1950 step 50) + 2000) { val head = when { m == 0 -> "잠시 후 "; m >= 1000 -> if (m % 1000 == 0) "${m / 1000}킬로미터 앞에서 " else "${m / 1000}.${m % 1000 / 100}킬로미터 앞에서 "; else -> "${m}미터 앞에서 " }
            for ((a, id) in acts) eq("$head${a}입니다.", "h${if (m >= 1000) m / 100 * 100 else m} a_$id") }
    }

    @Test fun levels() {   // 0.2.46 지하차도·고가도로
        assertEquals(listOf("h300", "u_in"), StudioVoice.plan("300미터 앞에서 지하차도로 진입입니다.")?.clips); assertEquals(listOf("h0", "o_side"), StudioVoice.plan("잠시 후 고가도로 옆길입니다.")?.clips)
        assertEquals(listOf("h1000", "u_side"), StudioVoice.plan("1킬로미터 앞에서 지하차도 옆길입니다.")?.clips); assertEquals(listOf("h0", "o_in", "t_left"), StudioVoice.plan("잠시 후 고가도로로 진입입니다. 이어서 좌회전입니다.")?.clips)
    }
}

/** 0.2.48 새 문장과 말 */
class Extras48SpeechTest {
    private fun p(s: String) = StudioVoice.plan(s)?.clips
    @kotlin.test.Test fun clips() {
        kotlin.test.assertEquals(listOf("h3000", "w_jam", "k2"), p("3킬로미터 앞 정체 구간이 있습니다. 약 2킬로미터 구간입니다.")); kotlin.test.assertEquals(listOf("h800", "w_slow"), p("800미터 앞 서행 구간이 있습니다."))
        kotlin.test.assertEquals(listOf("h5000", "w_snow"), p("5킬로미터 앞 눈이 오는 구간입니다.")); kotlin.test.assertEquals(listOf("h4000", "w_fog"), p("4킬로미터 앞 안개 주의 구간입니다.")); kotlin.test.assertEquals(listOf("h200", "w_flood"), p("200미터 앞 지하차도 침수에 주의하세요."))
        kotlin.test.assertEquals(listOf("h1000", "w_inc"), p("1킬로미터 앞 사고 처리 중인 곳이 있습니다.")); kotlin.test.assertEquals(listOf("q_fast", "q_pick"), p("더 빠른 길이 있습니다. 화면에서 골라 주세요.")); kotlin.test.assertEquals(listOf("route_chg"), p("주차장 경로로 안내합니다.")); kotlin.test.assertEquals(listOf("route_chg"), p("빠른 경로로 안내합니다."))
        for (s in listOf("목적지에 비가 옵니다.", "목적지에 눈이 옵니다.", "목적지 주변 주차장을 화면에 표시했습니다.", "두 시간 넘게 운전하셨습니다. 잠시 쉬었다 가세요.", "잠시 쉬었다 가세요.", "2킬로미터 앞 도로 공사 구간이 있습니다.", "3킬로미터 앞 강풍 주의 구간입니다.", "1킬로미터 앞 비가 많이 오는 구간입니다.")) kotlin.test.assertNotNull(p(s), s)
        kotlin.test.assertEquals(listOf("h250", "w_bump"), p("250미터 앞 과속방지턱이 있습니다."))
    }
    @kotlin.test.Test fun words() {
        for (s in listOf("CCTV 보여 줘", "앞쪽 도로 CCTV 보여줘", "씨씨티비 틀어 줘")) kotlin.test.assertEquals(DriveAction.Cctv(true), DriveTalk.parse(s), s); kotlin.test.assertEquals(DriveAction.Cctv(false), DriveTalk.parse("CCTV 꺼 줘"))
        for (s in listOf("목적지 날씨 어때?", "가는 길 날씨 알려 줘", "도착지 날씨")) kotlin.test.assertEquals(DriveAction.Sky, DriveTalk.parse(s), s)
        for (s in listOf("날씨 어때", "대전역 가자", "CCTV 판매점 가자")) kotlin.test.assertNull(DriveTalk.parse(s), s)
    }
}
