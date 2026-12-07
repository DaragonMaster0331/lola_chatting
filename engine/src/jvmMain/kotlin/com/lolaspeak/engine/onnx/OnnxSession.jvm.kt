package com.lolaspeak.engine.onnx

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer
import java.nio.LongBuffer

/** JVM (tests, tools): ONNX Runtime's Java API. */
private class JvmOnnxSession(private val env: OrtEnvironment, private val session: OrtSession) : OnnxSession {
    override val inputNames: Set<String> = session.inputNames

    override fun run(inputs: Map<String, Tensor>): Tensor {
        val tensors = HashMap<String, OnnxTensor>()
        try {
            for ((name, t) in inputs) {
                tensors[name] = when {
                    t.longs != null -> OnnxTensor.createTensor(env, LongBuffer.wrap(t.longs), t.shape)
                    else -> OnnxTensor.createTensor(env, FloatBuffer.wrap(t.floats!!), t.shape)
                }
            }
            session.run(tensors).use { result ->
                val out = result.get(0) as OnnxTensor
                val buffer = out.floatBuffer
                val data = FloatArray(buffer.remaining()).also { buffer.get(it) }
                return Tensor.ofFloats(data, *out.info.shape)
            }
        } finally {
            tensors.values.forEach { it.close() }
        }
    }

    override fun close() = session.close()
}

actual fun openOnnxSession(path: String, threads: Int): OnnxSession {
    val env = OrtEnvironment.getEnvironment()
    val options = OrtSession.SessionOptions().apply {
        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        setIntraOpNumThreads(threads)
        setInterOpNumThreads(1)
    }
    return JvmOnnxSession(env, env.createSession(path, options))
}
