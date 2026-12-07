package com.lolaspeak.engine.dialogue

import com.lolaspeak.engine.content.QuestionType
import com.lolaspeak.engine.content.Tense
import com.lolaspeak.engine.grammar.GrammarCorrection
import com.lolaspeak.engine.memory.MemoryItem
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.model.EngineSettings
import com.lolaspeak.engine.vocabulary.VocabStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The dialogue state machine's stages. */
@Serializable
enum class DialogueStage {
    GREETING,
    INTRODUCTION,
    TOPIC_DISCOVERY,
    ASK_QUESTION,
    WAIT_FOR_ANSWER,
    UNDERSTAND_ANSWER,
    RESPOND_TO_ANSWER,
    ASK_FOLLOWUP,
    EXPAND_CONVERSATION,
    REVIEW_ENGLISH,
    CONTINUE_OR_CHANGE_TOPIC,
    END_CONVERSATION,
}

@Serializable
enum class QuestionKind { BANK, SMALLTALK, ENTITY_FOLLOWUP, GENERIC_FOLLOWUP, OPINION, COMPARISON, MEMORY, NAME, TOPIC_CHOICE, WRAP_UP }

/** The question the tutor is currently waiting for an answer to. */
@Serializable
data class AskedQuestion(
    val text: String,
    val kind: QuestionKind,
    val topic: String,
    val type: QuestionType = QuestionType.OPEN,
    val tense: Tense = Tense.PRESENT,
    /** Question bank id, when the question comes from content. */
    val id: String? = null,
    val options: List<String> = emptyList(),
    val entityId: String? = null,
    val easy: String? = null,
    val suggestions: List<String> = emptyList(),
)

/**
 * Everything needed to continue a conversation deterministically. Persisted after every
 * turn, so restarting the app resumes exactly where the learner left off.
 */
@Serializable
data class SessionState(
    val sessionId: String,
    val seed: Long,
    val epochDay: Long,
    val level: CefrLevel,
    val topics: List<String>,
    var currentTopic: String,
    var stage: DialogueStage = DialogueStage.GREETING,
    var turn: Int = 0,
    var botTurn: Int = 0,
    var topicIndex: Int = 0,
    var scenarioId: String? = null,
    var scenarioQuestions: Int = 0,
    var question: AskedQuestion? = null,
    var lastBankQuestionId: String? = null,
    var followDepth: Int = 0,
    var expandedInScenario: Boolean = false,
    var expectingName: Boolean = false,
    var offeredWrapUp: Boolean = false,
    var ended: Boolean = false,
    var userName: String? = null,
    var lastCorrectionTurn: Int = -100,
    var lastReviewTurn: Int = 0,
    var lastVocabTurn: Int = -100,
    var lastOpinionWhy: String? = null,
    var smalltalkDone: Boolean = false,
    var messagesAnalyzed: Int = 0,
    val askedQuestions: MutableList<String> = mutableListOf(),
    val askedTexts: MutableList<String> = mutableListOf(),
    val usedTemplates: MutableMap<String, Int> = mutableMapOf(),
    val usedSentences: MutableList<String> = mutableListOf(),
    val recentOpenings: MutableList<String> = mutableListOf(),
    val discussedEntities: MutableMap<String, Int> = mutableMapOf(),
    val completedScenarios: MutableList<String> = mutableListOf(),
    val memoryRefsUsed: MutableList<String> = mutableListOf(),
    val introducedVocab: MutableList<String> = mutableListOf(),
    val sessionErrors: MutableList<String> = mutableListOf(),
    val reviewedRules: MutableList<String> = mutableListOf(),
    val usedOpinions: MutableList<String> = mutableListOf(),
) {
    fun deepCopy(): SessionState = JSON.decodeFromString(serializer(), JSON.encodeToString(serializer(), this))
    fun toJson(): String = JSON.encodeToString(serializer(), this)

    companion object {
        val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        fun fromJson(json: String): SessionState = JSON.decodeFromString(serializer(), json)
    }
}

@Serializable
data class SessionParams(
    val topics: List<String>,
    val epochDay: Long,
    val hourOfDay: Int = 12,
    /** How many sessions were already started today (adds variety within a day). */
    val sessionIndexToday: Int = 0,
    /** Per-installation random seed. */
    val userSeed: Long = 0L,
    val sessionId: String = "session-$epochDay-$sessionIndexToday",
)

@Serializable
data class QuestionStat(val lastEpochDay: Long, val count: Int)

@Serializable
/** A read-only snapshot of what the app knows about the learner. */
data class LearnerContext(
    val settings: EngineSettings = EngineSettings(),
    val userName: String? = null,
    val memories: List<MemoryItem> = emptyList(),
    val questionHistory: Map<String, QuestionStat> = emptyMap(),
    /** scenario id -> epoch day it was last completed. */
    val scenarioHistory: Map<String, Long> = emptyMap(),
    val vocabulary: Map<String, VocabStatus> = emptyMap(),
    /** Grammar rule ids ordered by how often the learner gets them wrong. */
    val frequentErrors: List<String> = emptyList(),
    val conversationCount: Int = 0,
)

@Serializable
data class VocabHighlight(val word: String, val start: Int, val end: Int)

@Serializable
data class BotMessage(val text: String, val highlights: List<VocabHighlight> = emptyList())

@Serializable
data class SessionSummary(val learnerTurns: Int, val corrections: Int, val newWords: Int, val topics: List<String>)

@Serializable
/** Output of one engine step. The app persists it; the engine itself is stateless. */
data class TurnResult(
    val state: SessionState,
    val message: BotMessage,
    val correction: GrammarCorrection?,
    val newMemories: List<MemoryItem>,
    val usedMemoryKeys: List<String>,
    val askedQuestionId: String?,
    /** Vocabulary the learner met or used this turn (to add to the learning list). */
    val vocabulary: List<String>,
    val introducedWord: String?,
    val suggestions: List<String>,
    val stages: List<DialogueStage>,
    val completedScenario: String?,
    val ended: Boolean,
    val summary: SessionSummary? = null,
)
