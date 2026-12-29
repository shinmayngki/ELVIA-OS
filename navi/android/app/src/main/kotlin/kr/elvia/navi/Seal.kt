package kr.elvia.navi

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log

/**
 * 비서와 주고받는 신호가 진짜인지 확인한다 (비서의 AppSeal420과 같은 규칙).
 * 보내는 쪽이 자기 PendingIntent를 붙이면 만든 앱 이름은 Android가 기록하므로 다른 앱이 꾸밀 수 없다. 받는 쪽은 그 앱이 비서이고 서명이 같은지 본다.
 * 신호를 확인할 줄 모르는 옛 비서(458 미만)가 설치돼 있는 동안은 표시 없는 신호도 받는다 (한 앱만 먼저 설치해도 끊기지 않게).
 */
object Seal {
    const val KEY = "elvia.seal"
    private const val ASSISTANT = "com.k3.assistant"
    private const val SINCE = 458

    fun sign(c: Context, i: Intent): Intent = runCatching {
        i.putExtra(KEY, PendingIntent.getBroadcast(c.applicationContext, 420, Intent("kr.elvia.navi.SEAL").setPackage(c.packageName), PendingIntent.FLAG_IMMUTABLE))
    }.getOrDefault(i)

    fun fromAssistant(c: Context, i: Intent): Boolean {
        val ok = runCatching {
            val pm = c.packageManager
            if (pm.checkSignatures(c.packageName, ASSISTANT) != PackageManager.SIGNATURE_MATCH) return@runCatching false
            @Suppress("DEPRECATION") val seal = i.getParcelableExtra<PendingIntent>(KEY)
            if (seal != null) seal.creatorPackage == ASSISTANT
            else @Suppress("DEPRECATION") (pm.getPackageInfo(ASSISTANT, 0).versionCode < SINCE)
        }.getOrDefault(false)
        if (!ok) Log.w("ELVIA", "signal rejected: ${i.action}")
        return ok
    }
}
