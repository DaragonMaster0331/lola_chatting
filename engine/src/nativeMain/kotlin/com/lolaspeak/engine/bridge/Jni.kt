@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package com.lolaspeak.engine.bridge

import kotlinx.cinterop.*
import platform.android.*
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.CName

/*
 * JNI entry points of libengine.so for com.lolaspeak.tutor.data.engine.NativeEngine.
 * Strings cross as UTF-16 (GetStringChars / NewString), so any text survives unchanged.
 * No Kotlin exception may escape into the JVM: every entry point catches everything.
 */

private val hosts = HashMap<Long, EngineHost>()
private var nextHandle = 1L
private var lastError: String? = null

private fun CPointer<JNIEnvVar>.fns(): JNINativeInterface = pointed.pointed!!

private fun CPointer<JNIEnvVar>.read(s: jstring?): String {
    if (s == null) return ""
    val f = fns()
    val len = f.GetStringLength!!(this, s)
    val chars = f.GetStringChars!!(this, s, null) ?: return ""
    try {
        return CharArray(len) { chars[it].toInt().toChar() }.concatToString()
    } finally {
        f.ReleaseStringChars!!(this, s, chars)
    }
}

private fun CPointer<JNIEnvVar>.make(s: String): jstring? = memScoped {
    val buf = allocArray<jcharVar>(s.length.coerceAtLeast(1))
    for (i in s.indices) buf[i] = s[i].code.toUShort()
    fns().NewString!!(this@make, buf, s.length)
}

@CName("Java_com_lolaspeak_tutor_data_engine_NativeEngine_nativeCreate")
fun nativeCreate(env: CPointer<JNIEnvVar>, clazz: jclass, config: jstring?): jlong = try {
    EngineHost.implementation = "kotlin-native"
    val host = EngineHost.create(env.read(config))
    val handle = nextHandle++
    hosts[handle] = host
    lastError = null
    handle
} catch (t: Throwable) {
    lastError = t.toString()
    0L
}

@CName("Java_com_lolaspeak_tutor_data_engine_NativeEngine_nativeLastError")
fun nativeLastError(env: CPointer<JNIEnvVar>, clazz: jclass): jstring? = lastError?.let { env.make(it) }

@CName("Java_com_lolaspeak_tutor_data_engine_NativeEngine_nativeInfo")
fun nativeInfo(env: CPointer<JNIEnvVar>, clazz: jclass, handle: jlong): jstring? =
    env.make(hosts[handle]?.infoJson() ?: "{}")

@CName("Java_com_lolaspeak_tutor_data_engine_NativeEngine_nativeStart")
fun nativeStart(env: CPointer<JNIEnvVar>, clazz: jclass, handle: jlong, request: jstring?): jstring? =
    env.make(call(handle) { it.start(env.read(request)) })

@CName("Java_com_lolaspeak_tutor_data_engine_NativeEngine_nativeRespond")
fun nativeRespond(env: CPointer<JNIEnvVar>, clazz: jclass, handle: jlong, request: jstring?): jstring? =
    env.make(call(handle) { it.respond(env.read(request)) })

@CName("Java_com_lolaspeak_tutor_data_engine_NativeEngine_nativeDestroy")
fun nativeDestroy(env: CPointer<JNIEnvVar>, clazz: jclass, handle: jlong) {
    try { hosts.remove(handle)?.close() } catch (_: Throwable) {}
}

private inline fun call(handle: Long, block: (EngineHost) -> String): String = try {
    val host = hosts[handle] ?: error("Unknown engine handle $handle")
    block(host)
} catch (t: Throwable) {
    EngineProtocol.json.encodeToString(EngineResponse.serializer(), EngineResponse(error = t.toString()))
}
