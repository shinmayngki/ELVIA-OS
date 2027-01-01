package elvia.navi.guidance

/**
 * 0.2.46 통행료 차종. 번호는 한국도로공사 차종이자 네이버 길찾기 cartype 값 (1~5종, 6 = 경차).
 * 요금 자체는 네이버가 차종에 맞춰 계산한 값을 쓴다. 기기에서 요금을 지어내지 않는다.
 */
object TollCar {
    /** 번호 → (이름, 설명). 0 은 등록 안 함 */
    val kinds = listOf("0" to "등록 안 함", "1" to "1종 · 승용차, 소형 승합·화물", "6" to "경차 · 1000cc 미만", "2" to "2종 · 중형 승합·화물",
        "3" to "3종 · 대형 승합, 2축 대형 화물", "4" to "4종 · 3축 대형 화물", "5" to "5종 · 4축 이상 특수 화물")
    fun short(type: Int): String? = when (type) { in 1..5 -> "${type}종"; 6 -> "경차"; else -> null }

    /** 3~5종은 하이패스 전용 요금소를 지나지 않게 (네이버 경로도 같은 기준) */
    fun big(type: Int) = type in 3..5

    /** 전기·수소차 통행료 할인율(%): 2026년 30, 2027년 20, 그 뒤는 정해진 것이 없어 0 */
    fun ecoRate(year: Int) = when (year) { 2026 -> 30; 2027 -> 20; else -> 0 }

    /** 경로 카드에 쓸 통행료. [fare] 네이버 요금, [eco] 전기·수소차, [hipass] any/yes/no. 경차는 이미 깎인 요금이라 겹쳐 깎지 않음 */
    fun text(fare: Int, type: Int, eco: Boolean, hipass: String, year: Int): String {
        if (fare <= 0) return "통행료 없음"
        val who = short(type); val rate = rate(type, eco, hipass, year)
        fun won(n: Int) = "%,d원".format(n)
        if (rate == 0) return "통행료 ${won(fare)}" + (who?.let { " ($it)" } ?: "")
        return "통행료 약 ${won(fare * (100 - rate) / 100 / 10 * 10)}" + (who?.let { " ($it)" } ?: "")
    }
    private fun rate(type: Int, eco: Boolean, hipass: String, year: Int) = if (eco && hipass == "yes" && type != 6) ecoRate(year) else 0
    /** 할인을 어림했으면 카드 둘째 줄에 밝힘 */
    fun note(fare: Int, type: Int, eco: Boolean, hipass: String, year: Int): String? = rate(type, eco, hipass, year).takeIf { it > 0 && fare > 0 }?.let { "전기·수소차 $it% 할인 어림" }
}
