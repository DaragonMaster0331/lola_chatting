package com.lolaspeak.engine.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** Common European Framework of Reference levels. */
@Serializable
enum class CefrLevel(val title: String, val description: String) {
    A1("Beginner", "Simple everyday phrases and very basic questions."),
    A2("Elementary", "Routine topics, past events and simple descriptions."),
    B1("Intermediate", "Experiences, plans, opinions with simple reasons."),
    B2("Upper Intermediate", "Detailed discussion, hypotheticals and arguments."),
    C1("Advanced", "Nuanced opinions, abstract topics and idiomatic language."),
    C2("Proficient", "Subtle, precise and fully natural expression.");

    val rank: Int get() = ordinal

    fun shift(delta: Int): CefrLevel = entries[(ordinal + delta).coerceIn(0, entries.size - 1)]

    companion object {
        fun parse(value: String): CefrLevel =
            entries.firstOrNull { it.name.equals(value.trim(), ignoreCase = true) }
                ?: throw IllegalArgumentException("Unknown CEFR level '$value'")
    }
}

/**
 * An inclusive range of CEFR levels, written in content files as "A1-B2", "B1" or "*".
 */
@Serializable(with = LevelRangeSerializer::class)
data class LevelRange(val min: CefrLevel, val max: CefrLevel) {
    init {
        require(min <= max) { "Invalid level range $min-$max" }
    }

    operator fun contains(level: CefrLevel): Boolean = level in min..max

    /** 0 when inside, otherwise the number of levels between [level] and the range. */
    fun distance(level: CefrLevel): Int = when {
        level < min -> min.rank - level.rank
        level > max -> level.rank - max.rank
        else -> 0
    }

    override fun toString(): String = if (min == max) min.name else "${min.name}-${max.name}"

    companion object {
        val ALL = LevelRange(CefrLevel.A1, CefrLevel.C2)

        fun parse(text: String): LevelRange {
            val t = text.trim()
            if (t.isEmpty() || t == "*") return ALL
            val parts = t.split("-")
            return when (parts.size) {
                1 -> CefrLevel.parse(parts[0]).let { LevelRange(it, it) }
                2 -> LevelRange(CefrLevel.parse(parts[0]), CefrLevel.parse(parts[1]))
                else -> throw IllegalArgumentException("Bad level range '$text'")
            }
        }
    }
}

object LevelRangeSerializer : KSerializer<LevelRange> {
    override val descriptor = PrimitiveSerialDescriptor("LevelRange", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LevelRange) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LevelRange = LevelRange.parse(decoder.decodeString())
}
