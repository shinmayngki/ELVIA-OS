package elvia.navi.ai

/** 0.2.35 규칙이 모르는 말을 어떻게 할지(실행·되묻기·장소 찾기·비서에게) 정하고, 되물은 뒤의 대답을 배운다. 화면과 떼어 두어 그대로 시험할 수 있다. */
class VoiceFlow(
    private val understand: (String) -> Understood?,
    private val taught: (said: String, label: String) -> Boolean?,          // true 맞다고 한 적 있음, false 아니라고 한 적 있음
    private val learn: (said: String, label: String, yes: Boolean) -> Unit,
) {
    sealed class Step {
        /** 내비가 아는 문장으로 실행. 지금 할 수 없는 말이면 [orFind]를 찾는다 */
        data class Run(val command: String, val orFind: String = "") : Step()
        data class Find(val query: String) : Step()
        data class Ask(val question: String) : Step()
        data object ToAssistant : Step()
        data object Refused : Step()
        /** 그대로 두라는 말 */
        data object Keep : Step()
        /** 되물음에 다른 말로 대답: 새로 한 말로 처음부터 */
        data class Again(val heard: String) : Step()
    }
    private var waiting: Pair<String, Understood.Ask>? = null
    val asking get() = waiting != null
    val question get() = waiting?.second?.let { q(it) }.orEmpty()
    fun forget() { waiting = null }

    /** @param place 예전 방식으로 뽑은 장소 이름 @param others 음성 인식의 다른 후보 */
    fun heard(said: String, place: String, others: List<String> = emptyList()): Step {
        waiting = null
        var first = understand(said)
        // 첫 후보가 애매하거나 말이 안 될 때만: 다른 후보가 확실한 명령이면 그것인지 묻는다
        if (first is Understood.Ask && taught(said, first.label) != true) others.asSequence().filter { it.isNotBlank() && it != said }.take(4)
            .firstNotNullOfOrNull { understand(it) as? Understood.Say }?.let { if (taught(said, it.label) != false) first = Understood.Ask(it.command, it.label) }
        return when (val u = first) {
            null -> Step.Find(place)
            is Understood.Find -> Step.Find(u.query)
            is Understood.Assistant -> Step.ToAssistant
            is Understood.Keep -> Step.Keep
            is Understood.Say -> if (taught(said, u.label) == false) Step.Find(place) else Step.Run(u.command, u.place)
            is Understood.Ask -> when {
                u.label == Understood.CHAT && place.isEmpty() -> Step.Find("")
                u.label == Understood.CHAT && taught(said, u.label) == true -> Step.Find(place)
                taught(said, u.label) == false && u.label != Understood.CHAT -> Step.Find(place)
                taught(said, u.label) == true && u.label != "nav_end" -> Step.Run(u.command)
                else -> { val a = if (u.label == Understood.CHAT) u.copy(command = place) else u; waiting = said to a; Step.Ask(q(a)) }
            }
        }
    }
    fun answered(heard: String): Step {
        val (said, a) = waiting ?: return Step.Again(heard)
        waiting = null
        val yes = Understood.answer(heard) ?: return Step.Again(heard)
        learn(said, a.label, yes)
        return if (!yes) Step.Refused else if (a.label == Understood.CHAT) Step.Find(a.command) else Step.Run(a.command)
    }
    private fun q(a: Understood.Ask) = if (a.label == Understood.CHAT) "‘${a.command.take(20)}’, 장소를 찾을까요?" else "‘${a.command}’, 이 말씀이세요?"
}
