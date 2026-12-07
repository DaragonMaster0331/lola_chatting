import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
}

/*
 * ONNX Runtime native libraries, used directly (no onnxruntime-android.aar dependency).
 *
 * The official Android release is published on Maven Central only as an AAR, so this task
 * downloads that exact, checksum-pinned file once and keeps just the pieces the native engine
 * needs: `libonnxruntime.so` per ABI and the C API headers. The Java binding
 * (classes.jar + libonnxruntime4j_jni.so) is discarded.
 *
 * Output: third_party/onnxruntime/{include, lib/<abi>/libonnxruntime.so} (git-ignored).
 */
val onnxRuntimeVersion: String = libs.versions.onnxruntime.get()
val onnxRuntimeSha256 = mapOf("1.32.0" to "8e8dbb412ed4939675a157702f0c1e3621b436a645af7f7244536ac20bfad628")
val onnxRuntimeDir = rootProject.file("third_party/onnxruntime")
val onnxRuntimeAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64")

tasks.register("fetchOnnxRuntime") {
    group = "native"
    description = "Downloads ONNX Runtime $onnxRuntimeVersion and extracts libonnxruntime.so + C headers."
    val marker = File(onnxRuntimeDir, "VERSION")
    outputs.dir(onnxRuntimeDir)
    onlyIf { !marker.exists() || marker.readText().trim() != onnxRuntimeVersion }
    doLast {
        val expected = onnxRuntimeSha256[onnxRuntimeVersion] ?: error("Add the SHA-256 of onnxruntime-android-$onnxRuntimeVersion.aar")
        val url = "https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/" +
            "$onnxRuntimeVersion/onnxruntime-android-$onnxRuntimeVersion.aar"
        val archive = layout.buildDirectory.file("onnxruntime/onnxruntime-android-$onnxRuntimeVersion.aar").get().asFile
        archive.parentFile.mkdirs()
        if (!archive.exists()) {
            logger.lifecycle("Downloading $url")
            URI(url).toURL().openStream().use { input -> archive.outputStream().use { input.copyTo(it) } }
        }
        val actual = MessageDigest.getInstance("SHA-256").digest(archive.readBytes()).joinToString("") { "%02x".format(it) }
        if (actual != expected) {
            archive.delete()
            error("Checksum mismatch for ${archive.name}: $actual")
        }
        onnxRuntimeDir.deleteRecursively()
        copy {
            from(zipTree(archive)) { include("headers/*.h") }
            into(onnxRuntimeDir)
            eachFile { path = "include/$name" }
            includeEmptyDirs = false
        }
        copy {
            from(zipTree(archive)) { include(onnxRuntimeAbis.map { "jni/$it/libonnxruntime.so" }) }
            into(onnxRuntimeDir)
            eachFile { path = "lib/" + relativePath.segments[1] + "/" + name }
            includeEmptyDirs = false
        }
        marker.writeText(onnxRuntimeVersion)
    }
}
