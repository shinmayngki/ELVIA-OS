package kr.elvia.navi

import android.content.*
import android.os.*
import android.util.Log

/**
 * 0.2.26 FYT 헤드유닛의 순정 서비스(com.syu.ms)에서 차량 속도만 읽는다. 차량에 명령을 보내지 않으며 속도를 저장하지 않는다.
 * 서비스 → 모듈 7(CAN) → 1031번 값(현재 속도 km/h, 바뀔 때마다). 다른 기기에는 이 서비스가 없어 아무 일도 하지 않는다.
 * onSpeed 는 다른 스레드에서 불린다. null = 연결 끊김.
 */
class CarLink(c: Context, private val onSpeed: (Int?) -> Unit) {
    private val app = c.applicationContext
    private var worker: HandlerThread? = null; private var h: Handler? = null
    @Volatile private var module: IBinder? = null
    @Volatile private var alive = false
    private var bound = false; private var refused = 0
    val connected get() = module != null
    var found = false; private set

    private val callback = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != 1) return super.onTransact(code, data, reply, flags)
            runCatching { data.enforceInterface(CALLBACK); val id = data.readInt(); val v = data.createIntArray()
                if (alive && id == SPEED && v != null && v.isNotEmpty()) onSpeed(v[0]) }
            return true
        }
    }
    private val conn = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName, b: IBinder) { h?.post { open(b, 0) } }
        override fun onServiceDisconnected(n: ComponentName) { module = null; if (alive) onSpeed(null) }
        override fun onBindingDied(n: ComponentName) { module = null; if (alive) { onSpeed(null); h?.postDelayed({ bind() }, 5000) } }
    }

    fun start() {
        found = runCatching { app.packageManager.getPackageInfo(PKG, 0); true }.getOrDefault(false)
        if (!found) return
        alive = true; worker = HandlerThread("elvia-car").also { it.start(); h = Handler(it.looper) }
        h?.post { bind() }
    }
    fun stop() {
        alive = false; val t = worker ?: return
        h?.removeCallbacksAndMessages(null)
        h?.post { module?.let { call(it, 4, false) }; module = null; unbind(); t.quitSafely() }
        worker = null; h = null
    }

    private fun bind() {
        if (!alive) return
        unbind()
        bound = true   // 실패해도 unbind 는 불러야 함
        val ok = runCatching { app.bindService(Intent(ACTION).setPackage(PKG), conn, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        if (!ok) { unbind(); Log.i("ELVIA", "car link: bind refused"); if (++refused < 6) h?.postDelayed({ bind() }, 30_000) }   // 부팅 직후엔 거절될 수 있음
    }
    private fun unbind() { if (bound) { bound = false; runCatching { app.unbindService(conn) } } }

    /** 부팅 직후에는 서비스만 있고 모듈이 아직 없을 수 있어 몇 번 다시 묻는다 */
    private fun open(service: IBinder, tries: Int) {
        if (!alive || !service.isBinderAlive) return
        val m = runCatching { val d = Parcel.obtain(); val r = Parcel.obtain()
            try { d.writeInterfaceToken(TOOLKIT); d.writeInt(CAN_MODULE); service.transact(1, d, r, 0); r.readException(); r.readStrongBinder() } finally { d.recycle(); r.recycle() } }.getOrNull()
        if (m != null && call(m, 3, true)) { module = m; Log.i("ELVIA", "car link: connected"); return }
        if (tries < 20) h?.postDelayed({ open(service, tries + 1) }, WAITS.getOrElse(tries) { 60_000L })   // 0.2.33 늦게 준비되는 기기도 있어 15분쯤 더 물음
    }
    /** 3 = 값 받기 시작(지금 값도 바로), 4 = 그만 받기 */
    private fun call(m: IBinder, tx: Int, now: Boolean): Boolean = runCatching { val d = Parcel.obtain()
        try { d.writeInterfaceToken(MODULE); d.writeStrongBinder(callback); d.writeInt(SPEED); if (now) d.writeInt(1); m.transact(tx, d, null, IBinder.FLAG_ONEWAY) } finally { d.recycle() } }.getOrDefault(false)

    private companion object {
        const val PKG = "com.syu.ms"; const val ACTION = "com.syu.ms.toolkit"
        const val TOOLKIT = "com.syu.ipc.IRemoteToolkit"; const val MODULE = "com.syu.ipc.IRemoteModule"; const val CALLBACK = "com.syu.ipc.IModuleCallback"
        const val CAN_MODULE = 7; const val SPEED = 1031
        val WAITS = longArrayOf(1000, 2000, 5000, 10_000, 30_000)
    }
}
