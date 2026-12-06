package com.lolaspeak.engine

import com.lolaspeak.engine.content.ContentBundle
import com.lolaspeak.engine.content.FileContentSource
import com.lolaspeak.engine.conversation.ConversationEngine
import com.lolaspeak.engine.embeddings.CachingEncoder
import com.lolaspeak.engine.embeddings.InMemoryEmbeddingStore
import com.lolaspeak.engine.embeddings.LexicalSentenceEncoder
import com.lolaspeak.engine.embeddings.OnnxSentenceEncoder
import com.lolaspeak.engine.nlp.Lexicon
import com.lolaspeak.engine.nlp.Morphology
import java.io.File

/** Shared, lazily created fixtures. Tests use the exact content and model shipped in the APK. */
object TestSupport {
    val assetsDir: File = File(System.getProperty("tutor.assets") ?: "../app/src/main/assets")
    val reportsDir: File = File(System.getProperty("tutor.reports") ?: "build/reports/conversation").also { it.mkdirs() }

    val content: ContentBundle by lazy { ContentBundle.load(FileContentSource(assetsDir)) }
    val lexicon: Lexicon by lazy { Lexicon(content.lexicon) }
    val morph: Morphology by lazy { Morphology(lexicon) }

    val modelFile = File(assetsDir, "models/minilm_l6_v2_qint8.onnx")
    val vocabFile = File(assetsDir, "models/vocab.txt")

    /**
     * True when ONNX Runtime's native library loads. On Windows it needs the Visual C++ 2015-2022
     * runtime (msvcp140_1.dll); without it the ONNX tests are skipped, not failed.
     */
    val onnxAvailable: Boolean by lazy {
        runCatching { ai.onnxruntime.OrtEnvironment.getEnvironment(); true }.getOrElse {
            System.err.println("ONNX Runtime unavailable, skipping model tests: ${it.message}"); false
        }
    }

    /** The real on-device encoder, with an in-memory vector cache shared by all tests. */
    val onnx: CachingEncoder by lazy {
        CachingEncoder(OnnxSentenceEncoder.fromFile(modelFile.path, vocabFile.readLines(), threads = 4), InMemoryEmbeddingStore())
    }

    /** Engine without embeddings (rules only) – the fallback path when the model can't load. */
    val rulesEngine: ConversationEngine by lazy { ConversationEngine(content, null) }
    val lexicalEngine: ConversationEngine by lazy { ConversationEngine(content, LexicalSentenceEncoder(lexicon, morph)) }
    val onnxEngine: ConversationEngine by lazy { ConversationEngine(content, onnx) }
}
