package com.lolaspeak.tutor.domain

import com.lolaspeak.engine.dialogue.TurnResult
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.vocabulary.ReviewGrade
import com.lolaspeak.tutor.data.db.GrammarMistakeEntity
import com.lolaspeak.tutor.data.db.GrammarRuleEntity
import com.lolaspeak.tutor.data.db.LearningProgressEntity
import com.lolaspeak.tutor.data.db.UserLearningStatisticsEntity
import com.lolaspeak.tutor.data.db.VocabularyEntity
import com.lolaspeak.tutor.data.engine.TutorRuntime
import com.lolaspeak.tutor.data.repository.ConversationRepository
import com.lolaspeak.tutor.data.repository.GrammarRepository
import com.lolaspeak.tutor.data.repository.ProfileRepository
import com.lolaspeak.tutor.data.repository.ProgressRepository
import com.lolaspeak.tutor.data.repository.ResetRepository
import com.lolaspeak.tutor.data.repository.VocabularyRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

/*
 * Use cases: the UI layer talks to these, never to DAOs. Each is small and focused, and
 * combines repositories where a screen needs data from several sources.
 */

class PrepareTutorUseCase @Inject constructor(private val conversations: ConversationRepository) {
    suspend operator fun invoke(): TutorRuntime = conversations.prepare()
}

class CompleteOnboardingUseCase @Inject constructor(private val profiles: ProfileRepository) {
    suspend operator fun invoke(name: String?, level: CefrLevel) = profiles.completeOnboarding(name, level)
}

class StartConversationUseCase @Inject constructor(private val conversations: ConversationRepository) {
    suspend operator fun invoke(topics: List<String>): Long = conversations.start(topics)
}

class SendMessageUseCase @Inject constructor(private val conversations: ConversationRepository) {
    suspend operator fun invoke(conversationId: Long, text: String): TurnResult? {
        val clean = text.trim().replace(Regex("\\s+"), " ").take(500)
        if (clean.isEmpty()) return null
        return conversations.send(conversationId, clean)
    }
}

class EndConversationUseCase @Inject constructor(private val conversations: ConversationRepository) {
    /** Ends politely through the engine, so Lola says goodbye and a summary is produced. */
    suspend operator fun invoke(conversationId: Long): TurnResult? {
        val conv = conversations.conversation(conversationId) ?: return null
        if (conv.ended) return null
        return conversations.send(conversationId, "Bye!")
    }
}

class ReviewWordUseCase @Inject constructor(private val vocabulary: VocabularyRepository) {
    suspend operator fun invoke(word: String, grade: ReviewGrade): VocabularyEntity? = vocabulary.review(word, grade)
}

data class GrammarOverview(val rules: List<GrammarRuleEntity>, val mistakes: List<GrammarMistakeEntity>)

class ObserveGrammarUseCase @Inject constructor(private val grammar: GrammarRepository) {
    operator fun invoke(): Flow<GrammarOverview> = combine(grammar.observeRules(), grammar.observeMistakes(), ::GrammarOverview)
}

data class ProgressOverview(
    val stats: UserLearningStatisticsEntity,
    val days: List<LearningProgressEntity>,
    val wordsLearned: Int,
    val today: Long,
) {
    val accuracy: Int get() {
        val messages = days.sumOf { it.messages }
        return if (messages == 0) 0 else 100 * days.sumOf { it.correctMessages } / messages
    }
}

class ObserveProgressUseCase @Inject constructor(
    private val progress: ProgressRepository,
    private val vocabulary: VocabularyRepository,
) {
    operator fun invoke(): Flow<ProgressOverview> = combine(
        progress.observeStats(), progress.observeLastDays(30), vocabulary.observeLearnedCount(),
    ) { stats, days, learned -> ProgressOverview(stats ?: UserLearningStatisticsEntity(), days, learned, progress.today()) }
}

class ResetProgressUseCase @Inject constructor(private val reset: ResetRepository) {
    suspend operator fun invoke() = reset.resetAll()
}
