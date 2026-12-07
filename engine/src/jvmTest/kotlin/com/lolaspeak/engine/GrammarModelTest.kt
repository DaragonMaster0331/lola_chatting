package com.lolaspeak.engine

import com.lolaspeak.engine.TestSupport.assetsDir
import com.lolaspeak.engine.TestSupport.content
import com.lolaspeak.engine.conversation.ConversationEngine
import com.lolaspeak.engine.dialogue.LearnerContext
import com.lolaspeak.engine.dialogue.SessionParams
import com.lolaspeak.engine.grammar.GrammarCorrection
import com.lolaspeak.engine.grammar.GrammarModel
import com.lolaspeak.engine.grammar.GrammarPolicy
import com.lolaspeak.engine.grammar.OnnxT5GrammarModel
import com.lolaspeak.engine.grammar.SentencePieceTokenizer
import com.lolaspeak.engine.model.CorrectionFrequency
import com.lolaspeak.engine.model.EngineSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** The neural grammar corrector: tokenizer parity, safe edit extraction, merging with rules, ONNX. */
class GrammarModelTest {
    private val vocab = File(assetsDir, "models/${OnnxT5GrammarModel.VOCAB_FILE}").readLines(Charsets.UTF_8)
    private val tokenizer by lazy { SentencePieceTokenizer(vocab) }

    /** A stand-in model that returns fixed rewrites. */
    private class FakeModel(private val rewrites: Map<String, String>, private val tokenizer: SentencePieceTokenizer) : GrammarModel {
        override val modelId = "fake"
        override fun correct(sentence: String) = rewrites[sentence] ?: sentence
        override fun canRead(word: String) = tokenizer.canEncode(word)
    }

    private fun engineWith(vararg pairs: Pair<String, String>) = ConversationEngine(content, null, FakeModel(pairs.toMap(), tokenizer))
    private val policy = GrammarPolicy(minConfidence = 0.75)

    private fun fix(original: String, rewrite: String, p: GrammarPolicy = policy): GrammarCorrection? =
        engineWith(original to rewrite).modelCorrection(original, null, null, p)

    @Test fun tokenizerMatchesHuggingFace() {
        val cases = Json.parseToJsonElement(javaClass.getResource("/gec_tokenizer_cases.json")!!.readText()).jsonArray
        for (c in cases) {
            val o = c.jsonObject
            val text = o.getValue("text").jsonPrimitive.content
            val expected = o.getValue("ids").jsonArray.map { it.jsonPrimitive.int.toLong() }.toLongArray()
            val ids = tokenizer.encode(text)
            assertArrayEquals(text, expected, ids)
            assertEquals(text, o.getValue("decoded").jsonPrimitive.content.trim(), tokenizer.decode(ids))
        }
        assertEquals(32100, tokenizer.vocabSize)
        assertTrue(tokenizer.canEncode("Pho is delicious"))
        assertTrue(!tokenizer.canEncode("bánh mì"))
    }

    @Test fun missingArticleIsExplained() {
        val c = assertNotNull2(fix("My mother is teacher.", "My mother is a teacher."))
        assertEquals("My mother is a teacher.", c.corrected)
        assertEquals("ai_article", c.primary.ruleId)
        assertEquals("is teacher", c.primary.original)
        assertEquals("is a teacher", c.primary.replacement)
        assertTrue(c.explanation, "is a teacher" in c.explanation)
    }

    @Test fun editTypesAreClassified() {
        assertEquals("ai_extra_word", fix("I am agree with you", "I agree with you.")!!.primary.ruleId)
        assertEquals("I agree with you", fix("I am agree with you", "I agree with you.")!!.corrected)
        assertEquals("ai_agreement", fix("She like apples very much", "She likes apples very much.")!!.primary.ruleId)
        assertEquals("ai_verb_tense", fix("Last week I buy a new phone", "Last week I bought a new phone.")!!.primary.ruleId)
        assertEquals("ai_preposition", fix("I am good in cooking", "I am good at cooking.")!!.primary.ruleId)
        assertEquals("ai_plural", fix("I have two brother", "I have two brothers.")!!.primary.ruleId)
        assertEquals("ai_spelling", fix("I realy like it", "I really like it.")!!.primary.ruleId)
        assertEquals("ai_word_order", fix("I like very much football", "I like football very much.")!!.primary.ruleId)
    }

