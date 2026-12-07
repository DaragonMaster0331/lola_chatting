package com.lolaspeak.tutor.data.engine

import com.lolaspeak.engine.bridge.EngineConfig
import com.lolaspeak.engine.bridge.EngineInfo
import com.lolaspeak.engine.bridge.EngineProtocol
import com.lolaspeak.engine.bridge.EngineResponse
import com.lolaspeak.engine.bridge.RespondRequest
import com.lolaspeak.engine.bridge.StartRequest
import com.lolaspeak.engine.dialogue.LearnerContext
import com.lolaspeak.engine.dialogue.SessionParams
import com.lolaspeak.engine.dialogue.SessionState
import com.lolaspeak.engine.dialogue.TurnResult

/** What the app needs from an engine implementation. */
interface EngineBackend : AutoCloseable {
    val info: EngineInfo
    fun startSession(params: SessionParams, ctx: LearnerContext): TurnResult
    fun respond(state: SessionState, text: String, ctx: LearnerContext): TurnResult
}

/**
 * The conversation engine, running in the native library `libengine.so` (Android NDK).
 *
 * The library links against `libonnxruntime.so` directly (ONNX Runtime's C API). Calls cross
 * JNI as JSON strings in the format of [EngineProtocol]. One instance is not thread-safe;
 * [EngineProvider] serializes access.
 */
class NativeEngine private constructor(private var handle: Long) : EngineBackend {

    override val info: EngineInfo = EngineProtocol.json.decodeFromString(EngineInfo.serializer(), nativeInfo(handle))

    override fun startSession(params: SessionParams, ctx: LearnerContext): TurnResult =
        call(nativeStart(live(), EngineProtocol.json.encodeToString(StartRequest.serializer(), StartRequest(params, ctx))))

    override fun respond(state: SessionState, text: String, ctx: LearnerContext): TurnResult =
        call(nativeRespond(live(), EngineProtocol.json.encodeToString(RespondRequest.serializer(), RespondRequest(state, text, ctx))))

    private fun call(response: String): TurnResult {
        val r = EngineProtocol.json.decodeFromString(EngineResponse.serializer(), response)
        return r.result ?: throw IllegalStateException("Native engine error: ${r.error}")
    }

    private fun live(): Long = handle.also { check(it != 0L) { "Engine closed" } }

    override fun close() {
        if (handle != 0L) nativeDestroy(handle)
        handle = 0L
    }

    companion object {
        @Volatile private var loaded = false

        private fun loadLibraries() {
            if (loaded) return
            // libengine.so depends on libonnxruntime.so; load it first so the dependency resolves on every API level.
            System.loadLibrary("onnxruntime")
            System.loadLibrary("engine")
            loaded = true
        }

        /** Loads content and models. Throws if the content cannot be read (models are optional). */
        fun create(config: EngineConfig): NativeEngine {
            loadLibraries()
            val handle = nativeCreate(EngineProtocol.json.encodeToString(EngineConfig.serializer(), config))
            if (handle == 0L) throw IllegalStateException("Native engine failed to load: ${nativeLastError()}")
            return NativeEngine(handle)
        }

        @JvmStatic private external fun nativeCreate(configJson: String): Long
        @JvmStatic private external fun nativeLastError(): String?
        @JvmStatic private external fun nativeInfo(handle: Long): String
        @JvmStatic private external fun nativeStart(handle: Long, requestJson: String): String
        @JvmStatic private external fun nativeRespond(handle: Long, requestJson: String): String
        @JvmStatic private external fun nativeDestroy(handle: Long)
    }
}
