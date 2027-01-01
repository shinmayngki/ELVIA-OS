package elvia.navi.ai

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.File

/** 0.2.49 최근 검색: 장소와 검색어를 섞어 보여 주고 하나씩 지움 */
class HistoryTest {
    @Test fun mixAndDelete() {
        val f = File.createTempFile("places", ".txt"); f.delete(); val s = PlaceStore(f)
        s.addRecent(Place("가역", 36.1, 127.1), 1000, 1, 9); s.addWord(" 맛집 ", 2000); s.addRecent(Place("나공원", 36.2, 127.2), 3000, 1, 9); s.addWord("맛집", 2500); s.addWord("", 9000)
        val h = PlaceStore(f).history(10); assertEquals(listOf("나공원", "맛집", "가역"), h.map { it.first?.name ?: it.second }); assertEquals(2500L, h[1].third)
        val t = PlaceStore(f); t.removeRecent(36.2, 127.2); t.removeWord("맛집"); val u = PlaceStore(f); assertEquals(listOf("가역"), u.history(10).map { it.first?.name }); assertEquals(2, u.trips.size)
        u.setFavorite("집밥", Place("집밥", 36.3, 127.3)); u.removeFavorite("집밥"); assertNull(PlaceStore(f).favorites["집밥"]); f.delete()
    }
}
