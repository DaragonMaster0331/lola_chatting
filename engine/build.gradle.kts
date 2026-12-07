plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    api(project(":engine-api"))
    implementation(libs.kotlinx.serialization.json)
    // The engine only codes against the ONNX Runtime Java API. On Android the
    // app module supplies `onnxruntime-android`; on the JVM (tests) the desktop
    // artifact supplies the same `ai.onnxruntime` classes.
    compileOnly(libs.onnxruntime.jvm)

    testImplementation(libs.junit)
    testImplementation(libs.onnxruntime.jvm)
}

// Writes app/src/main/assets/models/static_embeddings.lse (vectors for all static intent/topic texts).
tasks.register<JavaExec>("precomputeEmbeddings") {
    group = "content"
    description = "Precomputes sentence embeddings for all static content texts."
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.lolaspeak.engine.tools.PrecomputeEmbeddingsKt")
    args(rootProject.file("app/src/main/assets").absolutePath)
    maxHeapSize = "2g"
    if (System.getProperty("os.name").startsWith("Windows")) {
        environment("PATH", File(System.getProperty("java.home"), "bin").absolutePath + File.pathSeparator + (System.getenv("PATH") ?: ""))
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
