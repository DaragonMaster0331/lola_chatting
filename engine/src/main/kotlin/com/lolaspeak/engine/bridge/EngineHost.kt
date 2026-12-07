package com.lolaspeak.engine.bridge

import com.lolaspeak.engine.content.ContentBundle
import com.lolaspeak.engine.content.FileContentSource
import com.lolaspeak.engine.conversation.ConversationEngine
import com.lolaspeak.engine.embeddings.CachingEncoder
import com.lolaspeak.engine.embeddings.EmbeddingStore
import com.lolaspeak.engine.embeddings.InMemoryEmbeddingStore
import com.lolaspeak.engine.embeddings.LayeredEmbeddingStore
import com.lolaspeak.engine.embeddings.LexicalSentenceEncoder
import com.lolaspeak.engine.embeddings.OnnxSentenceEncoder
import com.lolaspeak.engine.embeddings.SentenceEncoder
import com.lolaspeak.engine.embeddings.StaticEmbeddingFile
import com.lolaspeak.engine.grammar.GrammarModel
import com.lolaspeak.engine.grammar.OnnxT5GrammarModel
import com.lolaspeak.engine.nlp.Lexicon
import com.lolaspeak.engine.nlp.Morphology
import java.io.File

/**
 * The engine behind the JSON protocol ([EngineProtocol]): what libengine.so exposes over JNI.
 *
 * Loads content from [EngineConfig.contentDir], the optional ONNX models from
 * [EngineConfig.modelsDir], and keeps sentence vectors computed on first launch in
 * [EngineConfig.cacheDir] so later launches start fast.
 */
class EngineHost private constructor(val engine: ConversationEngine, val info: EngineInfo) : AutoCloseable {

    fun infoJson(): String = EngineProtocol.json.encodeToString(EngineInfo.serializer(), info)

    fun start(requestJson: String): String = respond {
        val r = EngineProtocol.json.decodeFromString(StartRequest.serializer(), requestJson)
        engine.startSession(r.params, r.ctx)
    }

    fun respond(requestJson: String): String = respond {
        val r = EngineProtocol.json.decodeFromString(RespondRequest.serializer(), requestJson)
        engine.respond(r.state, r.text, r.ctx)
    }

    private inline fun respond(block: () -> com.lolaspeak.engine.dialogue.TurnResult): String {
        val response = try {
            EngineResponse(result = block())
        } catch (t: Throwable) {
            EngineResponse(error = t.toString())
        }
        return EngineProtocol.json.encodeToString(EngineResponse.serializer(), response)
    }

    override fun close() {
        engine.encoder?.close()
        engine.grammarModel?.close()
    }

    companion object {
        const val IMPLEMENTATION = "kotlin-jvm"
        const val CACHE_FILE = "embeddings_cache.lse"
        const val STATIC_FILE = "static_embeddings.lse"

        fun create(configJson: String): EngineHost = create(EngineProtocol.json.decodeFromString(EngineConfig.serializer(), configJson))

        fun create(config: EngineConfig): EngineHost {
            val t0 = System.currentTimeMillis()
            val content = ContentBundle.load(FileContentSource(File(config.contentDir)), root = ".")
            val problems = content.validate()
            val models = File(config.modelsDir)

            var grammarError: String? = null
            val grammar: GrammarModel? = if (!config.grammarModel) null else try {
                val vocab = File(models, OnnxT5GrammarModel.VOCAB_FILE).readLines(Charsets.UTF_8)
                OnnxT5GrammarModel.fromFiles(
                    File(models, OnnxT5GrammarModel.ENCODER_FILE).path, File(models, OnnxT5GrammarModel.DECODER_FILE).path, vocab, config.threads,
                ).also { runCatching { it.correct("I like to swimming") } } // warm-up
            } catch (t: Throwable) {
                grammarError = t.toString(); null
            }

            var semanticError: String? = null
            var precomputed = 0
            var computed = 0
            val encoder: SentenceEncoder = try {
                if (!config.semanticModel) error("disabled")
                val onnx = OnnxSentenceEncoder.fromFile(File(models, MODEL_FILE).path, File(models, VOCAB_FILE).readLines(), config.threads)
                val shipped = File(models, STATIC_FILE).takeIf { it.exists() }?.let { f -> runCatching { f.inputStream().use { StaticEmbeddingFile.read(it, onnx.modelId) } }.getOrNull() }
                val cacheFile = File(config.cacheDir, CACHE_FILE)
                val cached = if (shipped == null && cacheFile.exists()) runCatching { cacheFile.inputStream().use { StaticEmbeddingFile.read(it, onnx.modelId) } }.getOrNull() else null
                val readOnly = shipped ?: cached ?: InMemoryEmbeddingStore()
                val writable = InMemoryEmbeddingStore()
                precomputed = readOnly.size
                LazyCache(CachingEncoder(onnx, LayeredEmbeddingStore(readOnly, writable)), readOnly, writable, cacheFile, shipped == null)
            } catch (t: Throwable) {
                semanticError = t.toString()
                val lexicon = Lexicon(content.lexicon)
                LexicalSentenceEncoder(lexicon, Morphology(lexicon))
            }
            val engine = ConversationEngine(content, encoder, grammar) // encodes any missing static texts
            if (encoder is LazyCache) computed = encoder.persist()
            val info = EngineInfo(
                implementation = IMPLEMENTATION, semantic = encoder is LazyCache, loadMillis = System.currentTimeMillis() - t0,
                precomputedVectors = precomputed, computedVectors = computed, grammarModel = grammar?.modelId,
                contentProblems = problems, semanticError = semanticError, grammarError = grammarError,
            )
            return EngineHost(engine, info)
        }

        const val MODEL_FILE = "minilm_l6_v2_qint8.onnx"
        const val VOCAB_FILE = "vocab.txt"
    }

    /** Caching encoder that can save vectors computed on this launch. */
    private class LazyCache(
        val delegate: CachingEncoder,
        private val readOnly: InMemoryEmbeddingStore,
        private val writable: InMemoryEmbeddingStore,
        private val file: File,
        private val save: Boolean,
    ) : SentenceEncoder by delegate {
        /** True while the engine encodes its static texts (intent examples, topics) at load time. */
        private var recording = true

        override fun encode(text: String): FloatArray {
            val vector = delegate.encode(text)
            if (recording) {
                val key = EmbeddingStore.key(delegate.modelId, text)
                if (readOnly.get(key) == null && writable.get(key) == null) writable.putAll(mapOf(key to vector))
            }
            return vector
        }

        fun persist(): Int {
            recording = false
            val computed = writable.size
            if (save && computed > 0) runCatching {
                file.parentFile?.mkdirs()
                file.outputStream().use { StaticEmbeddingFile.write(it, delegate.modelId, readOnly.snapshot() + writable.snapshot()) }
            }
            return computed
        }
        override fun close() = delegate.close()
    }
}
