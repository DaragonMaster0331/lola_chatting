package com.lolaspeak.engine.platform

/** The few platform services the engine needs (plain files and a clock). */
expect object Platform {
    /** Reads a UTF-8 text file; throws when it is missing. */
    fun readText(path: String): String
    /** Reads a file, or null when it is missing or unreadable. */
    fun readBytes(path: String): ByteArray?
    /** Writes a file atomically enough for a cache (temp file + rename). Returns false on failure. */
    fun writeBytes(path: String, bytes: ByteArray): Boolean
    fun exists(path: String): Boolean
    /** Monotonic milliseconds, for measuring durations. */
    fun millis(): Long
}

fun joinPath(dir: String, name: String): String = if (dir.endsWith("/")) dir + name else "$dir/$name"
