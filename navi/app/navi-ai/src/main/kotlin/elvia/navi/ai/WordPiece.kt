package elvia.navi.ai

/** 0.2.34 명령 이해 AI가 쓰는 낱말 조각 나누기(BERT WordPiece). 학습 때와 똑같이 나눠야 한다: 시험이 비교. */
class WordPiece(lines: Sequence<String>) {
    private val vocab = HashMap<String, Int>(70000).also { m -> lines.forEachIndexed { i, l -> m[l] = i } }
    private val cls = vocab.getValue("[CLS]"); private val sep = vocab.getValue("[SEP]"); private val unk = vocab.getValue("[UNK]")
    class Tokens(val ids: IntArray, val from: IntArray, val to: IntArray)
    private fun punct(c: Char) = c.code in 33..47 || c.code in 58..64 || c.code in 91..96 || c.code in 123..126 || c.category.code.startsWith("P")

    fun encode(s: String, max: Int = 40): Tokens {
        val out = ArrayList<Triple<Int, Int, Int>>()
        var i = 0
        while (i < s.length) {
            if (s[i].isWhitespace()) { i++; continue }
            var e = i + 1
            if (!punct(s[i])) while (e < s.length && !s[e].isWhitespace() && !punct(s[e])) e++
            val mark = out.size; var a = i
            while (a < e) {
                var b = e; var id: Int? = null
                while (b > a) { id = vocab[(if (a > i) "##" else "") + s.substring(a, b)]; if (id != null) break; b-- }
                if (id == null || e - i > 100) { while (out.size > mark) out.removeAt(out.size - 1); out += Triple(unk, i, e); break }
                out += Triple(id, a, b); a = b
            }
            i = e
        }
        val t = out.take(max - 2)
        return Tokens(intArrayOf(cls) + t.map { it.first } + sep, intArrayOf(0) + t.map { it.second } + 0, intArrayOf(0) + t.map { it.third } + 0)
    }

    companion object {
        /** 칸 표시(0 아님, 1 시작, 2 이어짐) 점수에서 가장 그럴듯한 한 칸 */
        fun slot(s: String, t: Tokens, g: Array<FloatArray>): String {
            var from = -1; var to = -1; var best = -1f
            for (i in 1 until t.ids.size - 1) {
                if (!(g[i][1] > g[i][0] && g[i][1] >= g[i][2])) continue
                var e = i; while (e + 1 < t.ids.size - 1 && g[e + 1][2] > g[e + 1][0]) e++
                val v = g[i][1] - g[i][0]
                if (v > best) { best = v; from = t.from[i]; to = t.to[e] }
            }
            return if (from < 0) "" else s.substring(from, to).trim()
        }
    }
}
