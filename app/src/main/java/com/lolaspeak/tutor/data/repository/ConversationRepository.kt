package com.lolaspeak.tutor.data.repository

import androidx.room.withTransaction
import com.lolaspeak.engine.dialogue.LearnerContext
import com.lolaspeak.engine.dialogue.QuestionStat
import com.lolaspeak.engine.dialogue.SessionParams
import com.lolaspeak.engine.dialogue.SessionState
import com.lolaspeak.engine.dialogue.TurnResult
import com.lolaspeak.engine.dialogue.VocabHighlight
import com.lolaspeak.engine.grammar.GrammarCorrection
import com.lolaspeak.engine.memory.MemoryItem
import com.lolaspeak.engine.memory.MemoryType
import com.lolaspeak.engine.vocabulary.VocabStatus
import com.lolaspeak.tutor.data.TimeSource
import com.lolaspeak.tutor.data.content.ContentSeeder
import com.lolaspeak.tutor.data.db.AppDatabase
import com.lolaspeak.tutor.data.db.ChatMessageEntity
import com.lolaspeak.tutor.data.db.ConversationEntity
import com.lolaspeak.tutor.data.db.ConversationMemoryEntity
import com.lolaspeak.tutor.data.db.DailyScenarioEntity
import com.lolaspeak.tutor.data.db.GrammarMistakeEntity
import com.lolaspeak.tutor.data.db.LearningProgressEntity
import com.lolaspeak.tutor.data.db.QuestionHistoryEntity
import com.lolaspeak.tutor.data.db.UserLearningStatisticsEntity
import com.lolaspeak.tutor.data.engine.EngineProvider
import com.lolaspeak.tutor.data.engine.TutorRuntime
import com.lolaspeak.tutor.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** A chat message as shown in the UI. */
data class ChatMessage(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val correction: GrammarCorrection?,
    val highlights: List<VocabHighlight>,
    val suggestions: List<String>,
)

