package com.lolaspeak.engine.embeddings

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.LongBuffer

/**
 * Runs a Sentence-Transformer (all-MiniLM-L6-v2, int8 quantized ONNX) fully on device
 * with ONNX Runtime: WordPiece tokenization -> transformer -> mean pooling -> L2 norm.
 */
class OnnxSentenceEncoder private constructor(
    private val env: OrtEnvironment,
    private val session: OrtSession,
    private val tokenizer: WordPieceTokenizer,
    override val modelId: String,
) : SentenceEncoder {

    override val dimension: Int = 384
    override val thresholds = SemanticThresholds(
        dialogAct = 0.72, answerIntent = 0.55, option = 0.45, topic = 0.40, margin = 0.03,
    )
    private val hasTokenTypes = "token_type_ids" in session.inputNames
    private val lock = Any()

    override fun encode(text: String): FloatArray = synchronized(lock) {
        val enc = tokenizer.encode(text)
        val n = enc.inputIds.size.toLong()
        val shape = longArrayOf(1, n)
        val inputs = HashMap<String, OnnxTensor>()
        try {
            inputs["input_ids"] = OnnxTensor.createTensor(env, LongBuffer.wrap(enc.inputIds), shape)
            inputs["attention_mask"] = OnnxTensor.createTensor(env, LongBuffer.wrap(enc.attentionMask), shape)
            if (hasTokenTypes) inputs["token_type_ids"] = OnnxTensor.createTensor(env, LongBuffer.wrap(enc.tokenTypeIds), shape)
            session.run(inputs).use { result ->
                @Suppress("UNCHECKED_CAST")
                val hidden = (result.get(0).value as Array<Array<FloatArray>>)[0]
                val dim = hidden[0].size
                val pooled = FloatArray(dim)
                var count = 0
                for (t in hidden.indices) {
                    if (enc.attentionMask[t] == 0L) continue
                    count++
                    val row = hidden[t]
                    for (d in 0 until dim) pooled[d] += row[d]
                }
                for (d in 0 until dim) pooled[d] /= count.coerceAtLeast(1)
                VectorMath.normalize(pooled)
            }
        } finally {
            inputs.values.forEach { it.close() }
        }
    }

    override fun close() {
        session.close()
    }

    companion object {
        const val MODEL_ID = "all-MiniLM-L6-v2-qint8"

        fun fromFile(modelPath: String, vocabLines: List<String>, threads: Int = 2): OnnxSentenceEncoder {
            val env = OrtEnvironment.getEnvironment()
            val options = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                setIntraOpNumThreads(threads)
                setInterOpNumThreads(1)
            }
            val session = env.createSession(modelPath, options)
            return OnnxSentenceEncoder(env, session, WordPieceTokenizer(vocabLines), MODEL_ID)
        }

        fun fromBytes(model: ByteArray, vocabLines: List<String>, threads: Int = 2): OnnxSentenceEncoder {
            val env = OrtEnvironment.getEnvironment()
            val options = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                setIntraOpNumThreads(threads)
            }
            return OnnxSentenceEncoder(env, env.createSession(model, options), WordPieceTokenizer(vocabLines), MODEL_ID)
        }
    }
}
