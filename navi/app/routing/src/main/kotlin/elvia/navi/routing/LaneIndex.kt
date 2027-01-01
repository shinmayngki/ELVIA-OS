package elvia.navi.routing

import elvia.navi.guidance.Instruction
import elvia.navi.guidance.LatLon
import elvia.navi.guidance.Route
import kotlin.math.atan2
import kotlin.math.cos

/** 차선 하나: 표시된 방향들(left·through·right…)과 이번 회전에 맞는 차선인지 */
data class Lane(val dirs: List<String>, val on: Boolean)

/**
 * 차선 안내. OpenStreetMap 의 turn:lanes 정보(kr-lanes.tsv: 도로 id · 도로 끝 위도 · 경도 · 차선)를 읽어
 * 다음 회전 직전 도로에 차선 정보가 있으면 어느 차선으로 가야 하는지 고른다.
 * (OSM 데이터 © OpenStreetMap contributors, ODbL — 앱 설정 '데이터 출처'에 표기)
 * 정보가 있는 도로만 보여 주고, 없으면 아무것도 보여 주지 않는다 (틀린 차선을 보여 주지 않으려고).
 */
class LaneIndex(lines: Sequence<String>) {
    private class Entry(val lat: Double, val lon: Double, val lanes: List<List<String>>)
    private val byWay = HashMap<Int, MutableList<Entry>>()
    val size: Int

    init {
        var n = 0
        for (line in lines) {
            val p = line.split('\t'); if (p.size < 4) continue
            val id = p[0].toLongOrNull() ?: continue
            if (id > Int.MAX_VALUE) continue   // 도로망 파일이 id 를 32비트로 저장
            val lanes = p[3].split('|').map { l -> l.split(';').map { it.trim() }.filter { it.isNotEmpty() } }
            if (lanes.size < 2 || lanes.size > 12) continue
            byWay.getOrPut(id.toInt()) { ArrayList(1) } += Entry(p[1].toDouble(), p[2].toDouble(), lanes); n++
        }
        size = n
    }

    /** 회전 지점 바로 앞 도로의 차선 (없으면 null) */
    fun forTurn(router: Router, r: Route, ins: Instruction): List<Lane>? {
        if (ins.sign == 4 || ins.sign == 5 || ins.sign == 6) return null   // 도착·경유지·회전교차로는 차선 안내 안 함
        val i = ins.fromIdx.coerceIn(1, r.coords.size - 1)
        val turn = r.coords[i]
        // 회전 20m 앞 지점 (경로를 따라 거꾸로)
        val target = r.cum[i] - 20.0
        var k = i; while (k > 0 && r.cum[k - 1] > target) k--
        val a = r.coords[(k - 1).coerceAtLeast(0)]; val b = r.coords[k]
        val seg = (r.cum[k] - r.cum[(k - 1).coerceAtLeast(0)]).coerceAtLeast(1e-6)
        val f = ((target - r.cum[(k - 1).coerceAtLeast(0)]) / seg).coerceIn(0.0, 1.0)
        val p = LatLon(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)
        val hd = (Math.toDegrees(atan2((turn.lon - p.lon) * cos(Math.toRadians(p.lat)), turn.lat - p.lat)) + 360) % 360
        val s = router.snap(p.lat, p.lon, hd, 15.0) ?: return null
        val list = byWay[router.g.wayId(s.edge)] ?: return null
        val e = list.filter { RoadGraph.meters(it.lat, it.lon, turn.lat, turn.lon) < 35.0 }
            .minByOrNull { RoadGraph.meters(it.lat, it.lon, turn.lat, turn.lon) } ?: return null
        val on = highlight(e.lanes, ins.sign)
        if (on.none { it }) return null   // 맞는 차선을 못 고르면 보여 주지 않음
        return e.lanes.mapIndexed { j, d -> Lane(d, on[j]) }
    }

    companion object {
        /** 0.2.45 음성: 몇 차로로 갈지(1차로 = 맨 왼쪽). 어느 차로든 되거나 갈 차로가 떨어져 있으면 말하지 않음 */
        fun say(lanes: List<Lane>): String? {
            val on = lanes.indices.filter { lanes[it].on }; val n = lanes.size
            if (on.isEmpty() || on.size == n || on.last() - on.first() + 1 != on.size) return null
            val w = when { on.size == 1 && on[0] < 8 -> "${on[0] + 1}차로"; on.size == 2 && on[0] < 6 -> "${on[0] + 1}, ${on[1] + 1}차로"
                on.first() == 0 -> "왼쪽 차로"; on.last() == n - 1 -> "오른쪽 차로"; else -> "가운데 차로" }
            return "${w}로 주행하세요."
        }
        /** 회전 부호(GraphHopper sign)에 맞는 차선 */
        fun highlight(lanes: List<List<String>>, sign: Int): List<Boolean> {
            fun any(vararg w: String): List<Boolean> = lanes.map { l -> l.any { it in w } }
            fun pick(vararg tries: Array<String>): List<Boolean> {
                for (t in tries) { val m = any(*t); if (m.any { it }) return m }
                return lanes.map { false }
            }
            return when (sign) {
                -98, -8 -> pick(arrayOf("reverse"), arrayOf("left", "sharp_left")).let { m -> leftmost(m) }
                8 -> pick(arrayOf("reverse"))
                -3, -2 -> pick(arrayOf("left", "sharp_left"), arrayOf("slight_left"))
                -1, -7 -> pick(arrayOf("slight_left"), arrayOf("left"), arrayOf("through")).let { m -> if (lanes.any { "slight_left" in it || "left" in it }) m else leftmost(m) }
                0 -> pick(arrayOf("through"), arrayOf("none", "slight_left", "slight_right"))
                1, 7 -> pick(arrayOf("slight_right"), arrayOf("right"), arrayOf("through")).let { m -> if (lanes.any { "slight_right" in it || "right" in it }) m else rightmost(m) }
                2, 3 -> pick(arrayOf("right", "sharp_right"), arrayOf("slight_right"))
                else -> lanes.map { false }
            }
        }
        private fun leftmost(m: List<Boolean>): List<Boolean> { val i = m.indexOf(true); return m.indices.map { it == i && i >= 0 } }
        private fun rightmost(m: List<Boolean>): List<Boolean> { val i = m.lastIndexOf(true); return m.indices.map { it == i && i >= 0 } }
    }
}
