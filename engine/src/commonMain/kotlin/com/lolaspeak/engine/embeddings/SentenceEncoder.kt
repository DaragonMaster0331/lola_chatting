package com.lolaspeak.engine.embeddings

import kotlin.math.sqrt

/** Maps a sentence to a fixed size, L2-normalized vector. Used for understanding/retrieval only. */
interface SentenceEncoder : AutoCloseable {
    /** Identifies the model so cached vectors from another model are never mixed in. */
    val modelId: String
    val dimension: Int
    /** Encoders differ in score distributions, so thresholds are encoder specific. */
    val thresholds: SemanticThresholds
    fun encode(text: String): FloatArray
    override fun close() {}
}

/** Configurable similarity thresholds (cosine). */
data class SemanticThresholds(
    val dialogAct: Double,
    val answerIntent: Double,
    val option: Double,
    val topic: Double,
    /** Minimum gap between best and second best label to accept a classification. */
    val margin: Double,
)

object VectorMath {
    fun cosine(a: FloatArray, b: FloatArray): Double {
        var dot = 0.0; var na = 0.0; var nb = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i]
        }
        if (na == 0.0 || nb == 0.0) return 0.0
        return dot / (sqrt(na) * sqrt(nb))
    }

    /** Dot product – equals cosine for normalized vectors. */
    fun dot(a: FloatArray, b: FloatArray): Double {
        var d = 0.0
        for (i in a.indices) d += a[i] * b[i]
        return d
    }

    fun normalize(v: FloatArray): FloatArray {
        var n = 0.0
        for (x in v) n += x * x
        n = sqrt(n)
        if (n == 0.0) return v
        return FloatArray(v.size) { (v[it] / n).toFloat() }
    }
}
