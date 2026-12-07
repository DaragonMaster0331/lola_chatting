package com.lolaspeak.engine.embeddings

import com.lolaspeak.engine.onnx.OnnxSession
import com.lolaspeak.engine.onnx.Tensor
import com.lolaspeak.engine.onnx.openOnnxSession

/**
 * Runs a Sentence-Transformer (all-MiniLM-L6-v2, int8 quantized ONNX) fully on device
 * with ONNX Runtime: WordPiece tokenization -> transformer -> mean pooling -> L2 norm.
 */
class OnnxSentenceEncoder private constructor(
    private val session: OnnxSession,
    private val tokenizer: WordPieceTokenizer,
    override val modelId: String,
) : SentenceEncoder {

    override val dimension: Int = 384
    override val thresholds = SemanticThresholds(
        dialogAct = 0.72, answerIntent = 0.55, option = 0.45, topic = 0.40, margin = 0.03,
    )
    private val hasTokenTypes = "token_type_ids" in session.inputNames

    override fun encode(text: String): FloatArray {
        val enc = tokenizer.encode(text)
        val n = enc.inputIds.size.toLong()
        val inputs = HashMap<String, Tensor>()
        inputs["input_ids"] = Tensor.ofLongs(enc.inputIds, 1, n)
        inputs["attention_mask"] = Tensor.ofLongs(enc.attentionMask, 1, n)
        if (hasTokenTypes) inputs["token_type_ids"] = Tensor.ofLongs(enc.tokenTypeIds, 1, n)
        val out = session.run(inputs)
        val hidden = out.floats!!
        val tokens = out.shape[1].toInt()
        val dim = out.shape[2].toInt()
        val pooled = FloatArray(dim)
        var count = 0
        for (t in 0 until tokens) {
            if (enc.attentionMask[t] == 0L) continue
            count++
            val base = t * dim
            for (d in 0 until dim) pooled[d] += hidden[base + d]
        }
        for (d in 0 until dim) pooled[d] /= count.coerceAtLeast(1)
        return VectorMath.normalize(pooled)
    }

    override fun close() {
        session.close()
    }

    companion object {
        const val MODEL_ID = "all-MiniLM-L6-v2-qint8"

        fun fromFile(modelPath: String, vocabLines: List<String>, threads: Int = 2): OnnxSentenceEncoder =
            OnnxSentenceEncoder(openOnnxSession(modelPath, threads), WordPieceTokenizer(vocabLines), MODEL_ID)
    }
}
