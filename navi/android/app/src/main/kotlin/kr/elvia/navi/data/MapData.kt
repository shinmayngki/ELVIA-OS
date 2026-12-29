package kr.elvia.navi.data

import android.util.Log
import org.json.JSONArray
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/**
 * 처음 실행할 때 지도 데이터 받기 (GitHub 공개 Release 에서, 끊기면 이어받기).
 *   지도 korea.pmtiles · 가게 kr-stores.pmtiles · 단속카메라 kr-cameras.geojson · 도로망 kr-roads.elvg
 * 0.2.11: 받은 릴리스 이름을 '<파일>.tag'에 적어 두고, 더 새 릴리스가 나오면 갱신한다(updates/fetch).
 *   새 파일은 '<파일>.next'로 다 받은 뒤에만 바꿔 끼우므로, 받다가 끊겨도 쓰던 파일은 그대로 남는다.
 */
class MapData(private val dir: File) {
    /** optional: 없어도 앱이 동작(받기 화면을 띄우지 않음), 받을 수 있으면 함께 받음 */
    data class Item(val prefix: String, val file: String, val label: String, val optional: Boolean = false)
    val items = listOf(
        Item("navi-tiles-", "korea.pmtiles", "지도"), Item("navi-stores-", "kr-stores.pmtiles", "가게 정보"),
        Item("navi-cameras-", "kr-cameras.geojson", "단속카메라"), Item("navi-graph-", "kr-roads.elvg", "도로망(경로 계산)"),
        Item("navi-graph-", "kr-poi.tsv", "주유소·주차장"),
        Item("navi-safety-", "kr-rest.tsv", "휴게소·졸음쉼터", optional = true), Item("navi-safety-", "kr-zones.tsv", "보호구역", optional = true), Item("navi-safety-", "kr-places.tsv", "장소 이름 검색", optional = true),
    )
    fun missing() = items.filter { !it.optional && !File(dir, it.file).exists() }
    fun missingOptional() = items.filter { it.optional && !File(dir, it.file).exists() }
    fun ready() = missing().isEmpty()

    /** 릴리스에 올라온 파일 하나: 내려받을 주소·크기·릴리스 이름(tag) */
    data class Remote(val item: Item, val url: String, val size: Long, val tag: String, val sumsUrl: String? = null)
    fun releases(): JSONArray? = runCatching {
        val c = URL("https://api.github.com/repos/shinmayngki/ELVIA-OS/releases?per_page=100").openConnection() as HttpURLConnection
        c.setRequestProperty("Accept", "application/vnd.github+json"); c.connectTimeout = 8000; c.readTimeout = 15000
        JSONArray(c.inputStream.bufferedReader().readText())
    }.getOrElse { Log.w("ELVIA", "release list failed: $it"); null }
    /** 그 파일이 들어 있는 가장 새 릴리스 (tag 이름은 navi-cameras-20261201 처럼 날짜 순) */
    fun latest(rel: JSONArray, it: Item): Remote? {
        var best: Remote? = null
        for (i in 0 until rel.length()) {
            val r = rel.getJSONObject(i); val tag = r.optString("tag_name")
            if (!tag.startsWith(it.prefix) || r.optBoolean("draft") || (best != null && tag <= best.tag)) continue
            val assets = r.optJSONArray("assets") ?: continue
            var sums: String? = null
            for (k in 0 until assets.length()) { val a = assets.getJSONObject(k); if (a.optString("name") == "SHA256SUMS.txt") sums = a.optString("browser_download_url") }
            for (k in 0 until assets.length()) { val a = assets.getJSONObject(k)
                if (a.optString("name") == it.file && a.optLong("size") > 0) best = Remote(it, a.optString("browser_download_url"), a.optLong("size"), tag, sums) }
        }
        return best
    }
    private fun tagOf(f: String) = File(dir, "$f.tag")
    /** 받아 둔 파일의 릴리스 이름. 예전 버전이 받아 이름이 없으면 null. */
    fun installedTag(it: Item): String? = runCatching { tagOf(it.file).readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }

