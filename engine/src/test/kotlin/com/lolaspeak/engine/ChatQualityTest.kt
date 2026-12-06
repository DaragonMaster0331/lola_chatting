package com.lolaspeak.engine

import com.lolaspeak.engine.TestSupport.lexicalEngine
import com.lolaspeak.engine.TestSupport.rulesEngine
import com.lolaspeak.engine.dialogue.LearnerContext
import com.lolaspeak.engine.dialogue.SessionParams
import com.lolaspeak.engine.dialogue.TurnResult
import com.lolaspeak.engine.grammar.GrammarPolicy
import com.lolaspeak.engine.intent.DialogAct
import com.lolaspeak.engine.intent.NluContext
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.model.EngineSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression tests for the naturalness of the tutor's replies (context-aware templates). */
class ChatQualityTest {
    private val nlu = rulesEngine.nlu
    private fun ctx(level: CefrLevel = CefrLevel.A2) = LearnerContext(userName = "Linh", settings = EngineSettings(level = level), conversationCount = 1)

    /** Starts a session on [topic] for many seeds and returns the reply to [answer] for each. */
    private fun replies(answer: String, topic: String = "hobbies", level: CefrLevel = CefrLevel.A2, seeds: Int = 30): List<TurnResult> =
        (0 until seeds).map { seed ->
            val c = ctx(level)
            val start = lexicalEngine.startSession(SessionParams(listOf(topic), epochDay = 20_300L + seed), c)
            val afterSmalltalk = lexicalEngine.respond(start.state, "I'm fine, thanks.", c)
            lexicalEngine.respond(afterSmalltalk.state, answer, c)
        }

    @Test fun farewellPhrasesEndTheSession() {
        for (s in listOf("No, that's all for today.", "No, let's stop here.", "That's all, thanks.", "OK, I have to go now.", "I'm done for today."))
            assertEquals(s, DialogAct.FAREWELL, nlu.analyze(s).act)
        for (s in listOf("Well, I'm done with my homework.", "That's all I know about it.", "No, I don't."))
            assertTrue(s, nlu.analyze(s).act != DialogAct.FAREWELL)
    }

    @Test fun namesAreFoundCaseInsensitively() {
        assertEquals("Anna", nlu.analyze("Call me Anna.", NluContext(expectingName = true)).nameCandidate)
        assertEquals("Minh", nlu.analyze("My name is Minh", NluContext(expectingName = true)).nameCandidate)
    }

    @Test fun mentionsAboutOtherPeopleHaveAnOwner() {
        val a = nlu.analyze("My mother is a teacher and my father is a doctor.")
        assertEquals("your mother", a.entities.first { it.id == "teacher" }.owner)
        assertEquals("your father", a.entities.first { it.id == "doctor" }.owner)
        assertNull(nlu.analyze("I'm a teacher.").entities.first { it.id == "teacher" }.owner)
        assertEquals("he", nlu.analyze("He plays football every weekend.").entities.first { it.id == "football" }.owner)
        // Facts about other people are not stored as the learner's.
        val state = lexicalEngine.startSession(SessionParams(listOf("work"), epochDay = 20_300), ctx()).state
        val memories = lexicalEngine.memory.extract(a, state, null, 20_300)
        assertTrue(memories.none { it.entityId == "teacher" || it.entityId == "doctor" })
    }

    @Test fun bareYesNoAnswersGetNoInventedEntity() {
        for (s in listOf("No, I didn't.", "Yes, I did.", "No.", "Not really."))
            assertTrue(s, lexicalEngine.nlu.analyze(s).entities.isEmpty())
    }

    @Test fun thirdPersonAnswersGetQuestionsAboutThatPerson() {
        val texts = replies("My mother is a teacher.", topic = "family").map { it.message.text }
        assertTrue(texts.none { "your job" in it.lowercase() || "do you like teaching" in it.lowercase() })
        assertTrue(texts.joinToString("\n"), texts.any { "your mother" in it.lowercase() })
    }

    @Test fun foodReactionsFitFood() {
        val texts = replies("My favorite food is pho.", topic = "restaurants").map { it.message.text }
        assertTrue(texts.none { "sounds fun" in it.lowercase() || "sounds like fun" in it.lowercase() })
        assertTrue(texts.joinToString("\n"), texts.count { Regex("(?i)yum|delicious|love pho|hungry|favorites|good choice|tasty|love to try").containsMatchIn(it) } >= texts.size / 2)
    }

    @Test fun problemsGetEmpathyNotOddEchoes() {
        val texts = replies("Not really, I'm too busy.", topic = "work").map { it.message.text }
        assertTrue(texts.none { "the being busy" in it })
        val ill = replies("I have a headache today.", topic = "health").map { it.message.text }
        assertTrue(ill.joinToString("\n"), ill.count { Regex("(?i)feel better|get well|not feeling well").containsMatchIn(it) } >= ill.size / 2)
        val neutral = replies("I worked a lot yesterday.", topic = "work").map { it.message.text }
        assertTrue(neutral.none { "to-do list" in it || "fresh air" in it })
    }

    @Test fun learnerAdjectivesAreEchoed() {
        val texts = replies("It was amazing, the food was delicious.", topic = "travel").map { it.message.text }
        assertTrue(texts.joinToString("\n"), texts.count { "amazing" in it.lowercase() } >= texts.size / 2)
    }

    @Test fun sessionsNeverOpenWithAReplyGreeting() {
        for (seed in 0 until 60) {
            val r = lexicalEngine.startSession(SessionParams(listOf("travel"), epochDay = 20_000L + seed, hourOfDay = seed % 24), LearnerContext())
            assertFalse(r.message.text, r.message.text.startsWith("Hello to you too") || r.message.text.startsWith("Hi again"))
        }
    }

    @Test fun freeTopicIsNeverAnnouncedAsATopicName() {
        val c = ctx()
        for (seed in 0 until 20) {
            var r = lexicalEngine.startSession(SessionParams(listOf("family", "free"), epochDay = 20_300L + seed), c)
            for (a in listOf("I'm fine.", "Can we talk about something else?", "I like music.", "Let's change the topic.")) {
                r = lexicalEngine.respond(r.state, a, c)
                assertFalse(r.message.text, "free conversation" in r.message.text.lowercase())
            }
        }
    }

    @Test fun answeredQuestionsAreNotAsked() {
        val c = ctx(CefrLevel.A1)
        for (seed in 0 until 20) {
            var r = lexicalEngine.startSession(SessionParams(listOf("family"), epochDay = 20_300L + seed), c)
            for (a in listOf("I have one brother and one sister.", "I'm fine.", "Yes.", "They are nice.", "Sometimes.", "I don't know.")) {
                r = lexicalEngine.respond(r.state, a, c)
                assertFalse(r.message.text, "do you have any brothers or sisters" in r.message.text.lowercase())
            }
        }
    }

    @Test fun peopleAfterPrepositionIsNotAnAgreementError() {
        assertNull(rulesEngine.grammar.check("Cooking for other people is so nice.", GrammarPolicy(minConfidence = 0.8)))
        assertTrue(rulesEngine.grammar.check("People is very friendly here.", GrammarPolicy(minConfidence = 0.8)) != null)
    }

    @Test fun quotedSentenceEndsBeforeTheNextOne() {
        assertNull(rulesEngine.grammar.check("For example: \"I went to a concert last night.\" We've talked a lot today!", GrammarPolicy(minConfidence = 0.8)))
    }
}
