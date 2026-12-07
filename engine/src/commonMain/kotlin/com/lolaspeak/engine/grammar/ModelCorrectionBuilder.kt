package com.lolaspeak.engine.grammar

import com.lolaspeak.engine.content.ContentBundle
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.nlp.Lexicon
import com.lolaspeak.engine.nlp.Morphology
import kotlin.math.ceil

/**
 * Turns a neural model's rewrite of a learner sentence into a [GrammarCorrection] the tutor can
 * explain, keeping only small, safe edits.
 *
 * The original and the rewrite are aligned word by word (LCS, case-insensitive). Each changed
 * span becomes one edit, classified (article, preposition, verb form, agreement, plural, spelling,
 * missing / extra word, word order, word choice; capitalization and punctuation are minor) and
 * explained by the matching `ai_*` rule in grammar.json. Edits are dropped when they would change
 * names, numbers, negation, words the model cannot read (<unk>), or long spans; the whole rewrite is
 * dropped when it changes too much of the sentence, so the learner's meaning is kept.
 */
class ModelCorrectionBuilder(
    content: ContentBundle,
    private val lexicon: Lexicon,
    private val morph: Morphology,
    private val polish: (String) -> String,
) {
    private val rules = content.grammarRuleById

    private data class Tok(val text: String, val start: Int, val end: Int) {
        val lower = text.lowercase()
        val isWord = text[0].isLetterOrDigit()
    }

    private data class Hunk(val aFrom: Int, val aTo: Int, val bFrom: Int, val bTo: Int)

    private data class Change(val hunk: Hunk, val ruleId: String, val minor: Boolean, val confidence: Double, val size: Int)

    /**
     * @param original the learner text (already cleaned of curly quotes and extra spaces)
     * @param rewrite the model output for the same text
     * @param encodable false for words the model cannot represent; edits touching them are dropped
     * @param protectedWords lower-case words that must not change (learner name, named entities)
     */
    fun build(
        original: String,
        rewrite: String,
        policy: GrammarPolicy,
        encodable: (String) -> Boolean = { true },
        protectedWords: Set<String> = emptySet(),
    ): GrammarCorrection? {
        val a = tokens(original)
        val b = tokens(rewrite.replace('’', '\''))
        val aWords = a.count { it.isWord }
        val bWords = b.count { it.isWord }
        if (aWords < 2 || bWords == 0) return null
        if (bWords < aWords * 0.5 || bWords > aWords * 1.6 + 2) return null

        val hunks = align(a, b)
        // Most of the learner's words must survive, otherwise it is a rewrite, not a correction.
        val changedA = hunks.sumOf { h ->
            val aw = a.subList(h.aFrom, h.aTo).filter { it.isWord }.map { it.lower }
            val bw = b.subList(h.bFrom, h.bTo).filter { it.isWord }.map { it.lower }
            if (aw.sorted() == bw.sorted()) 0 else aw.size // case changes and moved words keep the learner's words
        }
        if (aWords - changedA < (aWords * MIN_KEPT_SHARE).toInt()) return null
        val changes = hunks.mapNotNull { h -> judge(h, a, b, encodable, protectedWords) }
        val majorSize = changes.filter { !it.minor }.sumOf { it.size }
        if (majorSize > maxOf(MAX_CHANGED_WORDS, ceil(aWords * MAX_CHANGED_SHARE).toInt())) return null

        val shown = changes.filter { (!it.minor || policy.includeMinor) && it.confidence >= policy.minConfidence }
        if (shown.none { !it.minor } && !(policy.includeMinor && shown.isNotEmpty())) return null
        // With a real mistake shown, the corrected sentence also gets its capitals fixed ("I", "AI"),
        // as the rule checker does; those changes are listed only when minor corrections are on.
        val applied = if (shown.any { !it.minor }) shown + changes.filter { it.ruleId == "capitalization" && it !in shown } else shown
        val corrected = apply(original, rewrite, a, b, applied.map { it.hunk })
        if (corrected == original) return null
        val natural = polish(apply(original, rewrite, a, b, changes.map { it.hunk }))
        val issues = shown.map { issue(it, original, rewrite, a, b) }
        return GrammarCorrection(original, corrected, natural, issues)
    }

    // ------------------------------------------------------------------ alignment

    private fun tokens(s: String): List<Tok> = TOKEN.findAll(s).map { Tok(it.value, it.range.first, it.range.last + 1) }.toList()

    /**
     * Changed spans between [a] and [b]. Words equal except for case are aligned and reported as
     * single-word capitalization hunks.
     */
    private fun align(a: List<Tok>, b: List<Tok>): List<Hunk> {
        val n = a.size
        val m = b.size
        val lcs = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            lcs[i][j] = if (a[i].lower == b[j].lower) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
        }
        val hunks = mutableListOf<Hunk>()
        var i = 0
        var j = 0
        var hi = -1
        var hj = -1
        fun close() {
            if (hi >= 0) { hunks += Hunk(hi, i, hj, j); hi = -1; hj = -1 }
        }
        while (i < n || j < m) {
            if (i < n && j < m && a[i].lower == b[j].lower) {
                close()
                if (a[i].text != b[j].text) hunks += Hunk(i, i + 1, j, j + 1)
                i++; j++
            } else {
                if (hi < 0) { hi = i; hj = j }
                if (j < m && (i == n || lcs[i][j + 1] >= lcs[i + 1][j])) j++ else i++
            }
        }
        close()
        return mergeMoves(hunks, a, b)
    }

    /** A word deleted in one place and inserted nearby is one word-order edit. */
    private fun mergeMoves(hunks: List<Hunk>, a: List<Tok>, b: List<Tok>): List<Hunk> {
        val out = hunks.toMutableList()
        var k = 0
        while (k < out.size - 1) {
            val x = out[k]
            val y = out[k + 1]
            val xa = a.subList(x.aFrom, x.aTo).filter { it.isWord }.map { it.lower }
            val xb = b.subList(x.bFrom, x.bTo).filter { it.isWord }.map { it.lower }
            val ya = a.subList(y.aFrom, y.aTo).filter { it.isWord }.map { it.lower }
            val yb = b.subList(y.bFrom, y.bTo).filter { it.isWord }.map { it.lower }
            val moved = (xa.isEmpty() && yb.isEmpty() && xb == ya) || (xb.isEmpty() && ya.isEmpty() && xa == yb)
            if (moved && y.aFrom - x.aTo <= 3) {
                out[k] = Hunk(x.aFrom, y.aTo, x.bFrom, y.bTo)
                out.removeAt(k + 1)
            } else k++
        }
        return out
    }

    // ------------------------------------------------------------------ judging edits

    private fun judge(h: Hunk, a: List<Tok>, b: List<Tok>, encodable: (String) -> Boolean, protectedWords: Set<String>): Change? {
        val at = a.subList(h.aFrom, h.aTo)
        val bt = b.subList(h.bFrom, h.bTo)
        if (at.size > MAX_HUNK_TOKENS || bt.size > MAX_HUNK_TOKENS) return null
        val aw = at.filter { it.isWord }.map { it.lower }
        val bw = bt.filter { it.isWord }.map { it.lower }
        // Words the model could not read come back mangled ("mì" -> "m"): keep the learner's.
        if (at.any { it.isWord && !encodable(it.text) }) return null
        if (aw == bw) {
            val caseOnly = at.size == bt.size && at.zip(bt).all { (x, y) -> x.lower == y.lower }
            return Change(h, if (caseOnly) "capitalization" else "ai_punctuation", minor = true, confidence = 0.9, size = 0)
        }
        if (aw.any { it in protectedWords || it.any(Char::isDigit) } && aw.any { it !in bw }) return null
        if (bw.any { it.any(Char::isDigit) } && bw.any { it !in aw }) return null
        if (aw.any(::isNegation) != bw.any(::isNegation)) return null
        // A capitalized word inside the sentence is probably a name: don't replace it.
        for (k in h.aFrom until h.aTo) {
            val t = a[k]
            if (t.isWord && t.text[0].isUpperCase() && t.lower != "i" && !sentenceStart(a, k) && t.lower !in bw) return null
        }
        val ruleId = classify(aw, bw)
        val small = aw.size <= 1 && bw.size <= 1
        val confidence = if (small && ruleId in PRECISE_RULES) 0.86 else 0.8
        return Change(h, ruleId, minor = false, confidence = confidence, size = maxOf(aw.size, bw.size))
    }

    private fun sentenceStart(a: List<Tok>, k: Int): Boolean {
        var p = k - 1
        while (p >= 0 && !a[p].isWord && a[p].text !in END_PUNCT) p--
        return p < 0 || a[p].text in END_PUNCT
    }

    private fun isNegation(w: String) = w in NEGATIONS || w.endsWith("n't") || w in NEG_PLAIN

    private fun classify(aw: List<String>, bw: List<String>): String {
        fun all(ws: List<String>, set: Set<String>) = ws.isNotEmpty() && ws.all { it in set }
        if (aw.isEmpty()) return when {
            all(bw, Lexicon.ARTICLES) -> "ai_article"
            all(bw, Lexicon.PREPOSITIONS) -> "ai_preposition"
            else -> "ai_missing_word"
        }
        if (bw.isEmpty()) return when {
            all(aw, Lexicon.ARTICLES) -> "ai_article"
            all(aw, Lexicon.PREPOSITIONS) -> "ai_preposition"
            else -> "ai_extra_word"
        }
        if (aw.size > 1 && aw.sorted() == bw.sorted()) return "ai_word_order"
        if (all(aw + bw, Lexicon.ARTICLES)) return "ai_article"
        if (all(aw + bw, Lexicon.PREPOSITIONS)) return "ai_preposition"
        if (aw.size == 1 && bw.size == 1) {
            val x = aw[0]
            val y = bw[0]
            if (setOf(x, y) in AGREEMENT_PAIRS || morph.isVerb(x) && morph.thirdPerson(x) == y || morph.isVerb(y) && morph.thirdPerson(y) == x) return "ai_agreement"
            val lx = morph.verbLemma(x)
            val ly = morph.verbLemma(y)
            if (lx != null && lx == ly) return if (morph.isPastForm(y) && !morph.isPastForm(x)) "ai_verb_tense" else "ai_verb_form"
            if (morph.singular(x) == y || morph.singular(y) == x || morph.plural(x) == y || morph.plural(y) == x) return "ai_plural"
            if (minOf(x.length, y.length) >= 3 && editDistance(x, y) <= 2 && !known(x)) return "ai_spelling"
            if (x.replace("'", "") == y.replace("'", "")) return "ai_spelling"
        }
        // "goed" -> "went", "I am agree" -> "I agree": a verb changes form inside a longer edit.
        val verbs = { ws: List<String> -> ws.mapNotNull { morph.verbLemma(it) }.toSet() }
        if (aw.size <= 2 && bw.size <= 2 && verbs(aw).intersect(verbs(bw)).isNotEmpty()) return "ai_verb_form"
        return "ai_word_choice"
    }

    private fun known(w: String) = w in lexicon.verbs || w in lexicon.nouns || w in lexicon.adjectives || w in lexicon.stopwords ||
        morph.verbLemma(w) != null || morph.singular(w) != null

    // ------------------------------------------------------------------ rendering

    /** [original] with the given hunks replaced by the corresponding text of [rewrite]. */
    private fun apply(original: String, rewrite: String, a: List<Tok>, b: List<Tok>, hunks: List<Hunk>): String {
        val sb = StringBuilder()
        var cursor = 0
        for (h in hunks.sortedBy { it.aFrom }) {
            val text = if (h.bTo > h.bFrom) rewrite.substring(b[h.bFrom].start, b[h.bTo - 1].end) else ""
            val startsWithWord = text.isNotEmpty() && text[0].isLetterOrDigit()
            if (h.aTo > h.aFrom) {
                sb.append(original, cursor, a[h.aFrom].start)
                if (text.isEmpty()) {
                    trimEnd(sb)
                    cursor = a[h.aTo - 1].end
                    // Deleted at the very start: drop the space after it too.
                    if (sb.isEmpty()) while (cursor < original.length && original[cursor] == ' ') cursor++
                } else {
                    sb.append(text)
                    cursor = a[h.aTo - 1].end
                }
            } else if (!startsWithWord && h.aFrom > 0) {
                // Inserted punctuation sticks to the previous word: "Yes I" -> "Yes, I".
                sb.append(original, cursor, a[h.aFrom - 1].end).append(text)
                cursor = a[h.aFrom - 1].end
            } else if (h.aFrom < a.size) {
                sb.append(original, cursor, a[h.aFrom].start).append(text).append(' ')
                cursor = a[h.aFrom].start
            } else {
                sb.append(original, cursor, original.length)
                if (startsWithWord && sb.isNotEmpty() && sb.last() != ' ') sb.append(' ')
                sb.append(text)
                cursor = original.length
            }
        }
        sb.append(original, cursor, original.length)
        return sb.toString().replace(Regex(" {2,}"), " ").trim()
    }

    private fun trimEnd(sb: StringBuilder) {
        while (sb.isNotEmpty() && sb.last() == ' ') sb.setLength(sb.length - 1)
    }

    private fun issue(c: Change, original: String, rewrite: String, a: List<Tok>, b: List<Tok>): GrammarIssue {
        val h = c.hunk
        var wrong = if (h.aTo > h.aFrom) original.substring(a[h.aFrom].start, a[h.aTo - 1].end) else ""
        var right = if (h.bTo > h.bFrom) rewrite.substring(b[h.bFrom].start, b[h.bTo - 1].end) else ""
        // Insertions and deletions are shown with the neighbouring words: "is teacher" -> "is a teacher".
        if (wrong.isEmpty() || right.isEmpty()) {
            val left = a.getOrNull(h.aFrom - 1)?.takeIf { it.isWord }
            val rightTok = a.getOrNull(h.aTo)?.takeIf { it.isWord }
            val from = left?.start ?: if (h.aTo > h.aFrom) a[h.aFrom].start else rightTok?.start
            val to = rightTok?.end ?: if (h.aTo > h.aFrom) a[h.aTo - 1].end else left?.end
            if (from != null && to != null) {
                wrong = original.substring(from, to)
                right = join(join(left?.text ?: "", right), rightTok?.text ?: "")
            }
        }
        val rule = rules[c.ruleId]
        val explanation = (rule?.explanation ?: "This sounds more natural: \"{right}\".")
            .replace("{wrong}", wrong).replace("{right}", right)
        return GrammarIssue(
            ruleId = c.ruleId,
            ruleName = rule?.name ?: "Grammar",
            errorType = rule?.type ?: "grammar",
            original = wrong,
            replacement = right,
            explanation = explanation,
            confidence = c.confidence,
            minor = c.minor,
            level = rule?.lv ?: CefrLevel.A2,
        )
    }

    private fun join(x: String, y: String) = when {
        x.isEmpty() -> y
        y.isEmpty() -> x
        y[0].isLetterOrDigit() -> "$x $y"
        else -> x + y
    }

    companion object {
        private val TOKEN = Regex("[\\p{L}\\p{N}]+(?:'[\\p{L}]+)*|[^\\s\\p{L}\\p{N}]")
        private const val MAX_HUNK_TOKENS = 4
        private const val MAX_CHANGED_WORDS = 3
        private const val MAX_CHANGED_SHARE = 0.4
        private const val MIN_KEPT_SHARE = 0.6
        private val END_PUNCT = setOf(".", "!", "?")
        private val NEGATIONS = setOf("not", "no", "never", "nothing", "nobody", "none", "neither", "nor", "cannot")
        private val NEG_PLAIN = setOf("dont", "doesnt", "didnt", "isnt", "arent", "wasnt", "werent", "cant", "wont", "havent", "hasnt", "couldnt", "wouldnt", "shouldnt")
        private val AGREEMENT_PAIRS = listOf(
            "is" to "are", "was" to "were", "has" to "have", "do" to "does", "am" to "is", "am" to "are",
            "don't" to "doesn't", "isn't" to "aren't", "wasn't" to "weren't", "haven't" to "hasn't", "dont" to "doesn't",
        ).map { setOf(it.first, it.second) }.toSet()
        private val PRECISE_RULES = setOf("ai_article", "ai_preposition", "ai_agreement", "ai_verb_tense", "ai_verb_form", "ai_plural", "ai_spelling")

        fun editDistance(x: String, y: String): Int {
            val d = IntArray(y.length + 1) { it }
            for (i in 1..x.length) {
                var prev = d[0]
                d[0] = i
                for (j in 1..y.length) {
                    val tmp = d[j]
                    d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (x[i - 1] == y[j - 1]) 0 else 1)
                    prev = tmp
                }
            }
            return d[y.length]
        }
    }
}
