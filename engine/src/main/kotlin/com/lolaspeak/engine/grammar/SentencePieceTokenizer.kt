package com.lolaspeak.engine.grammar

import java.text.Normalizer

/**
 * SentencePiece Unigram tokenizer for T5 models, equivalent to the Hugging Face `tokenizers`
 * pipeline in the model's tokenizer.json: NFKC normalization, whitespace split, a "▁" prefix on
 * every word, Viterbi segmentation by piece score, fused <unk> for unknown characters, then </s>.
 *
 * The vocabulary is a "piece<TAB>score" file with one line per token id (tools/gec_vocab.py).
 */
class SentencePieceTokenizer(lines: List<String>) {
    private val pieces: Array<String>
    private val scores: DoubleArray
    private val ids = HashMap<String, Int>(lines.size * 2)
    private val maxPieceLength: Int
    private val unkScore: Double

    init {
        val p = ArrayList<String>(lines.size)
        val s = ArrayList<Double>(lines.size)
        for (line in lines) {
            if (line.isEmpty()) continue
            val tab = line.lastIndexOf('\t')
            p += line.substring(0, tab)
            s += line.substring(tab + 1).toDouble()
        }
        pieces = p.toTypedArray()
        scores = s.toDoubleArray()
        var longest = 1
        for (i in pieces.indices) {
            if (i in SPECIAL_IDS || pieces[i].startsWith("<extra_id_")) continue
            ids.putIfAbsent(pieces[i], i)
            longest = maxOf(longest, pieces[i].length)
        }
        maxPieceLength = longest
        unkScore = (scores.filterIndexed { i, _ -> i !in SPECIAL_IDS }.minOrNull() ?: 0.0) - UNK_PENALTY
    }

    val vocabSize: Int get() = pieces.size

    /** Token ids for [text], ending with </s>. */
    fun encode(text: String): LongArray {
        val out = ArrayList<Long>()
        for (word in normalize(text).split(WHITESPACE)) {
            if (word.isNotEmpty()) segment(SPACE + word, out)
        }
        out += EOS.toLong()
        return out.toLongArray()
    }

    /** True when every character of [text] is covered by the vocabulary (no <unk>). */
    fun canEncode(text: String): Boolean = UNK.toLong() !in encode(text)

    /** Text for [ids], skipping special tokens. */
    fun decode(ids: LongArray): String {
        val sb = StringBuilder()
        for (id in ids) {
            val i = id.toInt()
            if (i in SPECIAL_IDS || i !in pieces.indices || pieces[i].startsWith("<extra_id_")) continue
            sb.append(pieces[i])
        }
        return sb.toString().replace(SPACE, ' ').trim()
    }

    private fun normalize(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKC).trim()

    /** Viterbi segmentation of one "▁word" into the highest-scoring piece sequence. */
    private fun segment(word: String, out: MutableList<Long>) {
        val n = word.length
        val best = DoubleArray(n + 1) { Double.NEGATIVE_INFINITY }
        val backLen = IntArray(n + 1)
        val backId = IntArray(n + 1)
        best[0] = 0.0
        for (start in 0 until n) {
            if (best[start] == Double.NEGATIVE_INFINITY) continue
            var coveredSingle = false
            val maxEnd = minOf(n, start + maxPieceLength)
            for (end in start + 1..maxEnd) {
                val id = ids[word.substring(start, end)] ?: continue
                if (end == start + 1) coveredSingle = true
                val score = best[start] + scores[id]
                if (score > best[end]) { best[end] = score; backLen[end] = end - start; backId[end] = id }
            }
            if (!coveredSingle) {
                // Unknown character: a one-character <unk> node (surrogate pairs stay together).
                val len = if (Character.isHighSurrogate(word[start]) && start + 1 < n) 2 else 1
                val score = best[start] + unkScore
                if (score > best[start + len]) { best[start + len] = score; backLen[start + len] = len; backId[start + len] = UNK }
            }
        }
        val reversed = ArrayList<Int>()
        var pos = n
        while (pos > 0) { reversed += backId[pos]; pos -= backLen[pos] }
        var previousUnk = false
        for (id in reversed.asReversed()) {
            if (id == UNK && previousUnk) continue // consecutive unknowns fuse into one <unk>
            out += id.toLong()
            previousUnk = id == UNK
        }
    }

    companion object {
        const val PAD = 0
        const val EOS = 1
        const val UNK = 2
        private val SPECIAL_IDS = setOf(PAD, EOS, UNK)
        private const val SPACE = '▁'
        private const val UNK_PENALTY = 10.0
        private val WHITESPACE = Regex("\\s+")
    }
}
