package com.lolaspeak.engine.generation

import com.lolaspeak.engine.content.ContentBundle
import com.lolaspeak.engine.content.FollowUpDef
import com.lolaspeak.engine.content.QuestionDef
import com.lolaspeak.engine.content.QuestionType
import com.lolaspeak.engine.content.ScenarioDef
import com.lolaspeak.engine.content.Tense
import com.lolaspeak.engine.dialogue.AskedQuestion
import com.lolaspeak.engine.dialogue.LearnerContext
import com.lolaspeak.engine.dialogue.QuestionKind
import com.lolaspeak.engine.dialogue.QuestionStat
import com.lolaspeak.engine.dialogue.SessionState
import com.lolaspeak.engine.intent.DialogAct
import com.lolaspeak.engine.intent.UserAnalysis
import com.lolaspeak.engine.intent.YesNo
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.model.ConversationDifficulty
import com.lolaspeak.engine.model.LevelRange
import com.lolaspeak.engine.nlp.EntityMention
import com.lolaspeak.engine.nlp.Morphology
import com.lolaspeak.engine.content.Mood
import com.lolaspeak.engine.util.Hashing
import com.lolaspeak.engine.util.WeightedPicker
import kotlin.random.Random

/** A question the tutor could ask next, with its selection weight. */
data class QuestionCandidate(
    val text: String,
    val kind: QuestionKind,
    val topic: String,
    val weight: Double,
    val id: String? = null,
    val type: QuestionType = QuestionType.OPEN,
    val tense: Tense = Tense.PRESENT,
    val options: List<String> = emptyList(),
    val entityId: String? = null,
    val easy: String? = null,
    val suggestions: List<String> = emptyList(),
) {
    fun toAsked() = AskedQuestion(text, kind, topic, type, tense, id, options, entityId, easy, suggestions)
}

/**
 * Chooses scenarios and bank questions. Daily variation comes from a deterministic
 * per-day jitter combined with the learner's question/scenario history, so every day
 * yields different conversation paths while a session stays reproducible.
 */
class QuestionPlanner(private val content: ContentBundle) {

    fun levelFit(lv: LevelRange, level: CefrLevel, difficulty: ConversationDifficulty): Double {
        if (level in lv) return 1.0
        val d = lv.distance(level)
        return when {
            d == 1 && lv.max < level -> if (difficulty == ConversationDifficulty.EASY) 0.6 else 0.2
            d == 1 && lv.min > level && difficulty.levelStretch > 0 -> 0.3
            else -> 0.0
        }
    }

    fun jitter(id: String, state: SessionState): Double = 0.5 + Hashing.unit(Hashing.fnv64(id), state.seed)

    private fun novelty(stat: QuestionStat?, today: Long): Double {
        stat ?: return 1.3
        val days = today - stat.lastEpochDay
        return when {
            days <= 0 -> 0.04
            days <= 2 -> 0.2
            days <= 6 -> 0.5
            days <= 20 -> 0.85
            else -> 1.0
        }
    }

    /** Set by the engine: true when the learner already gave the answer to [QuestionDef]. */
    var isAnswered: (QuestionDef, SessionState) -> Boolean = { _, _ -> false }

    fun questionWeight(q: QuestionDef, state: SessionState, ctx: LearnerContext, keywords: Set<String> = emptySet()): Double {
        if (q.id in state.askedQuestions) return 0.0
        if (isAnswered(q, state)) return 0.0
        var w = levelFit(q.lv, state.level, ctx.settings.difficulty)
        if (w == 0.0) return 0.0
        w *= novelty(ctx.questionHistory[q.id], state.epochDay)
        w *= jitter(q.id, state)
        if (keywords.isNotEmpty() && q.kw.isNotEmpty()) {
            val overlap = q.kw.count { it.lowercase() in keywords }
            w *= 1.0 + 0.8 * overlap
        }
        if (q.slot != null && ctx.memories.any { it.key == "fact:${q.slot}" && it.sessionId != state.sessionId }) w *= 0.3
        return w
    }

    fun chooseScenario(topic: String, state: SessionState, ctx: LearnerContext, random: Random): ScenarioDef? {
        val all = content.scenariosByTopic[topic].orEmpty()
        fun eligible(sc: ScenarioDef) = sc.id !in state.completedScenarios &&
            sc.entry.any { id -> content.questionById[id]?.let { questionWeight(it, state, ctx) > 0 } == true }
        val pool = all.filter { eligible(it) }
        return WeightedPicker.pick(pool, random) { sc ->
            val fit = levelFit(sc.lv, state.level, ctx.settings.difficulty)
            val last = ctx.scenarioHistory[sc.id]
            val novelty = when {
                last == null -> 1.3
                state.epochDay - last <= 0 -> 0.05
                state.epochDay - last <= 3 -> 0.3
                state.epochDay - last <= 7 -> 0.6
                else -> 1.0
            }
            sc.w * fit * novelty * jitter(sc.id, state)
        }
    }

