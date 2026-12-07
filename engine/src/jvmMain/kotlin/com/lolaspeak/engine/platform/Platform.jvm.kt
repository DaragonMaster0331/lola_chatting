package com.lolaspeak.engine.platform

import java.io.File

actual object Platform {
    actual fun readText(path: String): String = File(path).readText(Charsets.UTF_8)
    actual fun readBytes(path: String): ByteArray? = File(path).takeIf { it.isFile }?.let { runCatching { it.readBytes() }.getOrNull() }
    actual fun writeBytes(path: String, bytes: ByteArray): Boolean = runCatching {
        val target = File(path)
        target.parentFile?.mkdirs()
        val tmp = File("$path.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) { target.delete(); check(tmp.renameTo(target)) }
    }.isSuccess
    actual fun exists(path: String): Boolean = File(path).exists()
    actual fun millis(): Long = System.nanoTime() / 1_000_000
}
