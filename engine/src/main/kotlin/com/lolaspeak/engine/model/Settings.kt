package com.lolaspeak.engine.model

import kotlinx.serialization.Serializable

@Serializable
enum class CorrectionFrequency(val minConfidence: Double, val minTurnGap: Int) {
    OFF(2.0, Int.MAX_VALUE),
    LOW(0.85, 3),
    MEDIUM(0.75, 1),
    ALWAYS(0.7, 0)
}

@Serializable
enum class ResponseComplexity { SIMPLE, BALANCED, RICH }

@Serializable
enum class ConversationDifficulty(val followUpDepth: Int, val levelStretch: Int) {
    EASY(2, 0),
    NORMAL(3, 0),
    CHALLENGING(4, 1)
}

/** Learner-controlled knobs that change how the engine behaves. */
@Serializable
data class EngineSettings(
    val level: CefrLevel = CefrLevel.A2,
    val correctionFrequency: CorrectionFrequency = CorrectionFrequency.MEDIUM,
    val complexity: ResponseComplexity = ResponseComplexity.BALANCED,
    val difficulty: ConversationDifficulty = ConversationDifficulty.NORMAL,
    /** Number of learner turns after which the tutor offers to wrap up. */
    val sessionLength: Int = 16,
    val showMinorCorrections: Boolean = false,
    /** Also correct learner messages with the on-device neural grammar model (when loaded). */
    val aiGrammar: Boolean = true,
)
