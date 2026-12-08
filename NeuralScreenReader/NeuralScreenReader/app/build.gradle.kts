plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

android {
    namespace = "com.abrothers.neuralreader"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.abrothers.neuralreader"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    signingConfigs {
        create("abrothers") {
            storeFile = rootProject.file("signing/cashreader.jks")
            storePassword = "cashreader123"
            keyAlias = "cashreader"
            keyPassword = "cashreader123"
        }
    }
    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("abrothers") }
        getByName("release") {
            // Minify is OFF on purpose: sherpa-onnx talks to native code by name (JNI).
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("abrothers")
        }
    }
    packaging {
        jniLibs { useLegacyPackaging = true }
        resources { excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/*.version", "DebugProbesKt.bin", "kotlin-tooling-metadata.json", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*") }
    }
    dependenciesInfo { includeInApk = false; includeInBundle = false }
    lint { checkReleaseBuilds = false; abortOnError = false }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    // .tar.bz2 voice packs are unpacked on the phone
    implementation("org.apache.commons:commons-compress:1.26.2")
    // Neural TTS engine (sherpa-onnx). The workflow downloads this file before building.
    implementation(files("libs/sherpa-onnx.aar"))
}
