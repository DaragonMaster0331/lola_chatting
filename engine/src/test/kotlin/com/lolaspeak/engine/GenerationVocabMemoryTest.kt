package com.lolaspeak.engine

import com.lolaspeak.engine.TestSupport.content
import com.lolaspeak.engine.TestSupport.lexicon
import com.lolaspeak.engine.TestSupport.morph
import com.lolaspeak.engine.TestSupport.rulesEngine
import com.lolaspeak.engine.dialogue.LearnerContext
import com.lolaspeak.engine.dialogue.SessionParams
import com.lolaspeak.engine.generation.SlotBuilder
import com.lolaspeak.engine.intent.NluContext
import com.lolaspeak.engine.memory.MemoryType
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.vocabulary.ReviewCard
import com.lolaspeak.engine.vocabulary.ReviewGrade
import com.lolaspeak.engine.vocabulary.SpacedRepetition
import com.lolaspeak.engine.vocabulary.VocabStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Areas 7–9: slot filling/templates, vocabulary (SRS + coach), long-term memory. */
class GenerationVocabMemoryTest {

    // ---------------------------------------------------------------- 7. generation
    private val slots = SlotBuilder(lexicon, morph)

    @Test fun slotsAreGrammatical() {
        val guitar = slots.entity(content.entityById.getValue("guitar"))
        assertEquals("playing the guitar", guitar["do_ing"])
        assertEquals("a guitar", guitar["a_x"])
        val engineer = slots.entity(content.entityById.getValue("engineer"))
        assertEquals("an engineer", engineer["a_x"])
        val headphones = slots.entity(content.entityById.getValue("headphones"))
        assertEquals("are", headphones["is"])
        assertEquals("them", headphones["them"])
        val japan = slots.entity(content.entityById.getValue("japan"))
        assertEquals("Japan", japan["a_x"])
        val dogs = slots.entity(content.entityById.getValue("dog"), pluralUse = true)
        assertEquals("dogs", dogs["x"])
    }

    @Test fun renderRequiresAllSlotsAndFinalizes() {
        val te = rulesEngine.templates
        assertNull(te.render("I love {do_ing}!", mapOf("x" to "pizza")))
        assertEquals("Wow, Japan! That's great.", te.render("wow, {x}! that's great .", mapOf("x" to "Japan")))
    }

    @Test fun everyTemplateHasKnownSlots() {
        val known = setOf(
            "x", "X", "a_x", "it", "It", "them", "is", "was", "this", "x_sg", "do", "do_ing", "Do_ing", "do_past", "do_pp", "do_3s",
            "name", "topic", "tip", "rule", "word", "definition", "example", "pos", "answer", "mem", "mem_ing", "mem_x", "opinion",
            "subject", "a", "b", "question", "why", "adj", "who", "whom", "whose",
        )
        val unknown = content.templates.flatMap { t -> rulesEngine.templates.requiredSlots(t.t).filter { it !in known }.map { "${t.id}:{$it}" } }
        assertTrue("Unknown slots: $unknown", unknown.isEmpty())
    }

    // ---------------------------------------------------------------- 8. vocabulary
    @Test fun spacedRepetitionSchedules() {
        var card = ReviewCard("commute")
        card = SpacedRepetition.review(card, ReviewGrade.GOOD, today = 100)
        assertEquals(1, card.intervalDays); assertEquals(101, card.dueDay); assertEquals(VocabStatus.LEARNING, card.status)
        card = SpacedRepetition.review(card, ReviewGrade.GOOD, today = 101)
        assertEquals(6, card.intervalDays)
        card = SpacedRepetition.review(card, ReviewGrade.EASY, today = 107)
        assertTrue(card.intervalDays > 6)
        val lapsed = SpacedRepetition.review(card, ReviewGrade.AGAIN, today = 120)
        assertEquals(0, lapsed.intervalDays); assertEquals(1, lapsed.lapses); assertEquals(VocabStatus.LEARNING, lapsed.status)
        var m = ReviewCard("x")
        var day = 0L
        repeat(6) { m = SpacedRepetition.review(m, ReviewGrade.EASY, day); day = m.dueDay }
        assertEquals(VocabStatus.MASTERED, m.status)
    }

    @Test fun vocabularyCoachFindsAndIntroduces() {
        val coach = rulesEngine.vocabulary
        assertTrue(coach.find("I usually commute by bus during rush hour").map { it.w }.containsAll(listOf("commute", "rush hour", "usually")))
        assertTrue(coach.find("She commutes every day").any { it.w == "commute" })
        val v = coach.pickIntroduction("travel", CefrLevel.B1, emptySet(), emptyList(), Random(1))
        assertNotNull(v)
        assertTrue(v!!.topic == "travel" && v.lv.rank in 2..3)
        assertNotNull(coach.pickIntroduction("free", CefrLevel.A1, emptySet(), emptyList(), Random(1)))
    }

    // ---------------------------------------------------------------- 9. memory
    @Test fun memoryExtractsInterestsExperiencesAndPlans() {
        val state = rulesEngine.startSession(SessionParams(listOf("hobbies"), epochDay = 20000), LearnerContext(userName = "Linh")).state
        fun mem(text: String) = rulesEngine.memory.extract(rulesEngine.nlu.analyze(text, NluContext()), state, null, 20000)
        assertTrue(mem("I really love playing tennis").any { it.type == MemoryType.INTEREST && it.entityId == "tennis" })
        assertTrue(mem("I went to Japan last year").any { it.type == MemoryType.EXPERIENCE && it.entityId == "japan" })
        assertTrue(mem("I'm going to visit Bangkok next month").any { it.type == MemoryType.PLAN && it.entityId == "bangkok" })
        assertTrue(mem("I hate cold weather").any { it.type == MemoryType.DISLIKE })
    }

    @Test fun memoryIsReferencedInALaterSession() {
        val engine = rulesEngine
        val ctx0 = LearnerContext(userName = "Linh")
        var r = engine.startSession(SessionParams(listOf("hobbies"), epochDay = 20000, sessionId = "s1"), ctx0)
        r = engine.respond(r.state, "I really love playing tennis", ctx0)
        val memories = r.newMemories.map { it.copy(sessionId = "s1") }
        assertTrue(memories.any { it.entityId == "tennis" })
        val ctx1 = LearnerContext(userName = "Linh", memories = memories, conversationCount = 1)
        val next = engine.startSession(SessionParams(listOf("sports"), epochDay = 20001, sessionId = "s2"), ctx1)
        val all = generateSequence(next) { prev -> if (prev.ended || prev.state.turn > 6) null else engine.respond(prev.state, "Yes, I think so.", ctx1) }
            .take(6).toList()
        assertTrue("Expected a memory reference to tennis", all.any { res -> res.usedMemoryKeys.any { it.contains("tennis") } })
    }
}
