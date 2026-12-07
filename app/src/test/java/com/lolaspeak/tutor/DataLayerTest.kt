package com.lolaspeak.tutor

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lolaspeak.engine.dialogue.SessionState
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.vocabulary.ReviewGrade
import com.lolaspeak.tutor.data.TimeSource
import com.lolaspeak.tutor.data.content.ContentSeeder
import com.lolaspeak.tutor.data.db.AppDatabase
import com.lolaspeak.tutor.data.engine.EngineProvider
import com.lolaspeak.tutor.data.repository.ConversationRepository
import com.lolaspeak.tutor.data.repository.ProfileRepository
import com.lolaspeak.tutor.data.repository.ResetRepository
import com.lolaspeak.tutor.data.repository.VocabularyRepository
import com.lolaspeak.tutor.data.settings.SettingsRepository
import com.lolaspeak.tutor.domain.ObserveProgressUseCase
import com.lolaspeak.tutor.data.repository.ProgressRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * End-to-end test of the app's data layer on the JVM (Robolectric): real assets, real engine,
 * Room (in memory), DataStore, seeding, persistence of every turn, SRS review and reset.
 * The Android libengine.so cannot load on the JVM, so the engine runs through [HostEngineBackend]
 * (same JSON protocol); without ONNX Runtime on the PC it uses the lexical fallback.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DataLayerTest {
    private lateinit var db: AppDatabase
    private val context: Context = ApplicationProvider.getApplicationContext()

    private class FakeTime(var millis: Long) : TimeSource { override fun now() = millis }
    private val time = FakeTime(1_780_000_000_000L)

    @Before fun setUp() {
        EngineProvider.backendFactory = ::HostEngineBackend
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun tearDown() = db.close()

    @Test fun fullLearnerJourney() = runBlocking {
        val settings = SettingsRepository(context)
        val profiles = ProfileRepository(db, settings, time)
        val engines = EngineProvider(context)
        val seeder = ContentSeeder(db)
        val conversations = ConversationRepository(db, engines, seeder, settings, profiles, time)
        val vocabulary = VocabularyRepository(db, time)

        // Engine + seeding.
        val rt = conversations.prepare()
        assertEquals(emptyList<String>(), rt.content.validate().take(5))
        assertEquals(20, db.contentDao().observeTopics().first().size)
        assertEquals(rt.content.grammar.rules.size, db.contentDao().observeGrammarRules().first().size)
        assertFalse("seeding twice must be a no-op", seeder.seedIfNeeded(rt.content))

        // Onboarding.
        profiles.completeOnboarding("Linh", CefrLevel.B1)
        assertEquals(CefrLevel.B1, settings.current().level)
        assertTrue(profiles.ensure().onboardingDone)

        // Conversation.
        val id = conversations.start(listOf("travel"))
        val opening = conversations.observeMessages(id).first()
        assertEquals(1, opening.size)
        assertTrue(opening[0].text.isNotBlank())
        assertEquals(listOf("travel"), settings.current().lastTopics)

        val replies = listOf("I'm fine, thanks.", "I went to Da Nang with my family last summer.", "I listen music on the plane.",
            "I really love traveling.", "What does itinerary mean?")
        for (r in replies) { time.millis += 30_000; conversations.send(id, r) }
        val messages = conversations.observeMessages(id).first()
        assertEquals(1 + replies.size * 2, messages.size)
        assertTrue(messages.filter { it.fromUser }.any { it.correction?.corrected?.contains("listen to music") == true })
        assertTrue("grammar mistake recorded", db.grammarMistakeDao().observeAll().first().isNotEmpty())
        assertTrue("memory saved", db.memoryDao().all().any { it.entityId == "da_nang" || it.entityId == "traveling" })
        assertTrue("explained word added to my words", db.vocabularyDao().get("itinerary")?.inList == true)
        assertTrue("question history saved", db.progressDao().questionHistory().isNotEmpty())

        // Persisted engine state resumes the conversation.
        val conv = conversations.conversation(id)!!
        assertEquals(replies.size, conv.learnerTurns)
        assertEquals(replies.size, SessionState.fromJson(conv.stateJson).turn)

        // Progress and streak.
        val progress = ObserveProgressUseCase(ProgressRepository(db, time), vocabulary).invoke().first()
        assertEquals(1, progress.stats.currentStreak)
        assertEquals(replies.size, progress.stats.totalMessages)
        assertTrue(progress.stats.totalSeconds > 0)

        // Next day: a new conversation keeps the streak going and the old one is closed.
        time.millis += 86_400_000L
        val id2 = conversations.start(listOf("free"))
        assertTrue(conversations.conversation(id)!!.ended)
        assertEquals(id2, conversations.openConversation()?.id)
        assertEquals(2, db.progressDao().stats()!!.currentStreak)

        // Ending through the engine.
        val bye = conversations.send(id2, "Bye!")
        assertTrue(bye.ended)
        assertTrue(conversations.conversation(id2)!!.ended)

        // Spaced repetition.
        val due = vocabulary.dueToday()
        assertTrue(due.isNotEmpty())
        val reviewed = vocabulary.review(due.first().word, ReviewGrade.GOOD)
        assertNotNull(reviewed)
        assertEquals("LEARNING", reviewed!!.status)
        assertTrue(reviewed.dueDay > time.epochDay())

        // Learner context reflects stored data.
        val ctx = conversations.learnerContext()
        assertEquals("Linh", ctx.userName)
        assertTrue(ctx.memories.isNotEmpty())
        assertTrue(ctx.frequentErrors.isNotEmpty())

        // Reset clears learner data but keeps content.
        ResetRepository(db).resetAll()
        assertTrue(db.memoryDao().all().isEmpty())
        assertEquals(0, db.conversationDao().count())
        assertTrue(vocabulary.dueToday().isEmpty())
        assertEquals(20, db.contentDao().observeTopics().first().size)
    }
}
