package com.lolaspeak.engine.embeddings

import java.text.Normalizer

/**
 * BERT "uncased" WordPiece tokenizer, equivalent to the HuggingFace BertTokenizer used
 * by all-MiniLM-L6-v2 (do_lower_case = true, strip accents, split punctuation).
 */
class WordPieceTokenizer(vocabLines: List<String>, private val maxLength: Int = 128) {
    private val vocab: Map<String, Int> = vocabLines.withIndex().associate { (i, tok) -> tok to i }
    val clsId = id("[CLS]")
    val sepId = id("[SEP]")
    val unkId = id("[UNK]")
    val padId = id("[PAD]")

    private fun id(token: String) = vocab[token] ?: error("Token $token missing from vocabulary")

    data class Encoding(val inputIds: LongArray, val attentionMask: LongArray, val tokenTypeIds: LongArray)

    fun encode(text: String): Encoding {
        val ids = ArrayList<Int>()
        ids += clsId
        loop@ for (word in basicTokenize(text)) {
            for (piece in wordPiece(word)) {
                if (ids.size >= maxLength - 1) break@loop
                ids += piece
            }
        }
        ids += sepId
        val n = ids.size
        return Encoding(
            LongArray(n) { ids[it].toLong() },
            LongArray(n) { 1L },
            LongArray(n) { 0L },
        )
    }

    fun tokenize(text: String): List<String> {
        val inverse = vocab.entries.associate { it.value to it.key }
        return basicTokenize(text).flatMap { w -> wordPiece(w).map { inverse[it] ?: "[UNK]" } }
    }

    private fun basicTokenize(text: String): List<String> {
        val cleaned = StringBuilder()
        for (ch in text) {
            when {
                ch.code == 0 || ch.code == 0xFFFD || (Character.isISOControl(ch) && ch != '\t' && ch != '\n' && ch != '\r') -> {}
                ch.isWhitespace() -> cleaned.append(' ')
                isCjk(ch.code) -> cleaned.append(' ').append(ch).append(' ')
                else -> cleaned.append(ch)
            }
        }
        val lowered = Normalizer.normalize(cleaned.toString().lowercase(), Normalizer.Form.NFD)
            .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        val out = ArrayList<String>()
        for (raw in lowered.split(' ')) {
            if (raw.isEmpty()) continue
            val sb = StringBuilder()
            for (ch in raw) {
                if (isPunctuation(ch)) {
                    if (sb.isNotEmpty()) { out += sb.toString(); sb.clear() }
                    out += ch.toString()
                } else sb.append(ch)
            }
            if (sb.isNotEmpty()) out += sb.toString()
        }
        return out
    }

    private fun wordPiece(word: String): List<Int> {
        if (word.length > 100) return listOf(unkId)
        val pieces = ArrayList<Int>()
        var start = 0
        while (start < word.length) {
            var end = word.length
            var found: Int? = null
            while (start < end) {
                val sub = (if (start > 0) "##" else "") + word.substring(start, end)
                val id = vocab[sub]
                if (id != null) { found = id; break }
                end--
            }
            if (found == null) return listOf(unkId)
            pieces += found
            start = end
        }
        return pieces
    }

    private fun isPunctuation(ch: Char): Boolean {
        val c = ch.code
        if (c in 33..47 || c in 58..64 || c in 91..96 || c in 123..126) return true
        val type = Character.getType(ch)
        return type == Character.CONNECTOR_PUNCTUATION.toInt() || type == Character.DASH_PUNCTUATION.toInt() ||
            type == Character.START_PUNCTUATION.toInt() || type == Character.END_PUNCTUATION.toInt() ||
            type == Character.INITIAL_QUOTE_PUNCTUATION.toInt() || type == Character.FINAL_QUOTE_PUNCTUATION.toInt() ||
            type == Character.OTHER_PUNCTUATION.toInt()
    }

    private fun isCjk(cp: Int) = cp in 0x4E00..0x9FFF || cp in 0x3400..0x4DBF || cp in 0xF900..0xFAFF
}
