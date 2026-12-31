package kr.elvia.navi

import android.content.Context
import elvia.navi.ai.Understood

/**
 * 0.2.34 쓸수록 배우기: "이 말씀이세요?"에 "응"이라고 한 말은 다음부터 바로 하고, "아니"라고 한 말은 다시 권하지 않는다.
 * 말한 문장은 저장하지 않는다. 기기마다 다른 값으로 만든 지문(되돌릴 수 없음)과 명령 이름만 기기 안에 남는다.
 */
object Taught {
    const val YES = 1; const val NO = 2
    private fun p(c: Context) = c.getSharedPreferences("taught", Context.MODE_PRIVATE)
    fun of(c: Context, said: String, label: String) = when (p(c).getString(key(c, said), "")) { "+$label" -> YES; "-$label" -> NO; else -> 0 }
    fun learn(c: Context, said: String, label: String, yes: Boolean) {
        val s = p(c); val k = key(c, said)
        if (Understood.same(said).length < 3 || !s.contains(k) && s.all.size > 300) return
        s.edit().putString(k, (if (yes) "+" else "-") + label).apply()
    }
    private fun key(c: Context, said: String): String {
        val salt = p(c).getString("salt", null) ?: java.util.UUID.randomUUID().toString().also { p(c).edit().putString("salt", it).apply() }
        return java.security.MessageDigest.getInstance("SHA-256").digest((salt + Understood.same(said)).toByteArray()).take(10).joinToString("") { "%02x".format(it) }
    }
}
