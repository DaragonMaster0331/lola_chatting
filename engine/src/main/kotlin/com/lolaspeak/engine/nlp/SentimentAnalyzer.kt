package com.lolaspeak.engine.nlp

import com.lolaspeak.engine.content.Mood

data class Sentiment(val score: Double, val mood: Mood, val intensity: Double)

/** Lexicon based sentiment with negation and intensifier handling. */
class SentimentAnalyzer(private val lexicon: Lexicon, private val morph: Morphology) {
    private val negators = setOf("not", "never", "no", "nothing", "hardly", "cannot")
    private val intensifiers = setOf("very", "really", "so", "super", "extremely", "totally", "absolutely", "incredibly", "quite")

    fun analyze(normalizedWords: List<String>): Sentiment {
        var score = 0.0
        var hits = 0
        for ((i, w) in normalizedWords.withIndex()) {
            val lemma = morph.lemma(w)
            val base = when {
                w in lexicon.positive || lemma in lexicon.positive -> 1.0
                w in lexicon.negative || lemma in lexicon.negative -> -1.0
                else -> continue
            }
            var value = base
            val window = normalizedWords.subList((i - 3).coerceAtLeast(0), i)
            if (window.any { it in negators }) value = -value * 0.7
            if (window.lastOrNull() in intensifiers) value *= 1.5
            score += value
            hits++
        }
        val mood = when {
            score >= 0.5 -> Mood.POSITIVE
            score <= -0.5 -> Mood.NEGATIVE
            else -> Mood.NEUTRAL
        }
        return Sentiment(score, mood, if (hits == 0) 0.0 else kotlin.math.abs(score) / hits)
    }
}
