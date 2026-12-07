package com.lolaspeak.engine.generation

import com.lolaspeak.engine.content.ContentBundle
import com.lolaspeak.engine.content.EntityDef
import com.lolaspeak.engine.content.Mood
import com.lolaspeak.engine.content.TemplateCategory
import com.lolaspeak.engine.content.TemplateDef
import com.lolaspeak.engine.dialogue.SessionState
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.nlp.Lexicon
import com.lolaspeak.engine.nlp.Morphology
import com.lolaspeak.engine.util.WeightedPicker
import kotlin.math.pow
import kotlin.random.Random

/** Builds grammatically correct slot values (articles, plurals, verb forms) for templates. */
class SlotBuilder(private val lexicon: Lexicon, private val morph: Morphology) {

    /** Slots describing an entity, as the learner referred to it. */
    fun entity(e: EntityDef, pluralUse: Boolean = e.pl, prefix: String = ""): Map<String, String> {
        val base = e.name ?: e.forms.first()
        val lastWord = base.substringAfterLast(' ')
        val uncountable = lastWord.lowercase() in lexicon.uncountableNouns
        val plural = !e.proper && !uncountable && (e.pl || pluralUse)
        val x = when {
            e.proper || uncountable -> base
            plural && !e.pl -> base.substringBeforeLast(lastWord) + morph.plural(lastWord)
            else -> base
        }
        val slots = mutableMapOf(
            "x" to x,
            "X" to x.replaceFirstChar { it.uppercaseChar() },
            "a_x" to if (plural || uncountable || e.proper) x else morph.indefiniteArticle(x) + " " + x,
            "it" to if (plural) "they" else "it",
            "It" to if (plural) "They" else "It",
            "them" to if (plural) "them" else "it",
            "is" to if (plural) "are" else "is",
            "was" to if (plural) "were" else "was",
            "this" to if (plural) "these" else "this",
            "x_sg" to base,
        )
        val act = e.act
        if (act != null) {
            slots["do"] = act
            slots["do_ing"] = morph.inflectPhrase(act, morph::ing)
            slots["Do_ing"] = slots.getValue("do_ing").replaceFirstChar { it.uppercaseChar() }
            slots["do_past"] = morph.inflectPhrase(act, morph::past)
            slots["do_pp"] = morph.inflectPhrase(act, morph::pastParticiple)
            slots["do_3s"] = morph.inflectPhrase(act, morph::thirdPerson)
        }
        return if (prefix.isEmpty()) slots else slots.mapKeys { prefix + it.key }
    }
}

data class Rendered(val templateId: String?, val text: String)

/**
 * Selects and renders templates. Selection is a weighted random choice that considers
 * level fit, topic, mood, and novelty (templates, sentence openings and full sentences
 * already used), with a deterministic random source per turn.
 */
class TemplateEngine(private val content: ContentBundle) {
    private val slotRegex = Regex("\\{([A-Za-z_]+)\\}")
    var validator: ((String) -> Boolean)? = null

    fun requiredSlots(text: String): Set<String> = slotRegex.findAll(text).map { it.groupValues[1] }.toSet()

    fun render(text: String, slots: Map<String, String>): String? {
        var missing = false
        val out = slotRegex.replace(text) { m ->
            slots[m.groupValues[1]] ?: run { missing = true; "" }
        }
        return if (missing) null else finalize(out)
    }

    fun finalize(text: String): String {
        var s = text.replace(Regex("\\s+"), " ").replace(Regex("\\s+([,.!?;:])"), "$1").trim()
        // Capitalize each sentence start.
        s = Regex("(^|[.!?]\\s+)([a-z])").replace(s) { it.groupValues[1] + it.groupValues[2].uppercase() }
        return s
    }

    fun levelWeight(lv: com.lolaspeak.engine.model.LevelRange, level: CefrLevel): Double = when (lv.distance(level)) {
        0 -> 1.0
        1 -> 0.12
        else -> 0.0
    }

