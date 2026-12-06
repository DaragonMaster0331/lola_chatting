package com.lolaspeak.engine

import com.lolaspeak.engine.TestSupport.content
import com.lolaspeak.engine.content.QuestionType
import com.lolaspeak.engine.conversation.ConversationEngine
import com.lolaspeak.engine.dialogue.DialogueStage
import com.lolaspeak.engine.dialogue.LearnerContext
import com.lolaspeak.engine.dialogue.QuestionKind
import com.lolaspeak.engine.dialogue.QuestionStat
import com.lolaspeak.engine.dialogue.SessionParams
import com.lolaspeak.engine.dialogue.TurnResult
import com.lolaspeak.engine.embeddings.LexicalSentenceEncoder
import com.lolaspeak.engine.grammar.GrammarPolicy
import com.lolaspeak.engine.memory.MemoryItem
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.model.EngineSettings
import com.lolaspeak.engine.model.ResponseComplexity
import com.lolaspeak.engine.nlp.Tokenizer
import com.lolaspeak.engine.vocabulary.VocabStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/**
 * The 100-session evaluation: 10 simulated learners x 10 sessions on consecutive days, all levels
 * and topics. Long-term state (memories, question/scenario history, vocabulary) is carried between
 * sessions like the app persists it. Writes build/reports/conversation/simulation.md.
 */
class SessionSimulationTest {

    private val names = listOf("Linh", "Minh", "Anna", "Tuan", "Mai", "Kenji", "Sara", "Huy", "Lan", "Omar")
    private val metaReplies = listOf("I don't know.", "What do you mean?", "What about you?", "Sorry, can you repeat that?",
        "Hmm, I'm not sure.", "Why?", "Thanks!")
    private val freeAnswers = listOf(
        "I usually play badminton with my friends after work.", "I went to Da Nang with my family last summer.",
        "My favorite food is pho, especially in the morning.", "I'm a software engineer, so I work with computers all day.",
        "I have two cats and a dog.", "I like listening to K-pop when I study.", "I want to visit Japan next year.",
        "I usually take the bus to work.", "I'm learning English for my job.", "It was really fun, I loved it!",
        "Honestly, I prefer staying at home on rainy days.", "My mother is a teacher and my father is a doctor.",
        "I think technology makes life easier, but we use our phones too much.", "I bought new running shoes yesterday.",
        "I have a headache today.", "I'm a bit stressed because of my exams.", "We celebrated Tet with my grandparents.",
        "I enjoy cooking Vietnamese food on weekends.", "I watched a great movie on Netflix last night.",
        "Because it helps me relax.", "Not really, I'm too busy.", "Sometimes, when I have free time.",
    )
    private val wrongAnswers = listOf(
        "I go to shopping every weekend.", "She go to work by motorbike.", "I listen music every day.",
        "I have 25 years.", "I am interesting in photography.", "Yesterday I go to the beach.",
        "He can speaks English very well.", "I very like coffee.", "I am agree with you.",
    )

    private data class Metrics(
        var sessions: Int = 0, var learnerTurns: Int = 0, var botSentences: Int = 0,
        var emptyMessages: Int = 0, var missingQuestion: Int = 0, var unfilledSlots: Int = 0,
        var repeatedSentences: Int = 0, var repeatedQuestions: Int = 0, var botGrammarFlags: Int = 0,
        var corrections: Int = 0, var correctionOpportunities: Int = 0, var introducedWords: Int = 0,
        var memoryReferences: Int = 0, var newMemories: Int = 0, var completedScenarios: Int = 0,
        var ended: Int = 0, var latencies: MutableList<Long> = mutableListOf(),
        val distinctSentences: MutableSet<String> = mutableSetOf(), val distinctOpenings: MutableSet<String> = mutableSetOf(),
        val stages: MutableMap<DialogueStage, Int> = mutableMapOf(), val kinds: MutableMap<QuestionKind, Int> = mutableMapOf(),
        val problems: MutableList<String> = mutableListOf(),
    )

