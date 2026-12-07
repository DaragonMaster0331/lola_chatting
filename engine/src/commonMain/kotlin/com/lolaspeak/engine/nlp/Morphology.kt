package com.lolaspeak.engine.nlp

/**
 * English inflection: verb conjugation tables (irregular + regular rules),
 * pluralization and lemmatization.
 */
class Morphology(private val lexicon: Lexicon) {
    private val irregularPast = HashMap<String, String>()
    private val irregularPP = HashMap<String, String>()
    private val pastToBase = HashMap<String, String>()
    private val ppToBase = HashMap<String, String>()
    private val pluralToSingular = lexicon.irregularPlurals.entries.associate { it.value to it.key }

    init {
        for (row in lexicon.irregular) {
            if (row.size < 3) continue
            val (base, past, pp) = row
            // Some verbs have alternatives "learned/learnt" – first is preferred (American).
            val pastMain = past.split("/").first()
            val ppMain = pp.split("/").first()
            irregularPast[base] = pastMain
            irregularPP[base] = ppMain
            past.split("/").forEach { if (it !in pastToBase) pastToBase[it] = base }
            pp.split("/").forEach { if (it !in ppToBase) ppToBase[it] = base }
        }
    }

    fun isVerb(base: String) = base in lexicon.verbs

    // ---------------------------------------------------------------- conjugation

    fun thirdPerson(base: String): String = when {
        base == "be" -> "is"
        base == "have" -> "has"
        base == "do" -> "does"
        base == "go" -> "goes"
        base.endsWith("y") && base.length > 1 && !isVowel(base[base.length - 2]) -> base.dropLast(1) + "ies"
        base.endsWith("s") || base.endsWith("x") || base.endsWith("z") || base.endsWith("ch") ||
            base.endsWith("sh") || base.endsWith("o") -> base + "es"
        else -> base + "s"
    }

    fun past(base: String): String = when (base) {
        "be" -> "was"
        else -> irregularPast[base] ?: regularPast(base)
    }

    fun pastParticiple(base: String): String = irregularPP[base] ?: regularPast(base)

    fun ing(base: String): String = when {
        base == "be" -> "being"
        base.endsWith("ie") -> base.dropLast(2) + "ying"
        base.endsWith("ee") || base.endsWith("ye") || base.endsWith("oe") -> base + "ing"
        base.endsWith("e") && base.length > 2 -> base.dropLast(1) + "ing"
        shouldDouble(base) -> base + base.last() + "ing"
        else -> base + "ing"
    }

    private fun regularPast(base: String): String = when {
        base.endsWith("e") -> base + "d"
        base.endsWith("y") && base.length > 1 && !isVowel(base[base.length - 2]) -> base.dropLast(1) + "ied"
        shouldDouble(base) -> base + base.last() + "ed"
        else -> base + "ed"
    }

    private fun shouldDouble(base: String): Boolean {
        if (base in DOUBLING) return true
        if (base.length < 3) return false
        val c = base.last()
        if (isVowel(c) || c in "wxy") return false
        if (!isVowel(base[base.length - 2]) || isVowel(base[base.length - 3])) return false
        return syllables(base) == 1
    }

    /** Applies a conjugation to the first word of a verb phrase: "play football" -> "playing football". */
    fun inflectPhrase(phrase: String, form: (String) -> String): String {
        val parts = phrase.trim().split(" ", limit = 2)
        return if (parts.size == 1) form(parts[0]) else form(parts[0]) + " " + parts[1]
    }

    // ---------------------------------------------------------------- nouns

    fun plural(noun: String): String {
        val n = noun.lowercase()
        lexicon.irregularPlurals[n]?.let { return it }
        if (n in lexicon.uncountableNouns) return n
        return when {
            n.endsWith("y") && n.length > 1 && !isVowel(n[n.length - 2]) -> n.dropLast(1) + "ies"
            n.endsWith("s") || n.endsWith("x") || n.endsWith("z") || n.endsWith("ch") || n.endsWith("sh") -> n + "es"
            n.endsWith("fe") && n !in setOf("cafe", "safe") -> n.dropLast(2) + "ves"
            n in setOf("leaf", "wolf", "half", "shelf", "loaf", "thief") -> n.dropLast(1) + "ves"
            n.endsWith("o") && n in setOf("potato", "tomato", "hero", "echo") -> n + "es"
            else -> n + "s"
        }
    }

    /** Singular form if [word] looks like a plural noun, otherwise null. */
    fun singular(word: String): String? {
        val w = word.lowercase()
        pluralToSingular[w]?.let { return it }
        if (w.length < 3 || !w.endsWith("s") || w.endsWith("ss") || w.endsWith("us") || w.endsWith("is")) return null
        val candidates = buildList {
            if (w.endsWith("ies")) add(w.dropLast(3) + "y")
            if (w.endsWith("ves")) { add(w.dropLast(3) + "f"); add(w.dropLast(3) + "fe") }
            if (w.endsWith("es")) add(w.dropLast(2))
            add(w.dropLast(1))
        }
        return candidates.firstOrNull { it in lexicon.nouns }
    }

