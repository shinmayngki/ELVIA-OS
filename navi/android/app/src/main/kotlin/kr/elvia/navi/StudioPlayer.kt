package kr.elvia.navi

import android.content.Context
import android.media.*
import android.os.Handler
import android.os.Looper
import android.util.Log
import elvia.navi.ai.StudioVoice
import java.nio.ByteOrder
import java.util.concurrent.Executors

/**
 * 0.2.44 앱에 든 안내 목소리. 미리 만든 소리 조각을 이어 한 번에 재생한다. 음성 엔진·비서 앱·인터넷이 없어도 나온다.
 * 조각을 풀거나 재생하지 못하면 onFail로 넘겨 기기 음성이 같은 안내를 읽는다. say/stop/after는 메인 스레드에서만 부른다.
 */
class StudioPlayer(c: Context, private val prefs: Settings, private val fx: SoundFx, private val onEnd: (String) -> Unit) {
    private val assets = c.applicationContext.assets; private val ui = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor { Thread(it, "ELVIA-studio") }
    @Volatile private var gen = 0; @Volatile private var closed = false
    private var waiting = 0; private val later = ArrayList<() -> Unit>()
    val busy get() = waiting > 0

    /** other: 기기 음성이 아직 말하는 중인지. 급하지 않은 말은 그 말이 끝난 뒤에 */
    fun say(plan: StudioVoice.Plan, key: String, urgent: Boolean, other: () -> Boolean, onFail: () -> Unit) {
        if (urgent) stop()
        val mine = gen; val who = prefs.studioWho; waiting++; fx.speechStart()
        exec.execute {
            val ok = runCatching {
                val pcm = join(who, plan.clips); var left = 150
                while (!urgent && left-- > 0 && mine == gen && runCatching { other() }.getOrDefault(false)) Thread.sleep(100)
                if (mine == gen && !closed) play(pcm, mine)
            }.onFailure { Log.w("ELVIA", "studio voice ${it.javaClass.simpleName}: ${it.message}") }.isSuccess
            ui.post { if (mine != gen || closed) return@post
                waiting--; if (!ok) onFail() else onEnd(key)
                if (waiting == 0) { fx.speechEnd(); val l = ArrayList(later); later.clear(); l.forEach { it() } } }
        }
    }
    /** 지금 하는 말이 모두 끝난 뒤에 */
    fun after(run: () -> Unit) { if (busy) later += run else run() }
    fun stop() { gen++; later.clear(); if (waiting > 0) { waiting = 0; fx.speechEnd() } }
    fun close() { stop(); closed = true; exec.shutdown() }

    /** 곧 할 말의 조각을 미리 풀어 둠 */
    private var primed = ""
    fun prime(plan: StudioVoice.Plan) { val k = prefs.studioWho + plan.clips; if (k == primed || busy || closed) return; primed = k; val who = prefs.studioWho
        exec.execute { runCatching { plan.clips.forEach { clip(who, it) } } } }

    // ── 작업 스레드 ──
    private val kept = object : LinkedHashMap<String, ShortArray>(32, .75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, ShortArray>?) = size > 24 }
    private fun clip(who: String, id: String): ShortArray = kept.getOrPut("$who/$id") { decode("studio/$who/$id.ogg") }
    private fun join(who: String, ids: List<String>): ShortArray {
        val parts = ids.map { clip(who, it) }; val rest = ids.map { RATE * StudioVoice.restAfter(it) / 1000 }
        val out = ShortArray(parts.sumOf { it.size } + rest.dropLast(1).sum() + RATE / 20); var p = 0
        parts.forEachIndexed { i, a -> a.copyInto(out, p); p += a.size + (if (i < parts.size - 1) rest[i] else 0) }
        return out
    }
    private fun decode(path: String): ShortArray {
        val ex = MediaExtractor(); var codec: MediaCodec? = null
        try {
            assets.openFd(path).use { ex.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            val f = ex.getTrackFormat(0); ex.selectTrack(0)
            codec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!).also { it.configure(f, null, null, 0); it.start() }
            var rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); var ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var out = ShortArray(RATE * 4); var n = 0; val info = MediaCodec.BufferInfo(); var fed = false; val until = System.nanoTime() + 3_000_000_000L
            while (true) {
                check(System.nanoTime() < until) { "decode timeout" }
                if (!fed) { val i = codec.dequeueInputBuffer(5000); if (i >= 0) { val k = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                    if (k < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { codec.queueInputBuffer(i, 0, k, ex.sampleTime, 0); ex.advance() } } }
                val o = codec.dequeueOutputBuffer(info, 5000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE); ch = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }
                if (o < 0) continue
                val b = codec.getOutputBuffer(o)!!; b.position(info.offset); b.limit(info.offset + info.size); val s = b.order(ByteOrder.nativeOrder()).asShortBuffer(); val k = s.remaining() / ch
                if (n + k > out.size) out = out.copyOf(maxOf(out.size * 2, n + k))
                for (j in 0 until k) out[n++] = s.get(j * ch)
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            check(rate == RATE && n > RATE / 10) { "rate $rate size $n" }
            return out.copyOf(n)
        } finally { runCatching { codec?.stop() }; runCatching { codec?.release() }; ex.release() }
    }
    private fun play(pcm: ShortArray, mine: Int) {
        val t = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT) * 2, RATE / 2)).build()
        try {
            check(t.state == AudioTrack.STATE_INITIALIZED) { "track" }
            t.setVolume(prefs.guideVolume); val speed = prefs.speechRate.coerceIn(0.7f, 1.5f)
            if (speed != 1f) runCatching { t.playbackParams = PlaybackParams().setSpeed(speed).setPitch(1f) }
            t.play(); var p = 0
            while (p < pcm.size) { if (mine != gen || closed) { t.pause(); t.flush(); return }; val k = t.write(pcm, p, minOf(RATE / 20, pcm.size - p)); check(k > 0) { "write $k" }; p += k }
            t.stop(); val end = System.nanoTime() + 2_000_000_000L   // 버퍼에 남은 끝소리까지
            while (t.playbackHeadPosition in 1 until pcm.size && System.nanoTime() < end) { if (mine != gen || closed) { t.pause(); t.flush(); return }; Thread.sleep(20) }
        } finally { t.release() }
    }
    private companion object { const val RATE = 48000 }
}
