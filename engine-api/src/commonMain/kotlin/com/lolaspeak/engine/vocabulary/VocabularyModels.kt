package com.lolaspeak.engine.vocabulary

import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.roundToInt

@Serializable
enum class VocabStatus { NEW, LEARNING, FAMILIAR, MASTERED }

/** Spaced repetition state of one word (SM-2 inspired). */
@Serializable
data class ReviewCard(
    val word: String,
    val status: VocabStatus = VocabStatus.NEW,
    val ease: Double = 2.5,
    val intervalDays: Int = 0,
    val repetitions: Int = 0,
    val lapses: Int = 0,
    val dueDay: Long = 0,
)

/** Answer quality for a review: how well the learner remembered the word. */
enum class ReviewGrade(val quality: Int) { AGAIN(1), HARD(3), GOOD(4), EASY(5) }

object SpacedRepetition {
    fun review(card: ReviewCard, grade: ReviewGrade, today: Long): ReviewCard {
        val q = grade.quality
        val ease = max(1.3, card.ease + (0.1 - (5 - q) * (0.08 + (5 - q) * 0.02)))
        if (q < 3) {
            return card.copy(
                status = if (card.status == VocabStatus.NEW) VocabStatus.NEW else VocabStatus.LEARNING,
                ease = ease, intervalDays = 0, repetitions = 0, lapses = card.lapses + 1, dueDay = today,
            ).let { if (it.status == VocabStatus.NEW) it.copy(status = VocabStatus.LEARNING) else it }
        }
        val reps = card.repetitions + 1
        val interval = when (reps) {
            1 -> if (grade == ReviewGrade.EASY) 3 else 1
            2 -> if (grade == ReviewGrade.HARD) 3 else 6
            else -> (card.intervalDays * ease * if (grade == ReviewGrade.HARD) 0.8 else 1.0).roundToInt().coerceAtLeast(card.intervalDays + 1)
        }
        return card.copy(
            status = statusFor(reps, interval), ease = ease, intervalDays = interval,
            repetitions = reps, dueDay = today + interval,
        )
    }

    /** Using a word correctly in conversation counts as a light successful review. */
    fun usedInConversation(card: ReviewCard, today: Long): ReviewCard =
        if (card.dueDay <= today) review(card, ReviewGrade.GOOD, today) else card

    fun statusFor(repetitions: Int, interval: Int): VocabStatus = when {
        repetitions >= 5 && interval >= 21 -> VocabStatus.MASTERED
        repetitions >= 3 && interval >= 7 -> VocabStatus.FAMILIAR
        repetitions >= 1 -> VocabStatus.LEARNING
        else -> VocabStatus.NEW
    }
}
