package kr.elvia.navi

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.*
import android.speech.tts.*
import android.util.Log
import elvia.navi.ai.NaviVoice
import elvia.navi.ai.OnlineVoiceGate

/**
 * 0.2.28 안내 음성. 문장마다 억양을 조금씩 달리해 읽고, 사용자가 켜면 음성 엔진의 온라인 고품질 목소리를 쓴다.
 * 0.2.40 ELVIA 비서의 음성 AI가 있으면 그 목소리를 먼저 쓴다.
 * 온라인 음성이 제때 나오지 않으면 남은 말을 기기 음성으로 바로 다시 읽는다(회전 안내가 늦지 않게). 모든 상태는 메인 스레드에서만 바꾼다.
 */
class GuideVoice(c: Context, private val tts: TextToSpeech, private val prefs: Settings, private val fx: SoundFx, private val onDead: (String) -> Unit, private val onEnd: (String) -> Unit) : UtteranceProgressListener() {
    private class Item(val text: String, val rate: Float, val pitch: Float, val key: String?, val from: Int, val urgent: Boolean, val at: Long) { var started = false; val online get() = from != LOCAL }
    private val app = c.applicationContext; private val ui = Handler(Looper.getMainLooper())
    private val items = LinkedHashMap<String, Item>(); private var n = 0; private var lastDone = 0L
    private val netGate = OnlineVoiceGate(); private val ownGate = OnlineVoiceGate(1300.0, 1700, 3200, true)
    private var local: Voice? = null; private var spare: Voice? = null; private var online: Voice? = null
    /** 고를 수 있는 기기 목소리 */
    var choices: List<Pair<String, String>> = emptyList(); private set
    val hasOnline get() = online != null

