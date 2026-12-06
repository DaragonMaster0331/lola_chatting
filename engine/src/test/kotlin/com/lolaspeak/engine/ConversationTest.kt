package com.lolaspeak.engine

import com.lolaspeak.engine.TestSupport.lexicalEngine
import com.lolaspeak.engine.TestSupport.rulesEngine
import com.lolaspeak.engine.conversation.ConversationEngine
import com.lolaspeak.engine.dialogue.DialogueStage
import com.lolaspeak.engine.dialogue.LearnerContext
import com.lolaspeak.engine.dialogue.QuestionKind
import com.lolaspeak.engine.dialogue.SessionParams
import com.lolaspeak.engine.dialogue.SessionState
import com.lolaspeak.engine.dialogue.TurnResult
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.model.EngineSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Areas 10–11: dialogue flow / state machine, determinism, persistence and daily variation. */
class ConversationTest {
    private fun run(engine: ConversationEngine, params: SessionParams, ctx: LearnerContext, answers: List<String>): List<TurnResult> {
        val out = mutableListOf(engine.startSession(params, ctx))
        for (a in answers) {
            if (out.last().ended) break
            out += engine.respond(out.last().state, a, ctx)
        }
        return out
    }

    private val answers = listOf(
        "My name is Linh.", "I'm fine, thanks. And you?", "I usually play badminton with my friends.",
        "Yes, I do.", "I don't know.", "What do you mean?", "I went to Da Nang last summer.", "It was amazing!",
        "What about you?", "Can we talk about something else?", "I like cooking Vietnamese food.", "Because it's relaxing.",
    )

    @Test fun firstSessionAsksNameThenMovesOn() {
        val rs = run(rulesEngine, SessionParams(listOf("hobbies"), epochDay = 20100), LearnerContext(), answers.take(2))
        assertEquals(QuestionKind.NAME, rs[0].state.question?.kind)
        assertEquals("Linh", rs[1].state.userName)
        assertTrue(rs[1].message.text.contains("Linh"))
        assertNotNull(rs[2].state.question)
    }

    @Test fun everyTurnSaysSomethingAndAsksUntilTheEnd() {
        val rs = run(lexicalEngine, SessionParams(listOf("hobbies", "travel"), epochDay = 20100), LearnerContext(), answers)
        for (r in rs) {
            assertTrue("empty message at turn ${r.state.turn}", r.message.text.isNotBlank())
            if (!r.ended) assertNotNull("no question at turn ${r.state.turn}: ${r.message.text}", r.state.question)
        }
    }

    @Test fun clarifyRephrasesTheSameQuestion() {
        val ctx = LearnerContext(userName = "Linh", settings = EngineSettings(level = CefrLevel.A2))
        val start = rulesEngine.startSession(SessionParams(listOf("travel"), epochDay = 20100), ctx)
        val before = start.state.question!!
        val r = rulesEngine.respond(start.state, "Sorry, I don't understand.", ctx)
        assertTrue(DialogueStage.UNDERSTAND_ANSWER in r.stages)
        assertEquals(before.kind, r.state.question?.kind)
        assertTrue(r.message.text.isNotBlank())
    }

    @Test fun meaningRequestExplainsKnownWords() {
        val ctx = LearnerContext(userName = "Linh")
        val start = rulesEngine.startSession(SessionParams(listOf("daily_life"), epochDay = 20100), ctx)
        val r = rulesEngine.respond(start.state, "What does commute mean?", ctx)
        assertTrue(r.message.text, r.message.text.contains("travel to and from work"))
        assertEquals("commute", r.introducedWord)
    }

    @Test fun farewellEndsTheSessionWithSummary() {
        val ctx = LearnerContext(userName = "Linh")
        val start = rulesEngine.startSession(SessionParams(listOf("weather"), epochDay = 20100), ctx)
        val r = rulesEngine.respond(rulesEngine.respond(start.state, "It's sunny today.", ctx).state, "Bye, see you tomorrow!", ctx)
        assertTrue(r.ended)
        assertNotNull(r.summary)
        assertTrue(rulesEngine.respond(r.state, "hello?", ctx).ended)
    }

    @Test fun grammarCorrectionIsReturned() {
        val ctx = LearnerContext(userName = "Linh")
        val start = rulesEngine.startSession(SessionParams(listOf("hobbies"), epochDay = 20100), ctx)
        val r = rulesEngine.respond(start.state, "I listen music every day.", ctx)
        assertNotNull(r.correction)
        assertTrue(r.correction!!.corrected.contains("listen to music"))
    }

    @Test fun deterministicForSameInputs() {
        val p = SessionParams(listOf("travel"), epochDay = 20123, userSeed = 42)
        val a = run(lexicalEngine, p, LearnerContext(), answers).map { it.message.text }
        val b = run(lexicalEngine, p, LearnerContext(), answers).map { it.message.text }
        assertEquals(a, b)
    }

    @Test fun differentDaysGiveDifferentConversations() {
        val ctx = LearnerContext(userName = "Linh", conversationCount = 3)
        val days = (20200L until 20207L).map { d ->
            run(rulesEngine, SessionParams(listOf("free"), epochDay = d, userSeed = 7), ctx, answers.drop(1).take(4)).joinToString(" | ") { it.message.text }
        }
        assertTrue("Only ${days.toSet().size} distinct conversations in 7 days", days.toSet().size >= 6)
        val openings = days.map { it.substringBefore(" | ") }
        assertTrue(openings.toSet().size >= 3)
    }

    @Test fun stateSurvivesJsonRoundTrip() {
        val ctx = LearnerContext()
        val rs = run(rulesEngine, SessionParams(listOf("family"), epochDay = 20100), ctx, answers.take(4))
        val restored = SessionState.fromJson(rs.last().state.toJson())
        assertEquals(rs.last().state, restored)
        val a = rulesEngine.respond(rs.last().state, "I have two brothers.", ctx).message.text
        val b = rulesEngine.respond(restored, "I have two brothers.", ctx).message.text
        assertEquals(a, b)
    }

    @Test fun respondDoesNotMutatePreviousState() {
        val ctx = LearnerContext()
        val start = rulesEngine.startSession(SessionParams(listOf("work"), epochDay = 20100), ctx)
        val snapshot = start.state.toJson()
        rulesEngine.respond(start.state, "My name is Minh.", ctx)
        assertEquals(snapshot, start.state.toJson())
    }

    @Test fun levelChangesQuestionDifficulty() {
        fun firstQuestions(level: CefrLevel) = (0 until 5).map { i ->
            val ctx = LearnerContext(userName = "Linh", settings = EngineSettings(level = level))
            val s = rulesEngine.startSession(SessionParams(listOf("work"), epochDay = 20300L + i), ctx)
            rulesEngine.respond(s.state, "I'm good, thanks.", ctx).state.question?.text.orEmpty()
        }
        assertNotEquals(firstQuestions(CefrLevel.A1), firstQuestions(CefrLevel.C1))
    }
}
