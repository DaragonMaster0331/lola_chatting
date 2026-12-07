import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

/*
 * The conversation engine as an Android NDK shared library (libengine.so), built with
 * Kotlin/Native from the same Kotlin sources the JVM tests run.
 *
 *  commonMain  - the whole engine (NLU, grammar, templates, memory, ONNX model logic)
 *  nativeMain  - ONNX Runtime C API (libonnxruntime.so), POSIX files, JNI entry points
 *  jvmMain     - ONNX Runtime Java API + java.io, only for tests/tools on the PC
 */
val onnxDir = rootProject.file("third_party/onnxruntime")
val abiOf = mapOf("androidNativeArm64" to "arm64-v8a", "androidNativeArm32" to "armeabi-v7a", "androidNativeX64" to "x86_64")

kotlin {
    jvm {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    }

    val nativeTargets = listOf(androidNativeArm64(), androidNativeArm32(), androidNativeX64())
    nativeTargets.forEach { target: KotlinNativeTarget ->
        val abi = abiOf.getValue(target.name)
        target.compilations.getByName("main").cinterops.create("onnxruntime") {
            definitionFile.set(project.file("src/nativeInterop/cinterop/onnxruntime.def"))
            includeDirs(onnxDir.resolve("include"))
        }
        target.binaries.sharedLib(listOf(NativeBuildType.RELEASE)) {
            baseName = "engine"
            linkerOpts("-L${onnxDir.resolve("lib/$abi").absolutePath}", "-lonnxruntime")
            // 16 KB page alignment, required on new Android devices.
            linkerOpts("-Wl,-z,max-page-size=16384")
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":engine-api"))
            implementation(libs.kotlinx.serialization.json)
        }
        jvmMain.dependencies {
            implementation(libs.onnxruntime.jvm)
        }
        jvmTest.dependencies {
            implementation(libs.junit)
        }
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

// The C headers and libonnxruntime.so must be present before cinterop/linking.
tasks.matching { it.name.startsWith("cinteropOnnxruntime") }.configureEach { dependsOn(":fetchOnnxRuntime") }

/** Copies libengine.so (+ libonnxruntime.so) per ABI into a jniLibs-style folder for the app. */
val nativeLibsDir = layout.buildDirectory.dir("jniLibs")
val assembleNativeLibs = tasks.register<Sync>("assembleNativeLibs") {
    group = "native"
    description = "Builds libengine.so for every ABI and collects it with libonnxruntime.so."
    into(nativeLibsDir)
    abiOf.forEach { (target, abi) ->
        val link = "linkReleaseShared" + target.replaceFirstChar { it.uppercase() }
        dependsOn(link)
        from(layout.buildDirectory.dir("bin/$target/releaseShared")) {
            include("libengine.so")
            into(abi)
        }
        from(onnxDir.resolve("lib/$abi")) {
            include("libonnxruntime.so")
            into(abi)
        }
    }
}

tasks.withType<Test>().configureEach {
    // Tests read the very same educational content + model that ships in the APK.
    systemProperty("tutor.assets", rootProject.file("app/src/main/assets").absolutePath)
    // Re-run the tests when the content changes (it is read by path, so Gradle can't see it otherwise).
    inputs.dir(rootProject.file("app/src/main/assets/content")).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("tutor.reports", layout.buildDirectory.dir("reports/conversation").get().asFile.absolutePath)
    maxHeapSize = "2g"
    // ONNX Runtime's Windows DLL needs the MSVC runtime. Machines without the VC++ redistributable
    // can use the copies every JDK ships in its bin folder.
    if (System.getProperty("os.name").startsWith("Windows")) {
        val jdkBin = File(System.getProperty("java.home"), "bin").absolutePath
        environment("PATH", jdkBin + File.pathSeparator + (System.getenv("PATH") ?: ""))
    }
    testLogging {
        events("failed")
        showStandardStreams = true
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// Writes app/src/main/assets/models/static_embeddings.lse (vectors for all static intent/topic texts).
tasks.register<JavaExec>("precomputeEmbeddings") {
    group = "content"
    description = "Precomputes sentence embeddings for all static content texts."
    val jvmTest = kotlin.jvm().compilations.getByName("test")
    dependsOn("jvmTestClasses")
    classpath = files(jvmTest.output.allOutputs, jvmTest.runtimeDependencyFiles)
    mainClass.set("com.lolaspeak.engine.tools.PrecomputeEmbeddingsKt")
    args(rootProject.file("app/src/main/assets").absolutePath)
    maxHeapSize = "2g"
    if (System.getProperty("os.name").startsWith("Windows")) {
        environment("PATH", File(System.getProperty("java.home"), "bin").absolutePath + File.pathSeparator + (System.getenv("PATH") ?: ""))
    }
}
