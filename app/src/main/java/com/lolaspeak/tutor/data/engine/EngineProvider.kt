package com.lolaspeak.tutor.data.engine

import android.content.Context
import android.util.Log
import com.lolaspeak.engine.bridge.EngineConfig
import com.lolaspeak.engine.content.ContentBundle
import com.lolaspeak.engine.content.ContentSource
import com.lolaspeak.engine.dialogue.LearnerContext
import com.lolaspeak.engine.dialogue.SessionParams
import com.lolaspeak.engine.dialogue.SessionState
import com.lolaspeak.engine.dialogue.TurnResult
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

/** Thread-safe front of the native engine (one call at a time). */
class TutorEngine(private val native: EngineBackend) {
    private val lock = Any()
    fun startSession(params: SessionParams, ctx: LearnerContext): TurnResult = synchronized(lock) { native.startSession(params, ctx) }
    fun respond(state: SessionState, text: String, ctx: LearnerContext): TurnResult = synchronized(lock) { native.respond(state, text, ctx) }
}

/** A loaded tutor: content + engine, plus diagnostics shown in Settings. */
class TutorRuntime(
    val content: ContentBundle,
    val engine: TutorEngine,
    val mode: UnderstandingMode,
    val loadMillis: Long,
    val precomputedVectors: Int,
    val computedVectors: Int,
    /** Id of the loaded neural grammar model, or null when only the grammar rules are used. */
    val grammarModel: String? = null,
    /** Which native engine implementation is running ("kotlin-native" or "c++"). */
    val implementation: String = "",
)

/**
 * Loads the native engine (libengine.so) once, off the main thread.
 *
 * The engine reads plain files, so content and models are copied out of the APK into app
 * storage on first launch (models are stored uncompressed in the APK and memory-mapped by
 * ONNX Runtime). The app itself also parses the content, to seed the Room tables.
 * If a model cannot be loaded the engine still works with the lexical encoder and rules.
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
        val contentDir = installAssetDir(CONTENT)
        val modelsDir = File(context.filesDir, MODELS).apply { mkdirs() }
        for (file in MODEL_FILES) runCatching { installAsset("$MODELS/$file") }.onFailure { Log.w(TAG, "Model file $file unavailable", it) }
        val native = backendFactory(
            EngineConfig(
                contentDir = contentDir.absolutePath,
                modelsDir = modelsDir.absolutePath,
                cacheDir = modelsDir.absolutePath,
                threads = 2,
            ),
        )
        val info = native.info
        if (info.contentProblems.isNotEmpty()) Log.w(TAG, "Content problems: ${info.contentProblems.take(5)}")
        info.semanticError?.let { Log.e(TAG, "Semantic model unavailable, using lexical fallback: $it") }
        info.grammarError?.let { Log.e(TAG, "Grammar model unavailable, using rules only: $it") }
        Log.i(TAG, "Native engine ${info.implementation} loaded in ${info.loadMillis} ms (grammar model: ${info.grammarModel})")
        return TutorRuntime(
            content = content,
            engine = TutorEngine(native),
            mode = if (info.semantic) UnderstandingMode.SEMANTIC_MODEL else UnderstandingMode.LEXICAL_FALLBACK,
            loadMillis = System.currentTimeMillis() - t0,
            precomputedVectors = info.precomputedVectors,
            computedVectors = info.computedVectors,
            grammarModel = info.grammarModel,
            implementation = info.implementation,
        )
    }

    /** Copies an asset folder (recursively) into app storage; unchanged files are skipped. */
    private fun installAssetDir(dir: String): File {
        val names = context.assets.list(dir).orEmpty()
        for (name in names) {
            val path = "$dir/$name"
            if (context.assets.list(path).isNullOrEmpty()) installAsset(path) else installAssetDir(path)
        }
        return File(context.filesDir, dir)
    }

    /** Copies one asset into app storage unless an identical-size copy is already there. */
    private fun installAsset(path: String): File {
        val target = File(context.filesDir, path)
        val bytes = if (path.endsWith(".onnx")) null else context.assets.open(path).use { it.readBytes() }
        val expected = bytes?.size?.toLong() ?: context.assets.openFd(path).use { it.length }
        if (target.exists() && target.length() == expected && (bytes == null || target.readBytes().contentEquals(bytes))) return target
        target.parentFile?.mkdirs()
        val tmp = File(target.path + ".tmp")
        if (bytes != null) tmp.writeBytes(bytes)
        else context.assets.open(path).use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 16) } }
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) error("Could not install $path")
        }
        return target
    }

    companion object {
        private const val TAG = "EngineProvider"

        /** Creates the engine. Tests on the JVM (Robolectric) replace it, since the Android .so cannot load there. */
        @Volatile var backendFactory: (EngineConfig) -> EngineBackend = NativeEngine::create
        const val CONTENT = "content"
        const val MODELS = "models"
        /** Files the native engine looks for in the models folder. */
        val MODEL_FILES = listOf(
            "minilm_l6_v2_qint8.onnx", "vocab.txt",
            "gec_t5_small_encoder_int8.onnx", "gec_t5_small_decoder_int8.onnx", "gec_spiece.tsv",
        )
    }
}
