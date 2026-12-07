package com.lolaspeak.engine.util

/** Stable (platform independent) hashing helpers used for seeds and cache keys. */
object Hashing {
    private const val FNV_OFFSET = -0x340d631b7bdddcdbL
    private const val FNV_PRIME = 0x100000001b3L

    fun fnv64(text: String): Long {
        var h = FNV_OFFSET
        for (ch in text) {
            h = h xor ch.code.toLong()
            h *= FNV_PRIME
        }
        return h
    }

    /** SplitMix64 finalizer — turns correlated inputs into well distributed seeds. */
    fun mix(value: Long): Long {
        var z = value + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    fun combine(vararg parts: Long): Long = parts.fold(0x5DEECE66DL) { acc, p -> mix(acc xor p) }

    /** Deterministic value in [0, 1) for the given key. */
    fun unit(vararg parts: Long): Double = (combine(*parts) ushr 11).toDouble() / (1L shl 53).toDouble()
}
