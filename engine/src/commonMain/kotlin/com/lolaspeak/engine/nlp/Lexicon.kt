package com.lolaspeak.engine.nlp

import com.lolaspeak.engine.content.LexiconDef

/**
 * Word lists used by the NLP and grammar engines. Open-class lists (verbs, nouns, ...)
 * come from content; closed-class function words are part of the grammar of English
 * and are defined here.
 */
class Lexicon(def: LexiconDef) {
    val verbs: Set<String> = def.verbs.map { it.lowercase() }.toSet() + def.irregular.map { it[0].lowercase() }
    val countableNouns: Set<String> = (def.nouns + def.jobs).map { it.lowercase() }.toSet()
    val uncountableNouns: Set<String> = def.uncountable.map { it.lowercase() }.toSet()
    val nouns: Set<String> = countableNouns + uncountableNouns
    val adjectives: Set<String> = def.adjectives.map { it.lowercase() }.toSet()
    val positive: Set<String> = def.positive.map { it.lowercase() }.toSet()
    val negative: Set<String> = def.negative.map { it.lowercase() }.toSet()
    val stopwords: Set<String> = def.stopwords.map { it.lowercase() }.toSet() + FUNCTION_WORDS
    val contractions: Map<String, String> = def.contractions.mapKeys { it.key.lowercase() }
    val misspellings: Map<String, String> = def.misspellings.mapKeys { it.key.lowercase() }
    val jobs: Set<String> = def.jobs.map { it.lowercase() }.toSet()
    val verbNouns: Set<String> = def.verbNouns.map { it.lowercase() }.toSet()
    val anExceptions: Set<String> = def.anExceptions.map { it.lowercase() }.toSet()
    val aExceptions: Set<String> = def.aExceptions.map { it.lowercase() }.toSet()
    val irregular: List<List<String>> = def.irregular.map { row -> row.map { it.lowercase() } }
    val irregularPlurals: Map<String, String> = def.irregularPlurals.mapKeys { it.key.lowercase() }
    val evaluativePositive: Set<String> = def.evaluative["positive"].orEmpty().map { it.lowercase() }.toSet()
    val evaluativeNegative: Set<String> = def.evaluative["negative"].orEmpty().map { it.lowercase() }.toSet()

    fun isStopword(word: String) = word.lowercase() in stopwords

    companion object {
        val SUBJECT_PRONOUNS = setOf("i", "you", "he", "she", "it", "we", "they")
        val THIRD_SINGULAR_PRONOUNS = setOf("he", "she", "it")
        val OBJECT_PRONOUNS = setOf("me", "him", "her", "us", "them")
        val POSSESSIVES = setOf("my", "your", "his", "her", "its", "our", "their")
        val ARTICLES = setOf("a", "an", "the")
        val DETERMINERS = setOf(
            "this", "that", "these", "those", "some", "any", "every", "each", "no", "another",
            "many", "much", "few", "several", "all", "both", "either", "neither", "other", "more", "most", "less", "enough",
        )
        val PREPOSITIONS = setOf(
            "in", "on", "at", "to", "for", "with", "about", "from", "of", "by", "into", "onto", "over", "under",
            "after", "before", "during", "between", "through", "without", "around", "near", "behind", "across",
            "against", "along", "among", "since", "until", "till", "toward", "towards", "upon", "within", "like",
        )
        val CONJUNCTIONS = setOf("and", "but", "or", "so", "because", "if", "when", "while", "although", "though", "than", "unless", "since", "as")
        val MODALS = setOf("can", "could", "will", "would", "shall", "should", "may", "might", "must")
        val BE_FORMS = setOf("be", "am", "is", "are", "was", "were", "been", "being")
        val HAVE_FORMS = setOf("have", "has", "had", "having")
        val DO_FORMS = setOf("do", "does", "did")
        val WH_WORDS = setOf("what", "where", "when", "why", "who", "whom", "whose", "which", "how")
        val NUMBER_WORDS = mapOf(
            "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7,
            "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12, "twenty" to 20,
            "hundred" to 100, "thousand" to 1000,
        )
        private val FUNCTION_WORDS = SUBJECT_PRONOUNS + OBJECT_PRONOUNS + POSSESSIVES + ARTICLES + DETERMINERS +
            PREPOSITIONS + CONJUNCTIONS + MODALS + BE_FORMS + HAVE_FORMS + DO_FORMS +
            setOf("not", "very", "really", "too", "also", "just", "so", "yes", "no", "yeah", "ok", "okay", "um", "uh")
    }
}