    fun pick(
        category: TemplateCategory,
        state: SessionState,
        random: Random,
        slots: Map<String, String> = emptyMap(),
        mood: Mood? = null,
        tags: Set<String> = emptySet(),
        requireTag: String? = null,
        recentTemplateIds: Set<String> = emptySet(),
    ): Rendered? {
        val candidates = content.templatesByCategory[category].orEmpty().filter { t ->
            (t.topics.isEmpty() || state.currentTopic in t.topics) &&
                (requireTag == null || requireTag in t.tags) &&
                // Exclusive templates ("reply", "free") are used only when asked for by tag.
                t.tags.none { it in EXCLUSIVE_TAGS && it != requireTag } &&
                (t.tags.none { it.startsWith("time:") } || t.tags.any { it in tags }) &&
                // Context templates ("ctx:cat:food", "ctx:no", ...) need a matching context.
                (t.tags.none { it.startsWith(CTX) } || t.tags.any { it.startsWith(CTX) && it in tags }) &&
                // "!ctx:third" excludes a template in that context ("I hope you feel better" about a mother).
                t.tags.none { it.startsWith("!") && it.substring(1) in tags } &&
                requiredSlots(t.t).all { it in slots }
        }
        // Templates written for this exact context are preferred over generic ones.
        // A specific template used recently, or whose sentence was already said, is left to the
        // general pool, where novelty weighting makes it rare.
        val specific = candidates.filter { t ->
            t.tags.any { it.startsWith(CTX) } &&
                state.usedTemplates[t.id]?.let { state.botTurn - it < 10 } != true &&
                render(t.t, slots)?.let { normalize(it) in state.usedSentences } != true
        }
        if (specific.isNotEmpty() && random.nextDouble() < SPECIFIC_SHARE) {
            // Context tags come most specific first (entity, category, parent category, ...): a
            // template for "illness" beats one for "problem" when the learner has a headache.
            val matched = tags.filter { tag -> tag.startsWith(CTX) && specific.any { tag in it.tags } }
            val specificity = { t: TemplateDef ->
                val rank = matched.indexOfFirst { it in t.tags }.coerceAtLeast(0)
                SPECIFICITY_DECAY.pow(rank)
            }
            choose(specific.toMutableList(), state, random, slots, mood, recentTemplateIds, specificity)?.let { return it }
        }
        return choose(candidates.toMutableList(), state, random, slots, mood, recentTemplateIds)
    }

    private fun choose(
        pool: MutableList<TemplateDef>, state: SessionState, random: Random, slots: Map<String, String>,
        mood: Mood?, recentTemplateIds: Set<String>, extra: (TemplateDef) -> Double = { 1.0 },
    ): Rendered? {
        repeat(4) {
            val chosen = WeightedPicker.pick(pool, random) { weight(it, state, mood, recentTemplateIds, slots) * extra(it) } ?: return null
            val text = render(chosen.t, slots)
            if (text != null && validator?.invoke(text) != false) {
                remember(state, chosen.id, text)
                return Rendered(chosen.id, text)
            }
            pool.remove(chosen)
        }
        return null
    }

    private fun weight(t: TemplateDef, state: SessionState, mood: Mood?, recent: Set<String>, slots: Map<String, String>): Double {
        var w = t.w * levelWeight(t.lv, state.level)
        if (w == 0.0) return 0.0
        if (t.topics.isNotEmpty()) w *= 2.0
        w *= when {
            t.mood == null -> 1.0
            mood == null -> if (t.mood == Mood.NEUTRAL) 1.0 else 0.0
            t.mood == mood -> 1.6
            t.mood == Mood.NEUTRAL && mood == Mood.POSITIVE -> 0.25
            t.mood == Mood.NEUTRAL && mood != Mood.NEGATIVE -> 0.6
            else -> 0.0
        }
        state.usedTemplates[t.id]?.let { last ->
            val ago = state.botTurn - last
            w *= when {
                ago < 4 -> 0.01
                ago < 10 -> 0.08
                else -> 0.3
            }
        }
        if (t.id in recent) w *= 0.5
        // Avoid starting consecutive sentences the same way ("That's great! ... That's ...").
        val rendered = render(t.t, slots)
        if (opening(rendered ?: t.t) in state.recentOpenings) w *= 0.15
        if (rendered != null && normalize(rendered) in state.usedSentences) w *= 0.02
        return w
    }

    fun remember(state: SessionState, templateId: String?, text: String) {
        if (templateId != null) state.usedTemplates[templateId] = state.botTurn
        state.recentOpenings += opening(text)
        while (state.recentOpenings.size > 5) state.recentOpenings.removeAt(0)
        state.usedSentences += normalize(text)
        while (state.usedSentences.size > 120) state.usedSentences.removeAt(0)
    }

    fun opening(text: String): String =
        text.lowercase().replace(Regex("[^a-z' ]"), " ").trim().split(Regex("\\s+")).take(2).joinToString(" ")

    companion object {
        const val CTX = "ctx:"
        /** Probability of choosing among context-specific templates when any apply. */
        const val SPECIFIC_SHARE = 0.95
        /** Weight factor per step away from the most specific matching context. */
        const val SPECIFICITY_DECAY = 0.3
        val EXCLUSIVE_TAGS = setOf("reply", "free")

        fun normalize(text: String) = text.lowercase().replace(Regex("[^a-z0-9 ]"), "").replace(Regex("\\s+"), " ").trim()
    }
}
