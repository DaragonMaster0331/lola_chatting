@file:OptIn(ExperimentalForeignApi::class)

package com.lolaspeak.engine.onnx

import cnames.structs.OrtEnv
import cnames.structs.OrtMemoryInfo
import cnames.structs.OrtSession
import cnames.structs.OrtSessionOptions
import cnames.structs.OrtStatus
import cnames.structs.OrtTensorTypeAndShapeInfo
import cnames.structs.OrtValue
import kotlinx.cinterop.*
import onnxruntime.*
import platform.posix.size_t
import platform.posix.size_tVar

/**
 * ONNX Runtime through its C API (libonnxruntime.so). The OrtApi function table is fetched once;
 * every call that returns an OrtStatus is checked and turned into an exception.
 */
private object Ort {
    val api: OrtApi = OrtGetApiBase()!!.pointed.GetApi!!(ORT_API_VERSION.toUInt())?.pointed
        ?: error("libonnxruntime.so does not support ORT API version $ORT_API_VERSION")

    val env: CPointer<OrtEnv> = memScoped {
        val out = alloc<CPointerVar<OrtEnv>>()
        check(api.CreateEnv!!(OrtLoggingLevel.ORT_LOGGING_LEVEL_WARNING, "lolaspeak".cstr.ptr, out.ptr))
        out.value!!
    }

    val cpu: CPointer<OrtMemoryInfo> = memScoped {
        val out = alloc<CPointerVar<OrtMemoryInfo>>()
        check(api.CreateCpuMemoryInfo!!(OrtArenaAllocator, OrtMemTypeDefault, out.ptr))
        out.value!!
    }

    val allocator: CPointer<OrtAllocator> = memScoped {
        val out = alloc<CPointerVar<OrtAllocator>>()
        check(api.GetAllocatorWithDefaultOptions!!(out.ptr))
        out.value!!
    }

    fun check(status: CPointer<OrtStatus>?) {
        if (status == null) return
        val message = api.GetErrorMessage!!(status)?.toKString() ?: "unknown error"
        api.ReleaseStatus!!(status)
        throw IllegalStateException("ONNX Runtime: $message")
    }
}

private class NativeOnnxSession(private var session: CPointer<OrtSession>?) : OnnxSession {
    private val api get() = Ort.api

    private fun names(input: Boolean): List<String> = memScoped {
        val count = alloc<size_tVar>()
        val s = session!!
        Ort.check(if (input) api.SessionGetInputCount!!(s, count.ptr) else api.SessionGetOutputCount!!(s, count.ptr))
        (0 until count.value.toInt()).map { index ->
            val i: size_t = index.convert()
            val name = alloc<CPointerVar<ByteVar>>()
            Ort.check(if (input) api.SessionGetInputName!!(s, i, Ort.allocator, name.ptr) else api.SessionGetOutputName!!(s, i, Ort.allocator, name.ptr))
            name.value!!.toKString().also { Ort.check(api.AllocatorFree!!(Ort.allocator, name.value)) }
        }
    }

    override val inputNames: Set<String> = names(input = true).toSet()
    private val firstOutput: String = names(input = false).first()

    override fun run(inputs: Map<String, Tensor>): Tensor = memScoped {
        val n = inputs.size
        val inputNamesC = allocArray<CPointerVar<ByteVar>>(n)
        val values = allocArray<CPointerVar<OrtValue>>(n)
        val pinned = ArrayList<Pinned<*>>()
        var output: CPointer<OrtValue>? = null
        try {
            var i = 0
            for ((name, t) in inputs) {
                inputNamesC[i] = name.cstr.ptr
                val shape = allocArray<LongVar>(t.shape.size).also { a -> t.shape.forEachIndexed { k, d -> a[k] = d } }
                val out = alloc<CPointerVar<OrtValue>>()
                if (t.longs != null) {
                    val p = t.longs.pin().also { pinned += it }
                    Ort.check(api.CreateTensorWithDataAsOrtValue!!(Ort.cpu, p.addressOf(0), (t.longs.size * 8).convert(), shape, t.shape.size.convert(),
                        ONNXTensorElementDataType.ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64, out.ptr))
                } else {
                    val f = t.floats!!
                    val p = f.pin().also { pinned += it }
                    Ort.check(api.CreateTensorWithDataAsOrtValue!!(Ort.cpu, p.addressOf(0), (f.size * 4).convert(), shape, t.shape.size.convert(),
                        ONNXTensorElementDataType.ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT, out.ptr))
                }
                values[i] = out.value
                i++
            }
            val outputNames = allocArray<CPointerVar<ByteVar>>(1).also { it[0] = firstOutput.cstr.ptr }
            val outputs = allocArray<CPointerVar<OrtValue>>(1)
            Ort.check(api.Run!!(session, null, inputNamesC, values, n.convert(), outputNames, 1.convert(), outputs))
            output = outputs[0]
            readFloats(output!!)
        } finally {
            output?.let { api.ReleaseValue!!(it) }
            for (k in 0 until n) values[k]?.let { api.ReleaseValue!!(it) }
            pinned.forEach { it.unpin() }
        }
    }

    private fun readFloats(value: CPointer<OrtValue>): Tensor = memScoped {
        val info = alloc<CPointerVar<OrtTensorTypeAndShapeInfo>>()
        Ort.check(api.GetTensorTypeAndShape!!(value, info.ptr))
        try {
            val rank = alloc<size_tVar>()
            Ort.check(api.GetDimensionsCount!!(info.value, rank.ptr))
            val dims = allocArray<LongVar>(rank.value.toInt())
            Ort.check(api.GetDimensions!!(info.value, dims, rank.value))
            val shape = LongArray(rank.value.toInt()) { dims[it] }
            val count = shape.fold(1L) { a, b -> a * b }.toInt()
            val data = alloc<COpaquePointerVar>()
            Ort.check(api.GetTensorMutableData!!(value, data.ptr))
            val floats = data.value!!.reinterpret<FloatVar>()
            Tensor.ofFloats(FloatArray(count) { floats[it] }, *shape)
        } finally {
            api.ReleaseTensorTypeAndShapeInfo!!(info.value)
        }
    }

    override fun close() {
        session?.let { api.ReleaseSession!!(it) }
        session = null
    }
}

actual fun openOnnxSession(path: String, threads: Int): OnnxSession = memScoped {
    val api = Ort.api
    val options = alloc<CPointerVar<OrtSessionOptions>>()
    Ort.check(api.CreateSessionOptions!!(options.ptr))
    try {
        Ort.check(api.SetSessionGraphOptimizationLevel!!(options.value, ORT_ENABLE_ALL))
        Ort.check(api.SetIntraOpNumThreads!!(options.value, threads))
        Ort.check(api.SetInterOpNumThreads!!(options.value, 1))
        val session = alloc<CPointerVar<OrtSession>>()
        Ort.check(api.CreateSession!!(Ort.env, path.cstr.ptr, options.value, session.ptr))
        NativeOnnxSession(session.value)
    } finally {
        api.ReleaseSessionOptions!!(options.value)
    }
}
