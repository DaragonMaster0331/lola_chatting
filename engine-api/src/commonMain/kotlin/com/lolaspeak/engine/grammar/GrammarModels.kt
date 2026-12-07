package com.lolaspeak.engine.grammar

import com.lolaspeak.engine.model.CefrLevel
import kotlinx.serialization.Serializable

/** One detected learner error. */
@Serializable
data class GrammarIssue(
    val ruleId: String,
    val ruleName: String,
    val errorType: String,
    val original: String,
    val replacement: String,
    val explanation: String,
    val confidence: Double,
    val minor: Boolean,
    val level: CefrLevel,
)

/**
 * A structured correction:
 * original -> corrected (minimal fix) -> natural (polished), plus the issues found.
 */
@Serializable
data class GrammarCorrection(
    val original: String,
    val corrected: String,
    val natural: String,
    val issues: List<GrammarIssue>,
) {
    /** The most important issue – drives the card title and the stored error type. */
    val primary: GrammarIssue
        get() = issues.filter { !it.minor }.maxByOrNull { it.confidence } ?: issues.maxBy { it.confidence }

    val errorType: String get() = primary.errorType
    val explanation: String get() = primary.explanation
    val grammarRule: String get() = primary.ruleName
    val level: CefrLevel get() = primary.level
    val confidence: Double get() = issues.minOf { it.confidence }
    val hasMajorIssues: Boolean get() = issues.any { !it.minor }
}

/** Which corrections to report. */
data class GrammarPolicy(
    val minConfidence: Double = 0.75,
    val includeMinor: Boolean = false,
)
