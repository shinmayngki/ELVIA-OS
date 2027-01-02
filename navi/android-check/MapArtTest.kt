import android.app.Application
import android.graphics.Bitmap
import elvia.navi.guidance.RouteView
import elvia.navi.routing.*
import kr.elvia.navi.map.MapArt
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 경로 비교 지도 그림: 실제 길찾기 결과와 앱이 쓰는 말풍선·핀 그림을 파일로 내보냄 (그리기는 maplibre 웹판으로) */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [35], application = Application::class)
class MapArtTest {
    @Test fun y49art() {
        val f = File("/tmp/claude-0/s/133659060920/scratchpad/mm/capital.elvg"); assumeTrue(f.exists()); val out = File("/tmp/claude-0/s/133659060920/scratchpad/mapv/site/cmp").apply { mkdirs() }
        val r = Router(RoadGraph(f)); val art = MapArt(1.5f, 240)
        fun png(b: Bitmap, n: String) = File(out, "$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        png(art.pin("출발", 0xFF14A56F.toInt()), "pin-go"); png(art.pin("도착", 0xFFE5484D.toInt()), "pin-end"); png(art.chev(), "chev"); for (i in 1..6) png(art.mark(i, i == 1), "mark-$i")
        for ((n, p) in mapOf("a" to doubleArrayOf(37.5665, 126.9780, 37.5133, 127.1002), "b" to doubleArrayOf(37.5547, 126.9707, 37.5796, 126.9770), "c" to doubleArrayOf(37.2636, 127.0286, 37.5547, 126.9707))) {
            val l = ArrayList<Pair<String, elvia.navi.guidance.Route>>()
            for (m in listOf(RouteMode.RECOMMEND, RouteMode.MAIN_ROAD, RouteMode.SHORTEST) + RouteMode.values().filter { !it.own }) { val x = r.route(p[0], p[1], p[2], p[3], mode = m) ?: continue
                if (l.none { RouteView.same(it.second, x) }) l += (if (l.isEmpty()) "실시간 추천" else m.label) to x }
            val at = RouteView.bubbles(l.map { it.second.coords }); assertTrue(at.all { it != null })
            val js = l.indices.joinToString(",", "[", "]") { i -> val (nm, x) = l[i]; val t = (x.totalTimeS + 30) / 60; png(art.bubble(nm, if (t >= 60) "${t / 60}시간 ${t % 60}분" else "${t}분", i == 0, RouteView.mainRoad(x, l[0].second)), "$n-$i")
                """{"c":[${x.coords.joinToString(",") { "[${it.lon},${it.lat}]" }}],"b":[${at[i]!!.lon},${at[i]!!.lat}],"m":${x.length}}""" }
            png(art.turnTip(), "turn-tip")
            png(art.spot("bump"), "spot-bump"); png(art.spot("rail"), "spot-rail"); val tg = RouteView.roadTags(l[0].second, RouteView.mainRoad(l[0].second)); tg.forEachIndexed { i, q -> png(art.tag(q.first), "$n-tag-$i") }
            File(out, "$n-tags.json").writeText("[" + tg.joinToString(",") { "[${it.second.lon},${it.second.lat}]" } + "]")
            l.map { it.second }.firstNotNullOfOrNull { x -> x.instructions.filter { it.isTurn }.map { RouteView.turnArrows(x, it) }.firstOrNull { it.size == 2 }?.let { x to it } }?.let { (x, t) ->
                File(out, "$n-turn.json").writeText("""{"c":[${x.coords.joinToString(",") { "[${it.lon},${it.lat}]" }}],"t":[${t.joinToString(",") { (p, b) -> """{"b":$b,"c":[${p.joinToString(",") { "[${it.lon},${it.lat}]" }}]}""" }}]}""") }
            File(out, "$n.json").writeText(js); println("$n routes ${l.size}")
        }
    }
}
