package com.lolaspeak.engine.semantic

import com.lolaspeak.engine.embeddings.SentenceEncoder
import com.lolaspeak.engine.embeddings.VectorMath

data class LabelScore(val label: String, val score: Double, val example: String)

/**
 * Nearest-neighbour index over labelled example sentences. A label's score is the best
 * cosine similarity among its examples, lightly smoothed with the runner-up example.
 */
class SemanticIndex(private val encoder: SentenceEncoder) {
    private class Entry(val label: String, val text: String, val vector: FloatArray)
    private val entries = ArrayList<Entry>()

    val size get() = entries.size

    fun add(label: String, texts: Collection<String>) {
        for (t in texts) entries += Entry(label, t, encoder.encode(t))
    }

    fun rank(query: FloatArray, labelFilter: (String) -> Boolean = { true }): List<LabelScore> {
        val best = LinkedHashMap<String, Pair<Double, String>>()
        val second = LinkedHashMap<String, Double>()
        for (e in entries) {
            if (!labelFilter(e.label)) continue
            val s = VectorMath.dot(query, e.vector)
            val cur = best[e.label]
            if (cur == null || s > cur.first) {
                if (cur != null) second[e.label] = cur.first
                best[e.label] = s to e.text
            } else if (s > (second[e.label] ?: -1.0)) {
                second[e.label] = s
            }
        }
        return best.map { (label, top) ->
            val runnerUp = second[label]
            val score = if (runnerUp == null) top.first else 0.85 * top.first + 0.15 * runnerUp
            LabelScore(label, score, top.second)
        }.sortedByDescending { it.score }
    }
}
