package com.lolaspeak.engine.util

import kotlin.random.Random

/** Weighted random selection with deterministic random sources. */
object WeightedPicker {
    fun <T> pick(items: List<T>, random: Random, weight: (T) -> Double): T? {
        if (items.isEmpty()) return null
        val weights = DoubleArray(items.size) { i -> weight(items[i]).coerceAtLeast(0.0) }
        val total = weights.sum()
        if (total <= 0.0) return null
        var r = random.nextDouble() * total
        for (i in items.indices) {
            r -= weights[i]
            if (r <= 0.0 && weights[i] > 0.0) return items[i]
        }
        return items.indices.lastOrNull { weights[it] > 0.0 }?.let { items[it] }
    }
}
