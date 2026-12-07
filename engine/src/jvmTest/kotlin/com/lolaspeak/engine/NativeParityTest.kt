package com.lolaspeak.engine

import com.lolaspeak.engine.TestSupport.content
import com.lolaspeak.engine.bridge.EngineConfig
import com.lolaspeak.engine.bridge.EngineHost
import com.lolaspeak.engine.bridge.EngineProtocol
import com.lolaspeak.engine.bridge.EngineResponse
import com.lolaspeak.engine.bridge.RespondRequest
import com.lolaspeak.engine.bridge.StartRequest
import com.lolaspeak.engine.content.QuestionType
import com.lolaspeak.engine.dialogue.LearnerContext
import com.lolaspeak.engine.dialogue.QuestionKind
import com.lolaspeak.engine.dialogue.QuestionStat
import com.lolaspeak.engine.dialogue.SessionParams
import com.lolaspeak.engine.dialogue.TurnResult
import com.lolaspeak.engine.memory.MemoryItem
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.model.ConversationDifficulty
import com.lolaspeak.engine.model.CorrectionFrequency
import com.lolaspeak.engine.model.EngineSettings
import com.lolaspeak.engine.model.ResponseComplexity
import com.lolaspeak.engine.vocabulary.VocabStatus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.nio.file.Files
import kotlin.random.Random

/**
 * The C++ engine (engine-native/, as the host test binary engine_cli) must answer every request
 * exactly like this Kotlin reference engine: same tutor messages, corrections, memories, state.
 *
 * Both run the lexical encoder and the grammar rules (no ONNX models), driven through the JSON
 * protocol by simulated learners at every level. Skipped unless -Plola.engineCli=<path> (or the
 * default build-host/engine_cli[.exe]) points at the binary.
 */
class NativeParityTest {

    private val cliPath: String? = System.getProperty("lola.engineCli")?.takeIf { it.isNotBlank() && File(it).exists() }
    private val json = EngineProtocol.json

