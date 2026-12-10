import java.net.URL
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

// ---- Voices that live INSIDE the APK (downloaded from GitHub while the APK is built) ----
val bundledVoicePacks = mapOf<String, String>()
val voiceAssetsDir = layout.buildDirectory.dir("generated/voiceAssets").get().asFile
val voiceWorkDir = layout.buildDirectory.dir("voiceWork").get().asFile
val prepareVoices by tasks.registering {
    outputs.dir(voiceAssetsDir)
    doLast {
        val base = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/"
        for ((pack, archive) in bundledVoicePacks) {
            val outDir = File(voiceAssetsDir, "voices/$pack")
            if (File(outDir, "model.onnx").exists() && File(outDir, "tokens.txt").exists()) continue
            voiceWorkDir.mkdirs()
            val tarFile = File(voiceWorkDir, "$archive.tar.bz2")
            println("Downloading $archive")
            URL(base + archive + ".tar.bz2").openStream().use { input -> tarFile.outputStream().use { input.copyTo(it) } }
            val ex = File(voiceWorkDir, archive)
            ex.deleteRecursively(); ex.mkdirs()
            val rc = ProcessBuilder("tar", "-xjf", tarFile.absolutePath, "-C", ex.absolutePath).inheritIO().start().waitFor()
            check(rc == 0) { "tar failed for $archive" }
            val model = ex.walkTopDown().filter { it.isFile && it.extension == "onnx" }.maxByOrNull { it.length() }
                ?: error("no .onnx inside $archive")
            val tokens = ex.walkTopDown().firstOrNull { it.isFile && it.name == "tokens.txt" }
                ?: error("no tokens.txt inside $archive")
            outDir.mkdirs()
            model.copyTo(File(outDir, "model.onnx"), true)
            tokens.copyTo(File(outDir, "tokens.txt"), true)
            // one shared copy of the eSpeak data is enough for all Piper voices
            val esp = ex.walkTopDown().firstOrNull { it.isDirectory && it.name == "espeak-ng-data" }
            val espOut = File(voiceAssetsDir, "espeak-ng-data")
            if (esp != null && !espOut.exists()) esp.copyRecursively(espOut)
            ex.deleteRecursively(); tarFile.delete()
        }
        voiceAssetsDir.mkdirs()
    }
}
// ---- Encrypt the bundled Urdu voice (AES-CTR). Source files live in nawa-src/, NOT in assets. ----
val encryptAssets by tasks.registering {
    val src = layout.projectDirectory.dir("nawa-src").asFile
    inputs.dir(src)
    outputs.dir(File(voiceAssetsDir, "nawa"))
    doLast {
        val key = byteArrayOf(0x41,0x42,0x72,0x6f,0x74,0x68,0x65,0x72,0x73,0x4e,0x65,0x75,0x72,0x61,0x6c,0x21).let { k -> ByteArray(16) { (k[it].toInt() xor 0x5A).toByte() } }
        val iv = ByteArray(16) { (it * 7 + 3).toByte() }
        val out = File(voiceAssetsDir, "nawa"); out.mkdirs()
        for ((name, enc) in mapOf("nawa_int8.onnx" to "m.dat", "tokenizer.json" to "t.dat")) {
            val c = javax.crypto.Cipher.getInstance("AES/CTR/NoPadding")
            c.init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"), javax.crypto.spec.IvParameterSpec(iv))
            File(out, enc).writeBytes(c.doFinal(File(src, name).readBytes()))
        }
    }
}
tasks.configureEach {
    if (name.startsWith("merge") && name.endsWith("Assets")) dependsOn(encryptAssets)
    if (name.startsWith("merge") && name.endsWith("Assets")) dependsOn(prepareVoices)
}

android {
    namespace = "com.abrothers.neuralreader"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.abrothers.neuralreader"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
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
            // Names are scrambled (obfuscation only: no shrinking/optimizing, JNI classes are kept by proguard-rules.pro).
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("abrothers")
        }
    }
    packaging {
        jniLibs { useLegacyPackaging = true }
        resources { excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/*.version", "DebugProbesKt.bin", "kotlin-tooling-metadata.json", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*") }
    }
    androidResources { noCompress += listOf("onnx", "bin", "dat") }
    sourceSets { getByName("main") { assets.srcDir(voiceAssetsDir) } }
    dependenciesInfo { includeInApk = false; includeInBundle = false }
    lint { checkReleaseBuilds = false; abortOnError = false }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}

// Downloads the neural TTS engine (sherpa-onnx .aar) automatically, so ANY workflow can build this project.
val sherpaVersion = "1.13.8"
val sherpaAar = layout.projectDirectory.file("libs/sherpa-onnx.aar").asFile
val downloadSherpa by tasks.registering {
    outputs.file(sherpaAar)
    doLast {
        if (!sherpaAar.exists() || sherpaAar.length() < 1_000_000L) {
            sherpaAar.parentFile.mkdirs()
            val url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$sherpaVersion/sherpa-onnx-$sherpaVersion.aar"
            println("Downloading $url")
            URL(url).openStream().use { input -> sherpaAar.outputStream().use { input.copyTo(it) } }
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(downloadSherpa) }

// ONNX Runtime Java API for the Urdu voice. Its native libonnxruntime.so is REMOVED so it cannot clash with sherpa's own copy.
val ortAar = layout.projectDirectory.file("libs/onnxruntime-java.aar").asFile
val prepareOrtJava by tasks.registering {
    outputs.file(ortAar)
    doLast {
        if (!ortAar.exists() || ortAar.length() < 100_000L) {
            ortAar.parentFile.mkdirs()
            val url = "https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.17.1/onnxruntime-android-1.17.1.aar"
            println("Downloading $url")
            val tmp = File(ortAar.parentFile, "ort-full.aar.tmp")
            URL(url).openStream().use { i -> tmp.outputStream().use { i.copyTo(it) } }
            ZipFile(tmp).use { zf ->
                ZipOutputStream(ortAar.outputStream()).use { zo ->
                    for (e in zf.entries()) {
                        if (e.name.endsWith("/libonnxruntime.so")) continue
                        zo.putNextEntry(ZipEntry(e.name))
                        zf.getInputStream(e).use { it.copyTo(zo) }
                        zo.closeEntry()
                    }
                }
            }
            tmp.delete()
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(prepareOrtJava) }

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    // .tar.bz2 voice packs are unpacked on the phone
    implementation("org.apache.commons:commons-compress:1.26.2")
    // Neural TTS engine (sherpa-onnx). The workflow downloads this file before building.
    implementation(files("libs/sherpa-onnx.aar"))
    implementation(files("libs/onnxruntime-java.aar"))
}
