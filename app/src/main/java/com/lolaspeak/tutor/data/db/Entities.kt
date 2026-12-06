package com.lolaspeak.tutor.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * Room schema. Learner data (profile, conversations, messages, memory, progress, vocabulary
 * learning state) is written by the app; content tables (topics, templates, intents, grammar,
 * vocabulary catalog) are seeded from assets/content by ContentSeeder and refreshed when the
 * content version changes. The conversation engine itself reads content from the bundle in
 * memory; the content tables power the Grammar/Vocabulary/Topics screens and queries.
 */

@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: Int = 1,
    val name: String?,
    val level: String,
    val createdAt: Long,
    /** Per-installation seed for deterministic daily variation. */
    val userSeed: Long,
    val onboardingDone: Boolean,
)

@Entity(tableName = "conversation", indices = [Index(value = ["sessionId"], unique = true)])
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val startedAt: Long,
    val updatedAt: Long,
    val epochDay: Long,
    val topics: String,
    val level: String,
    /** Serialized engine SessionState: restarting the app resumes exactly here. */
    val stateJson: String,
    val learnerTurns: Int = 0,
    val corrections: Int = 0,
    val newWords: Int = 0,
    val ended: Boolean = false,
    val title: String,
)

@Entity(
    tableName = "chat_message",
    foreignKeys = [ForeignKey(entity = ConversationEntity::class, parentColumns = ["id"], childColumns = ["conversationId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("conversationId")],
)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val fromUser: Boolean,
    val text: String,
    val timestamp: Long,
    val turn: Int,
    /** GrammarCorrection as JSON (learner messages only). */
    val correctionJson: String? = null,
    /** Vocabulary highlights as JSON (tutor messages only). */
    val highlightsJson: String? = null,
    /** Suggested replies as JSON (tutor messages only). */
    val suggestionsJson: String? = null,
)

@Entity(tableName = "topic")
data class TopicEntity(
    @PrimaryKey val id: String,
    val name: String,
    val icon: String,
    val description: String,
    val keywords: String,
    val sortOrder: Int,
)

@Entity(tableName = "sub_topic", indices = [Index("topicId")])
data class SubTopicEntity(
    @PrimaryKey val id: String,
    val topicId: String,
    val name: String,
    val keywords: String,
)

@Entity(tableName = "sentence_template", indices = [Index("category")])
data class SentenceTemplateEntity(
    @PrimaryKey val id: String,
    val category: String,
    val text: String,
    val levelRange: String,
    val weight: Double,
    val mood: String?,
    val topics: String,
    val tags: String,
)

@Entity(tableName = "intent")
data class IntentEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val topic: String?,
    val entity: String?,
)

@Entity(
    tableName = "intent_example",
    foreignKeys = [ForeignKey(entity = IntentEntity::class, parentColumns = ["id"], childColumns = ["intentId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("intentId")],
)
data class IntentExampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val intentId: String,
    val text: String,
)

/** Vocabulary catalog entry plus the learner's spaced-repetition state for it. */
@Entity(tableName = "vocabulary", indices = [Index("topic"), Index("inList"), Index("dueDay")])
data class VocabularyEntity(
    @PrimaryKey val word: String,
    val pos: String,
    val definition: String,
    val example: String,
    val level: String,
    val topic: String,
    val synonyms: String,
    val difficulty: Int,
    /** True once the learner met the word (it is then part of "My words"). */
    val inList: Boolean = false,
    val status: String = "NEW",
    val ease: Double = 2.5,
    val intervalDays: Int = 0,
    val repetitions: Int = 0,
    val lapses: Int = 0,
    val dueDay: Long = 0,
    val addedDay: Long = 0,
    val timesSeen: Int = 0,
)

@Entity(tableName = "grammar_rule")
data class GrammarRuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val level: String,
    val type: String,
    val explanation: String,
    val examples: String,
)

@Entity(tableName = "grammar_error_pattern", indices = [Index("ruleId")])
data class GrammarErrorPatternEntity(
    @PrimaryKey val id: String,
    val ruleId: String,
    val find: String,
    val replace: String,
    val confidence: Double,
    val minor: Boolean,
    val note: String?,
)

/** How often the learner made each kind of mistake (drives the Grammar screen and reviews). */
@Entity(tableName = "grammar_mistake")
data class GrammarMistakeEntity(
    @PrimaryKey val ruleId: String,
    val count: Int,
    val lastDay: Long,
    val lastOriginal: String,
    val lastCorrected: String,
)

@Entity(tableName = "conversation_memory")
data class ConversationMemoryEntity(
    @PrimaryKey val key: String,
    val type: String,
    val value: String,
    val entityId: String?,
    val category: String?,
    val topic: String?,
    val sessionId: String,
    val createdDay: Long,
    val lastUsedDay: Long,
    val mentions: Int,
    val confidence: Double,
)

/** Daily activity, one row per day. */
@Entity(tableName = "learning_progress")
data class LearningProgressEntity(
    @PrimaryKey val epochDay: Long,
    val conversations: Int = 0,
    val messages: Int = 0,
    val correctMessages: Int = 0,
    val corrections: Int = 0,
    val wordsLearned: Int = 0,
    val reviews: Int = 0,
    val seconds: Long = 0,
)

/** When each scenario was last completed (scenarios rotate across days). */
@Entity(tableName = "daily_scenario")
data class DailyScenarioEntity(
    @PrimaryKey val scenarioId: String,
    val topic: String,
    val lastCompletedDay: Long,
    val timesCompleted: Int,
)

@Entity(tableName = "question_history")
data class QuestionHistoryEntity(
    @PrimaryKey val questionId: String,
    val lastEpochDay: Long,
    val count: Int,
)

@Entity(tableName = "user_learning_statistics")
data class UserLearningStatisticsEntity(
    @PrimaryKey val id: Int = 1,
    val totalConversations: Int = 0,
    val totalMessages: Int = 0,
    val totalCorrections: Int = 0,
    val totalWords: Int = 0,
    val totalSeconds: Long = 0,
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val lastActiveDay: Long = -1,
    val topicCounts: String = "{}",
)

/** Bookkeeping: which content version is seeded. */
@Entity(tableName = "content_meta")
data class ContentMetaEntity(
    @PrimaryKey val id: Int = 1,
    val version: Int,
    val hash: Long,
)
