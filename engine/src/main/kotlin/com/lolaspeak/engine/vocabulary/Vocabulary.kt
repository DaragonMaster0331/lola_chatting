package com.lolaspeak.engine.vocabulary

import com.lolaspeak.engine.content.ContentBundle
import com.lolaspeak.engine.content.VocabDef
import com.lolaspeak.engine.dialogue.VocabHighlight
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.nlp.Morphology
import com.lolaspeak.engine.util.WeightedPicker
import kotlin.random.Random

/** Finds, introduces and highlights vocabulary in the conversation. */
class VocabularyCoach(private val content: ContentBundle, private val morph: Morphology) {
    private val single = content.vocabulary.filter { ' ' !in it.w }.associateBy { it.w.lowercase() }
    private val phrases = content.vocabulary.filter { ' ' in it.w }

    /** Vocabulary items appearing in a text (lemma-aware for single words). */
    fun find(text: String): List<VocabDef> {
        val low = text.lowercase()
        val words = Regex("[a-z]+(?:'[a-z]+)?").findAll(low).map { it.value }.toList()
        val found = LinkedHashMap<String, VocabDef>()
        for (w in words) {
            val v = single[w] ?: single[morph.lemma(w)] ?: continue
            found[v.w] = v
        }
        for (p in phrases) if (Regex("\\b" + Regex.escape(p.w.lowercase()) + "\\b").containsMatchIn(low)) found[p.w] = p
        return found.values.toList()
    }

    /** Words worth adding to the learner's list from their own message. */
    fun fromLearner(text: String, level: CefrLevel): List<String> =
        find(text).filter { it.lv.rank >= level.rank - 1 && it.lv.rank >= 1 }.map { it.w }

    /** Picks a new useful word for the topic at (or just above) the learner's level. */
    fun pickIntroduction(topic: String, level: CefrLevel, known: Set<String>, introduced: List<String>, random: Random): VocabDef? {
        val pool = content.vocabulary.filter {
            (it.topic == topic || (topic == "free" && it.topic == "general")) &&
                it.lv.rank in level.rank..(level.rank + 1) && it.w !in known && it.w !in introduced
        }
        return WeightedPicker.pick(pool, random) { if (it.lv == level) 1.0 else 0.5 }
    }

    /** Highlights vocabulary in a tutor message that is new or still being learned. */
    fun highlight(text: String, level: CefrLevel, statuses: Map<String, VocabStatus>, extra: String?): List<VocabHighlight> {
        val out = mutableListOf<VocabHighlight>()
        val low = text.lowercase()
        for (v in find(text)) {
            val status = statuses[v.w]
            val worth = v.w == extra || (status != null && status != VocabStatus.MASTERED) || (status == null && v.lv.rank >= level.rank && v.lv.rank >= 1)
            if (!worth) continue
            val forms = listOf(v.w.lowercase()) + if (' ' !in v.w) listOf(morph.plural(v.w.lowercase()), morph.thirdPerson(v.w.lowercase()), morph.ing(v.w.lowercase()), morph.past(v.w.lowercase())) else emptyList()
            for (f in forms.distinct()) {
                val m = Regex("\\b" + Regex.escape(f) + "\\b").find(low) ?: continue
                if (out.none { it.start < m.range.last + 1 && m.range.first < it.end }) out += VocabHighlight(v.w, m.range.first, m.range.last + 1)
                break
            }
        }
        return out.sortedBy { it.start }
    }
}
