import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Release signing: put storeFile/storePassword/keyAlias/keyPassword in keystore.properties at the
// project root (git-ignored). Without it, release builds fall back to the debug key.
val keystoreFile = rootProject.file("keystore.properties")
val keystore = Properties().apply { if (keystoreFile.exists()) keystoreFile.inputStream().use { load(it) } }

android {
    namespace = "com.lolaspeak.tutor"
    compileSdk = 37
    ndkVersion = "30.0.16248370"

    defaultConfig {
        applicationId = "com.lolaspeak.tutor"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            // libengine.so + libonnxruntime.so are built for phones + emulator ABIs only.
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static")
                cppFlags += listOf("-O2")
            }
        }
    }

    signingConfigs {
        if (keystoreFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystore.getProperty("storeFile"))
                storePassword = keystore.getProperty("storePassword")
                keyAlias = keystore.getProperty("keyAlias")
                keyPassword = keystore.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // ONNX Runtime's native libraries are ~25-43 MB per ABI; per-ABI APKs keep downloads small.
    // A universal APK is still produced (and the Play Store would use an App Bundle instead).
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    // libengine.so: the conversation engine in C++ (engine-native/), built with the NDK.
    externalNativeBuild {
        cmake {
            path = rootProject.file("engine-native/CMakeLists.txt")
            version = "4.1.2"
        }
    }
    // libonnxruntime.so per ABI, fetched by :fetchOnnxRuntime (used through its C API, no AAR).
    sourceSets.getByName("main").jniLibs.directories.add(rootProject.file("third_party/onnxruntime/lib").path)

    androidResources {
        // Memory-map friendly: keep the model uncompressed inside the APK.
        noCompress += listOf("onnx")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // Robolectric tests read the real assets (content + model) and resources.
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("tutor.root", rootProject.projectDir.absolutePath)
        }
    }
}

ksp {
    arg("room.generateKotlin", "true")
}

dependencies {
    // Data models + JSON protocol only; the engine itself is the native library libengine.so.
    implementation(project(":engine-api"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(project(":engine"))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.hilt.android.testing)
    kspTest(libs.hilt.compiler)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

// ONNX Runtime's headers and libraries must be present before CMake runs and before packaging.
tasks.matching {
    (it.name.startsWith("merge") && it.name.endsWith("JniLibFolders")) || it.name.startsWith("configureCMake") || it.name.startsWith("buildCMake")
}.configureEach {
    dependsOn(":fetchOnnxRuntime")
}