    fun entryQuestion(scenario: ScenarioDef, state: SessionState, ctx: LearnerContext, random: Random): QuestionDef? {
        val entries = scenario.entry.mapNotNull { content.questionById[it] }
        WeightedPicker.pick(entries, random) { questionWeight(it, state, ctx) }?.let { return it }
        val pool = content.scenarioPool[scenario.id].orEmpty().mapNotNull { content.questionById[it] }
        return WeightedPicker.pick(pool, random) { questionWeight(it, state, ctx) }
    }

    /**
     * Next bank question after [current] given the answer keys. Returns the question and
     * whether it was chosen for a specific answer (not just "any"/the scenario pool).
     */
    fun next(
        current: QuestionDef?,
        keys: List<String>,
        scenarioId: String?,
        state: SessionState,
        ctx: LearnerContext,
        keywords: Set<String>,
        random: Random,
        allowPool: Boolean = true,
    ): Pair<QuestionDef, Boolean>? {
        if (current != null) {
            for (key in keys) {
                val ids = current.n[key] ?: continue
                val eligible = ids.mapNotNull { content.questionById[it] }
                val chosen = WeightedPicker.pick(eligible, random) { questionWeight(it, state, ctx, keywords) }
                if (chosen != null) return chosen to (key != "any")
            }
        }
        if (!allowPool || scenarioId == null) return null
        val pool = content.scenarioPool[scenarioId].orEmpty().mapNotNull { content.questionById[it] }
        return WeightedPicker.pick(pool, random) { questionWeight(it, state, ctx, keywords) }?.let { it to false }
    }

    fun renderText(q: QuestionDef, state: SessionState, random: Random): String {
        val fresh = q.t.filter { TemplateEngine.normalize(it) !in state.askedTexts }
        val pool = fresh.ifEmpty { q.t }
        // Seeded by day as well, so the same question is phrased differently on different days.
        val dayPick = (Hashing.unit(Hashing.fnv64(q.id), state.epochDay, state.seed) * pool.size).toInt().coerceIn(0, pool.size - 1)
        return if (random.nextDouble() < 0.6) pool[dayPick] else pool[random.nextInt(pool.size)]
    }

    fun candidate(q: QuestionDef, topic: String, kind: QuestionKind, text: String, weight: Double = 1.0) = QuestionCandidate(
        text = text, kind = kind, topic = topic, weight = weight, id = q.id, type = q.type, tense = q.tense,
        options = q.opts, easy = q.easy, suggestions = q.s.take(3),
    )

    companion object {
        /** Keys used to look up scripted next questions, most specific first. */
        fun answerKeys(analysis: UserAnalysis, content: ContentBundle): List<String> {
            val keys = mutableListOf<String>()
            if (analysis.act == DialogAct.DONT_KNOW) keys += "unknown"
            analysis.answerIntent?.let { keys += "int:$it" }
            for (m in analysis.entities.filter { !it.negated }) {
                content.categoryChain(m.category).forEach { keys += "cat:${it.id}" }
                keys += "ent:${m.id}"
            }
            when (analysis.optionIndex) {
                null -> {}
                -1 -> keys += "opt:both"
                -2 -> keys += "opt:neither"
                else -> keys += "opt:${analysis.optionIndex}"
            }
            when (analysis.yesNo) {
                YesNo.YES -> keys += "yes"
                YesNo.NO -> keys += "no"
                null -> {}
            }
            when (analysis.mood) {
                Mood.POSITIVE -> keys += "positive"
                Mood.NEGATIVE -> keys += "negative"
                Mood.NEUTRAL -> keys += "neutral"
            }
            keys += "any"
            return keys.distinct()
        }
    }
}