    @Test fun hundredSessions() {
        val encoderName: String
        val engine = if (TestSupport.onnxAvailable) { encoderName = "ONNX all-MiniLM-L6-v2 (qint8)"; TestSupport.onnxEngine }
        else { encoderName = "lexical fallback (ONNX Runtime unavailable on this machine)"; ConversationEngine(content, LexicalSentenceEncoder(TestSupport.lexicon, TestSupport.morph)) }
        val topics = content.topics.map { it.id }
        val m = Metrics()
        val transcripts = StringBuilder()
        val checkerPolicy = GrammarPolicy(minConfidence = 0.85)

        for (user in 0 until 10) {
            val level = CefrLevel.entries[user % 6]
            val rnd = Random(1000L + user)
            var memories = listOf<MemoryItem>()
            val questionHistory = mutableMapOf<String, QuestionStat>()
            val scenarioHistory = mutableMapOf<String, Long>()
            val vocab = mutableMapOf<String, VocabStatus>()
            var knownName: String? = null
            for (s in 0 until 10) {
                val day = 20500L + s
                val sessionTopics = if (s % 4 == 3) listOf("free") else listOf(topics[(user * 3 + s) % topics.size], topics[(user * 7 + s * 5 + 1) % topics.size]).distinct()
                val settings = EngineSettings(level = level, complexity = ResponseComplexity.entries[(user + s) % 3], sessionLength = 12 + (s % 3) * 4)
                val ctx = LearnerContext(settings, knownName, memories, questionHistory.toMap(), scenarioHistory.toMap(), vocab.toMap(),
                    conversationCount = s)
                val params = SessionParams(sessionTopics, epochDay = day, hourOfDay = 7 + (s * 5) % 15, userSeed = 77L * (user + 1),
                    sessionId = "u$user-s$s")
                val log = StringBuilder("### ${names[user]} · $level · session ${s + 1} · ${sessionTopics.joinToString()}\n\n")
                var r = timed(m) { engine.startSession(params, ctx) }
                val seenSentences = HashMap<String, Int>()
                val seenQuestions = LinkedHashSet<String>()
                inspect(r, m, seenSentences, seenQuestions, log, engine, checkerPolicy, null)
                m.distinctOpenings += r.message.text.substringBefore(".").substringBefore("!")
                var turns = 0
                while (!r.ended && turns < 24) {
                    val reply = learnerReply(r, rnd, names[user], turns, settings.sessionLength)
                    log.append("> **Learner:** $reply\n\n")
                    val isWrong = reply in wrongAnswers
                    r = timed(m) { engine.respond(r.state, reply, ctx) }
                    turns++; m.learnerTurns++
                    if (isWrong) { m.correctionOpportunities++; if (r.correction != null) m.corrections++ }
                    inspect(r, m, seenSentences, seenQuestions, log, engine, checkerPolicy, r.correction?.corrected)
                    memories = (memories + r.newMemories.map { it.copy(sessionId = params.sessionId) }).distinctBy { it.key }
                    m.newMemories += r.newMemories.size
                    m.memoryReferences += r.usedMemoryKeys.size
                    r.askedQuestionId?.let { questionHistory[it] = QuestionStat(day, (questionHistory[it]?.count ?: 0) + 1) }
                    r.completedScenario?.let { scenarioHistory[it] = day; m.completedScenarios++ }
                    r.vocabulary.forEach { vocab.putIfAbsent(it, VocabStatus.NEW) }
                    if (r.introducedWord != null) m.introducedWords++
                }
                if (r.ended) m.ended++
                knownName = r.state.userName ?: knownName
                m.sessions++
                if (user < 2 && s < 2 || (user == 5 && s == 9)) transcripts.append(log).append('\n')
            }
        }
        val report = report(m, encoderName, transcripts.toString())
        File(TestSupport.reportsDir, "simulation.md").writeText(report)
        println(report.substringBefore("## Sample transcripts"))

        assertEquals(100, m.sessions)
        assertEquals("problems:\n" + m.problems.take(20).joinToString("\n"), 0, m.emptyMessages + m.unfilledSlots)
        assertEquals("turns without a question:\n" + m.problems.take(20).joinToString("\n"), 0, m.missingQuestion)
        assertTrue("question repeated within a session too often: ${m.repeatedQuestions}", m.repeatedQuestions <= m.learnerTurns * 0.03)
        assertTrue("tutor sentences flagged by the grammar checker: ${m.botGrammarFlags}", m.botGrammarFlags <= m.botSentences * 0.01)
        assertTrue("corrections caught ${m.corrections}/${m.correctionOpportunities}", m.corrections >= m.correctionOpportunities * 0.6)
        assertTrue("memory was never referenced", m.memoryReferences > 0)
    }