@Singleton
class ConversationRepository @Inject constructor(
    private val db: AppDatabase,
    private val engines: EngineProvider,
    private val seeder: ContentSeeder,
    private val settings: SettingsRepository,
    private val profiles: ProfileRepository,
    private val time: TimeSource,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val strings = ListSerializer(String.serializer())

    /** Loads the engine (first call can take a few seconds) and seeds content tables. */
    suspend fun prepare(): TutorRuntime {
        val rt = engines.get()
        seeder.seedIfNeeded(rt.content)
        return rt
    }

    fun observeMessages(conversationId: Long): Flow<List<ChatMessage>> =
        db.messageDao().observe(conversationId).map { list -> list.map(::toChatMessage) }

    fun observeOpenConversation() = db.conversationDao().observeLatestOpen()

    suspend fun openConversation(): ConversationEntity? = db.conversationDao().latestOpen()

    suspend fun conversation(id: Long): ConversationEntity? = db.conversationDao().get(id)

    suspend fun currentQuestionSuggestions(id: Long): List<String> =
        db.conversationDao().get(id)?.let { SessionState.fromJson(it.stateJson).question?.suggestions }.orEmpty()

    /** Starts a new conversation and stores Lola's opening message. Returns the conversation id. */
    suspend fun start(topics: List<String>): Long = withContext(Dispatchers.Default) {
        val rt = prepare()
        val profile = profiles.ensure()
        val day = time.epochDay()
        val ctx = learnerContext()
        val params = SessionParams(
            topics = topics.ifEmpty { listOf("free") }, epochDay = day, hourOfDay = time.hourOfDay(),
            sessionIndexToday = db.conversationDao().countOnDay(day), userSeed = profile.userSeed,
            sessionId = UUID.randomUUID().toString(),
        )
        val result = rt.engine.startSession(params, ctx)
        val title = params.topics.joinToString(" · ") { id -> rt.content.topicById[id]?.name ?: id }
        settings.update { it.copy(lastTopics = params.topics) }
        db.withTransaction {
            // Only one open conversation at a time.
            db.conversationDao().latestOpen()?.let { db.conversationDao().updateState(it.id, it.stateJson, time.now(), it.learnerTurns, it.corrections, it.newWords, true) }
            val id = db.conversationDao().insert(
                ConversationEntity(
                    sessionId = params.sessionId, startedAt = time.now(), updatedAt = time.now(), epochDay = day,
                    topics = params.topics.joinToString(","), level = ctx.settings.level.name, stateJson = result.state.toJson(), title = title,
                ),
            )
            insertBotMessage(id, result)
            recordActivity(day, conversationStarted = true)
            id
        }
    }

    /** Sends a learner message, runs the engine and persists the whole turn. */
    suspend fun send(conversationId: Long, text: String): TurnResult = withContext(Dispatchers.Default) {
        val rt = prepare()
        val conv = db.conversationDao().get(conversationId) ?: error("No conversation $conversationId")
        val state = SessionState.fromJson(conv.stateJson)
        val ctx = learnerContext()
        val result = rt.engine.respond(state, text, ctx)
        val day = time.epochDay()
        db.withTransaction {
            db.messageDao().insert(
                ChatMessageEntity(
                    conversationId = conversationId, fromUser = true, text = text, timestamp = time.now(), turn = result.state.turn,
                    correctionJson = result.correction?.let { json.encodeToString(GrammarCorrection.serializer(), it) },
                ),
            )
            insertBotMessage(conversationId, result)
            val newWords = (result.vocabulary + listOfNotNull(result.introducedWord)).distinct()
            db.conversationDao().updateState(
                conversationId, result.state.toJson(), time.now(), conv.learnerTurns + 1,
                conv.corrections + if (result.correction != null) 1 else 0, conv.newWords + (if (result.introducedWord != null) 1 else 0),
                result.ended,
            )
            saveMemories(result, day)
            result.askedQuestionId?.let { qid ->
                val old = db.progressDao().question(qid)
                db.progressDao().upsertQuestion(QuestionHistoryEntity(qid, day, (old?.count ?: 0) + 1))
            }
            result.completedScenario?.let { sid ->
                val old = db.progressDao().scenario(sid)
                db.progressDao().upsertScenario(DailyScenarioEntity(sid, rt.content.scenarioTopic[sid] ?: "", day, (old?.timesCompleted ?: 0) + 1))
            }
            var added = 0
            for (w in newWords) {
                val v = db.vocabularyDao().get(w) ?: continue
                if (!v.inList) added++
                db.vocabularyDao().markSeen(w, day)
            }
            result.correction?.let { c ->
                for (issue in c.issues) {
                    val old = db.grammarMistakeDao().get(issue.ruleId)
                    db.grammarMistakeDao().upsert(GrammarMistakeEntity(issue.ruleId, (old?.count ?: 0) + 1, day, c.original, c.corrected))
                }
            }
            recordActivity(
                day, message = true, correct = result.correction == null, corrections = if (result.correction != null) 1 else 0,
                words = added, seconds = (time.now() - conv.updatedAt).coerceIn(0, 120_000) / 1000, topic = result.state.currentTopic,
            )
        }
        result
    }

    suspend fun delete(conversationId: Long) = db.conversationDao().delete(conversationId)

    /** Everything the engine needs to know about the learner, read fresh for each turn. */
    suspend fun learnerContext(): LearnerContext {
        val s = settings.current()
        val profile = profiles.ensure()
        val memories = db.memoryDao().all().map {
            MemoryItem(it.key, MemoryType.valueOf(it.type), it.value, it.entityId, it.category, it.topic, it.sessionId,
                it.createdDay, it.lastUsedDay, it.mentions, it.confidence)
        }
        return LearnerContext(
            settings = s.engineSettings(),
            userName = profile.name,
            memories = memories,
            questionHistory = db.progressDao().questionHistory().associate { it.questionId to QuestionStat(it.lastEpochDay, it.count) },
            scenarioHistory = db.progressDao().scenarios().associate { it.scenarioId to it.lastCompletedDay },
            vocabulary = db.vocabularyDao().statuses().associate { it.word to (runCatching { VocabStatus.valueOf(it.status) }.getOrDefault(VocabStatus.NEW)) },
            frequentErrors = db.grammarMistakeDao().frequentRuleIds(),
            conversationCount = db.conversationDao().count(),
        )
    }

    private suspend fun insertBotMessage(conversationId: Long, result: TurnResult) {
        val highlights = result.message.highlights.map { JsonObject(mapOf("w" to kotlinx.serialization.json.JsonPrimitive(it.word), "s" to kotlinx.serialization.json.JsonPrimitive(it.start), "e" to kotlinx.serialization.json.JsonPrimitive(it.end))) }
        db.messageDao().insert(
            ChatMessageEntity(
                conversationId = conversationId, fromUser = false, text = result.message.text, timestamp = time.now(), turn = result.state.turn,
                highlightsJson = json.encodeToString(kotlinx.serialization.json.JsonArray.serializer(), kotlinx.serialization.json.JsonArray(highlights)),
                suggestionsJson = json.encodeToString(strings, result.suggestions),
            ),
        )
    }

    private suspend fun saveMemories(result: TurnResult, day: Long) {
        val dao = db.memoryDao()
        for (m in result.newMemories) {
            val old = dao.get(m.key)
            dao.upsert(
                ConversationMemoryEntity(
                    key = m.key, type = m.type.name, value = m.value, entityId = m.entityId, category = m.category, topic = m.topic,
                    sessionId = old?.sessionId ?: result.state.sessionId, createdDay = old?.createdDay ?: day,
                    lastUsedDay = old?.lastUsedDay ?: -1, mentions = (old?.mentions ?: 0) + 1, confidence = maxOf(old?.confidence ?: 0.0, m.confidence),
                ),
            )
        }
        if (result.usedMemoryKeys.isNotEmpty()) dao.markUsed(result.usedMemoryKeys, day)
    }

    private suspend fun recordActivity(
        day: Long, conversationStarted: Boolean = false, message: Boolean = false, correct: Boolean = false,
        corrections: Int = 0, words: Int = 0, seconds: Long = 0, topic: String? = null,
    ) {
        val p = db.progressDao()
        val d = p.day(day) ?: LearningProgressEntity(day)
        p.upsertDay(
            d.copy(
                conversations = d.conversations + if (conversationStarted) 1 else 0,
                messages = d.messages + if (message) 1 else 0,
                correctMessages = d.correctMessages + if (message && correct) 1 else 0,
                corrections = d.corrections + corrections, wordsLearned = d.wordsLearned + words, seconds = d.seconds + seconds,
            ),
        )
        val s = p.stats() ?: UserLearningStatisticsEntity()
        val streak = when (s.lastActiveDay) {
            day -> s.currentStreak
            day - 1 -> s.currentStreak + 1
            else -> 1
        }
        val topics = runCatching { json.decodeFromString(JsonObject.serializer(), s.topicCounts) }.getOrDefault(JsonObject(emptyMap()))
        val newTopics = if (topic != null && message) {
            val n = (topics[topic]?.jsonPrimitive?.int ?: 0) + 1
            JsonObject(topics + (topic to kotlinx.serialization.json.JsonPrimitive(n)))
        } else topics
        p.upsertStats(
            s.copy(
                totalConversations = s.totalConversations + if (conversationStarted) 1 else 0,
                totalMessages = s.totalMessages + if (message) 1 else 0,
                totalCorrections = s.totalCorrections + corrections,
                totalWords = s.totalWords + words,
                totalSeconds = s.totalSeconds + seconds,
                currentStreak = streak, longestStreak = maxOf(s.longestStreak, streak), lastActiveDay = day,
                topicCounts = newTopics.toString(),
            ),
        )
    }

    private fun toChatMessage(e: ChatMessageEntity): ChatMessage = ChatMessage(
        id = e.id, fromUser = e.fromUser, text = e.text,
        correction = e.correctionJson?.let { runCatching { json.decodeFromString(GrammarCorrection.serializer(), it) }.getOrNull() },
        highlights = e.highlightsJson?.let { h ->
            runCatching {
                json.decodeFromString(kotlinx.serialization.json.JsonArray.serializer(), h).map { el ->
                    val o = el as JsonObject
                    VocabHighlight(o.getValue("w").jsonPrimitive.content, o.getValue("s").jsonPrimitive.int, o.getValue("e").jsonPrimitive.int)
                }
            }.getOrNull()
        }.orEmpty(),
        suggestions = e.suggestionsJson?.let { runCatching { json.decodeFromString(strings, it) }.getOrNull() }.orEmpty(),
    )
}
