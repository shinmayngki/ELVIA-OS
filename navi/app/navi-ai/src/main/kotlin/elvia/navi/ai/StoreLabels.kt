package elvia.navi.ai

/**
 * 지도에 가게 이름(상가정보)을 얼마나 보여 줄지. 유명 체인점(rank 4 이하)은 멀리서도, 일반 가게는 가까이에서만.
 * 빨리 달릴 때는 체인점만 남겨 길이 가려지지 않게 한다.
 */
object StoreLabels {
    val LEVELS = listOf("many" to "많이", "normal" to "보통", "few" to "적게")

    /** 체인점이 보이기 시작하는 배율 / 일반 가게가 보이기 시작하는 배율(없으면 null) */
    fun chainZoom(level: String) = when (level) { "many" -> 14.8; "few" -> 16.3; else -> 15.2 }
    fun allZoom(level: String, fast: Boolean, flat: Boolean = false): Double? = when { fast || level == "few" -> null; level == "many" -> if (flat) 15.0 else 15.4; else -> if (flat) 15.6 else 16.2 }   // flat: 2D는 덜 겹쳐 더 일찍

    /** 속도 구분: 60km/h를 넘으면 빠름, 50 아래로 내려와야 풀림(경계에서 깜빡이지 않게) */
    fun fast(kmh: Double, before: Boolean) = if (before) kmh >= 50 else kmh > 60
}