    @Test fun minorChangesNeedTheMinorSetting() {
        assertNull(fix("yes i like it", "Yes, I like it."))
        val c = assertNotNull2(fix("yes i like it", "Yes, I like it.", GrammarPolicy(0.75, includeMinor = true)))
        assertEquals("Yes, I like it.", c.corrected)
        assertTrue(c.issues.all { it.minor })
    }

    @Test fun unsafeRewritesAreRejected() {
        // Meaning changes, rewrites and names are left alone.
        assertNull(fix("I don't like it so much", "I like it so much."))
        assertNull(fix("I like play football", "Football is my favourite sport."))
        assertNull(fix("I went to Da Lat with Minh", "I went to Dallas with Mine."))
        assertNull(fix("I have 3 cats at home", "I have three cats at home."))
        // A word the model cannot read comes back mangled: keep the learner's word.
        assertNull(fix("I eat bánh mì every day", "I eat bánh m every day."))
        assertNull(fix("My name is Linh", "My name is Lin."))
        assertNull(fix("Hello", "Hello."))
    }

    @Test fun correctSentencesProduceNothing() {
        assertNull(fix("I enjoy cooking for my family.", "I enjoy cooking for my family."))
    }

    @Test fun modelAndRulesAreMergedInTheTutorReply() {
        val text = "Yesterday I go to the market and buy many fruit."
        val engine = engineWith(text to "Yesterday I went to the market and bought many fruits.")
        val ctx = LearnerContext(userName = "Linh", settings = EngineSettings(correctionFrequency = CorrectionFrequency.ALWAYS), conversationCount = 1)
        val start = engine.startSession(SessionParams(listOf("shopping"), epochDay = 20_300), ctx)
        val r = engine.respond(engine.respond(start.state, "I'm fine, thanks.", ctx).state, text, ctx)
        val c = r.correction
        assertTrue("${r.message.text} / $c", c != null && "went" in c.corrected && "bought" in c.corrected)
        // Switched off: rules only.
        val off = ctx.copy(settings = ctx.settings.copy(aiGrammar = false))
        val start2 = engine.startSession(SessionParams(listOf("shopping"), epochDay = 20_300), off)
        val r2 = engine.respond(engine.respond(start2.state, "I'm fine, thanks.", off).state, "My mother is teacher.", off)
        assertTrue(r2.correction == null || r2.correction!!.issues.none { it.ruleId.startsWith("ai_") })
    }

    @Test fun onnxModelCorrectsLearnerSentences() {
        assumeTrue(TestSupport.onnxAvailable)
        val enc = File(assetsDir, "models/${OnnxT5GrammarModel.ENCODER_FILE}")
        val dec = File(assetsDir, "models/${OnnxT5GrammarModel.DECODER_FILE}")
        OnnxT5GrammarModel.fromFiles(enc.path, dec.path, vocab, threads = 4).use { model ->
            val report = StringBuilder("# Grammar model probe\n\n| Learner | Model | Correction |\n|---|---|---|\n")
            val engine = ConversationEngine(content, null, model)
            var fixed = 0
            for (s in PROBE) {
                val t0 = System.nanoTime()
                val out = model.correct(s)
                val ms = (System.nanoTime() - t0) / 1_000_000
                val c = engine.modelCorrection(s, null, null, policy)
                if (c != null) fixed++
                report.append("| $s | $out (${ms} ms) | ${c?.corrected ?: "-"} |\n")
            }
            File(TestSupport.reportsDir, "grammar_model.md").writeText(report.toString())
            assertEquals("I like swimming.", model.correct("I like to swimming"))
            assertTrue("fixed $fixed of ${PROBE.size}", fixed >= PROBE.size / 2)
        }
    }

    private fun <T> assertNotNull2(v: T?): T { assertNotNull(v); return v!! }

    companion object {
        val PROBE = listOf(
            "I like to swimming", "He go to school yesterday.", "She dont like apples.",
            "My mother is teacher.", "I am agree with you.", "Yesterday I goed to the market and buyed some fruits.",
            "I have went to Hanoi two times.", "Can you tell me where is the station?", "I am interesting in music.",
            "There is many people in my city.", "I enjoy cooking for my family every weekend.", "It was amazing, the food was delicious.",
        )
    }
}
