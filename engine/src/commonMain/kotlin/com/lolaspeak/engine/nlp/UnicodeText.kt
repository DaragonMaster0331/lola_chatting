package com.lolaspeak.engine.nlp

/**
 * Unicode normalization for the tokenizers, without java.text.Normalizer or ICU (neither
 * exists in Kotlin/Native). Covers the Basic Multilingual Plane; tables come from
 * tools/unicode_tables.py.
 */
object UnicodeText {
    private fun parse(keys: String, values: String): Map<Char, String> {
        val v = values.split('\u0000')
        require(v.size == keys.length)
        return HashMap<Char, String>(keys.length * 2).also { m -> keys.forEachIndexed { i, c -> m[c] = v[i] } }
    }

    private val nfd: Map<Char, String> by lazy { parse(UnicodeTables.NFD_KEYS, UnicodeTables.NFD_VALUES) }
    private val nfkc: Map<Char, String> by lazy { parse(UnicodeTables.NFKC_KEYS, UnicodeTables.NFKC_VALUES) }
    private val compositions: Map<Int, Char> by lazy {
        val pairs = UnicodeTables.COMPOSE_PAIRS
        HashMap<Int, Char>(UnicodeTables.COMPOSED.length * 2).also { m ->
            UnicodeTables.COMPOSED.forEachIndexed { i, c -> m[(pairs[2 * i].code shl 16) or pairs[2 * i + 1].code] = c }
        }
    }

    private const val S_BASE = 0xAC00
    private const val L_BASE = 0x1100
    private const val V_BASE = 0x1161
    private const val T_BASE = 0x11A7
    private const val T_COUNT = 28
    private const val N_COUNT = 588
    private const val S_COUNT = 11172

    private fun inRanges(ranges: IntArray, c: Int): Boolean {
        var lo = 0
        var hi = ranges.size / 2 - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            when {
                c < ranges[2 * mid] -> hi = mid - 1
                c > ranges[2 * mid + 1] -> lo = mid + 1
                else -> return true
            }
        }
        return false
    }

    fun isNonSpacingMark(ch: Char): Boolean = inRanges(UnicodeTables.NONSPACING_MARKS, ch.code)

    /** Unicode general category P* (connector, dash, open/close, quotes, other). */
    fun isPunctuation(ch: Char): Boolean = inRanges(UnicodeTables.PUNCTUATION, ch.code)

    fun isIsoControl(ch: Char): Boolean = ch.code <= 0x1F || ch.code in 0x7F..0x9F

    /** Canonical decomposition (NFD, without reordering of combining marks). */
    fun nfd(text: String): String {
        val sb = StringBuilder(text.length + 8)
        for (ch in text) {
            val s = ch.code - S_BASE
            when {
                s in 0 until S_COUNT -> {
                    sb.append((L_BASE + s / N_COUNT).toChar()).append((V_BASE + (s % N_COUNT) / T_COUNT).toChar())
                    if (s % T_COUNT != 0) sb.append((T_BASE + s % T_COUNT).toChar())
                }
                else -> sb.append(nfd[ch] ?: ch.toString())
            }
        }
        return sb.toString()
    }

    /** BERT "strip accents": NFD, then drop non-spacing marks. */
    fun stripAccents(text: String): String {
        val d = nfd(text)
        val sb = StringBuilder(d.length)
        for (ch in d) if (!isNonSpacingMark(ch)) sb.append(ch)
        return sb.toString()
    }

    /** Compatibility composition (NFKC) for BMP text. */
    fun nfkc(text: String): String {
        val mapped = StringBuilder(text.length)
        for (ch in text) mapped.append(nfkc[ch] ?: ch.toString())
        // Compose base + combining sequences typed in decomposed form (e + U+0301 -> é).
        val out = StringBuilder(mapped.length)
        for (ch in mapped) {
            if (out.isNotEmpty()) {
                val last = out[out.length - 1]
                val composed = compositions[(last.code shl 16) or ch.code]
                if (composed != null) { out[out.length - 1] = composed; continue }
                val l = last.code - L_BASE
                val v = ch.code - V_BASE
                if (l in 0 until 19 && v in 0 until 21) { out[out.length - 1] = (S_BASE + (l * 21 + v) * T_COUNT).toChar(); continue }
                val ls = last.code - S_BASE
                val t = ch.code - T_BASE
                if (ls in 0 until S_COUNT && ls % T_COUNT == 0 && t in 1 until T_COUNT) { out[out.length - 1] = (last.code + t).toChar(); continue }
            }
            out.append(ch)
        }
        return out.toString()
    }
}