    fun isPluralNoun(word: String): Boolean = singular(word) != null

    // ---------------------------------------------------------------- verbs: analysis

    /** Base form when [word] is an inflected or base form of a known verb. */
    fun verbLemma(word: String): String? {
        val w = word.lowercase()
        if (w in BE_MAP) return "be"
        if (w == "has" || w == "had" || w == "having") return "have"
        if (w == "does" || w == "did" || w == "done") return "do"
        if (w in lexicon.verbs) return w
        pastToBase[w]?.let { return it }
        ppToBase[w]?.let { return it }
        val candidates = mutableListOf<String>()
        when {
            w.endsWith("ying") -> { candidates += w.dropLast(4) + "ie"; candidates += w.dropLast(3) }
            w.endsWith("ing") -> {
                val stem = w.dropLast(3)
                candidates += stem; candidates += stem + "e"
                if (stem.length > 2 && stem.last() == stem[stem.length - 2]) candidates += stem.dropLast(1)
            }
            w.endsWith("ied") -> candidates += w.dropLast(3) + "y"
            w.endsWith("ed") -> {
                val stem = w.dropLast(2)
                candidates += stem; candidates += w.dropLast(1)
                if (stem.length > 2 && stem.last() == stem[stem.length - 2]) candidates += stem.dropLast(1)
            }
            w.endsWith("ies") -> candidates += w.dropLast(3) + "y"
            w.endsWith("es") -> { candidates += w.dropLast(2); candidates += w.dropLast(1) }
            w.endsWith("s") -> candidates += w.dropLast(1)
        }
        return candidates.firstOrNull { it in lexicon.verbs }
    }

    fun isThirdPersonForm(word: String): Boolean {
        val w = word.lowercase()
        val lemma = verbLemma(w) ?: return false
        return lemma != w && thirdPerson(lemma) == w
    }

    fun isPastForm(word: String): Boolean {
        val w = word.lowercase()
        if (w == "was" || w == "were") return true
        val lemma = verbLemma(w) ?: return false
        return lemma != w && past(lemma) == w || pastToBase[w] != null
    }

    fun isPastParticipleForm(word: String): Boolean {
        val w = word.lowercase()
        val lemma = verbLemma(w) ?: return false
        return lemma != w && pastParticiple(lemma) == w || ppToBase[w] != null
    }

    fun isIngForm(word: String): Boolean {
        val w = word.lowercase()
        if (!w.endsWith("ing")) return false
        val lemma = verbLemma(w) ?: return false
        return lemma != w
    }

    /** True when the past participle differs from the simple past (go: went / gone). */
    fun hasDistinctParticiple(base: String) = past(base) != pastParticiple(base)

    /** General lemma: verb base, singular noun, or the word itself. */
    fun lemma(word: String): String {
        val w = word.lowercase()
        if (w in lexicon.nouns || w in lexicon.adjectives) {
            // "glasses", "news" etc. keep themselves; nouns ending in -s handled below.
            return singular(w) ?: w
        }
        verbLemma(w)?.let { return it }
        singular(w)?.let { return it }
        if (w.length > 4 && w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us") && !w.endsWith("is")) {
            return if (w.endsWith("ies")) w.dropLast(3) + "y" else w.dropLast(1)
        }
        return w
    }

    fun indefiniteArticle(word: String): String {
        val w = word.lowercase().trimStart()
        val first = w.takeWhile { it.isLetterOrDigit() }
        if (first.isEmpty()) return "a"
        if (lexicon.aExceptions.any { first.startsWith(it) }) return "a"
        if (lexicon.anExceptions.any { first.startsWith(it) }) return "an"
        if (first.length == 1 || first.all { it.isUpperCase() }) {
            return if (first[0] in "aefhilmnorsx") "an" else "a"
        }
        return if (isVowel(first[0])) "an" else "a"
    }

    companion object {
        private val BE_MAP = setOf("am", "is", "are", "was", "were", "been", "being", "be")
        private val DOUBLING = setOf(
            "begin", "prefer", "refer", "occur", "admit", "commit", "forget", "permit", "regret",
            "control", "upset", "submit", "equip", "omit", "transfer", "compel", "propel", "patrol",
        )

        fun isVowel(c: Char) = c.lowercaseChar() in "aeiou"

        fun syllables(word: String): Int {
            var count = 0
            var prevVowel = false
            for (c in word.lowercase()) {
                val v = isVowel(c) || c == 'y'
                if (v && !prevVowel) count++
                prevVowel = v
            }
            if (word.endsWith("e") && count > 1 && !word.endsWith("le")) count--
            return count.coerceAtLeast(1)
        }
    }
}
