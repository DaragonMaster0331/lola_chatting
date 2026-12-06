package com.lolaspeak.engine

import com.lolaspeak.engine.TestSupport.rulesEngine
import com.lolaspeak.engine.content.Tense
import com.lolaspeak.engine.grammar.GrammarPolicy
import com.lolaspeak.engine.intent.DialogAct
import com.lolaspeak.engine.intent.NluContext
import com.lolaspeak.engine.intent.YesNo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Areas 5–6: rule-based NLU (no model) and grammar correction. */
class NluAndGrammarTest {
    private val nlu get() = rulesEngine.nlu
    private val grammar get() = rulesEngine.grammar

    // ---------------------------------------------------------------- 5. NLU rules
    private fun act(text: String, ctx: NluContext = NluContext()) = nlu.analyze(text, ctx).act

    @Test fun dialogActRules() {
        assertEquals(DialogAct.GREETING, act("Hello!"))
        assertEquals(DialogAct.FAREWELL, act("Bye, see you tomorrow"))
        assertEquals(DialogAct.THANKS, act("Thank you so much"))
        assertEquals(DialogAct.CLARIFY, act("Sorry, can you repeat that?"))
        assertEquals(DialogAct.DONT_KNOW, act("I don't know"))
        assertEquals(DialogAct.ASK_BACK, act("What about you?"))
        assertEquals(DialogAct.ASK_MEANING, act("What does commute mean?"))
        assertEquals(DialogAct.CHANGE_TOPIC, act("Can we talk about something else?"))
        assertEquals(DialogAct.ASK_WHY, act("Why?"))
        assertEquals(DialogAct.USER_QUESTION, act("Do you like music?"))
        assertEquals(DialogAct.STATEMENT, act("I play football on Sundays"))
    }

    @Test fun bareAuxiliaryAnswersAreYesNoButSentencesAreNot() {
        assertEquals(DialogAct.AFFIRM, act("I do."))
        assertEquals(DialogAct.AFFIRM, act("Yes, I do"))
        assertEquals(DialogAct.DENY, act("I am not, really"))
        assertEquals(DialogAct.DENY, act("No, never"))
        // Regression: these used to be swallowed by the AFFIRM/DENY rules.
        assertEquals(DialogAct.STATEMENT, act("I have two cats"))
        assertEquals(DialogAct.STATEMENT, act("I'm a student at university"))
        assertEquals(DialogAct.STATEMENT, act("I'm tired of this topic"))
        // yes/no is still derived for statements.
        assertEquals(YesNo.NO, nlu.analyze("I don't like it at all", NluContext(yesNoExpected = true)).yesNo)
        assertEquals(YesNo.YES, nlu.analyze("I have two cats", NluContext(yesNoExpected = true)).yesNo)
    }

    @Test fun tenseDetection() {
        assertEquals(Tense.PAST, nlu.analyze("I went to Da Nang last summer").tense)
        assertEquals(Tense.FUTURE, nlu.analyze("I'm going to visit Japan next year").tense)
        assertEquals(Tense.PRESENT, nlu.analyze("I like tea").tense)
        assertNull(nlu.analyze("Pho and spring rolls").tense)
    }

    @Test fun nameAndMeaningExtraction() {
        assertEquals("Linh", nlu.analyze("My name is Linh", NluContext(expectingName = true)).nameCandidate)
        assertEquals("commute", nlu.analyze("What does commute mean?").askedMeaningOf)
    }

    @Test fun sentimentAndOptions() {
        assertTrue(nlu.analyze("I really love it, it's wonderful").sentiment.score > 0)
        assertTrue(nlu.analyze("It was terrible and boring").sentiment.score < 0)
        val opts = listOf("in the morning", "in the evening")
        assertEquals(1, nlu.analyze("Usually in the evening", NluContext(options = opts)).optionIndex)
        assertEquals(-1, nlu.analyze("Both", NluContext(options = opts)).optionIndex)
    }

    // ---------------------------------------------------------------- 6. grammar
    private fun corrected(text: String) = grammar.check(text, GrammarPolicy(minConfidence = 0.7))?.corrected

    @Test fun correctsCommonLearnerErrors() {
        val cases = mapOf(
            "I go to shopping every Saturday." to "go shopping",
            "I listen music every day." to "listen to music",
            "I have 20 years." to "I am 20 years old",
            "I am interesting in music." to "interested in",
            "She go to school by bus." to "She goes",
            "He can swims very well." to "can swim",
            "I want to be a engineer." to "an engineer",
            "I am agree with you." to "I agree",
            "We discussed about the plan." to "discussed the plan",
            "Does she likes music?" to "Does she like music",
        )
        val failures = cases.mapNotNull { (input, expected) ->
            val out = corrected(input)
            if (out == null || !out.contains(expected)) "$input -> $out (expected '$expected')" else null
        }
        assertTrue(failures.joinToString("\n"), failures.size <= 1)
    }

    @Test fun leavesCorrectSentencesAlone() {
        val ok = listOf(
            "I go shopping every Saturday.", "I listen to music every day.", "I am 20 years old.",
            "She goes to school by bus.", "I have two brothers and a sister.", "My favorite food is pho.",
            "I went to the beach with my friends last weekend.", "I'm interested in photography.",
            "We usually have dinner at seven.", "I have been learning English for three years.",
            "Could you tell me more about your job?", "If I had more time, I would travel more.",
            "My parents live in Hanoi.", "I don't like spicy food very much.", "He is an engineer.",
            "I think technology makes our lives easier.", "There are five people in my family.",
            "I've never been to Japan, but I'd love to go.", "Reading helps me relax.", "It was a lot of fun!",
            // Inverted questions (regression: "How did it go?" was "corrected" to "goes").
            "How did it go?", "Does it take long to get there?", "What was it like?", "How did you get interested in that?",
            "Can she swim?", "Has he finished?", "Did they win?",
        )
        val flagged = ok.mapNotNull { s -> grammar.check(s, GrammarPolicy(minConfidence = 0.75))?.let { "$s -> ${it.corrected}" } }
        assertTrue("False positives:\n" + flagged.joinToString("\n"), flagged.isEmpty())
    }

    @Test fun minorCorrectionsOnlyWhenRequested() {
        assertNull(grammar.check("i like pizza.", GrammarPolicy(minConfidence = 0.7, includeMinor = false)))
        assertEquals("I like pizza.", grammar.check("i like pizza.", GrammarPolicy(minConfidence = 0.7, includeMinor = true))?.corrected)
    }

    @Test fun correctionHasExplanation() {
        val c = grammar.check("She go to school by bus.")
        assertNotNull(c)
        assertTrue(c!!.explanation.isNotBlank())
        assertTrue(c.natural.isNotBlank())
    }
}
