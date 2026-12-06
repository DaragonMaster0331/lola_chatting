package com.lolaspeak.engine

import com.lolaspeak.engine.TestSupport.content
import com.lolaspeak.engine.TestSupport.onnx
import com.lolaspeak.engine.content.IntentKind
import com.lolaspeak.engine.semantic.SemanticIndex
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Threshold tuning on held-out paraphrases (not in intents.json). For each candidate threshold it
 * reports precision (accepted predictions that are right) and coverage (labeled items accepted),
 * plus false accepts on ordinary statements. Writes build/reports/conversation/thresholds.md.
 * Use it to set SemanticThresholds in OnnxSentenceEncoder.
 */
class ThresholdTuningTest {
    private val heldOutActs = listOf(
        "I didn't get that" to "act.clarify", "Could you rephrase it" to "act.clarify", "That's confusing" to "act.clarify",
        "I'd rather discuss something new" to "act.change_topic", "Let's change the subject" to "act.change_topic",
        "This is getting boring" to "act.change_topic", "No clue at all" to "act.dont_know", "I've got no idea" to "act.dont_know",
        "Beats me" to "act.dont_know", "Talk to you soon" to "act.farewell", "Gotta run now" to "act.farewell",
        "Good evening" to "act.greeting", "Thanks so much" to "act.thanks", "Really appreciate it" to "act.thanks",
        "And yourself" to "act.ask_back", "Same to you" to "act.ask_back", "How come" to "act.ask_why",
        "Absolutely right" to "act.affirm", "Not really, no" to "act.deny", "Tell me about your family" to "act.user_question",
    )
    private val statements = listOf(
        "I usually cook dinner at seven", "My brother works in a bank", "We visited Hue last month",
        "I prefer coffee in the morning", "My cat sleeps all day", "I study economics at university",
        "The weather was hot yesterday", "I play the piano a little", "Sometimes I go jogging in the park",
        "I bought new shoes for my trip",
    )
    private val heldOutAnswers = listOf(
        Triple("I hop on the bus every morning", "daily_life", "ans.commute_bus"),
        Triple("I get up super early, around five", "daily_life", "ans.wake_early"),
        Triple("No brothers, no sisters, just me", "family", "ans.only_child"),
        Triple("I hit the gym almost every day", "health", "ans.exercise_regularly"),
        Triple("I never really work out", "health", "ans.no_exercise"),
        Triple("Winter is my favorite time of year", "weather", "ans.like_winter"),
        Triple("I'd like to speak English better", "personal_development", "ans.goal_english"),
        Triple("Most of my things I buy online", "shopping", "ans.online_shopping"),
        Triple("I've never been abroad", "travel", "ans.never_traveled"),
        Triple("I'm out of work at the moment", "work", "ans.unemployed"),
    )

    @Test fun thresholdReport() {
        assumeTrue("ONNX Runtime native library not available", TestSupport.onnxAvailable)
        val acts = SemanticIndex(onnx).also { idx -> content.intents.filter { it.kind == IntentKind.ACT }.forEach { idx.add(it.id, it.examples) } }
        val answers = SemanticIndex(onnx).also { idx -> content.intents.filter { it.kind == IntentKind.ANSWER }.forEach { idx.add(it.id, it.examples) } }
        val answerTopic = content.intents.associate { it.id to it.topic }
        val sb = StringBuilder("# Semantic threshold tuning (held-out paraphrases)\n\n## Dialog acts\n\n| threshold | precision | coverage | statement false accepts |\n|---|---|---|---|\n")
        val actScores = heldOutActs.map { (t, want) -> acts.rank(onnx.encode(t)).first().let { Triple(it.label, it.score, want) } }
        val stmtScores = statements.map { s -> acts.rank(onnx.encode(s)).first() }
        for (th in listOf(0.55, 0.6, 0.65, 0.7, 0.72, 0.75, 0.8)) {
            val accepted = actScores.filter { it.second >= th }
            val correct = accepted.count { it.first == it.third }
            val falseAccepts = stmtScores.count { it.score >= th && it.label != "act.statement" }
            sb.append("| $th | ${pct(correct, accepted.size)} | ${pct(accepted.size, actScores.size)} | $falseAccepts/${statements.size} |\n")
        }
        sb.append("\n## Answer intents\n\n| threshold | precision | coverage |\n|---|---|---|\n")
        val ansScores = heldOutAnswers.map { (t, topic, want) ->
            answers.rank(onnx.encode(t)) { l -> answerTopic[l] == null || answerTopic[l] == topic }.first().let { Triple(it.label, it.score, want) }
        }
        for (th in listOf(0.45, 0.5, 0.55, 0.6, 0.65, 0.7)) {
            val accepted = ansScores.filter { it.second >= th }
            sb.append("| $th | ${pct(accepted.count { it.first == it.third }, accepted.size)} | ${pct(accepted.size, ansScores.size)} |\n")
        }
        sb.append("\n## Raw best matches\n\n")
        actScores.forEachIndexed { i, (label, score, want) -> sb.append("- \"${heldOutActs[i].first}\" -> $label (%.3f), want $want\n".format(score)) }
        ansScores.forEachIndexed { i, (label, score, want) -> sb.append("- \"${heldOutAnswers[i].first}\" -> $label (%.3f), want $want\n".format(score)) }
        File(TestSupport.reportsDir, "thresholds.md").writeText(sb.toString())
        println(sb)
    }

    private fun pct(a: Int, b: Int) = if (b == 0) "n/a" else "%.0f%%".format(100.0 * a / b)
}
