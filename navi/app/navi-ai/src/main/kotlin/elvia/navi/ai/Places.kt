package elvia.navi.ai

import java.io.File

data class Place(val name: String, val lat: Double, val lon: Double, val address: String = "")

data class Trip(val dest: Place, val epochMs: Long, val weekday: Int, val hour: Int)

/**
 * 집·회사·즐겨찾기·최근 목적지 저장소 (기기 안 파일 하나, 인터넷 불필요).
 * 최근 목적지는 같은 곳이면 맨 위로 올리고 최대 50곳만 유지한다.
 * 외부 지도 API 검색 결과의 장소 정보는 약관상 저장하지 않는다 → 사용자가 저장을 누른 장소는
 * 사용자가 확정한 좌표(현재 위치·지도 선택)만 기록한다.
 */
class PlaceStore(private val file: File? = null) {
    val favorites = LinkedHashMap<String, Place>()
    val recents = ArrayList<Place>()
    val trips = ArrayList<Trip>()

    /** 0.2.49 직접 친 검색어 (낱말, 시각), 최근 순 10개 */
    val words = ArrayList<Pair<String, Long>>()

    init { load() }

    fun setFavorite(key: String, p: Place) { favorites[key] = p; save() }
    fun favorite(key: String): Place? = favorites[key] ?: favorites.entries.firstOrNull { key in it.key || it.key in key }?.value

    fun addRecent(p: Place, nowMs: Long, weekday: Int, hour: Int) {
        recents.removeAll { near(it, p) }
        recents.add(0, p)
        while (recents.size > 50) recents.removeAt(recents.size - 1)
        trips += Trip(p, nowMs, weekday, hour)
        while (trips.size > 500) trips.removeAt(0)
        save()
    }

    fun removeFavorite(key: String) { if (favorites.remove(key) != null) save() }
    /** 목록에서만 지움 (자주 가는 곳을 배우는 기록은 그대로) */
    fun removeRecent(lat: Double, lon: Double) { if (recents.removeAll { near(it, Place("", lat, lon)) }) save() }
    fun addWord(w: String, nowMs: Long) { val x = w.trim(); if (x.isEmpty()) return; words.removeAll { it.first == x }; words.add(0, x to nowMs); while (words.size > 10) words.removeAt(words.size - 1); save() }
    fun removeWord(w: String) { if (words.removeAll { it.first == w }) save() }
    /** 마지막으로 그곳을 고른 때. 모르면 0 */
    fun lastTime(p: Place): Long = trips.lastOrNull { near(it.dest, p) }?.epochMs ?: 0L
    /** 최근 장소와 검색어를 시간순으로 섞음: (장소 또는 null, 검색어 또는 빈 글, 시각) */
    fun history(n: Int): List<Triple<Place?, String, Long>> = (recents.map { Triple<Place?, String, Long>(it, "", lastTime(it)) } + words.map { Triple<Place?, String, Long>(null, it.first, it.second) }).sortedByDescending { it.third }.take(n)

    private fun near(a: Place, b: Place) = Math.abs(a.lat - b.lat) < 0.0005 && Math.abs(a.lon - b.lon) < 0.0005

    // ---- 아주 작은 직렬화 (외부 라이브러리 없이) ----
    private fun enc(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
    private fun dec(s: String) = s.replace("\\n", "\n").replace("\\t", "\t").replace("\\\\", "\\")
    private fun line(p: Place) = listOf(enc(p.name), p.lat.toString(), p.lon.toString(), enc(p.address)).joinToString("\t")
    private fun place(c: List<String>, o: Int) = Place(dec(c[o]), c[o + 1].toDouble(), c[o + 2].toDouble(), dec(c.getOrElse(o + 3) { "" }))

    fun save() {
        val f = file ?: return
        val sb = StringBuilder("ELVIA_PLACES 1\n")
        favorites.forEach { (k, p) -> sb.append("F\t").append(enc(k)).append('\t').append(line(p)).append('\n') }
        recents.forEach { sb.append("R\t").append(line(it)).append('\n') }
        trips.forEach { sb.append("T\t${it.epochMs}\t${it.weekday}\t${it.hour}\t").append(line(it.dest)).append('\n') }
        words.forEach { (w, t) -> sb.append("Q\t$t\t").append(enc(w)).append('\n') }
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".tmp"); tmp.writeText(sb.toString()); tmp.renameTo(f)   // 쓰다 꺼져도 깨지지 않게
    }

    private fun load() {
        val f = file ?: return
        if (!f.exists()) return
        f.readLines().drop(1).forEach { l ->
            val c = l.split('\t')
            runCatching {
                when (c[0]) {
                    "F" -> favorites[dec(c[1])] = place(c, 2)
                    "R" -> recents += place(c, 1)
                    "Q" -> words += dec(c[2]) to c[1].toLong()
                    "T" -> trips += Trip(place(c, 4), c[1].toLong(), c[2].toInt(), c[3].toInt())
                }
            }
        }
    }
}

/**
 * 사용자 습관 학습: 요일·시간대별로 자주 간 목적지를 세어, 출발할 때 먼저 제안한다.
 * 예) 평일 아침 8시에 시동 → "회사로 안내할까요?"
 */
class HabitModel(private val store: PlaceStore) {
    fun suggest(weekday: Int, hour: Int, minTrips: Int = 3): Place? {
        val weekdayGroup = weekday in 1..5
        val scored = store.trips
            .filter { (it.weekday in 1..5) == weekdayGroup && Math.abs(it.hour - hour) <= 1 }
            .groupBy { "%.3f,%.3f".format(it.dest.lat, it.dest.lon) }
            .maxByOrNull { it.value.size } ?: return null
        if (scored.value.size < minTrips) return null
        val share = scored.value.size.toDouble() / store.trips.count { (it.weekday in 1..5) == weekdayGroup && Math.abs(it.hour - hour) <= 1 }
        return if (share >= 0.6) scored.value.last().dest else null
    }
}
