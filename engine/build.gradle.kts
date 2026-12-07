plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

/*
 * The Kotlin reference implementation of the conversation engine, run on the JVM only.
 *
 * The app ships the C++ rewrite (engine-native/, libengine.so). This module is kept for the
 * conversation tests, the content tools (precomputeEmbeddings) and the parity tests that
 * check the C++ engine answers exactly like this one.
 *
 *  commonMain  - the whole engine (NLU, grammar, templates, memory, ONNX model logic)
 *  jvmMain     - ONNX Runtime Java API + java.io
 */

kotlin {
    jvm {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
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

tasks.withType<Test>().configureEach {
    // Tests read the very same educational content + model that ships in the APK.
    systemProperty("tutor.assets", rootProject.file("app/src/main/assets").absolutePath)
    // Re-run the tests when the content changes (it is read by path, so Gradle can't see it otherwise).
    inputs.dir(rootProject.file("app/src/main/assets/content")).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("tutor.reports", layout.buildDirectory.dir("reports/conversation").get().asFile.absolutePath)
    // The C++ engine's host test binary for NativeParityTest (skipped when it isn't built).
    val cli = (findProperty("lola.engineCli") as String?)
        ?: listOf("engine_cli.exe", "engine_cli").map { rootProject.file("engine-native/build-host/$it") }.firstOrNull { it.exists() }?.absolutePath
    if (cli != null) systemProperty("lola.engineCli", cli)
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
