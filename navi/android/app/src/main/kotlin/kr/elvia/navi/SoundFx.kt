package kr.elvia.navi

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.util.Log

/**
 * ELVIA 효과음 (navi/sound/make_sounds.py 로 합성한 전용 소리).
 * 내비 안내용 오디오로 재생하고, 재생하는 동안 음악 소리를 잠깐 줄인다(덕킹).
 */
class SoundFx(ctx: Context) {
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(attrs).build()
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).build()
    private val ids = HashMap<String, Int>()
    var warnVolume = 1.0f          // 경고음 볼륨 (메뉴의 '경고음 볼륨')
    var enabled = true             // '효과음 끄기'

    init {
        for (n in listOf("cam_approach", "speed_warn", "speed_warn_hi", "section_warn", "school_zone", "hazard", "turn_soon",
            "reroute", "arrive", "gps_lost", "gps_ok", "tunnel", "suggest", "mic_open", "mic_close", "tap")) {
            val res = ctx.resources.getIdentifier(n, "raw", ctx.packageName)
            if (res != 0) ids[n] = pool.load(ctx, res, 1)
        }
    }

    fun play(name: String) {
        if (!enabled) return
        val id = ids[name] ?: return
        am.requestAudioFocus(focus)
        pool.play(id, warnVolume, warnVolume, 1, 0, 1f)
        // 효과음이 끝나면 음악 볼륨을 돌려줌 (전에는 앱을 닫을 때까지 음악이 작게 들렸음)
        h.removeCallbacks(giveBack); if (!speaking) h.postDelayed(giveBack, 1800)
        Log.i("ELVIA", "SOUND $name")
    }

    private val h = android.os.Handler(android.os.Looper.getMainLooper())
    private val giveBack = Runnable { if (!speaking) am.abandonAudioFocusRequest(focus) }
    @Volatile private var speaking = false
    /** 안내 음성이 나오는 동안 음악을 줄여 둠 (말이 끝나면 돌려줌) */
    fun speechStart() { h.post { speaking = true; h.removeCallbacks(giveBack); am.requestAudioFocus(focus) } }
    fun speechEnd() { h.post { speaking = false; h.removeCallbacks(giveBack); h.postDelayed(giveBack, 600) } }
    fun release() { h.removeCallbacks(giveBack); am.abandonAudioFocusRequest(focus); pool.release() }
}
