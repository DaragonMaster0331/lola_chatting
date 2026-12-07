package com.lolaspeak.engine.memory

import kotlinx.serialization.Serializable

@Serializable
enum class MemoryType { NAME, INTEREST, DISLIKE, FACT, EXPERIENCE, PLAN }

@Serializable
data class MemoryItem(
    val key: String,
    val type: MemoryType,
    val value: String,
    val entityId: String? = null,
    val category: String? = null,
    val topic: String? = null,
    val sessionId: String = "",
    val createdDay: Long = 0,
    val lastUsedDay: Long = -1,
    val mentions: Int = 1,
    val confidence: Double = 0.7,
)
