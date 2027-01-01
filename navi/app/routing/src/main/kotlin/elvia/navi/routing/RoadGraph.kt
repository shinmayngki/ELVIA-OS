package elvia.navi.routing

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.IntBuffer
import java.nio.LongBuffer
import java.nio.channels.FileChannel
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sqrt

/** build_graph.py 가 만든 한국 도로망(.elvg)을 메모리 매핑으로 읽는다 (복사 없이 바로 사용). */
class RoadGraph(file: File) {
    private val buf: ByteBuffer
    val nodeCount: Int; val edgeCount: Int
    private val nShape: Int; private val nNames: Int; private val nRestr: Int; private val nCells: Int; private val nItems: Int
    private val nodes: IntBuffer; private val firstOut: IntBuffer; private val edgeBase: Int
    private val shape: IntBuffer; private val nameOff: IntBuffer; private val nameBase: Int
    private val restr: IntBuffer; private val cellKeys: LongBuffer; private val cellStart: IntBuffer; private val cellItems: IntBuffer
    val version: Int
    /** 버전 2: 간선마다 출발노드·처음/마지막 방향을 파일에서 바로 읽음 (계산·메모리 없음) */
    private var srcBuf: IntBuffer? = null; private var bOut: java.nio.ShortBuffer? = null; private var bIn: java.nio.ShortBuffer? = null
    /** 회전 제한: (들어온 간선 → 금지 간선들), (들어온 간선 → 반드시 갈 간선) */
    val banned = HashMap<Int, IntArray>(); val only = HashMap<Int, Int>()

