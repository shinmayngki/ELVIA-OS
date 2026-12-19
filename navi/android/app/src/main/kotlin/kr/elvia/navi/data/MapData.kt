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

    /** progress(라벨, 받은 바이트, 전체 바이트) */
    private var lastProg = 0L
    fun download(progress: (String, Long, Long) -> Unit): Boolean {
        val rel = runCatching {
            val c = URL("https://api.github.com/repos/shinmayngki/ELVIA-OS/releases?per_page=100").openConnection() as HttpURLConnection
            c.setRequestProperty("Accept", "application/vnd.github+json"); c.connectTimeout = 8000; c.readTimeout = 15000
            JSONArray(c.inputStream.bufferedReader().readText())
        }.getOrElse { Log.w("ELVIA", "release list failed: $it"); return false }
        for (it in missing() + missingOptional()) {
            var url: String? = null; var size = 0L; var bestTag = ""
            for (i in 0 until rel.length()) {
                val r = rel.getJSONObject(i); val tag = r.optString("tag_name"); if (!tag.startsWith(it.prefix) || tag <= bestTag) continue
                val assets = r.getJSONArray("assets")
                for (k in 0 until assets.length()) { val a = assets.getJSONObject(k)
                    if (a.optString("name") == it.file) { url = a.optString("browser_download_url"); size = a.optLong("size"); bestTag = tag } }
            }
            if (url == null) { Log.w("ELVIA", "no release for ${it.file}"); if (it.optional) continue else return false }
            val part = File(dir, it.file + ".part")
            // 이어받기는 같은 릴리스일 때만: 새 릴리스로 바뀌었거나 크기가 안 맞으면 처음부터 (섞이면 파일이 깨짐)
            val tagFile = File(dir, it.file + ".part.tag")
            if (part.exists() && (part.length() > size || runCatching { tagFile.readText() }.getOrNull() != bestTag)) part.delete()
            runCatching { tagFile.writeText(bestTag) }
            var tries = 0
            while (part.length() < size && tries++ < 8) {
                runCatching {
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.instanceFollowRedirects = true; c.connectTimeout = 10000; c.readTimeout = 30000
                    if (part.length() > 0) c.setRequestProperty("Range", "bytes=${part.length()}-")
                    val resume = c.responseCode == 206
                    RandomAccessFile(part, "rw").use { raf ->
                        if (!resume) raf.setLength(0)
                        raf.seek(raf.length()); val buf = ByteArray(1 shl 16)
                        c.inputStream.use { inp -> while (true) { val n = inp.read(buf); if (n < 0) break; raf.write(buf, 0, n)
                            val now = System.currentTimeMillis(); if (now - lastProg > 400) { lastProg = now; progress(it.label, raf.length(), size) } } }   // 화면 갱신은 0.4초마다만
                    }
                }.onFailure { e -> Log.w("ELVIA", "download ${it.file} retry: $e"); Thread.sleep(2000) }
            }
            if (part.length() != size) { if (it.optional) continue else return false }
            part.renameTo(File(dir, it.file)); tagFile.delete(); Log.i("ELVIA", "downloaded ${it.file} ($bestTag)")
        }
        return true
    }
}
