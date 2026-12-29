package kr.elvia.navi

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log

/**
 * 길안내 중 앱이 뒤로 가도(음악·비서 앱을 띄워도) 위치를 계속 받고 음성 안내가 끊기지 않게 하는 포그라운드 서비스.
 * 알림에 다음 안내("300m 우회전 · 청계천로")를 보여 준다. 안내를 끝내면 멈춘다.
 */
class NaviService : Service() {

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 0.2.8: 앱이 강제 종료된 뒤 시스템이 서비스만 다시 띄우면(intent 없음) 안내 화면이 없으므로 '길안내 중' 알림을 남기지 않고 끝냄
        if (intent == null) { Log.i("ELVIA", "NaviService: restarted without guidance → stop"); stopSelf(); return START_NOT_STICKY }
        val n = build(this, intent.getStringExtra("text") ?: "길안내 중", intent.getBooleanExtra("safe", false))
        runCatching { if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) else startForeground(ID, n) }
            .onFailure { Log.w("ELVIA", "NaviService foreground refused: $it"); stopSelf(); return START_NOT_STICKY }
        // 위치는 화면 쪽 GPS 수신기가 그대로 받음 — 이 서비스가 앱을 '포그라운드(위치)'로 유지해 뒤로 가도 끊기지 않음
        Log.i("ELVIA", "NaviService: foreground guidance on")
        return START_STICKY
    }

    override fun onDestroy() { Log.i("ELVIA", "NaviService: stopped"); super.onDestroy() }

    companion object {
        private const val ID = 7870; private const val CH = "elvia_guidance"

        private fun build(c: Context, text: String, safe: Boolean = false): Notification {
            val nm = c.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CH) == null) nm.createNotificationChannel(NotificationChannel(CH, "길안내", NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
            return Notification.Builder(c, CH).setSmallIcon(android.R.drawable.ic_menu_directions).setContentTitle(if (safe) "ELVIA 내비 · 안전운전" else "ELVIA 내비 · 안내 중")
                .setContentText(text).setOngoing(true).setContentIntent(open).setOnlyAlertOnce(true).build()
        }

        /** safe=true: 목적지 없이 달리는 중(단속카메라 안내) */
        fun start(c: Context, text: String, safe: Boolean = false) = runCatching { c.startForegroundService(Intent(c, NaviService::class.java).putExtra("text", text).putExtra("safe", safe)) }
            .onFailure { Log.w("ELVIA", "NaviService start: $it") }
        fun update(c: Context, text: String) = runCatching { (c.getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(ID, build(c, text)) }
        fun stop(c: Context) { c.stopService(Intent(c, NaviService::class.java)); runCatching { (c.getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(ID) } }   // 서비스가 못 떴을 때 남은 알림도 지움
    }
}
