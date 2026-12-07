package com.lolaspeak.engine.intent

import com.lolaspeak.engine.content.Mood
import com.lolaspeak.engine.content.Tense
import com.lolaspeak.engine.nlp.EntityMention
import com.lolaspeak.engine.nlp.Sentiment

/** What the learner is doing with their message (independent of topic). */
enum class DialogAct {
    GREETING, FAREWELL, AFFIRM, DENY, THANKS, ASK_BACK, CLARIFY, DONT_KNOW,
    ASK_MEANING, CHANGE_TOPIC, ASK_WHY, USER_QUESTION, STATEMENT;

    companion object {
        fun fromId(id: String): DialogAct? = entries.firstOrNull { it.name.equals(id.removePrefix("act."), ignoreCase = true) }
    }
}

enum class YesNo { YES, NO }

/** Result of understanding one learner message. */
data class UserAnalysis(
    val raw: String,
    val normalized: String,
    val words: List<String>,
    val lemmas: List<String>,
    val keywords: List<String>,
    val act: DialogAct,
    val actConfidence: Double,
    val actSource: String,
    val answerIntent: String?,
    val answerIntentScore: Double,
    val entities: List<EntityMention>,
    val sentiment: Sentiment,
    val yesNo: YesNo?,
    val tense: Tense?,
    val topicScores: Map<String, Double>,
    val detectedTopic: String?,
    val optionIndex: Int?,
    val askedMeaningOf: String?,
    val requestedTopic: String?,
    val nameCandidate: String?,
    val isQuestion: Boolean,
    val expressesOpinion: Boolean,
) {
    val mood: Mood get() = sentiment.mood
    val wordCount: Int get() = words.size
    val contentWordCount: Int get() = keywords.size
}