    /**
     * 0.2.11: 이미 받은 파일 중 더 새 릴리스가 있는 것. 예전 버전이 받아 릴리스 이름이 없으면 크기로 비교하고,
     * 크기가 같으면 그 릴리스로 보고 이름만 적어 둔다(다음부터 이름으로 비교). 이미 받아 둔 '.next'(다음 실행에 적용)는 다시 받지 않는다.
     */
    fun updates(rel: JSONArray): List<Remote> = items.mapNotNull { it ->
        val f = File(dir, it.file); if (!f.exists()) return@mapNotNull null
        val r = latest(rel, it) ?: return@mapNotNull null
        if (runCatching { File(dir, it.file + ".next.tag").readText().trim() }.getOrNull() == r.tag && File(dir, it.file + ".next").length() == r.size) return@mapNotNull null
        val have = installedTag(it)
        when {
            have == null && f.length() == r.size -> { runCatching { tagOf(it.file).writeText(r.tag) }; null }
            have == null -> r
            r.tag > have -> r
            else -> null
        }
    }
    /** 큰 파일(지도·도로망)은 와이파이에서만 저절로 받는다 */
    fun big(r: Remote) = r.size > 50_000_000L
    /** 릴리스 이름 끝의 날짜(navi-tiles-20261220) → 1970년부터의 날 수. 날짜가 없으면 null */
    fun tagDay(tag: String?): Long? = tag?.substringAfterLast('-')?.takeIf { it.length == 8 && it.all(Char::isDigit) }?.let {
        runCatching { java.time.LocalDate.of(it.substring(0, 4).toInt(), it.substring(4, 6).toInt(), it.substring(6).toInt()).toEpochDay() }.getOrNull() }
    /**
     * 0.2.13 큰 파일은 받아 둔 것보다 30일 이상 새것일 때만 저절로 받는다 (지도는 매주 새로 만들어져 와이파이만 잡히면 350MB를 매주 받았음).
     * 받아 둔 날짜를 모르면(예전 버전이 받음) 받는다.
     */
    fun worthIt(r: Remote): Boolean {
        if (!big(r)) return true
        val have = tagDay(installedTag(r.item)) ?: return true
        val new = tagDay(r.tag) ?: return true
        return new - have >= 30
    }