/** Generates follow-up questions from the meaning of the learner's answer. */
class FollowUpPlanner(
    private val content: ContentBundle,
    private val slots: SlotBuilder,
    private val templates: TemplateEngine,
    private val morph: Morphology,
) {
    private val categoryPriority = mapOf(
        "activity" to 1.4, "sport" to 1.4, "hobby" to 1.4, "game" to 1.3, "place" to 1.2, "country" to 1.3, "city" to 1.3,
        "food" to 1.2, "dish" to 1.2, "item" to 1.1, "clothing" to 1.1, "gadget" to 1.1, "person" to 1.0, "job" to 1.2,
        "problem" to 1.3, "event" to 1.2, "pet" to 1.3, "media" to 1.2, "subject" to 1.2,
    )

    /** The entity to build the next question around: new, positive, specific information. */
    fun chooseFocus(analysis: UserAnalysis, state: SessionState): EntityMention? {
        val mentions = analysis.entities.filter { !it.negated }
        if (mentions.isEmpty()) return null
        return mentions.withIndex().maxByOrNull { (i, m) ->
            val chain = content.categoryChain(m.category).map { it.id }
            val prio = chain.firstNotNullOfOrNull { categoryPriority[it] } ?: 1.0
            val discussedBefore = state.discussedEntities[m.id]?.let { it < state.turn } == true
            val hasFollowUps = m.entity.fq.isNotEmpty() || content.categoryChain(m.category).any { it.fq.isNotEmpty() }
            prio * (if (discussedBefore) 0.4 else 1.0) * (if (hasFollowUps) 1.0 else 0.2) * (1.0 + 0.15 * i)
        }?.value
    }

    fun entityCandidates(
        mention: EntityMention,
        analysis: UserAnalysis?,
        state: SessionState,
        tense: Tense,
        tag: String? = null,
        weight: Double = 1.2,
    ): List<QuestionCandidate> {
        val e = mention.entity
        val slotValues = slots.entity(e, mention.plural)
        val lemmas = analysis?.lemmas?.toSet().orEmpty()
        val defs = mutableListOf<Pair<FollowUpDef, Double>>()
        e.fq.forEach { defs += it to 1.4 }
        content.categoryChain(e.c).forEachIndexed { depth, cat -> cat.fq.forEach { defs += it to (1.0 - 0.25 * depth).coerceAtLeast(0.4) } }
        val out = mutableListOf<QuestionCandidate>()
        for ((def, w) in defs) {
            // Never above the learner's level; slightly easier questions are allowed but rarer.
            if (def.lv.min > state.level || def.lv.distance(state.level) > 1) continue
            if (tag != null && def.tag != tag) continue
            if (tag == null && def.tag == "recent") continue
            if (def.tense != null && def.tense != tense) continue
            if (def.verb != null && def.verb !in lemmas) continue
            val text = templates.render(def.t, slotValues) ?: continue
            if (TemplateEngine.normalize(text) in state.askedTexts) continue
            val type = typeOf(text)
            out += QuestionCandidate(
                text = text, kind = QuestionKind.ENTITY_FOLLOWUP, topic = state.currentTopic,
                weight = weight * w * (if (def.verb != null) 1.5 else 1.0) * (if (state.level in def.lv) 1.0 else 0.3),
                type = type, tense = def.tense ?: tense, options = optionsOf(text), entityId = e.id,
                suggestions = suggestionsFor(text, type),
            )
        }
        return out
    }

    companion object {
        private val yesNoStart = Regex("^(do|does|did|are|is|was|were|have|has|had|can|could|would|will|should)\\b", RegexOption.IGNORE_CASE)

        fun typeOf(text: String): QuestionType = when {
            yesNoStart.containsMatchIn(text) && text.contains(" or ") -> QuestionType.CHOICE
            yesNoStart.containsMatchIn(text) -> QuestionType.YES_NO
            else -> QuestionType.OPEN
        }

        /** "Do you run in the morning or in the evening?" -> [in the morning, in the evening] */
        fun optionsOf(text: String): List<String> {
            val idx = text.lastIndexOf(" or ")
            if (idx < 0) return emptyList()
            val right = text.substring(idx + 4).trimEnd('?', '.', '!', ' ')
            val rightWords = right.split(" ")
            val leftWords = text.substring(0, idx).split(" ")
            val left = leftWords.takeLast(rightWords.size.coerceAtMost(leftWords.size)).joinToString(" ")
            return listOf(left, right)
        }

        fun suggestionsFor(question: String, type: QuestionType): List<String> {
            val first = question.trim().split(" ").firstOrNull()?.lowercase() ?: ""
            val subjectYou = question.lowercase().split(" ").getOrNull(1) == "you"
            return when (type) {
                QuestionType.CHOICE -> optionsOf(question).map { it.replaceFirstChar { c -> c.uppercaseChar() } + "." } + "Both, actually."
                QuestionType.YES_NO -> {
                    val pair = when (first) {
                        "do" -> "do" to "don't"
                        "did" -> "did" to "didn't"
                        "have" -> "have" to "haven't"
                        "are" -> "am" to "'m not"
                        "can" -> "can" to "can't"
                        "could" -> "could" to "couldn't"
                        "would" -> "would" to "wouldn't"
                        "will" -> "will" to "won't"
                        "were" -> "was" to "wasn't"
                        else -> null
                    }
                    if (pair != null && subjectYou) {
                        val no = if (pair.second.startsWith("'")) "No, I${pair.second}." else "No, I ${pair.second}."
                        listOf("Yes, I ${pair.first}.", no, "Sometimes.")
                    } else listOf("Yes.", "No, not really.", "I'm not sure.")
                }
                QuestionType.OPEN -> listOf("Let me think...", "I'm not sure.", "Can you say that again?")
            }
        }
    }
}
