package elvia.navi.ai

/**
 * 0.2.25 '코코'를 내비가 직접 들어도 되는가.
 * 안드로이드 음성인식은 몇 초마다 끝나서 계속 다시 켜야 하고, 그때마다 마이크를 껐다 켜는 소리가 나는 기기가 있다.
 * 그래서 평소에는 마이크를 한 번 열어 두는 비서만 듣고, 내비가 직접 듣는 것은 사용자가 따로 켰고 비서가 꺼져 있을 때만 한다.
 */
object CocoPolicy {
    fun selfListen(wakeOn: Boolean, selfOn: Boolean, assistantListening: Boolean): Boolean = wakeOn && selfOn && !assistantListening

    fun status(wakeOn: Boolean, selfOn: Boolean, assistantListening: Boolean, assistantCoco: Boolean, assistantOld: Boolean = false): String = when {
        !wakeOn -> "꺼짐"
        // 0.2.42 비서 UI436(480)부터 말소리가 작은 마이크에서도 '코코'를 알아들음
        assistantCoco && assistantOld -> "비서가 듣는 중 · 비서를 UI436 이상으로 업데이트하면 더 잘 알아들어요"
        assistantCoco -> "비서가 듣는 중"
        assistantListening -> "비서가 준비 중이에요. 잠시 뒤 다시 불러 주세요"
        selfOn -> "내비가 직접 듣는 중"
        else -> "비서가 꺼져 있어 듣지 않아요. 마이크 버튼은 쓸 수 있어요"
    }
}
