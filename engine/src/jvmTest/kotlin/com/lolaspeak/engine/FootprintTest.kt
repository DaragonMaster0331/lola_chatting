package com.lolaspeak.engine

import com.lolaspeak.engine.content.ContentBundle
import com.lolaspeak.engine.content.FileContentSource
import com.lolaspeak.engine.conversation.ConversationEngine
import com.lolaspeak.engine.dialogue.LearnerContext
import com.lolaspeak.engine.dialogue.SessionParams
import com.lolaspeak.engine.embeddings.CachingEncoder
import com.lolaspeak.engine.embeddings.InMemoryEmbeddingStore
import com.lolaspeak.engine.embeddings.LexicalSentenceEncoder
import com.lolaspeak.engine.embeddings.OnnxSentenceEncoder
import com.lolaspeak.engine.nlp.Lexicon
import com.lolaspeak.engine.nlp.Morphology
import com.lolaspeak.engine.semantic.SemanticMatcher
import org.junit.Test
import java.io.File

/**
 * Measures retained JVM heap of the content bundle, the engine and (when ONNX Runtime can load)
 * the ONNX encoder plus all static vectors. Writes build/reports/conversation/footprint.md.
 * JVM heap numbers approximate ART heap usage; native memory of ONNX Runtime is reported via
 * process RSS deltas only where the platform allows (see docs/PERFORMANCE.md for on-device steps).
 */
class FootprintTest {
    private fun usedHeap(): Long {
        repeat(4) { System.gc(); Thread.sleep(80) }
        val rt = Runtime.getRuntime()
        return rt.totalMemory() - rt.freeMemory()
    }

    private fun mb(bytes: Long) = "%.1f MB".format(bytes / 1024.0 / 1024.0)

    @Test fun footprint() {
        val assets = TestSupport.assetsDir
        val sb = StringBuilder("# Memory and size footprint (JVM)\n\n| Item | Value |\n|---|---|\n")
        val model = File(assets, "models/minilm_l6_v2_qint8.onnx")
        val contentBytes = File(assets, "content").walkTopDown().filter { it.isFile }.sumOf { it.length() }
        sb.append("| ONNX model file (int8) | ${mb(model.length())} (${model.length()} bytes) |\n")
        sb.append("| WordPiece vocabulary | ${mb(File(assets, "models/vocab.txt").length())} |\n")
        sb.append("| Content JSON (all files) | ${mb(contentBytes)} |\n")

        val base = usedHeap()
        val t0 = System.nanoTime()
        val content = ContentBundle.load(FileContentSource(assets))
        val loadMs = (System.nanoTime() - t0) / 1_000_000
        val afterContent = usedHeap()
        val lexicon = Lexicon(content.lexicon)
        val t1 = System.nanoTime()
        val engine = ConversationEngine(content, LexicalSentenceEncoder(lexicon, Morphology(lexicon)))
        val engineMs = (System.nanoTime() - t1) / 1_000_000
        val afterEngine = usedHeap()
        sb.append("| Content bundle load time | $loadMs ms |\n")
        sb.append("| Content bundle retained heap | ${mb(afterContent - base)} |\n")
        sb.append("| Engine (rules + lexical encoder) init time | $engineMs ms |\n")
        sb.append("| Engine retained heap (incl. lexical vectors) | ${mb(afterEngine - afterContent)} |\n")
        val statics = SemanticMatcher.staticTexts(content).size
        sb.append("| Static texts needing vectors | $statics (float32: ${mb(statics * 384L * 4)}, int8 file: ${mb(statics * (384L + 12))}) |\n")

        // Turn latency with the lexical encoder.
        var r = engine.startSession(SessionParams(listOf("travel"), epochDay = 20000), LearnerContext(userName = "Linh"))
        val replies = listOf("I went to Japan last year.", "It was amazing!", "I visited Tokyo and Kyoto.", "I like sushi.", "What about you?")
        val t2 = System.nanoTime()
        repeat(4) { replies.forEach { if (!r.ended) r = engine.respond(r.state, it, LearnerContext(userName = "Linh")) } }
        sb.append("| Avg turn latency, lexical (JVM, warm) | ${"%.1f".format((System.nanoTime() - t2) / 1e6 / 20)} ms |\n")

        if (TestSupport.onnxAvailable) {
            val beforeOnnx = usedHeap()
            val t3 = System.nanoTime()
            val onnx = OnnxSentenceEncoder.fromFile(model.path, File(assets, "models/vocab.txt").readLines(), threads = 2)
            val sessionMs = (System.nanoTime() - t3) / 1_000_000
            val store = InMemoryEmbeddingStore()
            val cached = CachingEncoder(onnx, store)
            val t4 = System.nanoTime()
            val n = cached.warmUp(SemanticMatcher.staticTexts(content))
            val encMs = (System.nanoTime() - t4) / 1e6
            val afterOnnx = usedHeap()
            sb.append("| ONNX session creation | $sessionMs ms |\n")
            sb.append("| Encoding all static texts | $n texts, ${"%.1f".format(encMs / n)} ms/text (JVM, 2 threads) |\n")
            sb.append("| Heap: ONNX wrapper + all static vectors | ${mb(afterOnnx - beforeOnnx)} (ONNX native arena not included) |\n")
            onnx.close()
        } else {
            sb.append("| ONNX measurements | skipped: ONNX Runtime native library unavailable on this machine |\n")
        }
        File(TestSupport.reportsDir, "footprint.md").writeText(sb.toString())
        println(sb)
    }
}
