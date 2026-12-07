package com.lolaspeak.engine.bridge

import com.lolaspeak.engine.dialogue.LearnerContext
import com.lolaspeak.engine.dialogue.SessionParams
import com.lolaspeak.engine.dialogue.SessionState
import com.lolaspeak.engine.dialogue.TurnResult
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * The wire format between the app (JVM) and the native engine library (libengine.so).
 *
 * Every call crosses JNI as one UTF-16 JSON string in and one out, so the native side
 * can be written in any language: both the Kotlin/Native and the C++ engine implement
 * exactly these messages.
 */

/** Where the engine finds its files. All paths are absolute paths on the device. */
@Serializable
data class EngineConfig(
    /** Folder holding manifest.json and the other content files. */
    val contentDir: String,
    /** Folder holding the ONNX models and their vocabularies. */
    val modelsDir: String,
    /** Writable folder for the sentence-vector cache. */
    val cacheDir: String,
    val threads: Int = 2,
    /** Load the MiniLM sentence encoder (falls back to the lexical encoder when false or failing). */
    val semanticModel: Boolean = true,
    /** Load the T5 grammar corrector (rules only when false or failing). */
    val grammarModel: Boolean = true,
)

/** Diagnostics about a loaded engine, shown in Settings. */
@Serializable
data class EngineInfo(
    /** "kotlin-native" or "c++". */
    val implementation: String,
    val semantic: Boolean,
    val loadMillis: Long,
    val precomputedVectors: Int,
    val computedVectors: Int,
    val grammarModel: String? = null,
    val contentProblems: List<String> = emptyList(),
    /** Why the semantic model could not load, if it failed. */
    val semanticError: String? = null,
    val grammarError: String? = null,
)

@Serializable
data class StartRequest(val params: SessionParams, val ctx: LearnerContext)

@Serializable
data class RespondRequest(val state: SessionState, val text: String, val ctx: LearnerContext)

/** Exactly one of [result] / [error] is set. */
@Serializable
data class EngineResponse(val result: TurnResult? = null, val error: String? = null)

object EngineProtocol {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
}
