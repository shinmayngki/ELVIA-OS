package kr.elvia.navi

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.Log
import elvia.navi.ai.Understood
import elvia.navi.ai.WordPiece
import java.nio.LongBuffer

/** 0.2.34 엘비아 전용 명령 이해 AI(비서와 같은 모델). 기기 안에서만 돌고 말한 내용을 저장하거나 보내지 않는다. 만든 방법: assets/elvia_nlu-README.txt */
object NaviNlu {
    private class Engine(val env: OrtEnvironment, val session: OrtSession, val words: WordPiece, val labels: List<String>)
    @Volatile private var engine: Engine? = null
    private var started = false

    /** 뒤에서 한 번 불러온다. 실패하면 예전 규칙으로만 동작 */
    fun warmUp(c: Context) {
        if (started) return
        started = true; val a = c.applicationContext.assets
        Thread({
            try {
                val words = a.open("elvia_nlu_vocab.txt").bufferedReader().useLines { WordPiece(it) }
                val labels = a.open("elvia_nlu_labels.txt").bufferedReader().readText().trim().split(Regex("\\s+"))
                val env = OrtEnvironment.getEnvironment()
                val o = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2); setInterOpNumThreads(1) }
                val e = Engine(env, env.createSession(a.open("elvia_nlu.onnx").use { it.readBytes() }, o), words, labels)
                run(e, "서울역 가자"); engine = e
            } catch (t: Throwable) { Log.w("ELVIA", "nlu off: ${t.javaClass.simpleName}") }
        }, "elvia-nlu").apply { priority = Thread.MIN_PRIORITY }.start()
    }

    fun understand(heard: String): Understood? {
        val e = engine ?: return null; val s = heard.replace(Regex("[.,!?~…]+"), " ").replace(Regex("\\s+"), " ").trim()
        if (s.length !in 2..80) return null
        return try {
            val at = android.os.SystemClock.elapsedRealtime(); val (label, sure, slot) = run(e, s)
            Log.i("ELVIA", "nlu $label ${(sure * 100).toInt()}% ${android.os.SystemClock.elapsedRealtime() - at}ms")
            Understood.of(label, slot, sure, s)
        } catch (t: Throwable) { null }
    }

    @Synchronized private fun run(e: Engine, s: String): Triple<String, Float, String> {
        val t = e.words.encode(s); val n = t.ids.size.toLong(); val shape = longArrayOf(1, n)
        OnnxTensor.createTensor(e.env, LongBuffer.wrap(LongArray(t.ids.size) { t.ids[it].toLong() }), shape).use { ids ->
            OnnxTensor.createTensor(e.env, LongBuffer.wrap(LongArray(t.ids.size) { 1L }), shape).use { mask ->
                e.session.run(mapOf("ids" to ids, "mask" to mask)).use { r ->
                    @Suppress("UNCHECKED_CAST") val p = (r[0].value as Array<FloatArray>)[0]
                    @Suppress("UNCHECKED_CAST") val g = (r[1].value as Array<Array<FloatArray>>)[0]
                    val k = p.indices.maxByOrNull { p[it] } ?: 0
                    return Triple(e.labels[k], p[k], WordPiece.slot(s, t, g))
                }
            }
        }
    }
}
