package elvia.navi.ai

/**
 * 0.2.25 화면 아래를 덮는 막대(독) 피하기.
 * 일부 14인치(1920×1200) 기기는 앱 위에 독을 그대로 띄우고 앱에는 아래 여백이 0이라고 알려 준다.
 * 그러면 마이크·아래 막대·현위치 버튼이 독 밑에 가려지므로 앱이 스스로 그만큼 비운다.
 * 독은 떴다 사라지기도 하고 앱은 그걸 알 수 없으므로, 지도는 그대로 채우고 버튼만 올린다.
 * 창 아래가 화면 끝에 닿을 때(전체화면)만 비우고, 위쪽 분할 창에서는 비우지 않는다.
 */
object DockGap {
    const val AUTO = "auto"
    private const val AUTO_PART = 0.10f

    /** 창 맨 아래에서 비울 높이(px). [insetBottom] = 시스템이 알려 준 아래 여백 */
    fun px(setting: String, screenW: Int, screenH: Int, windowBottom: Int, insetBottom: Int): Int {
        if (screenH <= 0 || windowBottom < screenH - 2) return 0
        val part = if (setting == AUTO) {
            val large = screenW > screenH && screenH >= 1100
            if (large && insetBottom == 0) AUTO_PART else 0f
        } else setting.toFloatOrNull()?.coerceIn(0f, 0.2f) ?: 0f
        return (screenH * part).toInt().coerceAtLeast(insetBottom) - insetBottom
    }
}
