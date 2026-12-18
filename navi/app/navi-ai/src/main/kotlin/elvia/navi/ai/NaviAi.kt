package elvia.navi.ai

/**
 * ELVIA AI Master(비서)와 내비 AI 사이 약속.
 * 비서가 이 인터페이스를 구현하면 내비 AI가 음성 출력·외부 AI 질의를 비서에게 맡긴다.
 */
interface ElviaAiMaster {
    /** 비서 목소리(TTS)로 말하기 */
    fun speak(speech: Speech)
    /** 내비 AI가 해석 못 한 말을 외부 AI(Gemini·Groq 등 사용자 등록 키)에 물어봐 줄지 — 동의·연결 시에만 */
    fun askExternalAi(text: String): String?
    /** 사용자에게 예/아니오 확인 (제안 수락 여부) */
    fun confirm(question: String, onAnswer: (Boolean) -> Unit)
}

/** 내비 AI 입구: 비서가 받은 발화를 넘기거나, Supervisor 판단을 실행으로 연결한다 */
class NaviAi(private val port: NaviPort, val places: PlaceStore, private val master: ElviaAiMaster?,
             clock: () -> Long = System::currentTimeMillis) {
    val executor = Executor(port, places, clock)
    val supervisor = Supervisor(HabitModel(places))

    /** 결과 문장을 돌려주고, 비서가 있으면 비서 목소리로 말한다 */
    fun handleUtterance(text: String): ExecResult {
        val cmd = IntentParser.parse(text)
        if (cmd is NaviCommand.Unknown) {
            val ext = master?.askExternalAi(text)   // 로컬 명령이 아니면 외부 AI로 (요구사항 25장: 로컬/외부 구분)
            val r = ExecResult(ext != null, ext ?: "잘 이해하지 못했어요. 예를 들어 '집으로 가자', '가까운 주유소 찾아 줘'처럼 말씀해 주세요.")
            master?.speak(Speech(r.speech, SpeechPriority.INFO, "unknown"))
            return r
        }
        val r = executor.execute(cmd)
        if (r.speech.isNotBlank()) master?.speak(Speech(r.speech, SpeechPriority.INFO, "cmd:$text"))
        return r
    }

    /** Supervisor 이벤트 처리: 말하기·재탐색은 바로, 제안은 사용자 확인 후 실행 */
    fun onEvent(e: NaviEvent): List<Decision> {
        val ds = supervisor.on(e)
        ds.forEach { d ->
            when (d) {
                is Decision.Say -> master?.speak(d.speech)
                is Decision.DoReroute -> executor.execute(NaviCommand.Reroute)
                is Decision.Suggest -> master?.confirm(d.text) { yes -> if (yes) executor.execute(d.command) }
            }
        }
        return ds
    }
}
