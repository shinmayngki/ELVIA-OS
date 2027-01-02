package elvia.navi.guidance

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class RouteViewTest {
    private val k = 1 / 111_320.0
    private fun p(x: Double, y: Double) = LatLon(y * k, x * k)   // 적도 근처에서 m 단위
    private fun line(vararg q: Pair<Double, Double>) = q.map { p(it.first, it.second) }
    private fun route(c: List<LatLon>, vararg ins: Instruction) = Route(c, ins.toList())
    private fun ins(sign: Int, i: Int) = Instruction(sign, "", "", 0, 0, i, i)

    @Test fun sliceKeepsLength() {
        val r = route(line(0.0 to 0.0, 0.0 to 100.0, 100.0 to 100.0)); val s = RouteView.slice(r, 60.0, 130.0)
        assertEquals(3, s.size); assertEquals(70.0, (1 until 3).sumOf { Route.dist(s[it - 1], s[it]) }, 0.5); assertTrue(RouteView.slice(r, 300.0, 400.0).size < 2)
    }
    @Test fun arrowPointsWhereWeGo() {
        val r = route(line(0.0 to 0.0, 0.0 to 300.0, 400.0 to 300.0), ins(0, 0), ins(2, 1), ins(4, 2))
        val (l, b) = RouteView.turnArrow(r, r.instructions[1])!!; assertEquals(90.0, b, 1.0); assertEquals(90.0, (1 until l.size).sumOf { Route.dist(l[it - 1], l[it]) }, 1.0)
        assertNull(RouteView.turnArrow(r, r.instructions[0])); assertNull(RouteView.turnArrow(r, r.instructions[2]))
    }
    /** 바로 다음에 또 도는 곳에서는 화살표가 다음 회전을 넘어가지 않음 */
    @Test fun arrowStopsBeforeNextTurn() {
        val r = route(line(0.0 to 0.0, 0.0 to 300.0, 30.0 to 300.0, 30.0 to 600.0), ins(0, 0), ins(2, 1), ins(-2, 2), ins(4, 3))
        assertEquals(90.0, RouteView.turnArrow(r, r.instructions[1])!!.second, 1.0)
    }
    @Test fun arrowRoundAbout() {   // 오른쪽 통행 회전교차로: 아래에서 들어가 반시계로 돌아 왼쪽(9시)으로 나감
        val ring = (0..9).map { val a = Math.toRadians(-90.0 + it * 30); 15 * Math.cos(a) to 15 * Math.sin(a) }
        val r = route(line(0.0 to -200.0, *ring.toTypedArray(), -200.0 to 0.0), ins(0, 0), ins(6, 1), ins(4, 11))
        val b = RouteView.turnArrow(r, r.instructions[1])!!.second; assertTrue(b in 250.0..290.0, "$b")
    }
    @Test fun bubblesApart() {
        val a = (0..50).map { p(it * 100.0, 0.0) }; val b = (0..50).map { p(it * 100.0, if (it in 10..40) 800.0 else 0.0) }
        val s = RouteView.bubbles(listOf(a, b)); assertTrue(s[1]!!.lat > 700 * k); assertTrue(Route.dist(s[0]!!, s[1]!!) > 700); assertTrue(s[0]!!.lon * 111_320 in 900.0..4100.0)
        assertEquals(listOf<LatLon?>(null), RouteView.bubbles(listOf(emptyList()))); assertNotNull(RouteView.bubbles(listOf(a))[0])
        val same = RouteView.bubbles(listOf(a, a, a)); assertTrue(Route.dist(same[0]!!, same[1]!!) > 500)   // 똑같은 길이어도 말풍선은 겹치지 않음
    }
    @Test fun tagText() {
        val t = RouteView.tags(listOf(RouteView.Cost(1380, 9000.0, 0), RouteView.Cost(1500, 8000.0, 1200), RouteView.Cost(1390, 9500.0, null)))
        assertEquals(listOf("최단 시간", "통행료 없음"), t[0]); assertEquals(listOf("최단 거리"), t[1]); assertEquals(listOf("최단 시간"), t[2])
        assertEquals(listOf(listOf("통행료 없음")), RouteView.tags(listOf(RouteView.Cost(1, 1.0, 0))))
    }
    @Test fun linkUsesOldTrack() {
        val me = p(0.0, 0.0); val road = p(80.0, 0.0); assertEquals(listOf(me, road), RouteView.link(me, road)); assertTrue(RouteView.link(me, p(10.0, 0.0)).isEmpty())
        val old = line(0.0 to 2.0, 0.0 to 60.0, 80.0 to 60.0, 80.0 to 3.0, 500.0 to 3.0)
        val l = RouteView.link(me, road, listOf(old)); assertTrue(l.size > 4); assertEquals(me, l.first()); assertEquals(road, l.last())
        assertEquals(road, RouteView.link(road, me, listOf(old)).first()); assertEquals(2, RouteView.link(me, road, listOf(line(0.0 to 0.0, 0.0 to 900.0, 80.0 to 900.0, 80.0 to 0.0))).size)   // 너무 돌아온 자취는 쓰지 않음
    }
    @Test fun innerRoadRule() {
        val me = p(0.0, 0.0); assertTrue(RouteView.innerRoad(me, p(12.0, 0.0), p(70.0, 0.0))); assertFalse(RouteView.innerRoad(me, p(60.0, 0.0), p(70.0, 0.0)))
        assertFalse(RouteView.innerRoad(me, p(28.0, 0.0), p(31.0, 0.0))); assertTrue(RouteView.innerRoad(me, p(20.0, 0.0), null))
    }
    @Test fun barParts() {
        val b = RouteView.bar(1000.0, listOf(Jam(0.0, 200.0, 1), Jam(200.0, 201.0, 3), Jam(900.0, 1200.0, 2))); assertEquals(2, b.size); assertTrue(b[0].to - b[0].from > 0.01f); assertEquals(1f, b[1].to); assertTrue(RouteView.bar(0.0, emptyList()).isEmpty())
    }
    /** 대부분 겹치는 두 길: 회색 경로의 시간은 그 경로만 지나는 곳에 놓여야 어느 길인지 알 수 있음 */
    @Test fun bubbleOnOwnPart() {
        val a = (0..40).map { LatLon(37.50 + it * 0.002, 127.0) }; val b = a.mapIndexed { i, p -> if (i in 5..14) LatLon(p.lat, 127.0 + 0.004 * minOf(i - 4, 15 - i, 3)) else p }
        for (sel in 0..1) { val at = RouteView.bubbles(listOf(a, b), sel); val p = at[1 - sel]!!
            val near = (if (sel == 0) a else b).minOf { Route.dist(it, p) }; assertTrue(near > 300, "$sel $near"); assertTrue(Route.dist(at[0]!!, at[1]!!) > 1500, "${Route.dist(at[0]!!, at[1]!!)}") }
    }
    /** 같은 길인지는 모양으로만: 길이가 똑같아도 다른 길이면 따로, 점 간격이 달라도 같은 길이면 하나로 */
    @Test fun sameByShape() {
        val a = route(line(0.0 to 0.0, 0.0 to 3000.0, 3000.0 to 3000.0)); val b = route(line(0.0 to 0.0, 3000.0 to 0.0, 3000.0 to 3000.0))
        val c = route((0..30).map { p(0.0, it * 100.0) } + (1..30).map { p(it * 100.0, 3005.0) })
        assertFalse(RouteView.same(a, b)); assertTrue(RouteView.same(a, c)); assertTrue(RouteView.same(c, a))
    }
    @Test fun mainRoadName() {
        val c = line(0.0 to 0.0, 0.0 to 1000.0, 0.0 to 5000.0, 2000.0 to 5000.0)
        val a = Route(c, emptyList(), emptyList(), listOf(Triple(0, 1, "대학로"), Triple(1, 2, "한밭대로"), Triple(2, 3, "둔산로"))); val b = Route(c, emptyList(), emptyList(), listOf(Triple(0, 2, "한밭대로"), Triple(2, 3, "계룡로")))
        assertEquals("한밭대로", RouteView.mainRoad(a)); assertEquals("계룡로", RouteView.mainRoad(b, a)); assertEquals("한밭대로", RouteView.mainRoad(a, a)); assertEquals("", RouteView.mainRoad(Route(c, emptyList())))
    }
    /** 바로 이어지는 두 회전은 화살표 둘로(서로 닿지 않게), 아주 붙어 있으면 하나로, 멀면 하나만 */
    @Test fun twoArrows() {
        fun u(g: Double) = route(line(0.0 to 0.0, 0.0 to 200.0, -g to 200.0, -g to 0.0), ins(0, 0), ins(-2, 1), ins(-2, 2), ins(4, 3)).let { RouteView.turnArrows(it, it.instructions[1]) }
        val two = u(50.0); assertEquals(2, two.size); assertEquals(270.0, two[0].second, 1.0); assertEquals(180.0, two[1].second, 1.0); assertTrue(Route.dist(two[0].first.last(), two[1].first.first()) in 2.0..6.0)
        val one = u(15.0); assertEquals(1, one.size); assertEquals(180.0, one[0].second, 1.0); assertEquals(1, u(300.0).size)
    }
    /** 길 이름표: 길게 달리는 길만, 말풍선에 적힌 길은 빼고, 이어진 같은 길은 하나로 */
    @Test fun roadTagsOnRoute() {
        val c = line(0.0 to 0.0, 0.0 to 1000.0, 0.0 to 2000.0, 0.0 to 6000.0, 2000.0 to 6000.0, 2300.0 to 6000.0)
        val r = Route(c, emptyList(), emptyList(), listOf(Triple(0, 1, "대학로"), Triple(1, 2, "대학로"), Triple(2, 3, "한밭대로"), Triple(3, 4, "둔산로"), Triple(4, 5, "샛길")))
        val t = RouteView.roadTags(r, "한밭대로"); assertEquals(setOf("대학로", "둔산로"), t.map { it.first }.toSet())
        assertTrue(Route.dist(t.first { it.first == "대학로" }.second, p(0.0, 1000.0)) < 5); assertEquals(1, RouteView.roadTags(r, "", 1).size)
        assertTrue(Route.dist(RouteView.pointAt(r, 1e9), c.last()) < 1); assertTrue(Route.dist(RouteView.pointAt(r, 0.0), c.first()) < 1)
    }
    @Test fun noSecondArrowWhenStraight() {
        val r = route(line(0.0 to 0.0, 0.0 to 200.0, 60.0 to 200.0, 300.0 to 215.0), ins(0, 0), ins(2, 1), ins(7, 2), ins(4, 3)); assertEquals(1, RouteView.turnArrows(r, r.instructions[1]).size)
    }
}
