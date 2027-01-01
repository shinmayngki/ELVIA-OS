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
    private val server = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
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
        // 0.2.46 머리말과 본문을 나눠 보내면 앞 조각의 수신 확인을 기다리느라 지도 조각마다 0.04초씩 늦었다 → 기다리지 않고, 되도록 한 번에 보낸다
        s.tcpNoDelay = true
        val open = HashMap<String, Opened>()   // 연결이 살아 있는 동안 파일을 열어 둠 (조각마다 다시 열지 않음)
        try { talk(s, open) } finally { open.values.forEach { runCatching { it.raf.close() } } }
    }
    private class Opened(val raf: RandomAccessFile, val len: Long, val stamp: Long)
    private fun opened(f: File, name: String, open: HashMap<String, Opened>): Opened {
        val len = f.length(); val at = f.lastModified()
        open[name]?.let { if (it.len == len && it.stamp == at) return it; runCatching { it.raf.close() } }   // 지도를 새로 받았으면 다시 엶
        return Opened(RandomAccessFile(f, "r"), len, at).also { open[name] = it }
    }
    private fun talk(s: Socket, open: HashMap<String, Opened>) {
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
                else out.write("HTTP/1.1 200 OK\r\nContent-Type: application/x-protobuf\r\nCache-Control: public, max-age=31536000, immutable\r\nContent-Length: ${bytes.size}\r\nConnection: keep-alive\r\n\r\n".toByteArray() + bytes)
                out.flush(); continue
            }
            val f = File(dir, name)
            if (!f.isFile || name.contains("..")) { out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray()); out.flush(); continue }
            val file = opened(f, name, open); val len = file.len
            var a = 0L; var b = len - 1
            range?.removePrefix("bytes=")?.split("-")?.let { p -> a = p[0].toLongOrNull() ?: 0; b = p.getOrNull(1)?.toLongOrNull()?.coerceAtMost(len - 1) ?: (len - 1) }
            val n = (b - a + 1).coerceAtLeast(0)
            if (served++ < 40) Log.i("ELVIA", "TILEREQ $name $range -> $n")
            val head = if (range != null) "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes $a-$b/$len\r\n" else "HTTP/1.1 200 OK\r\n"
            val h = "${head}Content-Type: application/octet-stream\r\nCache-Control: public, max-age=31536000, immutable\r\nAccept-Ranges: bytes\r\nContent-Length: $n\r\nConnection: keep-alive\r\n\r\n".toByteArray()
            val buf = ByteArray(minOf(n + h.size, CHUNK).toInt().coerceAtLeast(h.size)); System.arraycopy(h, 0, buf, 0, h.size)
            file.raf.seek(a); var fill = h.size; var left = n
            while (true) {
                while (left > 0 && fill < buf.size) { val r = file.raf.read(buf, fill, minOf((buf.size - fill).toLong(), left).toInt()); if (r <= 0) return; fill += r; left -= r }   // 파일이 짧아졌으면 연결을 끊어 다시 받게
                out.write(buf, 0, fill); fill = 0
                if (left <= 0) break
            }
            out.flush()
        }
    }

    fun stop() = runCatching { server.close() }
    private companion object { const val CHUNK = 262144L }
}
