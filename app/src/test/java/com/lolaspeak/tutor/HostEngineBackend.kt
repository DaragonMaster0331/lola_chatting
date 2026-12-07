package com.lolaspeak.tutor

import com.lolaspeak.engine.bridge.EngineConfig
import com.lolaspeak.engine.bridge.EngineHost
import com.lolaspeak.engine.bridge.EngineInfo
import com.lolaspeak.engine.bridge.EngineProtocol
import com.lolaspeak.engine.bridge.EngineResponse
import com.lolaspeak.engine.bridge.RespondRequest
import com.lolaspeak.engine.bridge.StartRequest
import com.lolaspeak.engine.dialogue.LearnerContext
import com.lolaspeak.engine.dialogue.SessionParams
import com.lolaspeak.engine.dialogue.SessionState
import com.lolaspeak.engine.dialogue.TurnResult
import com.lolaspeak.tutor.data.engine.EngineBackend

/**
 * Robolectric cannot load the Android libengine.so, so app tests run the engine on the JVM.
 * Every call still goes through the same JSON strings the JNI bridge carries.
 */
class HostEngineBackend(config: EngineConfig) : EngineBackend {
    private val json = EngineProtocol.json
    private val host = EngineHost.create(json.encodeToString(EngineConfig.serializer(), config))

    override val info: EngineInfo = json.decodeFromString(EngineInfo.serializer(), host.infoJson())

    override fun startSession(params: SessionParams, ctx: LearnerContext): TurnResult =
        decode(host.start(json.encodeToString(StartRequest.serializer(), StartRequest(params, ctx))))

    override fun respond(state: SessionState, text: String, ctx: LearnerContext): TurnResult =
        decode(host.respond(json.encodeToString(RespondRequest.serializer(), RespondRequest(state, text, ctx))))

    private fun decode(s: String): TurnResult =
        json.decodeFromString(EngineResponse.serializer(), s).let { it.result ?: error(it.error ?: "no result") }

    override fun close() = host.close()
}
