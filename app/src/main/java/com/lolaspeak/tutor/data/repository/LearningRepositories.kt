package com.lolaspeak.tutor.data.repository

import androidx.room.withTransaction
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.vocabulary.ReviewCard
import com.lolaspeak.engine.vocabulary.ReviewGrade
import com.lolaspeak.engine.vocabulary.SpacedRepetition
import com.lolaspeak.engine.vocabulary.VocabStatus
import com.lolaspeak.tutor.data.TimeSource
import com.lolaspeak.tutor.data.db.AppDatabase
import com.lolaspeak.tutor.data.db.ConversationListItem
import com.lolaspeak.tutor.data.db.GrammarMistakeEntity
import com.lolaspeak.tutor.data.db.GrammarRuleEntity
import com.lolaspeak.tutor.data.db.LearningProgressEntity
import com.lolaspeak.tutor.data.db.TopicEntity
import com.lolaspeak.tutor.data.db.UserLearningStatisticsEntity
import com.lolaspeak.tutor.data.db.UserProfileEntity
import com.lolaspeak.tutor.data.db.VocabularyEntity
import com.lolaspeak.tutor.data.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlin.random.Random
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProfileRepository @Inject constructor(
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) {
    fun observe(): Flow<UserProfileEntity?> = db.profileDao().observe()

    suspend fun ensure(): UserProfileEntity = db.profileDao().get() ?: UserProfileEntity(
        name = null, level = CefrLevel.A2.name, createdAt = time.now(), userSeed = Random.nextLong(), onboardingDone = false,
    ).also { db.profileDao().upsert(it) }

    suspend fun setName(name: String?) {
        db.profileDao().upsert(ensure().copy(name = name?.trim()?.takeIf { it.isNotEmpty() }?.take(30)))
    }

    suspend fun completeOnboarding(name: String?, level: CefrLevel) {
        db.profileDao().upsert(ensure().copy(name = name?.trim()?.takeIf { it.isNotEmpty() }?.take(30), level = level.name, onboardingDone = true))
        settings.update { it.copy(level = level) }
    }

    suspend fun setLevel(level: CefrLevel) {
        db.profileDao().upsert(ensure().copy(level = level.name))
        settings.update { it.copy(level = level) }
    }
}

@Singleton
class VocabularyRepository @Inject constructor(private val db: AppDatabase, private val time: TimeSource) {
    fun observeMyWords(): Flow<List<VocabularyEntity>> = db.vocabularyDao().observeMyWords()
    fun observeDueCount(): Flow<Int> = db.vocabularyDao().observeDueCount(time.epochDay())
    fun observeLearnedCount(): Flow<Int> = db.vocabularyDao().observeLearnedCount()
    suspend fun dueToday(): List<VocabularyEntity> = db.vocabularyDao().due(time.epochDay())

    /** Applies a spaced-repetition review and returns the updated word. */
    suspend fun review(word: String, grade: ReviewGrade): VocabularyEntity? {
        val v = db.vocabularyDao().get(word) ?: return null
        val today = time.epochDay()
        val card = ReviewCard(v.word, runCatching { VocabStatus.valueOf(v.status) }.getOrDefault(VocabStatus.NEW), v.ease, v.intervalDays, v.repetitions, v.lapses, v.dueDay)
        val next = SpacedRepetition.review(card, grade, today)
        val updated = v.copy(status = next.status.name, ease = next.ease, intervalDays = next.intervalDays, repetitions = next.repetitions, lapses = next.lapses, dueDay = next.dueDay, inList = true)
        db.withTransaction {
            db.vocabularyDao().upsert(updated)
            val p = db.progressDao().day(today) ?: LearningProgressEntity(today)
            db.progressDao().upsertDay(p.copy(reviews = p.reviews + 1))
        }
        return updated
    }
}

@Singleton
class GrammarRepository @Inject constructor(private val db: AppDatabase) {
    fun observeRules(): Flow<List<GrammarRuleEntity>> = db.contentDao().observeGrammarRules()
    fun observeMistakes(): Flow<List<GrammarMistakeEntity>> = db.grammarMistakeDao().observeAll()
}

@Singleton
class TopicRepository @Inject constructor(private val db: AppDatabase) {
    fun observeTopics(): Flow<List<TopicEntity>> = db.contentDao().observeTopics()
}

@Singleton
class ProgressRepository @Inject constructor(private val db: AppDatabase, private val time: TimeSource) {
    fun observeStats(): Flow<UserLearningStatisticsEntity?> = db.progressDao().observeStats()
    fun observeLastDays(days: Int = 30): Flow<List<LearningProgressEntity>> = db.progressDao().observeSince(time.epochDay() - days + 1)
    fun today(): Long = time.epochDay()
}

@Singleton
class HistoryRepository @Inject constructor(private val db: AppDatabase) {
    fun observeConversations(): Flow<List<ConversationListItem>> = db.conversationDao().observeList()
}

/** Deletes all learner data (keeps content and the installation seed). */
@Singleton
class ResetRepository @Inject constructor(private val db: AppDatabase) {
    suspend fun resetAll() = db.withTransaction {
        db.maintenanceDao().clearConversations()
        db.memoryDao().clear()
        db.grammarMistakeDao().clear()
        db.vocabularyDao().resetLearning()
        db.progressDao().clearProgress(); db.progressDao().clearStats(); db.progressDao().clearQuestions(); db.progressDao().clearScenarios()
    }
}
