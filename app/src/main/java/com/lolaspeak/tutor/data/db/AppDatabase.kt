package com.lolaspeak.tutor.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        UserProfileEntity::class, ConversationEntity::class, ChatMessageEntity::class, TopicEntity::class,
        SubTopicEntity::class, SentenceTemplateEntity::class, IntentEntity::class, IntentExampleEntity::class,
        VocabularyEntity::class, GrammarRuleEntity::class, GrammarErrorPatternEntity::class, GrammarMistakeEntity::class,
        ConversationMemoryEntity::class, LearningProgressEntity::class, DailyScenarioEntity::class,
        QuestionHistoryEntity::class, UserLearningStatisticsEntity::class, ContentMetaEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun contentDao(): ContentDao
    abstract fun vocabularyDao(): VocabularyDao
    abstract fun grammarMistakeDao(): GrammarMistakeDao
    abstract fun memoryDao(): MemoryDao
    abstract fun progressDao(): ProgressDao
    abstract fun maintenanceDao(): MaintenanceDao

    companion object {
        const val NAME = "lolaspeak.db"
    }
}
