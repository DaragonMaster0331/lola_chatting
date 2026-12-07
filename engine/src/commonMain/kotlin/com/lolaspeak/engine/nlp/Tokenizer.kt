package com.lolaspeak.engine.nlp

data class Token(val text: String, val start: Int, val end: Int) {
    val lower: String = text.lowercase()
    val isWord: Boolean = text.firstOrNull()?.isLetter() == true || (text.length > 1 && text[0] == '\'' && text[1].isLetter())
    val isNumber: Boolean = text.firstOrNull()?.isDigit() == true
    val isPunct: Boolean = !isWord && !isNumber
}

object Tokenizer {
    private val TOKEN = Regex("[A-Za-z]+(?:'[A-Za-z]+)*|\\d+(?:[.,:]\\d+)*|[^\\sA-Za-z\\d]")

    fun cleanQuotes(text: String): String =
        text.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u201C', '"').replace('\u201D', '"')

    fun tokenize(text: String): List<Token> =
        TOKEN.findAll(text).map { Token(it.value, it.range.first, it.range.last + 1) }.toList()

    fun words(text: String): List<String> = tokenize(text).filter { it.isWord || it.isNumber }.map { it.lower }

    /** Splits text into sentences, keeping terminal punctuation. */
    fun sentences(text: String): List<String> {
        val result = mutableListOf<String>()
        val sb = StringBuilder()
        for (i in text.indices) {
            val c = text[i]
            sb.append(c)
            // A closing quote or bracket after the punctuation still ends the sentence: 'It's "great." Yes!'
            val closesAfterPunct = (c == '"' || c == '”' || c == ')') && text.getOrNull(i - 1) in setOf('.', '!', '?')
            if (c == '.' || c == '!' || c == '?' || closesAfterPunct) {
                val next = text.getOrNull(i + 1)
                if (next == null || next.isWhitespace()) {
                    if (sb.isNotBlank()) result += sb.toString().trim()
                    sb.clear()
                }
            }
        }
        if (sb.isNotBlank()) result += sb.toString().trim()
        return result
    }
}

/** Normalization for understanding (not for display): lowercase, expand contractions, fix typos. */
class TextNormalizer(private val lexicon: Lexicon) {
    fun normalize(text: String): String {
        var t = Tokenizer.cleanQuotes(text).lowercase()
        t = t.replace(Regex("\\s+"), " ").trim()
        val words = Tokenizer.tokenize(t).map { tok ->
            val w = tok.lower
            when {
                w in lexicon.contractions -> lexicon.contractions.getValue(w)
                w.endsWith("n't") -> w.removeSuffix("n't") + " not"
                w.endsWith("'re") -> w.removeSuffix("'re") + " are"
                w.endsWith("'ve") -> w.removeSuffix("'ve") + " have"
                w.endsWith("'ll") -> w.removeSuffix("'ll") + " will"
                w.endsWith("'m") -> w.removeSuffix("'m") + " am"
                w.endsWith("'d") -> w.removeSuffix("'d") + " would"
                w.endsWith("'s") -> w.removeSuffix("'s") + " 's"
                w in lexicon.misspellings -> lexicon.misspellings.getValue(w)
                else -> w
            }
        }
        return words.joinToString(" ").replace(" 's", "'s")
            .replace(Regex("\\s+([.,!?;:])"), "$1").trim()
    }
}
