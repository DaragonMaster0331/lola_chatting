package com.lolaspeak.engine.memory

import com.lolaspeak.engine.content.ContentBundle
import com.lolaspeak.engine.content.QuestionDef
import com.lolaspeak.engine.dialogue.SessionState
import com.lolaspeak.engine.intent.DialogAct
import com.lolaspeak.engine.intent.UserAnalysis
import com.lolaspeak.engine.content.Tense
import kotlinx.serialization.Serializable
import kotlin.random.Random

@Serializable
enum class MemoryType { NAME, INTEREST, DISLIKE, FACT, EXPERIENCE, PLAN }

@Serializable
data class MemoryItem(
    val key: String,
    val type: MemoryType,
    val value: String,
    val entityId: String? = null,
    val category: String? = null,
    val topic: String? = null,
    val sessionId: String = "",
    val createdDay: Long = 0,
    val lastUsedDay: Long = -1,
    val mentions: Int = 1,
    val confidence: Double = 0.7,
)

/**
 * Extracts long-term facts about the learner from their answers and selects relevant
 * memories when generating conversation ("You mentioned that you enjoy football...").
 */
class MemoryManager(private val content: ContentBundle) {
    private val likeCue = Regex("\\b(i|i really|i also|i just|i absolutely|i still) (like|love|enjoy|adore|prefer|am into|am a fan of|am crazy about|am interested in)\\b")
    private val favoriteCue = Regex("\\bmy favorite\\b")
    private val dislikeCue = Regex("\\b(i do not like|i do not really like|i hate|i can not stand|i do not enjoy|i dislike|i am not into|i am not a fan of)\\b")
    private val interestCategories = setOf("sport", "activity", "hobby", "game", "music", "food", "drink", "art", "media", "pet", "dish", "instrument", "genre")

    fun extract(analysis: UserAnalysis, state: SessionState, question: QuestionDef?, epochDay: Long): List<MemoryItem> {
        if (analysis.act in setOf(DialogAct.CLARIFY, DialogAct.ASK_MEANING, DialogAct.FAREWELL, DialogAct.CHANGE_TOPIC)) return emptyList()
        val out = mutableListOf<MemoryItem>()
        val topic = state.currentTopic
        fun item(key: String, type: MemoryType, value: String, entityId: String?, category: String?, conf: Double) =
            MemoryItem(key, type, value, entityId, category, topic, state.sessionId, epochDay, -1, 1, conf)

        if (analysis.nameCandidate != null && state.expectingName) {
            out += item("name", MemoryType.NAME, analysis.nameCandidate, null, null, 0.95)
        }
        val text = analysis.normalized
        val likes = likeCue.containsMatchIn(text) || favoriteCue.containsMatchIn(text)
        val dislikes = dislikeCue.containsMatchIn(text)
        for (m in analysis.entities.filter { it.owner == null }) {
            val e = m.entity
            val display = e.name ?: e.forms.first()
            val chain = content.categoryChain(e.c).map { it.id }
            val interesting = chain.any { it in interestCategories }
            when {
                dislikes && (m.negated || !likes) -> out += item("dislike:${e.id}", MemoryType.DISLIKE, display, e.id, e.c, 0.8)
                likes && !m.negated -> out += item("interest:${e.id}", MemoryType.INTEREST, display, e.id, e.c, 0.85)
                analysis.tense == Tense.PAST && chain.any { it in setOf("country", "city", "place", "landmark") } && !m.negated ->
                    out += item("experience:${e.id}", MemoryType.EXPERIENCE, display, e.id, e.c, 0.7)
                analysis.tense == Tense.FUTURE && !m.negated -> out += item("plan:${e.id}", MemoryType.PLAN, display, e.id, e.c, 0.6)
                interesting && !m.negated && analysis.sentiment.score >= 0 && question?.slot in setOf("hobby", "free_time", "weekend", "sport", "favorite_food", "music") ->
                    out += item("interest:${e.id}", MemoryType.INTEREST, display, e.id, e.c, 0.7)
            }
        }
        val slot = question?.slot
        if (slot != null && analysis.act != DialogAct.DONT_KNOW) {
            val main = analysis.entities.firstOrNull { !it.negated && it.owner == null }
            when {
                main != null -> out += item("fact:$slot", MemoryType.FACT, main.entity.name ?: main.entity.forms.first(), main.id, main.category, 0.75)
                analysis.keywords.size in 1..3 && analysis.wordCount <= 6 ->
                    out += item("fact:$slot", MemoryType.FACT, analysis.keywords.joinToString(" "), null, null, 0.5)
            }
        }
        return out.distinctBy { it.key }
    }

    /** Picks a memory worth referencing in the current topic, if any. */
    fun select(memories: List<MemoryItem>, state: SessionState, epochDay: Long, random: Random): MemoryItem? {
        val topic = state.currentTopic
        val candidates = memories.filter {
            it.type in setOf(MemoryType.INTEREST, MemoryType.EXPERIENCE, MemoryType.PLAN) && it.entityId != null &&
                it.sessionId != state.sessionId && it.key !in state.memoryRefsUsed && it.lastUsedDay < epochDay &&
                content.entityById.containsKey(it.entityId)
        }
        val scored = candidates.map { m ->
            val e = content.entityById.getValue(m.entityId!!)
            val relevance = when {
                topic in e.topics -> 2.0
                m.topic == topic -> 1.5
                topic == "free" -> 1.0
                else -> 0.0
            }
            m to relevance * m.confidence * (1.0 + 0.1 * minOf(m.mentions, 5)) * (if (m.lastUsedDay < 0) 1.2 else 1.0)
        }.filter { it.second > 0.5 }
        if (scored.isEmpty()) return null
        return com.lolaspeak.engine.util.WeightedPicker.pick(scored, random) { it.second }?.first
    }
}
