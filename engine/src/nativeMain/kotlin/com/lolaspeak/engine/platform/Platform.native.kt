@file:OptIn(ExperimentalForeignApi::class)

package com.lolaspeak.engine.platform

import kotlinx.cinterop.*
import platform.posix.*

actual object Platform {
    actual fun readText(path: String): String =
        readBytes(path)?.decodeToString() ?: throw IllegalStateException("Cannot read $path")

    actual fun readBytes(path: String): ByteArray? {
        val f = fopen(path, "rb") ?: return null
        try {
            if (fseek(f, 0, SEEK_END) != 0) return null
            val size = ftell(f)
            if (size < 0) return null
            rewind(f)
            val bytes = ByteArray(size.toInt())
            if (bytes.isEmpty()) return bytes
            val read = bytes.usePinned { fread(it.addressOf(0), 1u, bytes.size.toULong().convert(), f) }
            return if (read.toLong() == bytes.size.toLong()) bytes else null
        } finally {
            fclose(f)
        }
    }

    actual fun writeBytes(path: String, bytes: ByteArray): Boolean {
        val tmp = "$path.tmp"
        val f = fopen(tmp, "wb") ?: return false
        val written = if (bytes.isEmpty()) 0uL else bytes.usePinned { fwrite(it.addressOf(0), 1u, bytes.size.toULong().convert(), f).toULong() }
        val closed = fclose(f) == 0
        if (written != bytes.size.toULong() || !closed) { remove(tmp); return false }
        return rename(tmp, path) == 0
    }

    actual fun exists(path: String): Boolean = access(path, F_OK) == 0

    actual fun millis(): Long = memScoped {
        val ts = alloc<timespec>()
        clock_gettime(CLOCK_MONOTONIC, ts.ptr)
        ts.tv_sec * 1000L + ts.tv_nsec / 1_000_000L
    }
}
