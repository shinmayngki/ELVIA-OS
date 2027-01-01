package elvia.navi.guidance

import kotlin.math.cos
import kotlin.math.hypot

/**
 * 0.2.48 주행 기록. 기기 안에만 둔다. 지나간 길은 남기지 않고 시각·거리·속도와, 안내로 도착했으면 목적지 이름만 남긴다.
 * 한 줄: 시작ms 끝ms 거리m 달린초 최고km/h 목적지이름 위도 경도
 */
class DriveLog(lines: Sequence<String> = emptySequence()) {
    data class Drive(val from: Long, val to: Long, val m: Double, val movingS: Long, val top: Int, val name: String = "", val lat: Double = 0.0, val lon: Double = 0.0) {
        val avg get() = if (movingS < 60) 0 else Math.round(m / movingS * 3.6).toInt() }
    private val list = ArrayList<Drive>(); val all: List<Drive> get() = list.toList()
    init { for (l in lines) parse(l)?.let { list += it } }
    private fun parse(l: String) = runCatching { val c = l.split('\t'); Drive(c[0].toLong(), c[1].toLong(), c[2].toDouble(), c[3].toLong(), c[4].toInt(), c.getOrElse(5) { "" }, c.getOrNull(6)?.toDoubleOrNull() ?: 0.0, c.getOrNull(7)?.toDoubleOrNull() ?: 0.0) }.getOrNull()

    private var cur: Drive? = null; private var last: LatLon? = null; private var lastT = 0L; private var moveT = 0L
    val now: Drive? get() = cur
    /** 쉬지 않고 달린 시간(ms): 10분 넘게 서 있으면 다시 센다 */
    private var restT = 0L; val sinceRest get() = if (restT == 0L) 0L else (moveT - restT).coerceAtLeast(0)

    /** [t] 흐른 시간(ms, 시계를 맞춰도 튀지 않는 값), [at] 실제 시각(ms), [keep] 끝난 기록을 남길지. 기록이 하나 끝났으면 true (저장할 때) */
    fun add(p: LatLon, kmh: Double, t: Long, at: Long = t, keep: Boolean = true): Boolean {
        var ended = false
        if (cur != null && t - moveT > STOP) ended = close(keep)
        if (restT != 0L && t - moveT > REST) restT = 0L
        val dt = t - lastT; val q = last; last = p; lastT = t
        if (kmh < 5) return ended
        if (cur == null) { if (kmh < 12) return ended; cur = Drive(at, at, 0.0, 0, 0); startT = t }
        if (restT == 0L) restT = t
        moveT = t; val c = cur!!
        if (dt in 1..15_000) ms += dt
        val d = if (q == null || dt !in 1..15_000) 0.0 else hypot((p.lat - q.lat) * 111_320.0, (p.lon - q.lon) * 111_320.0 * cos(Math.toRadians(p.lat))).takeIf { it < dt / 1000.0 * 70 } ?: 0.0
        cur = c.copy(from = at - (t - startT), to = at, m = c.m + d, movingS = ms / 1000, top = maxOf(c.top, kmh.toInt()))
        return ended
    }
    private var ms = 0L; private var startT = 0L
    /** 안내로 도착 */
    fun arrived(name: String, at: LatLon) { cur?.let { cur = it.copy(name = name.replace('\t', ' ').replace('\n', ' '), lat = at.lat, lon = at.lon) } }
    /** 지금 기록을 끝냄. 500m 도 안 되면 버림 */
    fun close(keep: Boolean = true): Boolean { val c = cur; cur = null; ms = 0; if (c == null || c.m < 500 || !keep) return false; list += c; while (list.size > MAX) list.removeAt(0); return true }
    fun clear() { list.clear(); cur = null; ms = 0 }
    /** 저장할 줄. 달리는 중인 것도 함께(앱이 갑자기 꺼져도 남게) */
    fun lines(): List<String> = (list + listOfNotNull(cur?.takeIf { it.m >= 500 })).map { "${it.from}\t${it.to}\t${Math.round(it.m)}\t${it.movingS}\t${it.top}\t${it.name}\t${it.lat}\t${it.lon}" }

    /** 이 시간대(앞뒤 90분, 평일·주말 따로)에 60일 안에 세 번 넘게 간 곳. 지금 그 근처면 뺌. [week] 요일 1=일 … 7=토, [minute] 하루 중 분 */
    fun usual(now: Long, here: LatLon?, week: (Long) -> Int, minute: (Long) -> Int): Drive? {
        fun off(d: Long) = week(d).let { it == 1 || it == 7 }
        val m0 = minute(now); val l = list.filter { it.name.isNotBlank() && it.lat != 0.0 && now - it.from < 60L * 86_400_000 && off(it.from) == off(now) && Math.abs(minute(it.from) - m0).let { d -> minOf(d, 1440 - d) } <= 90 }
        val best = l.groupBy { "%.3f,%.3f".format(java.util.Locale.US, it.lat, it.lon) }.values.filter { it.size >= 3 }.maxByOrNull { it.size }?.last() ?: return null
        return best.takeIf { here == null || Route.dist(here, LatLon(best.lat, best.lon)) > 700 }
    }
    companion object { const val MAX = 300; const val STOP = 15 * 60_000L; const val REST = 10 * 60_000L }
}

/** 두 시간 넘게 쉬지 않고 달리면 쉬어 가라고 말하고, 그 뒤로는 한 시간마다 */
class RestTalk {
    private var n = 0
    fun step(sinceRest: Long, busy: Boolean): String? { val h = (sinceRest / 3_600_000L).toInt(); if (h < 2) { n = 0; return null }; if (busy || h <= n) return null; n = h
        return if (h == 2) "두 시간 넘게 운전하셨습니다. 잠시 쉬었다 가세요." else "잠시 쉬었다 가세요." }
}