    private inline fun timed(m: Metrics, block: () -> TurnResult): TurnResult {
        val t0 = System.nanoTime()
        val r = block()
        m.latencies += (System.nanoTime() - t0) / 1_000_000
        return r
    }

    private fun inspect(
        r: TurnResult, m: Metrics, seen: HashMap<String, Int>, seenQuestions: LinkedHashSet<String>, log: StringBuilder,
        engine: ConversationEngine, policy: GrammarPolicy, correction: String?,
    ) {
        val text = r.message.text
        val id = "${r.state.sessionId} turn ${r.state.turn}"
        if (correction != null) log.append("*(correction: $correction)*\n\n")
        log.append("**Lola:** $text\n\n")
        if (text.isBlank()) { m.emptyMessages++; m.problems += "$id: empty message" }
        if ('{' in text || '}' in text) { m.unfilledSlots++; m.problems += "$id: unfilled slot: $text" }
        if (!r.ended && r.state.question == null) { m.missingQuestion++; m.problems += "$id: no question: $text" }
        r.stages.forEach { m.stages[it] = (m.stages[it] ?: 0) + 1 }
        r.state.question?.let { q ->
            if (!r.ended) {
                m.kinds[q.kind] = (m.kinds[q.kind] ?: 0) + 1
                // Re-asking the pending question (after "what do you mean?", a meaning request...) is
                // intended; a repeat is an earlier, different question coming back later.
                val key = q.text.lowercase()
                val reAsk = seenQuestions.lastOrNull() == key
                if (key in seenQuestions && !reAsk && q.kind != QuestionKind.NAME && q.kind != QuestionKind.TOPIC_CHOICE) {
                    m.repeatedQuestions++; m.problems += "$id: repeated question: ${q.text}"
                }
                seenQuestions.remove(key); seenQuestions.add(key)
            }
        }
        for (sentence in Tokenizer.sentences(text)) {
            m.botSentences++
            m.distinctSentences += sentence
            val norm = sentence.lowercase().trim()
            if (Tokenizer.words(norm).size >= 5) {
                val n = (seen[norm] ?: 0) + 1
                seen[norm] = n
                if (n > 1 && !norm.startsWith("this conversation has ended")) { m.repeatedSentences++ }
            }
            if (engine.grammar.check(sentence, policy)?.hasMajorIssues == true) {
                m.botGrammarFlags++; m.problems += "$id: tutor grammar flag: $sentence -> ${engine.grammar.check(sentence, policy)?.corrected}"
            }
        }
    }