    init {
        val ch = RandomAccessFile(file, "r").channel
        buf = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size()).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4); buf.get(magic); require(String(magic) == "ELVG") { "도로망 파일이 아님" }
        val h = IntArray(8) { buf.getInt(4 + it * 4) }
        version = h[0]; nodeCount = h[1]; edgeCount = h[2]; nShape = h[3]; nNames = h[4]; nRestr = h[5]; nCells = h[6]; nItems = h[7]
        var p = 36
        fun ints(n: Int): IntBuffer { val b = slice(p, n * 4).asIntBuffer(); p += n * 4; return b }
        nodes = ints(nodeCount * 2); firstOut = ints(nodeCount + 1)
        edgeBase = p; p += edgeCount * EDGE
        shape = ints(nShape * 2); nameOff = ints(nNames + 1); nameBase = p; p += nameOff.get(nNames)
        restr = ints(nRestr * 4)
        cellKeys = slice(p, nCells * 8).asLongBuffer(); p += nCells * 8
        cellStart = ints(nCells + 1); cellItems = ints(nItems)
        if (version >= 2) {
            srcBuf = ints(edgeCount)
            bOut = slice(p, edgeCount * 2).asShortBuffer(); p += edgeCount * 2
            bIn = slice(p, edgeCount * 2).asShortBuffer(); p += edgeCount * 2
        }
        val ban = HashMap<Int, MutableList<Int>>()
        for (i in 0 until nRestr) {
            val a = restr.get(i * 4); val b = restr.get(i * 4 + 1); val kind = restr.get(i * 4 + 3)
            if (kind == 0) ban.getOrPut(a) { ArrayList() }.add(b) else only[a] = b
        }
        ban.forEach { (k, v) -> banned[k] = v.toIntArray() }
    }

    private fun slice(pos: Int, len: Int): ByteBuffer {
        val d = buf.duplicate().order(ByteOrder.LITTLE_ENDIAN); d.position(pos); d.limit(pos + len)
        return d.slice().order(ByteOrder.LITTLE_ENDIAN)
    }

    fun lat(n: Int) = nodes.get(n * 2) * 1e-7
    fun lon(n: Int) = nodes.get(n * 2 + 1) * 1e-7
    fun firstEdge(n: Int) = firstOut.get(n)
    fun lastEdge(n: Int) = firstOut.get(n + 1)
    fun target(e: Int) = buf.getInt(edgeBase + e * EDGE)
    fun lengthM(e: Int) = buf.getInt(edgeBase + e * EDGE + 4) / 100.0
    fun speedKmh(e: Int) = buf.get(edgeBase + e * EDGE + 8).toInt() and 0xFF
    fun roadClass(e: Int) = buf.get(edgeBase + e * EDGE + 9).toInt() and 0xFF
    fun flags(e: Int) = buf.get(edgeBase + e * EDGE + 10).toInt() and 0xFF
    fun nameIdx(e: Int) = buf.getInt(edgeBase + e * EDGE + 12)
    private fun shapeStart(e: Int) = buf.getInt(edgeBase + e * EDGE + 16)
    private fun shapeCount(e: Int) = buf.getInt(edgeBase + e * EDGE + 20)
    fun wayId(e: Int) = buf.getInt(edgeBase + e * EDGE + 24)
    /** 0.2.49 단지·주차장 안 길: 출발지나 목적지 가까이에서만 씀 (옛 도로망 파일에는 없음) */
    fun isLot(e: Int) = flags(e) and 32 != 0
    fun isTunnel(e: Int) = flags(e) and 1 != 0
    fun isRoundabout(e: Int) = flags(e) and 8 != 0

    val hasEdgeTables get() = srcBuf != null
    fun bearingOut(e: Int): Float = bOut!!.get(e).toFloat()
    fun bearingIn(e: Int): Float = bIn!!.get(e).toFloat()
    fun speedTagged(e: Int) = flags(e) and 16 != 0

    /** 간선의 출발 노드 (버전 2는 바로, 아니면 CSR 이진 탐색) */
    fun source(e: Int): Int {
        srcBuf?.let { return it.get(e) }
        var lo = 0; var hi = nodeCount - 1
        while (lo < hi) { val m = (lo + hi + 1) ushr 1; if (firstOut.get(m) <= e) lo = m else hi = m - 1 }
        return lo
    }

    fun name(e: Int): String {
        val i = nameIdx(e); val a = nameOff.get(i); val b = nameOff.get(i + 1)
        val bytes = ByteArray(b - a); val d = buf.duplicate(); d.position(nameBase + a); d.get(bytes)
        return String(bytes, Charsets.UTF_8)
    }
    /** 화면·음성용 이름: "이름|노선번호" → 이름 (없으면 노선번호) */
    fun displayName(e: Int): String { val n = name(e); val nm = n.substringBefore('|'); return nm.ifBlank { n.substringAfter('|', "") } }

    /** 간선의 모든 점 (출발 노드 → 모양점 → 도착 노드), [위도, 경도] */
    fun geometry(e: Int, src: Int = source(e)): List<DoubleArray> {
        val out = ArrayList<DoubleArray>(); out += doubleArrayOf(lat(src), lon(src))
        val st = shapeStart(e); val c = shapeCount(e); val n = kotlin.math.abs(c)
        for (k in 0 until n) { val i = if (c >= 0) st + k else st + n - 1 - k; out += doubleArrayOf(shape.get(i * 2) * 1e-7, shape.get(i * 2 + 1) * 1e-7) }
        val t = target(e); out += doubleArrayOf(lat(t), lon(t))
        return out
    }

    /** 간선의 처음 방향·마지막 방향(도) — 목록을 만들지 않고 바로 계산 (경로 계산 속도용) */
    fun endBearings(e: Int, src: Int, out: FloatArray, i: Int) {
        val st = shapeStart(e); val c = shapeCount(e); val n = kotlin.math.abs(c); val t = target(e)
        fun sLat(k: Int): Double { val j = if (c >= 0) st + k else st + n - 1 - k; return shape.get(j * 2) * 1e-7 }
        fun sLon(k: Int): Double { val j = if (c >= 0) st + k else st + n - 1 - k; return shape.get(j * 2 + 1) * 1e-7 }
        val aLat = lat(src); val aLon = lon(src); val zLat = lat(t); val zLon = lon(t)
        val bLat = if (n > 0) sLat(0) else zLat; val bLon = if (n > 0) sLon(0) else zLon
        val yLat = if (n > 0) sLat(n - 1) else aLat; val yLon = if (n > 0) sLon(n - 1) else aLon
        out[i * 2] = brg(aLat, aLon, bLat, bLon); out[i * 2 + 1] = brg(yLat, yLon, zLat, zLon)
    }
    private fun brg(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Float =
        ((Math.toDegrees(kotlin.math.atan2((bLon - aLon) * cos(Math.toRadians(aLat)), bLat - aLat)) + 360) % 360).toFloat()

    /** 반경 안 도로 간선 후보 (격자 0.01도) */
    fun edgesNear(lat: Double, lon: Double): IntArray {
        val cy = floor(lat * 100).toLong(); val cx = floor(lon * 100).toLong()
        val res = HashSet<Int>()
        for (dy in -1L..1L) for (dx in -1L..1L) {
            val key = ((cy + dy) shl 32) or ((cx + dx) and 0xFFFFFFFFL)
            var lo = 0; var hi = nCells - 1; var idx = -1
            while (lo <= hi) { val m = (lo + hi) ushr 1; val k = cellKeys.get(m); if (k == key) { idx = m; break } else if (k < key) lo = m + 1 else hi = m - 1 }
            if (idx >= 0) for (j in cellStart.get(idx) until cellStart.get(idx + 1)) res += cellItems.get(j)
        }
        return res.toIntArray()
    }

    companion object {
        const val EDGE = 28
        fun meters(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
            val dy = (bLat - aLat) * 111_320.0; val dx = (bLon - aLon) * 111_320.0 * cos(Math.toRadians((aLat + bLat) / 2))
            return sqrt(dx * dx + dy * dy)
        }
    }
}
