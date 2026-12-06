package com.lolaspeak.engine.grammar

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.LongBuffer

/** A neural grammar corrector: rewrites one sentence into correct English (or null on failure). */
interface GrammarModel : AutoCloseable {
    val modelId: String
    fun correct(sentence: String): String?
    /** False for words with characters the model cannot represent (it would drop them). */
    fun canRead(word: String): Boolean = true
    override fun close() {}
}

/**
 * Unbabel/gec-t5_small (Apache-2.0; T5-small fine-tuned on cLang-8 learner English, CoNLL-14
 * F0.5 60.7) as int8 ONNX encoder + decoder, decoded greedily with ONNX Runtime on device.
 *
 * Input is "gec: <sentence>". The decoder export has no KV cache, so each step re-reads the
 * prefix; learner sentences are short, so a turn costs roughly one encoder pass plus
 * (output length) small decoder passes.
 */
class OnnxT5GrammarModel private constructor(
    private val env: OrtEnvironment,
    private val encoder: OrtSession,
    private val decoder: OrtSession,
    val tokenizer: SentencePieceTokenizer,
) : GrammarModel {
    override val modelId: String = MODEL_ID
    private val lock = Any()

    override fun correct(sentence: String): String? = synchronized(lock) {
        val input = tokenizer.encode(PREFIX + sentence)
        if (input.size > MAX_INPUT_TOKENS) return null
        val shape = longArrayOf(1, input.size.toLong())
        val mask = LongArray(input.size) { 1L }
        OnnxTensor.createTensor(env, LongBuffer.wrap(input), shape).use { ids ->
            OnnxTensor.createTensor(env, LongBuffer.wrap(mask), shape).use { attention ->
                encoder.run(mapOf("input_ids" to ids, "attention_mask" to attention)).use { encoded ->
                    val hidden = encoded.get(0) as OnnxTensor
                    val maxNew = minOf(MAX_OUTPUT_TOKENS, input.size * 3 / 2 + 8)
                    val output = generate(hidden, attention, maxNew) ?: return null
                    tokenizer.decode(output).ifBlank { null }
                }
            }
        }
    }

    /** Greedy decoding; null if the model never produced </s>. */
    private fun generate(hidden: OnnxTensor, attention: OnnxTensor, maxNew: Int): LongArray? {
        val tokens = ArrayList<Long>().apply { add(SentencePieceTokenizer.PAD.toLong()) } // decoder start
        repeat(maxNew) {
            val ids = tokens.toLongArray()
            val next = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1, ids.size.toLong())).use { decIds ->
                decoder.run(mapOf("input_ids" to decIds, "encoder_hidden_states" to hidden, "encoder_attention_mask" to attention)).use { r ->
                    val logits = (r.get(0) as OnnxTensor).floatBuffer
                    val vocab = logits.capacity() / ids.size
                    val offset = (ids.size - 1) * vocab
                    var best = 0
                    var bestScore = Float.NEGATIVE_INFINITY
                    for (v in 0 until vocab) {
                        val s = logits.get(offset + v)
                        if (s > bestScore) { bestScore = s; best = v }
                    }
                    best
                }
            }
            if (next == SentencePieceTokenizer.EOS) return tokens.drop(1).toLongArray()
            tokens += next.toLong()
        }
        return null
    }

    override fun canRead(word: String): Boolean = tokenizer.canEncode(word)

    override fun close() {
        encoder.close()
        decoder.close()
    }

    companion object {
        const val MODEL_ID = "gec-t5-small-int8"
        const val PREFIX = "gec: "
        const val MAX_INPUT_TOKENS = 128
        const val MAX_OUTPUT_TOKENS = 160
        const val ENCODER_FILE = "gec_t5_small_encoder_int8.onnx"
        const val DECODER_FILE = "gec_t5_small_decoder_int8.onnx"
        const val VOCAB_FILE = "gec_spiece.tsv"

        fun fromFiles(encoderPath: String, decoderPath: String, vocabLines: List<String>, threads: Int = 2): OnnxT5GrammarModel {
            val env = OrtEnvironment.getEnvironment()
            fun options() = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                setIntraOpNumThreads(threads)
                setInterOpNumThreads(1)
            }
            val enc = env.createSession(encoderPath, options())
            val dec = try { env.createSession(decoderPath, options()) } catch (t: Throwable) { enc.close(); throw t }
            return OnnxT5GrammarModel(env, enc, dec, SentencePieceTokenizer(vocabLines))
        }
    }
}
