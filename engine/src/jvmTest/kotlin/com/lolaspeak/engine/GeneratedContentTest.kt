package com.lolaspeak.engine

import com.lolaspeak.engine.TestSupport.content
import com.lolaspeak.engine.TestSupport.lexicon
import com.lolaspeak.engine.TestSupport.morph
import com.lolaspeak.engine.TestSupport.reportsDir
import com.lolaspeak.engine.grammar.GrammarChecker
import com.lolaspeak.engine.grammar.GrammarPolicy
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The bulk content (tools/qbulk.py, tools/tbulk.py) must pass the same grammar check the engine
 * runs on its own sentences (ConversationEngine: TemplateEngine.validator). A template that fails
 * it is silently skipped at run time, so failures here are wasted or, worse, crowd out good lines.
 */
class GeneratedContentTest {
    private val grammar = GrammarChecker(content, lexicon, morph)
    private val policy = GrammarPolicy(minConfidence = 0.8)

    private val sample = mapOf(
        "x" to "tennis", "X" to "Tennis", "a_x" to "a teacher", "it" to "it", "It" to "It", "them" to "it", "is" to "is",
        "was" to "was", "this" to "this", "x_sg" to "tennis", "do" to "play tennis", "do_ing" to "playing tennis",
        "Do_ing" to "Playing tennis", "who" to "your sister", "whom" to "your sister", "whose" to "your sister's",
        "adj" to "amazing", "name" to "Linh", "topic" to "travel", "tip" to "drink more water", "rule" to "articles",
        "word" to "journey", "definition" to "a trip from one place to another", "example" to "The journey took two hours.",
        "pos" to "noun", "subject" to "online shopping", "a" to "tea", "b" to "coffee", "opinion" to "I think tea is better.",
        "mem" to "tennis", "mem_ing" to "playing tennis", "answer" to "I love tea.", "why" to "it is relaxing",
    )

    private fun render(t: String) = Regex("\\{(\\w+)\\}").replace(t) { sample[it.groupValues[1]] ?: it.value }

    private fun failures(texts: List<Pair<String, String>>): List<String> =
        texts.mapNotNull { (id, text) ->
            grammar.check(text, policy)?.let { c -> "$id | $text | ${c.issues.joinToString { it.ruleId + ":" + it.original + "->" + it.replacement }}" }
        }

    @Test fun generatedTemplatesPassTheBotGrammarCheck() {
        val texts = content.templates.filter { "_b_" in it.id }.map { it.id to render(it.t) }
        val bad = failures(texts)
        File(reportsDir, "generated_templates_grammar.txt").writeText(bad.joinToString("\n"))
        assertTrue("${bad.size} of ${texts.size} generated templates fail the grammar check:\n" + bad.take(40).joinToString("\n"), bad.isEmpty())
    }

    @Test fun generatedQuestionsPassTheBotGrammarCheck() {
        val texts = content.questions.filter { ".x." in it.id }.flatMap { q -> q.t.map { q.id to it } + q.s.map { "${q.id}#s" to it } }
        val bad = failures(texts)
        File(reportsDir, "generated_questions_grammar.txt").writeText(bad.joinToString("\n"))
        assertTrue("${bad.size} of ${texts.size} generated question texts fail the grammar check:\n" + bad.take(40).joinToString("\n"), bad.isEmpty())
    }
}
