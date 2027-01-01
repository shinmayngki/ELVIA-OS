package elvia.navi.ai

/** 0.2.40 네이버 키가 저장됐는지, 실제로 작동하는지를 한눈에. 네이버의 실제 응답으로만 판단한다. */
object KeyCheck {
    enum class Result { OK, REFUSED, LIMIT, OFFLINE, ERROR }
    /** 요청이 남긴 오류(없으면 null) → 결과 */
    fun of(error: String?): Result = when {
        error == null -> Result.OK
        Regex("HTTP (401|403)").containsMatchIn(error) -> Result.REFUSED
        "HTTP 429" in error -> Result.LIMIT
        error.contains("HTTP") || error.startsWith("code") || error == "경로 없음" -> Result.ERROR
        else -> Result.OFFLINE
    }
    /** 항목 한 줄 */
    fun line(name: String, r: Result) = "$name: " + when (r) {
        Result.OK -> "작동해요"; Result.REFUSED -> "네이버가 거절했어요. 키가 맞는지, 네이버 콘솔에서 이 기능을 켰는지 확인해 주세요"
        Result.LIMIT -> "사용 한도를 넘었어요"; Result.OFFLINE -> "인터넷이 안 돼 확인하지 못했어요"; Result.ERROR -> "네이버 응답에 문제가 있어요"
    }
    /** 맨 위 한 줄과 좋음(1)·모름(0)·나쁨(-1). results가 비었으면 확인 중 */
    fun head(saved: Boolean, busy: Boolean, results: List<Result>): Pair<String, Int> = when {
        !saved -> "아직 키를 넣지 않았어요" to 0
        busy -> "설정 완료 · 작동하는지 확인하는 중…" to 0
        results.isEmpty() -> "설정 완료" to 0
        results.all { it == Result.OK } -> "설정 완료 · 잘 작동해요" to 1
        results.any { it == Result.OK } -> "설정 완료 · 일부만 작동해요" to -1
        results.all { it == Result.OFFLINE } -> "설정 완료 · 인터넷이 안 돼 확인하지 못했어요" to 0
        else -> "저장은 됐지만 작동하지 않아요" to -1
    }
}