    fun load() { runCatching {
        val ko = tts.voices.orEmpty().filter { it.locale.language == "ko" && !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
        val here = ko.filter { !it.isNetworkConnectionRequired }; val net = ko.filter { it.isNetworkConnectionRequired }
        // 예전에 목록에서 '(인터넷)' 목소리를 골랐으면 같은 사람 목소리 + 온라인 켬으로 옮김
        if (net.any { it.name == prefs.voiceName }) { val old = prefs.voiceName; prefs.onlineVoice = true
            prefs.voiceName = here.firstOrNull { it.name == old.removeSuffix("-network") + "-local" }?.name ?: here.firstOrNull { NaviVoice.gender(it.name) == NaviVoice.gender(old) }?.name ?: "" }
        choices = listOf("" to "기기 기본") + NaviVoice.labels(here.map { it.name })
        local = here.firstOrNull { it.name == prefs.voiceName } ?: tts.defaultVoice?.takeIf { it.locale.language == "ko" }
        spare = NaviVoice.spare(prefs.voiceFeel, here.map { it.name }, local?.name ?: "").let { w -> here.firstOrNull { it.name == w } } ?: local
        online = NaviVoice.online(local?.name ?: "", net.map { it.name })?.let { w -> net.firstOrNull { it.name == w } }
        Log.i("ELVIA", "TTS voices ko=${here.size} online=${net.size}")
    } }

    private fun network() = runCatching { val cm = app.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true }.getOrDefault(false)

    fun say(text: String, key: String, urgent: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (text.isBlank()) { onEnd(key); return }
        items.values.removeAll { now - it.at > 60_000 }
        val from = if (elviaReady && prefs.elviaVoice && ownGate.allow(urgent, now)) ELVIA else if (!(elviaReady && prefs.elviaVoice) && prefs.onlineVoice && online != null && netGate.allow(urgent, now) && network()) ONLINE else LOCAL
        if (urgent) { items.clear(); if (from == ELVIA) runCatching { tts.stop() } else runCatching { elvia?.stop() } }
        // 0.2.40 문장마다 따로 부르면 말 사이가 뚝뚝 끊겨서 한 번에 말함
        val say = NaviVoice.flow(text); val quick = urgent || "줄여 주세요" in text; val (r, h) = NaviVoice.feel(NaviVoice.tone(text, 0), prefs.voiceFeel, quick)
        put(Item(say, if (from == ELVIA) NaviVoice.elviaRate(prefs.voiceFeel, quick) else r, NaviVoice.clean(h), key, from, urgent, now), urgent)
        if (from != LOCAL) watch(gate(from).waitMs(urgent))
    }
    private fun put(it: Item, flush: Boolean) {
        val id = "guide-${++n}"; items[id] = it; fx.speechStart(); quiet = 0; ui.removeCallbacks(guard); ui.postDelayed(guard, 1000)
        val ok = runCatching {
            val e = if (it.from == ELVIA) elvia!! else tts
            if (it.from == ELVIA) own(e, it.rate) else { (if (it.from == ONLINE) online else if (elviaReady && prefs.elviaVoice) spare else local)?.let { v -> tts.voice = v }; tts.setSpeechRate((prefs.speechRate * it.rate).coerceIn(0.5f, 2f)); tts.setPitch(it.pitch) }
            e.speak(it.text, if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, prefs.guideVolume) }, id) == TextToSpeech.SUCCESS }.getOrDefault(false)
        if (!ok && it.from == ELVIA) { elviaLost(); fallback("연결 끊김"); return }
        if (!ok) { items.remove(id); if (items.isEmpty()) fx.speechEnd(); onDead(it.text) }   // 0.2.33 엔진 연결이 끊김
    }
    private val check = Runnable {
        val now = SystemClock.uptimeMillis(); val head = items.values.firstOrNull { it.online } ?: return@Runnable
        if (items.values.any { it.started }) { watch(300); return@Runnable }
        val left = gate(head.from).waitMs(head.urgent) - (now - maxOf(head.at, lastDone))
        if (left > 0) watch(left) else fallback("늦음")
    }
    /** 엔진이 끝났다는 신호를 안 주는 기기에서도 음악을 돌려줌: 3초 이어서 조용하면 끝난 것으로 봄 */
    private var quiet = 0
    private val guard: Runnable = object : Runnable { override fun run() {
        if (items.isEmpty()) return
        quiet = if (runCatching { speaking }.getOrDefault(false)) 0 else quiet + 1
        if (quiet >= 3) { Log.w("ELVIA", "TTS silent without done"); val keys = items.values.mapNotNull { it.key }; items.clear(); fx.speechEnd(); keys.forEach(onEnd) } else ui.postDelayed(this, 1000)
    } }
    private fun watch(ms: Long) { ui.removeCallbacks(check); ui.postDelayed(check, ms.coerceAtLeast(50)) }
    private fun fallback(why: String) {
        Log.w("ELVIA", "online voice → device ($why)"); val now = SystemClock.uptimeMillis(); items.values.firstOrNull { it.online }?.let { gate(it.from).failed(now) }
        val rest = items.values.toList(); items.clear(); ui.removeCallbacks(check); stop()
        rest.forEach { put(Item(it.text, it.rate, it.pitch, it.key, LOCAL, it.urgent, now), false) }
    }

    override fun onStart(id: String?) { ui.post { val it = items[id] ?: return@post; it.started = true; fx.speechStart()
        if (it.online) gate(it.from).started(SystemClock.uptimeMillis() - maxOf(it.at, lastDone)) } }
    override fun onDone(id: String?) { ui.post { val it = items.remove(id) ?: return@post; lastDone = SystemClock.uptimeMillis(); if (items.isEmpty()) fx.speechEnd(); it.key?.let(onEnd) } }
    @Deprecated("") override fun onError(id: String?) { failed(id) }
    override fun onError(id: String?, code: Int) { failed(id) }
    private fun failed(id: String?) { ui.post { val it = items[id] ?: return@post; if (it.online) fallback("오류") else { items.remove(id); if (items.isEmpty()) fx.speechEnd() } } }
    override fun onStop(id: String?, interrupted: Boolean) { ui.post { if (items.remove(id) != null && items.isEmpty()) fx.speechEnd() } }
    fun close() { ui.removeCallbacksAndMessages(null); items.clear(); val e = elvia; elvia = null; elviaReady = false; runCatching { e?.shutdown() } }
    /** 두 음성을 모두 멈춤 */
    fun stop() { runCatching { tts.stop() }; runCatching { elvia?.stop() } }
    val speaking get() = tts.isSpeaking || elvia?.isSpeaking == true

    // ── 0.2.40 ELVIA 비서에 든 음성 AI를 함께 씀(비서와 같은 목소리, 인터넷 없음). 없거나 준비 전이거나 늦으면 기기 음성 ──
    private var elvia: TextToSpeech? = null; private var elviaVoices = emptyMap<String, Voice>(); private var elviaAt = 0L; private var primed = ""
    var elviaReady = false; private set
    /** 설정 화면에 보일 상태: none 비서 없음 / wait 준비 중 / slow / failed / ready */
    var elviaState = "none"; private set
    var onElvia: () -> Unit = {}
    private fun gate(from: Int) = if (from == ELVIA) ownGate else netGate
    private fun own(e: TextToSpeech, rate: Float) { elviaVoices[NaviVoice.elvia(prefs.voiceFeel)]?.let { e.voice = it }; e.setSpeechRate((prefs.speechRate * rate).coerceIn(0.7f, 1.4f)); e.setPitch(1f) }
    fun connect() {
        ui.removeCallbacks(poll); if (!prefs.elviaVoice) { elvia?.let { runCatching { it.shutdown() } }; elvia = null; state("none"); return }
        if (elvia != null) { ui.post(poll); return }
        // 같은 서명으로 만든 비서에만 글을 넘김
        val ok = runCatching { app.packageManager.checkSignatures(app.packageName, ASSISTANT) == android.content.pm.PackageManager.SIGNATURE_MATCH && app.packageManager.queryIntentServices(android.content.Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE).setPackage(ASSISTANT), 0).isNotEmpty() }.getOrDefault(false)
        if (!ok) { state("none"); return }
        elviaAt = SystemClock.uptimeMillis(); state("wait"); var mine: TextToSpeech? = null
        mine = TextToSpeech(app, { r -> ui.post { if (elvia !== mine || mine == null) return@post
            if (r != TextToSpeech.SUCCESS) { elviaLost(); return@post }
            mine?.setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
            mine?.setOnUtteranceProgressListener(this); poll.run() } }, ASSISTANT)
        elvia = mine
    }
    private val poll: Runnable = object : Runnable { override fun run() {
        val e = elvia ?: return
        val v = runCatching { e.voices }.getOrNull().orEmpty().filter { it.name.startsWith("elvia-") }; val f = v.firstOrNull()?.features.orEmpty()
        elviaVoices = v.associateBy { it.name }
        state(when { v.isEmpty() -> "wait"; "elvia-slow" in f -> "slow"; "elvia-failed" in f -> "failed"; TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in f -> "wait"; else -> "ready" })
        val age = SystemClock.uptimeMillis() - elviaAt
        if (elviaState == "wait" && age < 900_000) ui.postDelayed(this, if (age < 30_000) 1000 else 5000)
    } }
    private fun state(s: String) { elviaReady = s == "ready"; if (s != elviaState) { elviaState = s; Log.i("ELVIA", "elvia voice $s"); onElvia() } }
    private fun elviaLost() { val e = elvia; elvia = null; runCatching { e?.shutdown() }; state("wait"); ui.postDelayed({ if (elvia == null) connect() }, 15_000) }
    /** 곧 할 말을 미리 만들어 둠: 회전 안내가 제때 나오게. 말하는 중에는 하지 않음 */
    fun prime(text: String) {
        val e = elvia ?: return; val id = "$text|${prefs.voiceFeel}|${prefs.speechRate}"; if (!elviaReady || !prefs.elviaVoice || id == primed || items.isNotEmpty()) return
        primed = id; runCatching { own(e, NaviVoice.elviaRate(prefs.voiceFeel, true)); e.synthesizeToFile(NaviVoice.flow(text), Bundle(), java.io.File(app.cacheDir, "elvia-next.wav"), "prime") }
    }
    private companion object { const val LOCAL = 0; const val ONLINE = 1; const val ELVIA = 2; const val ASSISTANT = "com.k3.assistant" }
}
