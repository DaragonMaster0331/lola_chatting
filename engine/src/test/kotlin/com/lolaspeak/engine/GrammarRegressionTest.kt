package com.lolaspeak.engine

import com.lolaspeak.engine.TestSupport.content
import com.lolaspeak.engine.TestSupport.lexicon
import com.lolaspeak.engine.TestSupport.morph
import com.lolaspeak.engine.conversation.ConversationEngine
import com.lolaspeak.engine.dialogue.LearnerContext
import com.lolaspeak.engine.dialogue.SessionParams
import com.lolaspeak.engine.grammar.GrammarChecker
import com.lolaspeak.engine.grammar.GrammarModel
import com.lolaspeak.engine.grammar.GrammarPolicy
import com.lolaspeak.engine.model.EngineSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sentences learners reported as not corrected on device. */
class GrammarRegressionTest {
    private val grammar = GrammarChecker(content, lexicon, morph)

    @Test fun wantPlusBareVerb() {
        val c = grammar.check("i want make ai", GrammarPolicy(0.75))
        println("want make -> ${c?.corrected} / ${c?.issues?.map { it.ruleId + ":" + it.original + "->" + it.replacement }}")
        assertNotNull(c)
        assertEquals("infinitive_after_verb", c!!.primary.ruleId)
        assertTrue(c.corrected, c.corrected.startsWith("I want to make AI"))
    }

    @Test fun consecutiveMistakesAreBothCorrected() {
        // Default settings (MEDIUM): a clear error right after another correction is still corrected.
        val engine = ConversationEngine(content)
        val ctx = LearnerContext(userName = "Linh", settings = EngineSettings(), conversationCount = 1)
        var state = engine.startSession(SessionParams(listOf("sports"), epochDay = 20_300), ctx).state
        state = engine.respond(state, "I'm fine, thanks.", ctx).state
        val first = engine.respond(state, "Yes, I loves the Olympics.", ctx)
        assertNotNull("first", first.correction)
        val second = engine.respond(first.state, "i want make ai", ctx)
        println("second -> ${second.correction?.corrected} | ${second.message.text}")
        assertNotNull("second", second.correction)
        assertTrue(second.correction!!.corrected, "want to make" in second.correction!!.corrected)
    }

    @Test fun modelAndRulesKeepCapitals() {
        // On device the neural model also rewrites the sentence; the merged result keeps the capitals.
        val model = object : GrammarModel {
            override val modelId = "fake"
            override fun correct(sentence: String) = if (sentence == "i want make ai") "I want to make AI." else sentence
        }
        val engine = ConversationEngine(content, null, model)
        val ctx = LearnerContext(userName = "Linh", settings = EngineSettings(), conversationCount = 1)
        var state = engine.startSession(SessionParams(listOf("technology"), epochDay = 20_300), ctx).state
        state = engine.respond(state, "I'm fine, thanks.", ctx).state
        val r = engine.respond(state, "i want make ai", ctx)
        println("model -> ${r.correction?.corrected} / ${r.correction?.natural} / ${r.correction?.explanation}")
        assertEquals("I want to make AI", r.correction?.corrected?.trimEnd('.'))
    }
}
