package com.lolaspeak.engine.nlp

import com.lolaspeak.engine.content.EntityDef

data class EntityMention(
    val entity: EntityDef,
    /** Words exactly as the learner wrote them. */
    val surface: String,
    val plural: Boolean,
    val negated: Boolean,
    val tokenStart: Int,
    val tokenEnd: Int,
    /**
     * Who the mention is about when it is not the learner: "your mother" for "My mother is a
     * teacher", "he"/"she" for pronoun subjects. Null means the learner (or unknown).
     */
    val owner: String? = null,
) {
    val id get() = entity.id
    val category get() = entity.c
}

/**
 * Gazetteer-based entity extraction over lemmatized tokens. Longest match wins, so
 * "running shoes" is preferred over "running" + "shoes".
 */
class EntityExtractor(entities: List<EntityDef>, private val morph: Morphology) {
    private val index = HashMap<String, MutableList<EntityDef>>()
    private val maxLen: Int

    init {
        var longest = 1
        for (e in entities) {
            for (form in e.forms) {
                val key = keyOf(Tokenizer.words(form))
                if (key.isEmpty()) continue
                index.getOrPut(key) { mutableListOf() }.let { if (e !in it) it += e }
                longest = maxOf(longest, key.count { it == ' ' } + 1)
            }
        }
        maxLen = longest
    }

    private fun keyOf(words: List<String>) = words.joinToString(" ") { morph.lemma(it) }

    fun extract(words: List<String>): List<EntityMention> {
        val lemmas = words.map { morph.lemma(it) }
        val result = mutableListOf<EntityMention>()
        var i = 0
        while (i < words.size) {
            var matched = false
            for (len in minOf(maxLen, words.size - i) downTo 1) {
                val key = lemmas.subList(i, i + len).joinToString(" ")
                val candidates = index[key] ?: continue
                val entity = candidates.first()
                val surfaceWords = words.subList(i, i + len)
                val last = surfaceWords.last()
                val plural = morph.singular(last) != null && morph.lemma(last) != last || entity.pl && len == 1 && last == entity.forms.first()
                val window = words.subList((i - 3).coerceAtLeast(0), i)
                val negated = window.any { it == "not" || it == "never" || it == "no" }
                result += EntityMention(entity, surfaceWords.joinToString(" "), plural, negated, i, i + len)
                i += len
                matched = true
                break
            }
            if (!matched) i++
        }
        return result.distinctBy { it.entity.id }
    }
}