    private val names = listOf("Linh", "Minh", "Anna", "Tuan", "Mai", "Kenji", "Sara", "Huy", "Lan", "Omar", "Zoë", "José")
    private val metaReplies = listOf("I don't know.", "What do you mean?", "What about you?", "Sorry, can you repeat that?",
        "Hmm, I'm not sure.", "Why?", "Thanks!", "Hello!", "What's your name?", "How are you?", "Are you a robot?")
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
        "My brother plays football every Sunday.", "I passed my driving test last week!", "It was terrible, I hated it.",
        "I live in Hà Nội with my sister — it's a busy city.", "“I love it,” she said. Café au lait is the best!",
        "yes", "no", "ok", "Hmm...", "😀 I'm happy today!", "   lots   of   spaces   ",
    )
    private val wrongAnswers = listOf(
        "I go to shopping every weekend.", "She go to work by motorbike.", "I listen music every day.",
        "I have 25 years.", "I am interesting in photography.", "Yesterday I go to the beach.",
        "He can speaks English very well.", "I very like coffee.", "I am agree with you.",
        "I have a apple and two childs.", "There is many people here.", "I didn't went to school.",
        "He don't like cats.", "I am more taller than my brother.", "Where you live?",
        "I has finished my homework yesterday.", "I don't know nothing about it.", "She have three informations.",
    )

    @Test fun cppEngineMatchesKotlinEngine() {
        assumeTrue("C++ engine_cli not built; pass -Plola.engineCli=<path>", cliPath != null)
        val cache = Files.createTempDirectory("lola-parity").toFile()
        val config = EngineConfig(
            contentDir = File(TestSupport.assetsDir, "content").absolutePath,
            modelsDir = File(TestSupport.assetsDir, "models").absolutePath,
            cacheDir = cache.absolutePath, threads = 1, semanticModel = false, grammarModel = false,
        )
        val configJson = json.encodeToString(EngineConfig.serializer(), config)
        val kotlin = EngineHost.create(config)
        val process = ProcessBuilder(cliPath!!).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val toCpp = process.outputStream.bufferedWriter(Charsets.UTF_8)
        val fromCpp = process.inputStream.bufferedReader(Charsets.UTF_8)
        toCpp.write(configJson + "\n")
        toCpp.flush()

        val topics = content.topics.map { it.id }
        var requests = 0
        val mismatches = mutableListOf<String>()
        try {
            for (user in 0 until 12) {
                val level = CefrLevel.entries[user % 6]
                val rnd = Random(4242L + user)
                var memories = listOf<MemoryItem>()
                val questionHistory = mutableMapOf<String, QuestionStat>()
                val scenarioHistory = mutableMapOf<String, Long>()
                val vocab = mutableMapOf<String, VocabStatus>()
                var knownName: String? = null
                for (s in 0 until 5) {
                    val day = 20600L + s
                    val sessionTopics = when (s % 4) {
                        3 -> listOf("free")
                        2 -> listOf(topics[(user + s) % topics.size])
                        else -> listOf(topics[(user * 3 + s) % topics.size], topics[(user * 7 + s * 5 + 1) % topics.size]).distinct()
                    }
                    val settings = EngineSettings(
                        level = level,
                        correctionFrequency = CorrectionFrequency.entries[(user + s) % 4],
                        complexity = ResponseComplexity.entries[(user + s) % 3],
                        difficulty = ConversationDifficulty.entries[(user * 2 + s) % 3],
                        sessionLength = 8 + (s % 3) * 4,
                        showMinorCorrections = (user + s) % 2 == 0,
                    )
                    val ctx = LearnerContext(settings, knownName, memories, questionHistory.toMap(), scenarioHistory.toMap(), vocab.toMap(),
                        conversationCount = s)
                    val params = SessionParams(sessionTopics, epochDay = day, hourOfDay = (3 + s * 7 + user) % 24, sessionIndexToday = s % 2,
                        userSeed = 91L * (user + 1), sessionId = "p$user-s$s")
                    val label = "user $user session $s"

                    var r = compare("$label start", "start", json.encodeToString(StartRequest.serializer(), StartRequest(params, ctx)),
                        { kotlin.start(it) }, toCpp, fromCpp, mismatches) ?: break
                    requests++
                    var turns = 0
                    while (!r.ended && turns < 22 && mismatches.size < 5) {
                        val reply = learnerReply(r, rnd, names[user], turns, settings.sessionLength)
                        val req = json.encodeToString(RespondRequest.serializer(), RespondRequest(r.state, reply, ctx))
                        r = compare("$label turn ${turns + 1} \"$reply\"", "respond", req, { kotlin.respond(it) }, toCpp, fromCpp, mismatches) ?: break
                        requests++
                        turns++
                        memories = (memories + r.newMemories.map { it.copy(sessionId = params.sessionId) }).distinctBy { it.key }
                        r.askedQuestionId?.let { questionHistory[it] = QuestionStat(day, (questionHistory[it]?.count ?: 0) + 1) }
                        r.completedScenario?.let { scenarioHistory[it] = day }
                        r.vocabulary.forEach { vocab.putIfAbsent(it, VocabStatus.NEW) }
                    }
                    if (r.ended && mismatches.isEmpty()) {
                        // A message after the end of the conversation.
                        compare("$label after end", "respond", json.encodeToString(RespondRequest.serializer(), RespondRequest(r.state, "Hello?", ctx)),
                            { kotlin.respond(it) }, toCpp, fromCpp, mismatches)
                        requests++
                    }
                    knownName = r.state.userName ?: knownName
                    if (mismatches.size >= 5) break
                }
                if (mismatches.size >= 5) break
            }
            // Malformed requests are errors, not crashes.
            toCpp.write("respond {\"state\":42}\n"); toCpp.flush()
            val bad = Json.parseToJsonElement(fromCpp.readLine()) as JsonObject
            assertTrue("malformed request must produce an error", bad["error"] !is JsonNull && bad["result"] is JsonNull)
        } finally {
            runCatching { toCpp.write("quit\n"); toCpp.flush() }
            process.waitFor()
            kotlin.close()
            cache.deleteRecursively()
        }
        println("Parity: $requests requests compared, ${mismatches.size} mismatches")
        assertTrue("C++ engine differs from Kotlin engine:\n" + mismatches.joinToString("\n\n"), mismatches.isEmpty())
    }

    /** Sends one request to both engines; returns the (Kotlin) result to continue with, or null on mismatch. */
    private fun compare(
        label: String, command: String, request: String, kotlin: (String) -> String,
        toCpp: BufferedWriter, fromCpp: BufferedReader, mismatches: MutableList<String>,
    ): TurnResult? {
        val expectedText = kotlin(request)
        toCpp.write("$command $request\n")
        toCpp.flush()
        val actualText = fromCpp.readLine() ?: error("engine_cli exited")
        val expected = Json.parseToJsonElement(expectedText)
        val actual = Json.parseToJsonElement(actualText)
        val diff = firstDifference(expected, actual, "")
        val response = json.decodeFromString(EngineResponse.serializer(), expectedText)
        if (diff != null) {
            mismatches += "$label: $diff"
            return null
        }
        return response.result ?: error("$label: Kotlin engine error ${response.error}")
    }

    private fun firstDifference(a: JsonElement, b: JsonElement, path: String): String? = when {
        a is JsonObject && b is JsonObject -> {
            (a.keys + b.keys).firstNotNullOfOrNull { k ->
                val x = a[k]; val y = b[k]
                when {
                    x == null -> "$path.$k: missing in Kotlin, C++ has $y"
                    y == null -> "$path.$k: missing in C++, Kotlin has $x"
                    else -> firstDifference(x, y, "$path.$k")
                }
            }
        }
        a is JsonArray && b is JsonArray -> {
            if (a.size != b.size) "$path: Kotlin has ${a.size} items $a, C++ has ${b.size} items $b"
            else a.indices.firstNotNullOfOrNull { firstDifference(a[it], b[it], "$path[$it]") }
        }
        a is JsonPrimitive && b is JsonPrimitive -> {
            val same = if (!a.isString && !b.isString && a.doubleOrNull != null && b.doubleOrNull != null) a.doubleOrNull == b.doubleOrNull
            else a == b
            if (same) null else "$path: Kotlin $a, C++ $b"
        }
        a == b -> null
        else -> "$path: Kotlin $a, C++ $b"
    }

    private fun learnerReply(r: TurnResult, rnd: Random, name: String, turn: Int, length: Int): String {
        val q = r.state.question ?: return "Okay."
        if (q.kind == QuestionKind.NAME) return if (rnd.nextDouble() < 0.8) "My name is $name." else "I don't want to say."
        if (turn >= length + 2) return "Bye, see you tomorrow!"
        if (q.kind == QuestionKind.WRAP_UP) return if (rnd.nextDouble() < 0.5) "No, that's all for today. Thank you!" else "Yes, let's continue."
        if (q.kind == QuestionKind.TOPIC_CHOICE) return r.suggestions.randomOrNull(rnd) ?: "Let's talk about travel."
        val p = rnd.nextDouble()
        return when {
            p < 0.10 -> metaReplies.random(rnd)
            p < 0.14 -> content.vocabulary.random(rnd).let { "What does ${it.w} mean?" }
            p < 0.16 && turn > 3 -> listOf("Can we talk about something else?", "Let's talk about food.", "Let's change the topic to travel.").random(rnd)
            p < 0.32 -> wrongAnswers.random(rnd)
            q.type == QuestionType.CHOICE && q.options.isNotEmpty() && p < 0.55 -> q.options.random(rnd).replaceFirstChar { it.uppercaseChar() } + "."
            q.type == QuestionType.YES_NO && p < 0.45 -> listOf("Yes, I do.", "Yes, a lot!", "No, not really.", "Sometimes.").random(rnd)
            p < 0.62 && r.suggestions.isNotEmpty() -> r.suggestions.random(rnd)
            else -> freeAnswers.random(rnd)
        }
    }
}