    private fun learnerReply(r: TurnResult, rnd: Random, name: String, turn: Int, length: Int): String {
        val q = r.state.question ?: return "Okay."
        if (q.kind == QuestionKind.NAME) return "My name is $name."
        if (turn >= length + 2) return "Bye, see you tomorrow!"
        if (q.kind == QuestionKind.WRAP_UP) return if (rnd.nextDouble() < 0.6) "No, that's all for today. Thank you!" else "Yes, let's continue."
        if (q.kind == QuestionKind.TOPIC_CHOICE) return r.suggestions.randomOrNull(rnd) ?: "Let's talk about travel."
        val p = rnd.nextDouble()
        return when {
            p < 0.08 -> metaReplies.random(rnd)
            p < 0.11 -> content.vocabulary.random(rnd).let { "What does ${it.w} mean?" }
            p < 0.13 && turn > 4 -> "Can we talk about something else?"
            p < 0.25 -> wrongAnswers.random(rnd)
            q.type == QuestionType.CHOICE && q.options.isNotEmpty() && p < 0.55 -> q.options.random(rnd).replaceFirstChar { it.uppercaseChar() } + "."
            q.type == QuestionType.YES_NO && p < 0.45 -> listOf("Yes, I do.", "Yes, a lot!", "No, not really.", "Sometimes.").random(rnd)
            p < 0.65 && r.suggestions.isNotEmpty() -> r.suggestions.random(rnd)
            else -> freeAnswers.random(rnd)
        }
    }

    private fun report(m: Metrics, encoder: String, transcripts: String): String {
        val lat = m.latencies.sorted()
        fun pct(p: Double) = lat[((lat.size - 1) * p).toInt()]
        val pctStr = { a: Int, b: Int -> if (b == 0) "n/a" else "%.1f%%".format(100.0 * a / b) }
        return buildString {
            appendLine("# 100-session conversation evaluation\n")
            appendLine("Encoder: $encoder  \nSessions: ${m.sessions} (10 learners × 10 days, levels A1–C2, all topics)\n")
            appendLine("| Metric | Value |\n|---|---|")
            appendLine("| Learner turns | ${m.learnerTurns} |")
            appendLine("| Sessions that ended properly | ${m.ended} / ${m.sessions} |")
            appendLine("| Tutor sentences | ${m.botSentences} (distinct: ${m.distinctSentences.size}) |")
            appendLine("| Distinct session openings | ${m.distinctOpenings.size} |")
            appendLine("| Empty messages / unfilled slots | ${m.emptyMessages} / ${m.unfilledSlots} |")
            appendLine("| Turns without a question (not ended) | ${m.missingQuestion} |")
            appendLine("| Question repeated within a session | ${m.repeatedQuestions} (${pctStr(m.repeatedQuestions, m.learnerTurns)} of turns) |")
            appendLine("| Long sentence repeated within a session | ${m.repeatedSentences} (${pctStr(m.repeatedSentences, m.botSentences)}) |")
            appendLine("| Tutor sentences flagged by grammar checker | ${m.botGrammarFlags} (${pctStr(m.botGrammarFlags, m.botSentences)}) |")
            appendLine("| Learner errors corrected | ${m.corrections} / ${m.correctionOpportunities} (${pctStr(m.corrections, m.correctionOpportunities)}) |")
            appendLine("| Words introduced/explained | ${m.introducedWords} |")
            appendLine("| Memories stored / referenced | ${m.newMemories} / ${m.memoryReferences} |")
            appendLine("| Scenarios completed | ${m.completedScenarios} |")
            appendLine("| Latency per turn (JVM) | avg ${"%.1f".format(lat.average())} ms, p50 ${pct(0.5)} ms, p95 ${pct(0.95)} ms, max ${lat.last()} ms |")
            appendLine("\n## Question kinds\n")
            m.kinds.entries.sortedByDescending { it.value }.forEach { appendLine("- ${it.key}: ${it.value}") }
            appendLine("\n## Dialogue stages visited\n")
            DialogueStage.entries.forEach { appendLine("- $it: ${m.stages[it] ?: 0}") }
            if (m.problems.isNotEmpty()) {
                appendLine("\n## Problems (first 40)\n")
                m.problems.take(40).forEach { appendLine("- $it") }
            }
            appendLine("\n## Sample transcripts\n")
            append(transcripts)
        }
    }
}
