package kr.elvia.navi.data

import android.util.Log
import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * 기기 안의 지도 파일(.pmtiles)을 지도 엔진에 부분 읽기(Range)로 넘겨 주는 아주 작은 서버.
 * 127.0.0.1 에서만 열리고 밖에서는 접근할 수 없다. 인터넷 없이 동작.
 */
class LocalTileServer(private val dir: File, private val assets: android.content.res.AssetManager? = null) {
    private val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
    val port: Int get() = server.localPort
    @Volatile private var served = 0
    fun url(name: String) = "http://127.0.0.1:$port/$name"

    fun start(): LocalTileServer {
        thread(name = "elvia-tiles", isDaemon = true) {
            while (!server.isClosed) {
                val s = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { handle(s) }.onFailure { Log.w("ELVIA", "tile server: $it") }; runCatching { s.close() } }
            }
        }
        Log.i("ELVIA", "tile server on $port")
        return this
    }

    private fun handle(s: Socket) {
        s.soTimeout = 15000
        val inp = s.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        while (true) {
            val req = inp.readLine() ?: return
            if (req.isBlank()) continue
            var range: String? = null
            while (true) { val h = inp.readLine() ?: return; if (h.isEmpty()) break; if (h.startsWith("Range:", true)) range = h.substringAfter(':').trim() }
            val name = req.split(" ").getOrNull(1)?.trimStart('/')?.substringBefore('?') ?: return
            val out = s.getOutputStream()
            // 글자 모양(글리프): 앱에 넣어 둔 것을 줌 → 인터넷 없이도 숫자·영문 라벨이 나옴
            if (name.startsWith("glyphs/")) {
                val path = java.net.URLDecoder.decode(name, "UTF-8")
                val bytes = if (path.contains("..")) null else runCatching { assets?.open(path)?.use { it.readBytes() } }.getOrNull()
                if (bytes == null) out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray())
                else { out.write("HTTP/1.1 200 OK\r\nContent-Type: application/x-protobuf\r\nCache-Control: public, max-age=31536000, immutable\r\nContent-Length: ${bytes.size}\r\nConnection: keep-alive\r\n\r\n".toByteArray()); out.write(bytes) }
                out.flush(); continue
            }
            val f = File(dir, name)
            if (!f.isFile || name.contains("..")) { out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray()); out.flush(); continue }
            val len = f.length()
            var a = 0L; var b = len - 1
            range?.removePrefix("bytes=")?.split("-")?.let { p -> a = p[0].toLongOrNull() ?: 0; b = p.getOrNull(1)?.toLongOrNull()?.coerceAtMost(len - 1) ?: (len - 1) }
            val n = (b - a + 1).coerceAtLeast(0)
            if (served++ < 40) Log.i("ELVIA", "TILEREQ $name $range -> $n")
            val head = if (range != null) "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes $a-$b/$len\r\n" else "HTTP/1.1 200 OK\r\n"
            out.write("${head}Content-Type: application/octet-stream\r\nCache-Control: public, max-age=31536000, immutable\r\nAccept-Ranges: bytes\r\nContent-Length: $n\r\nConnection: keep-alive\r\n\r\n".toByteArray())
            RandomAccessFile(f, "r").use { raf ->
                raf.seek(a); val buf = ByteArray(65536); var left = n
                while (left > 0) { val r = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt()); if (r <= 0) break; out.write(buf, 0, r); left -= r }
            }
            out.flush()
        }
    }

    fun stop() = runCatching { server.close() }
}
