package com.lolaspeak.tutor.data.engine

import android.content.Context
import android.util.Log
import com.lolaspeak.engine.content.ContentBundle
import com.lolaspeak.engine.content.ContentSource
import com.lolaspeak.engine.conversation.ConversationEngine
import com.lolaspeak.engine.embeddings.CachingEncoder
import com.lolaspeak.engine.embeddings.InMemoryEmbeddingStore
import com.lolaspeak.engine.embeddings.LayeredEmbeddingStore
import com.lolaspeak.engine.embeddings.LexicalSentenceEncoder
import com.lolaspeak.engine.embeddings.OnnxSentenceEncoder
import com.lolaspeak.engine.embeddings.StaticEmbeddingFile
import com.lolaspeak.engine.grammar.GrammarModel
import com.lolaspeak.engine.grammar.OnnxT5GrammarModel
import com.lolaspeak.engine.nlp.Lexicon
import com.lolaspeak.engine.nlp.Morphology
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Reads content files from the APK assets. */
class AssetContentSource(private val context: Context) : ContentSource {
    override fun read(path: String): String = context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
}

enum class UnderstandingMode { SEMANTIC_MODEL, LEXICAL_FALLBACK }

/** A loaded tutor: content + engine, plus diagnostics shown in Settings. */
class TutorRuntime(
    val content: ContentBundle,
    val engine: ConversationEngine,
    val mode: UnderstandingMode,
    val loadMillis: Long,
    val precomputedVectors: Int,
    val computedVectors: Int,
    /** Id of the loaded neural grammar model, or null when only the grammar rules are used. */
    val grammarModel: String? = null,
)

/**
 * Loads the content bundle and the on-device sentence encoder once, off the main thread.
 *
 * The int8 MiniLM model is copied out of the APK (stored uncompressed) on first launch so ONNX
 * Runtime can memory-map it. Vectors for static texts come from `models/static_embeddings.lse`
 * when it is shipped; otherwise they are computed on first launch and saved to app storage.
 * If the model cannot be loaded the tutor still works with the lexical encoder and rules.
 */
@Singleton
class EngineProvider @Inject constructor(@ApplicationContext private val context: Context) {
    private val mutex = Mutex()
    @Volatile private var runtime: TutorRuntime? = null

    val isLoaded: Boolean get() = runtime != null

    suspend fun get(): TutorRuntime = runtime ?: withContext(Dispatchers.Default) {
        mutex.withLock { runtime ?: load().also { runtime = it } }
    }

    private fun load(): TutorRuntime {
        val t0 = System.currentTimeMillis()
        val content = ContentBundle.load(AssetContentSource(context))
        val problems = content.validate()
        if (problems.isNotEmpty()) Log.w(TAG, "Content problems: ${problems.take(5)}")
        val grammarModel = loadGrammarModel()
        return try {
            val model = copyModel()
            val vocab = context.assets.open("$MODELS/vocab.txt").bufferedReader().readLines()
            val onnx = OnnxSentenceEncoder.fromFile(model.path, vocab, threads = 2)
            val shipped = readShippedVectors()
            val cacheFile = File(context.filesDir, "$MODELS/embeddings_cache.lse")
            val cached = if (shipped == null && cacheFile.exists()) runCatching {
                cacheFile.inputStream().use { StaticEmbeddingFile.read(it, OnnxSentenceEncoder.MODEL_ID) }
            }.getOrNull() else null
            val readOnly = shipped ?: cached ?: InMemoryEmbeddingStore()
            val writable = InMemoryEmbeddingStore()
            val encoder = CachingEncoder(onnx, LayeredEmbeddingStore(readOnly, writable))
            val engine = ConversationEngine(content, encoder, grammarModel) // encodes any missing static texts
            val computed = writable.size
            if (shipped == null && computed > 0) {
                runCatching {
                    cacheFile.parentFile?.mkdirs()
                    val all = readOnly.snapshot() + writable.snapshot()
                    cacheFile.outputStream().use { StaticEmbeddingFile.write(it, OnnxSentenceEncoder.MODEL_ID, all) }
                }.onFailure { Log.w(TAG, "Could not save embedding cache", it) }
            }
            TutorRuntime(content, engine, UnderstandingMode.SEMANTIC_MODEL, System.currentTimeMillis() - t0, readOnly.size, computed, grammarModel?.modelId)
        } catch (t: Throwable) {
            Log.e(TAG, "Semantic model unavailable, using lexical fallback", t)
            val lexicon = Lexicon(content.lexicon)
            val engine = ConversationEngine(content, LexicalSentenceEncoder(lexicon, Morphology(lexicon)), grammarModel)
            TutorRuntime(content, engine, UnderstandingMode.LEXICAL_FALLBACK, System.currentTimeMillis() - t0, 0, 0, grammarModel?.modelId)
        }
    }

    private fun readShippedVectors(): InMemoryEmbeddingStore? = runCatching {
        context.assets.open("$MODELS/static_embeddings.lse").use { StaticEmbeddingFile.read(it, OnnxSentenceEncoder.MODEL_ID) }
    }.getOrNull()

    /**
     * The on-device grammar corrector (T5-small int8 encoder + decoder). Optional: if it cannot
     * load, learner messages are still checked by the grammar rules.
     */
    private fun loadGrammarModel(): GrammarModel? = try {
        val encoder = copyModel(OnnxT5GrammarModel.ENCODER_FILE)
        val decoder = copyModel(OnnxT5GrammarModel.DECODER_FILE)
        val vocab = context.assets.open("$MODELS/${OnnxT5GrammarModel.VOCAB_FILE}").bufferedReader(Charsets.UTF_8).readLines()
        OnnxT5GrammarModel.fromFiles(encoder.path, decoder.path, vocab, threads = 2).also { model ->
            // Warm-up: the first run pays for graph initialization.
            runCatching { model.correct("I like to swimming") }.onSuccess { Log.i(TAG, "Grammar model ready: $it") }
        }
    } catch (t: Throwable) {
        Log.e(TAG, "Grammar model unavailable, using rules only", t)
        null
    }

    private fun copyModel(file: String = MODEL_FILE): File {
        val target = File(context.filesDir, "$MODELS/$file")
        val expected = context.assets.openFd("$MODELS/$file").use { it.length }
        if (!target.exists() || target.length() != expected) {
            target.parentFile?.mkdirs()
            val tmp = File(target.path + ".tmp")
            context.assets.open("$MODELS/$file").use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 16) } }
            if (!tmp.renameTo(target)) error("Could not install model $file")
        }
        return target
    }

    companion object {
        private const val TAG = "EngineProvider"
        const val MODELS = "models"
        const val MODEL_FILE = "minilm_l6_v2_qint8.onnx"
    }
}
