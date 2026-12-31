package kr.elvia.navi

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.util.Log

/**
 * ELVIA 효과음 (navi/sound/make_sounds.py·make_sounds_soft.py 로 합성한 전용 소리).
 * 내비 안내용 오디오로 재생하고, 재생하는 동안 음악 소리를 잠깐 줄인다(덕킹).
 */
class SoundFx(ctx: Context) {
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(attrs).build()
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).build()
    private val h = android.os.Handler(android.os.Looper.getMainLooper())
    private val ids = HashMap<String, Int>()
    var warnVolume = 1.0f          // 경고음 볼륨 (메뉴의 '경고음 볼륨')
    var enabled = true             // '효과음 끄기'

    /** 0.2.37 소리 묶음: soft(부드러운 소리) / classic(예전 소리). 고른 것만 메모리에 올림 */
    private val ctx = ctx.applicationContext; private var sampleId = 0
    var kind = ""; set(v) { if (field == v) return; field = v; load() }
    init { pool.setOnLoadCompleteListener { _, id, ok -> if (ok == 0 && id == sampleId) h.post { sampleId = 0; play("cam_approach") } } }
    /** 듣기 시작음. 소리 묶음과 상관없이 따로 고름 */
    var mic = "mic_a"
    /** 소리 묶음을 바꾸고 다 읽히면 한 번 들려줌 */
    fun sample(v: String) { if (kind == v) play("cam_approach") else { kind = v; sampleId = ids["cam_approach"] ?: 0 } }
    private fun load() {
        ids.values.forEach { pool.unload(it) }; ids.clear()
        for (n in listOf("cam_approach", "speed_warn", "speed_warn_hi", "section_warn", "school_zone", "hazard", "turn_soon",
            "reroute", "arrive", "gps_lost", "gps_ok", "tunnel", "suggest", "mic_open") + MICS) {
            val res = (if (kind == "soft" || n in MICS) ctx.resources.getIdentifier("soft_$n", "raw", ctx.packageName) else 0).takeIf { it != 0 } ?: ctx.resources.getIdentifier(n, "raw", ctx.packageName)
            if (res != 0) ids[n] = pool.load(ctx, res, 1)
        }
    }

    fun play(name: String) {
        if (!enabled) return
        val id = ids[if (name == "mic_open") mic else name] ?: return
        if (warnVolume > 0f) { hold.effect(now(), name.startsWith("speed_warn")); apply() }   // 소리를 0으로 해 뒀으면 음악도 건드리지 않음
        pool.play(id, warnVolume, warnVolume, 1, 0, 1f)
        Log.i("ELVIA", "SOUND $name")
    }

    private val hold = elvia.navi.ai.DuckHold(); private var held = false
    /** 안내할 때 음악을 줄일지. 끄면 음악 소리를 건드리지 않음 */
    var duck = true; set(v) { field = v; if (!v) { hold.release(); apply() } }
    private fun now() = android.os.SystemClock.uptimeMillis()
    private val giveBack = Runnable { apply() }
    /** 메인 스레드에서만. 줄여 둘 시간이면 한 번만 요청하고, 지났으면 반드시 돌려줌 */
    private fun apply() {
        h.removeCallbacks(giveBack)
        if (duck && hold.holding(now())) { if (!held) { held = true; am.requestAudioFocus(focus); Log.i("ELVIA", "MUSIC down") }; h.postAtTime(giveBack, hold.releaseAt + 20) }
        else if (held) { held = false; am.abandonAudioFocusRequest(focus); Log.i("ELVIA", "MUSIC back") }
    }
    /** 안내 음성이 나오는 동안 음악을 줄여 둠 (말이 끝나면 돌려줌) */
    fun speechStart() { h.post { hold.speech(now()); apply() } }
    fun speechEnd() { h.post { hold.speechEnd(now()); apply() } }
    fun release() { hold.release(); apply(); am.abandonAudioFocusRequest(focus); pool.release() }
    private companion object { val MICS = listOf("mic_a", "mic_b", "mic_c") }
}
