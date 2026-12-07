package com.lolaspeak.engine.tools

import com.lolaspeak.engine.content.ContentBundle
import com.lolaspeak.engine.content.FileContentSource
import com.lolaspeak.engine.embeddings.EmbeddingStore
import com.lolaspeak.engine.embeddings.OnnxSentenceEncoder
import com.lolaspeak.engine.embeddings.StaticEmbeddingFile
import com.lolaspeak.engine.embeddings.read
import com.lolaspeak.engine.embeddings.write
import com.lolaspeak.engine.semantic.SemanticMatcher
import java.io.File

/**
 * Precomputes sentence vectors for every static text the semantic matcher uses (intent examples,
 * topic descriptors, choice options) and writes them, int8-quantized, to
 * `assets/models/static_embeddings.lse`. The app then never has to run the model for them.
 *
 *   gradlew :engine:precomputeEmbeddings
 */
fun main(args: Array<String>) {
    val assets = File(args.firstOrNull() ?: "app/src/main/assets")
    val content = ContentBundle.load(FileContentSource(assets))
    val texts = SemanticMatcher.staticTexts(content)
    val encoder = OnnxSentenceEncoder.fromFile(File(assets, "models/minilm_l6_v2_qint8.onnx").path,
        File(assets, "models/vocab.txt").readLines(), threads = Runtime.getRuntime().availableProcessors())
    val t0 = System.currentTimeMillis()
    val vectors = LinkedHashMap<Long, FloatArray>()
    for ((i, t) in texts.withIndex()) {
        vectors[EmbeddingStore.key(OnnxSentenceEncoder.MODEL_ID, t)] = encoder.encode(t)
        if ((i + 1) % 500 == 0) println("  ${i + 1}/${texts.size}")
    }
    val out = File(assets, "models/static_embeddings.lse")
    out.outputStream().buffered().use { StaticEmbeddingFile.write(it, OnnxSentenceEncoder.MODEL_ID, vectors) }
    encoder.close()
    println("Wrote ${vectors.size} vectors (${out.length() / 1024} KB) to $out in ${System.currentTimeMillis() - t0} ms")
}
