package com.lolaspeak.tutor.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM user_profile WHERE id = 1")
    fun observe(): Flow<UserProfileEntity?>

    @Query("SELECT * FROM user_profile WHERE id = 1")
    suspend fun get(): UserProfileEntity?

    @Upsert
    suspend fun upsert(profile: UserProfileEntity)
}

data class ConversationListItem(
    val id: Long,
    val title: String,
    val topics: String,
    val startedAt: Long,
    val ended: Boolean,
    val learnerTurns: Int,
    val corrections: Int,
    val messageCount: Int,
)

@Dao
interface ConversationDao {
    @Insert
    suspend fun insert(conversation: ConversationEntity): Long

    @Query("UPDATE conversation SET stateJson = :stateJson, updatedAt = :now, learnerTurns = :turns, corrections = :corrections, newWords = :newWords, ended = :ended WHERE id = :id")
    suspend fun updateState(id: Long, stateJson: String, now: Long, turns: Int, corrections: Int, newWords: Int, ended: Boolean)

    @Query("SELECT * FROM conversation WHERE id = :id")
    suspend fun get(id: Long): ConversationEntity?

    @Query("SELECT * FROM conversation WHERE ended = 0 ORDER BY updatedAt DESC LIMIT 1")
    suspend fun latestOpen(): ConversationEntity?

    @Query("SELECT * FROM conversation WHERE ended = 0 ORDER BY updatedAt DESC LIMIT 1")
    fun observeLatestOpen(): Flow<ConversationEntity?>

    @Query(
        "SELECT c.id, c.title, c.topics, c.startedAt, c.ended, c.learnerTurns, c.corrections, " +
            "(SELECT COUNT(*) FROM chat_message m WHERE m.conversationId = c.id) AS messageCount " +
            "FROM conversation c ORDER BY c.startedAt DESC",
    )
    fun observeList(): Flow<List<ConversationListItem>>

    @Query("SELECT COUNT(*) FROM conversation WHERE epochDay = :day")
    suspend fun countOnDay(day: Long): Int

    @Query("SELECT COUNT(*) FROM conversation")
    suspend fun count(): Int

    @Query("DELETE FROM conversation WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface MessageDao {
    @Insert
    suspend fun insert(message: ChatMessageEntity): Long

    @Query("SELECT * FROM chat_message WHERE conversationId = :conversationId ORDER BY id")
    fun observe(conversationId: Long): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_message WHERE conversationId = :conversationId ORDER BY id")
    suspend fun list(conversationId: Long): List<ChatMessageEntity>
}

@Dao
interface ContentDao {
    @Upsert suspend fun upsertTopics(items: List<TopicEntity>)
    @Upsert suspend fun upsertSubTopics(items: List<SubTopicEntity>)
    @Upsert suspend fun upsertTemplates(items: List<SentenceTemplateEntity>)
    @Upsert suspend fun upsertIntents(items: List<IntentEntity>)
    @Insert suspend fun insertIntentExamples(items: List<IntentExampleEntity>)
    @Upsert suspend fun upsertGrammarRules(items: List<GrammarRuleEntity>)
    @Upsert suspend fun upsertGrammarPatterns(items: List<GrammarErrorPatternEntity>)

    @Query("DELETE FROM topic") suspend fun clearTopics()
    @Query("DELETE FROM sub_topic") suspend fun clearSubTopics()
    @Query("DELETE FROM sentence_template") suspend fun clearTemplates()
    @Query("DELETE FROM intent") suspend fun clearIntents()
    @Query("DELETE FROM grammar_rule") suspend fun clearGrammarRules()
    @Query("DELETE FROM grammar_error_pattern") suspend fun clearGrammarPatterns()

    @Query("SELECT * FROM topic ORDER BY sortOrder")
    fun observeTopics(): Flow<List<TopicEntity>>

    @Query("SELECT * FROM grammar_rule ORDER BY CASE level WHEN 'A1' THEN 0 WHEN 'A2' THEN 1 WHEN 'B1' THEN 2 WHEN 'B2' THEN 3 WHEN 'C1' THEN 4 ELSE 5 END, name")
    fun observeGrammarRules(): Flow<List<GrammarRuleEntity>>

    @Query("SELECT * FROM content_meta WHERE id = 1")
    suspend fun meta(): ContentMetaEntity?

