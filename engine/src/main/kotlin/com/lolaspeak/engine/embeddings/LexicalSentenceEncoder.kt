package com.lolaspeak.engine.embeddings

import com.lolaspeak.engine.nlp.Lexicon
import com.lolaspeak.engine.nlp.Morphology
import com.lolaspeak.engine.nlp.Tokenizer
import com.lolaspeak.engine.util.Hashing

/**
 * Deterministic fallback encoder (feature hashing of lemmas, lemma bigrams and character
 * trigrams). Used only if the ONNX model cannot be loaded, so the app still works.
 */
class LexicalSentenceEncoder(private val lexicon: Lexicon, private val morph: Morphology) : SentenceEncoder {
    override val modelId = "lexical-hash-v1"
    override val dimension = 512
    override val thresholds = SemanticThresholds(
        dialogAct = 0.62, answerIntent = 0.40, option = 0.30, topic = 0.22, margin = 0.04,
    )

    override fun encode(text: String): FloatArray {
        val v = FloatArray(dimension)
        val words = Tokenizer.words(text)
        val lemmas = words.map { morph.lemma(it) }
        fun add(feature: String, weight: Float) {
            val h = Hashing.fnv64(feature)
            val idx = ((h ushr 1) % dimension).toInt()
            v[idx] += if (h and 1L == 0L) weight else -weight
        }
        for ((i, l) in lemmas.withIndex()) {
            val w = if (lexicon.isStopword(l)) 0.35f else 1.0f
            add("w:$l", w)
            if (i > 0) add("b:${lemmas[i - 1]}_$l", 0.5f * w)
            if (l.length > 3 && !lexicon.isStopword(l)) {
                val padded = "^$l$"
                for (j in 0..padded.length - 3) add("c:" + padded.substring(j, j + 3), 0.25f)
            }
        }
        return VectorMath.normalize(v)
    }
}
