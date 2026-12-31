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
 * 온라인 음성이 제때 나오지 않으면 남은 말을 기기 음성으로 바로 다시 읽는다(회전 안내가 늦지 않게). 모든 상태는 메인 스레드에서만 바꾼다.
 */
class GuideVoice(c: Context, private val tts: TextToSpeech, private val prefs: Settings, private val fx: SoundFx, private val onDead: (String) -> Unit, private val onEnd: (String) -> Unit) : UtteranceProgressListener() {
    private class Item(val text: String, val rate: Float, val pitch: Float, val key: String?, val online: Boolean, val urgent: Boolean, val at: Long) { var started = false }
    private val app = c.applicationContext; private val ui = Handler(Looper.getMainLooper())
    private val items = LinkedHashMap<String, Item>(); private var n = 0; private var lastDone = 0L
    private val gate = OnlineVoiceGate()
    private var local: Voice? = null; private var online: Voice? = null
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
        online = NaviVoice.online(local?.name ?: "", net.map { it.name })?.let { w -> net.firstOrNull { it.name == w } }
        Log.i("ELVIA", "TTS voices ko=${here.size} online=${net.size}")
    } }

    private fun network() = runCatching { val cm = app.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true }.getOrDefault(false)

    fun say(text: String, key: String, urgent: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (text.isBlank()) { onEnd(key); return }
        items.values.removeAll { now - it.at > 60_000 }
        val net = prefs.onlineVoice && online != null && gate.allow(urgent, now) && network()
        val parts = if (net) listOf(text) else NaviVoice.parts(text)   // 온라인은 한 번에: 문장마다 서버를 부르면 말 사이가 끊김
        if (urgent) items.clear()
        parts.forEachIndexed { i, p -> val (r, h) = NaviVoice.feel(NaviVoice.tone(p, i), prefs.voiceFeel, urgent || "줄여 주세요" in p); put(Item(p, r, h, key.takeIf { i == parts.lastIndex }, net, urgent, now), urgent && i == 0) }
        if (net) watch(gate.waitMs(urgent))
    }
    private fun put(it: Item, flush: Boolean) {
        val id = "guide-${++n}"; items[id] = it; fx.speechStart(); quiet = 0; ui.removeCallbacks(guard); ui.postDelayed(guard, 1000)
        val ok = runCatching {
            (if (it.online) online else local)?.let { v -> tts.voice = v }
            tts.setSpeechRate((prefs.speechRate * it.rate).coerceIn(0.5f, 2f)); tts.setPitch(it.pitch)
            tts.speak(it.text, if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, prefs.guideVolume) }, id) == TextToSpeech.SUCCESS }.getOrDefault(false)
        if (!ok) { items.remove(id); if (items.isEmpty()) fx.speechEnd(); onDead(it.text) }   // 0.2.33 엔진 연결이 끊김
    }
    private val check = Runnable {
        val now = SystemClock.uptimeMillis(); val head = items.values.firstOrNull { it.online } ?: return@Runnable
        if (items.values.any { it.started }) { watch(300); return@Runnable }
        val left = gate.waitMs(head.urgent) - (now - maxOf(head.at, lastDone))
        if (left > 0) watch(left) else fallback("늦음")
    }
    /** 엔진이 끝났다는 신호를 안 주는 기기에서도 음악을 돌려줌: 3초 이어서 조용하면 끝난 것으로 봄 */
    private var quiet = 0
    private val guard: Runnable = object : Runnable { override fun run() {
        if (items.isEmpty()) return
        quiet = if (runCatching { tts.isSpeaking }.getOrDefault(false)) 0 else quiet + 1
        if (quiet >= 3) { Log.w("ELVIA", "TTS silent without done"); val keys = items.values.mapNotNull { it.key }; items.clear(); fx.speechEnd(); keys.forEach(onEnd) } else ui.postDelayed(this, 1000)
    } }
    private fun watch(ms: Long) { ui.removeCallbacks(check); ui.postDelayed(check, ms.coerceAtLeast(50)) }
    private fun fallback(why: String) {
        Log.w("ELVIA", "online voice → device ($why)"); val now = SystemClock.uptimeMillis(); gate.failed(now)
        val rest = items.values.toList(); items.clear(); ui.removeCallbacks(check); runCatching { tts.stop() }
        rest.forEach { put(Item(it.text, it.rate, it.pitch, it.key, false, it.urgent, now), false) }
    }

    override fun onStart(id: String?) { ui.post { val it = items[id] ?: return@post; it.started = true; fx.speechStart()
        if (it.online) gate.started(SystemClock.uptimeMillis() - maxOf(it.at, lastDone)) } }
    override fun onDone(id: String?) { ui.post { val it = items.remove(id) ?: return@post; lastDone = SystemClock.uptimeMillis(); if (items.isEmpty()) fx.speechEnd(); it.key?.let(onEnd) } }
    @Deprecated("") override fun onError(id: String?) { failed(id) }
    override fun onError(id: String?, code: Int) { failed(id) }
    private fun failed(id: String?) { ui.post { val it = items[id] ?: return@post; if (it.online) fallback("오류") else { items.remove(id); if (items.isEmpty()) fx.speechEnd() } } }
    override fun onStop(id: String?, interrupted: Boolean) { ui.post { if (items.remove(id) != null && items.isEmpty()) fx.speechEnd() } }
    fun close() { ui.removeCallbacksAndMessages(null); items.clear() }
}
