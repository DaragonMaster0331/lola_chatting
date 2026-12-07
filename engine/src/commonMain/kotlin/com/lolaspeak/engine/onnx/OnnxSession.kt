package com.lolaspeak.engine.onnx

/** A dense tensor: either int64 or float32 data in row-major order. */
class Tensor private constructor(val shape: LongArray, val longs: LongArray?, val floats: FloatArray?) {
    companion object {
        fun ofLongs(data: LongArray, vararg shape: Long) = Tensor(shape, data, null)
        fun ofFloats(data: FloatArray, vararg shape: Long) = Tensor(shape, null, data)
    }
}

/**
 * One loaded ONNX model. On Android (Kotlin/Native) this calls ONNX Runtime's C API in
 * libonnxruntime.so; on the JVM (tests) it uses the ONNX Runtime Java API.
 * Not thread-safe: callers serialize access.
 */
interface OnnxSession : AutoCloseable {
    val inputNames: Set<String>

    /** Runs the model and returns its first output, which must be float32. */
    fun run(inputs: Map<String, Tensor>): Tensor
}

/** Opens [path] with full graph optimization and [threads] intra-op threads. */
expect fun openOnnxSession(path: String, threads: Int): OnnxSession
