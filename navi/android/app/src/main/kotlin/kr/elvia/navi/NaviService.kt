package kr.elvia.navi

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log

/**
 * 길안내 중 앱이 뒤로 가도(음악·비서 앱을 띄워도) 위치를 계속 받고 음성 안내가 끊기지 않게 하는 포그라운드 서비스.
 * 알림에 다음 안내("300m 우회전 · 청계천로")를 보여 준다. 안내를 끝내면 멈춘다.
 */
class NaviService : Service() {
    private var lm: LocationManager? = null
    private val listener = android.location.LocationListener { loc -> onFix?.invoke(loc) }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = build(this, intent?.getStringExtra("text") ?: "길안내 중")
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) else startForeground(ID, n)
        if (lm == null) runCatching {
            lm = getSystemService(LOCATION_SERVICE) as LocationManager
            lm!!.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
            Log.i("ELVIA", "NaviService: background GPS on")
        }.onFailure { Log.w("ELVIA", "NaviService GPS: $it") }
        return START_STICKY
    }

    override fun onDestroy() { runCatching { lm?.removeUpdates(listener) }; lm = null; super.onDestroy() }

    companion object {
        private const val ID = 7870; private const val CH = "elvia_guidance"
        /** 서비스가 받은 위치 → 화면(MainActivity)으로 */
        @Volatile var onFix: ((Location) -> Unit)? = null

        private fun build(c: Context, text: String): Notification {
            val nm = c.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CH) == null) nm.createNotificationChannel(NotificationChannel(CH, "길안내", NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
            return Notification.Builder(c, CH).setSmallIcon(android.R.drawable.ic_menu_directions).setContentTitle("ELVIA 내비 · 안내 중")
                .setContentText(text).setOngoing(true).setContentIntent(open).setOnlyAlertOnce(true).build()
        }

        fun start(c: Context, text: String) = runCatching { c.startForegroundService(Intent(c, NaviService::class.java).putExtra("text", text)) }
            .onFailure { Log.w("ELVIA", "NaviService start: $it") }
        fun update(c: Context, text: String) = runCatching { (c.getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(ID, build(c, text)) }
        fun stop(c: Context) { c.stopService(Intent(c, NaviService::class.java)) }
    }
}