    /** 릴리스의 SHA256SUMS.txt 에서 그 파일의 값. 목록이 없거나 그 파일이 없으면 null(검사 안 함) */
    private fun expectedSha(r: Remote): String? = r.sumsUrl?.let { u ->
        runCatching {
            val c = URL(u).openConnection() as HttpURLConnection; c.instanceFollowRedirects = true; c.connectTimeout = 8000; c.readTimeout = 15000
            c.inputStream.bufferedReader().readLines().map { it.trim().split(Regex("\\s+")) }
                .firstOrNull { it.size >= 2 && it.last().removePrefix("*").substringAfterLast('/') == r.item.file }?.first()?.lowercase()
        }.getOrNull() }
    private fun sha256(f: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256"); val buf = ByteArray(1 shl 16)
        f.inputStream().use { inp -> while (true) { val n = inp.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
    /** 0.2.13 다 받은 파일이 릴리스의 검증 값과 같은지. 다르면 지우고 false (다음에 처음부터 다시 받음). 검증 값이 없으면 true. */
    fun verify(r: Remote, f: File): Boolean {
        val want = expectedSha(r) ?: return true
        val got = runCatching { sha256(f) }.getOrNull()
        if (got == want) { Log.i("ELVIA", "sha256 ok ${r.item.file}"); return true }
        Log.w("ELVIA", "sha256 mismatch ${r.item.file}: $got != $want — deleted"); f.delete(); return false
    }

    /**
     * 새 파일을 '<파일>.next'로 끝까지 받는다(끊기면 이어받기). now=true 이면 바로 바꿔 끼우고(작은 파일),
     * 아니면 다음 실행 때 applyPending()이 바꿔 끼운다(지도처럼 쓰는 중인 파일).
     */
    fun fetch(r: Remote, now: Boolean, progress: (String, Long, Long) -> Unit): Boolean {
        val next = File(dir, r.item.file + ".next")
        if (!fetchTo(r.url, r.size, r.tag, next, r.item.label, progress)) return false
        if (!verify(r, next)) return false
        runCatching { File(dir, r.item.file + ".next.tag").writeText(r.tag) }
        return if (now) swap(r.item.file) else true
    }
    private fun swap(file: String): Boolean {
        val next = File(dir, "$file.next"); val tag = runCatching { File(dir, "$file.next.tag").readText().trim() }.getOrNull() ?: return false
        if (!next.exists()) return false
        // 0.2.16 도로망은 옛 파일을 한 번 남겨 둠: 새 파일을 못 읽으면 되돌림(restorePrev)
        if (file.endsWith(".elvg") && File(dir, file).exists()) { File(dir, "$file.prev").delete(); File(dir, file).renameTo(File(dir, "$file.prev")); runCatching { tagOf(file).copyTo(File(dir, "$file.prev.tag"), true) } }
        val ok = next.renameTo(File(dir, file))   // 같은 폴더 안 이름 바꾸기 = 한 번에 바뀜(쓰던 쪽은 옛 파일을 끝까지 읽음)
        if (ok) { runCatching { tagOf(file).writeText(tag) }; File(dir, "$file.next.tag").delete(); Log.i("ELVIA", "data updated $file → $tag") }
        return ok
    }
    /** 새 파일을 읽지 못했을 때 바로 앞 파일로 되돌림. 남겨 둔 것이 없으면 false */
    fun restorePrev(file: String): Boolean {
        val prev = File(dir, "$file.prev"); if (!prev.exists()) return false
        File(dir, file).delete(); val ok = prev.renameTo(File(dir, file))
        if (ok) runCatching { val t = File(dir, "$file.prev.tag"); if (t.exists()) t.copyTo(tagOf(file), true) else tagOf(file).delete(); t.delete() }
        return ok
    }
    /** 새 파일이 잘 읽혔으면 남겨 둔 옛 파일을 지움 */
    fun dropPrev(file: String) { File(dir, "$file.prev").delete(); File(dir, "$file.prev.tag").delete() }

    /** 앱 시작 때(아직 아무 파일도 열기 전): 다 받아 둔 새 파일로 바꿔 끼움. 바꾼 이름들. */
    fun applyPending(): List<String> = items.filter { File(dir, it.file + ".next").exists() && File(dir, it.file + ".next.tag").exists() }
        .filter { swap(it.file) }.map { it.label }

    /** progress(라벨, 받은 바이트, 전체 바이트) */
    private var lastProg = 0L
    fun download(progress: (String, Long, Long) -> Unit): Boolean {
        val rel = releases() ?: return false
        for (it in missing() + missingOptional()) {
            val r = latest(rel, it)
            if (r == null) { Log.w("ELVIA", "no release for ${it.file}"); if (it.optional) continue else return false }
            if (!fetchTo(r.url, r.size, r.tag, File(dir, it.file + ".part"), it.label, progress)) { if (it.optional) continue else return false }
            if (!verify(r, File(dir, it.file + ".part"))) { if (it.optional) continue else return false }
            File(dir, it.file + ".part").renameTo(File(dir, it.file)); runCatching { tagOf(it.file).writeText(r.tag) }; Log.i("ELVIA", "downloaded ${it.file} (${r.tag})")
        }
        return true
    }

    /** url 을 part 파일로 size 바이트까지 받음(같은 릴리스일 때만 이어받기). 성공하면 true. */
    private fun fetchTo(url: String, size: Long, bestTag: String, part: File, label: String, progress: (String, Long, Long) -> Unit): Boolean {
        run {
            // 이어받기는 같은 릴리스일 때만: 새 릴리스로 바뀌었거나 크기가 안 맞으면 처음부터 (섞이면 파일이 깨짐)
            val tagFile = File(part.path + ".tag.part")
            if (part.exists() && (part.length() > size || runCatching { tagFile.readText() }.getOrNull() != bestTag)) part.delete()
            runCatching { tagFile.writeText(bestTag) }
            var tries = 0
            while (part.length() < size && tries++ < 8) {
                runCatching {
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.instanceFollowRedirects = true; c.connectTimeout = 10000; c.readTimeout = 30000
                    if (part.length() > 0) c.setRequestProperty("Range", "bytes=${part.length()}-")
                    val code = c.responseCode; val resume = code == 206
                    if (code != 200 && code != 206) throw java.io.IOException("HTTP $code")   // 0.2.16: 서버 오류인데 받던 파일을 지우고 처음부터 받던 것
                    RandomAccessFile(part, "rw").use { raf ->
                        if (!resume) raf.setLength(0)
                        raf.seek(raf.length()); val buf = ByteArray(1 shl 16)
                        c.inputStream.use { inp -> while (true) { val n = inp.read(buf); if (n < 0) break; raf.write(buf, 0, n)
                            val now = System.currentTimeMillis(); if (now - lastProg > 400) { lastProg = now; progress(label, raf.length(), size) } } }   // 화면 갱신은 0.4초마다만
                    }
                }.onFailure { e -> Log.w("ELVIA", "download ${part.name} retry: $e"); Thread.sleep(2000) }
            }
            if (part.length() != size) return false
            tagFile.delete()
        }
        return true
    }
}