    @Upsert
    suspend fun setMeta(meta: ContentMetaEntity)
}

@Dao
interface VocabularyDao {
    /** Inserts catalog rows without touching the learning state of existing words. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCatalog(items: List<VocabularyEntity>)

    @Query("UPDATE vocabulary SET pos = :pos, definition = :definition, example = :example, level = :level, topic = :topic, synonyms = :synonyms, difficulty = :difficulty WHERE word = :word")
    suspend fun updateCatalog(word: String, pos: String, definition: String, example: String, level: String, topic: String, synonyms: String, difficulty: Int)

    @Query("SELECT * FROM vocabulary WHERE word = :word")
    suspend fun get(word: String): VocabularyEntity?

    @Upsert
    suspend fun upsert(item: VocabularyEntity)

    @Query("UPDATE vocabulary SET inList = 1, addedDay = CASE WHEN inList = 0 THEN :day ELSE addedDay END, dueDay = CASE WHEN inList = 0 THEN :day ELSE dueDay END, timesSeen = timesSeen + 1 WHERE word = :word")
    suspend fun markSeen(word: String, day: Long)

    @Query("SELECT * FROM vocabulary WHERE inList = 1 ORDER BY addedDay DESC, word")
    fun observeMyWords(): Flow<List<VocabularyEntity>>

    @Query("SELECT * FROM vocabulary WHERE inList = 1 AND dueDay <= :day ORDER BY dueDay, word")
    suspend fun due(day: Long): List<VocabularyEntity>

    @Query("SELECT COUNT(*) FROM vocabulary WHERE inList = 1 AND dueDay <= :day")
    fun observeDueCount(day: Long): Flow<Int>

    @Query("SELECT word, status FROM vocabulary WHERE inList = 1")
    suspend fun statuses(): List<WordStatus>

    @Query("SELECT COUNT(*) FROM vocabulary WHERE inList = 1 AND status IN ('FAMILIAR', 'MASTERED')")
    fun observeLearnedCount(): Flow<Int>

    @Query("UPDATE vocabulary SET inList = 0, status = 'NEW', ease = 2.5, intervalDays = 0, repetitions = 0, lapses = 0, dueDay = 0, addedDay = 0, timesSeen = 0")
    suspend fun resetLearning()
}

data class WordStatus(val word: String, val status: String)

@Dao
interface GrammarMistakeDao {
    @Query("SELECT * FROM grammar_mistake WHERE ruleId = :ruleId")
    suspend fun get(ruleId: String): GrammarMistakeEntity?

    @Upsert
    suspend fun upsert(item: GrammarMistakeEntity)

    @Query("SELECT * FROM grammar_mistake ORDER BY count DESC")
    fun observeAll(): Flow<List<GrammarMistakeEntity>>

    @Query("SELECT ruleId FROM grammar_mistake ORDER BY count DESC LIMIT 10")
    suspend fun frequentRuleIds(): List<String>

    @Query("DELETE FROM grammar_mistake")
    suspend fun clear()
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM conversation_memory")
    suspend fun all(): List<ConversationMemoryEntity>

    @Query("SELECT * FROM conversation_memory WHERE `key` = :key")
    suspend fun get(key: String): ConversationMemoryEntity?

    @Upsert
    suspend fun upsert(item: ConversationMemoryEntity)

    @Query("UPDATE conversation_memory SET lastUsedDay = :day WHERE `key` IN (:keys)")
    suspend fun markUsed(keys: List<String>, day: Long)

    @Query("DELETE FROM conversation_memory")
    suspend fun clear()
}

@Dao
interface ProgressDao {
    @Query("SELECT * FROM learning_progress WHERE epochDay = :day")
    suspend fun day(day: Long): LearningProgressEntity?

    @Upsert
    suspend fun upsertDay(item: LearningProgressEntity)

    @Query("SELECT * FROM learning_progress WHERE epochDay >= :fromDay ORDER BY epochDay")
    fun observeSince(fromDay: Long): Flow<List<LearningProgressEntity>>

    @Query("SELECT * FROM user_learning_statistics WHERE id = 1")
    suspend fun stats(): UserLearningStatisticsEntity?

    @Query("SELECT * FROM user_learning_statistics WHERE id = 1")
    fun observeStats(): Flow<UserLearningStatisticsEntity?>

    @Upsert
    suspend fun upsertStats(item: UserLearningStatisticsEntity)

    @Query("SELECT * FROM question_history")
    suspend fun questionHistory(): List<QuestionHistoryEntity>

    @Upsert
    suspend fun upsertQuestion(item: QuestionHistoryEntity)

    @Query("SELECT * FROM question_history WHERE questionId = :id")
    suspend fun question(id: String): QuestionHistoryEntity?

    @Query("SELECT * FROM daily_scenario")
    suspend fun scenarios(): List<DailyScenarioEntity>

    @Query("SELECT * FROM daily_scenario WHERE scenarioId = :id")
    suspend fun scenario(id: String): DailyScenarioEntity?

    @Upsert
    suspend fun upsertScenario(item: DailyScenarioEntity)

    @Query("DELETE FROM learning_progress") suspend fun clearProgress()
    @Query("DELETE FROM user_learning_statistics") suspend fun clearStats()
    @Query("DELETE FROM question_history") suspend fun clearQuestions()
    @Query("DELETE FROM daily_scenario") suspend fun clearScenarios()
}

@Dao
interface MaintenanceDao {
    @Query("DELETE FROM conversation")
    suspend fun clearConversations()

    @Transaction
    suspend fun noop() {}
}
