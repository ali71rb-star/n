package com.abrothers.neuralreader

import android.content.Context
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig

/** The only file that touches the sherpa-onnx API. If a new sherpa-onnx version changes names, fix them here. */
object SherpaLoader {
    private fun threads() = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

    fun load(ctx: Context, v: Voice): OfflineTts {
        if (v.bundled) {
            // model and tokens are read straight from the APK, eSpeak data from the copy in app storage
            val base = "voices/${v.pack}"
            val espeak = EspeakData.ensure(ctx)
            AppLog.add("Bundled ${v.pack}: espeak=${espeak.absolutePath} files=${espeak.walkTopDown().count { it.isFile }}")
            val cfg = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = "$base/model.onnx",
                    lexicon = "",
                    tokens = "$base/tokens.txt",
                    dataDir = espeak.absolutePath,
                    dictDir = ""
                ),
                numThreads = threads(), debug = false, provider = "cpu"
            )
            val t = OfflineTts(assetManager = ctx.assets, config = OfflineTtsConfig(model = cfg, ruleFsts = "", maxNumSentences = 1))
            
            return t
        }

        val dir = VoiceStore.dir(ctx, v)
        val files = dir.walkTopDown().filter { it.isFile }.toList()
        val model = files.filter { it.extension == "onnx" }.maxByOrNull { it.length() }
            ?: throw IllegalStateException("no .onnx model in ${v.pack}")
        val tokens = files.firstOrNull { it.name == "tokens.txt" }
            ?: throw IllegalStateException("no tokens.txt in ${v.pack}")
        val espeak = dir.walkTopDown().firstOrNull { it.isDirectory && it.name == "espeak-ng-data" }
            ?: try { EspeakData.ensure(ctx) } catch (e: Throwable) { AppLog.error("eSpeak data", e); null }
        AppLog.add("Pack ${v.pack}: model=${model.name} (${model.length() / 1024} KB), tokens=${tokens.length()} B, espeak=${espeak?.absolutePath} files=${espeak?.walkTopDown()?.count { it.isFile }} phontab=${espeak?.let { java.io.File(it, "phontab").isFile }}")
        val cfg = when (v.kind) {
            Kind.KOKORO -> {
                val voices = files.firstOrNull { it.name == "voices.bin" }
                    ?: throw IllegalStateException("no voices.bin in ${v.pack}")
                OfflineTtsModelConfig(
                    kokoro = OfflineTtsKokoroModelConfig(
                        model = model.absolutePath,
                        voices = voices.absolutePath,
                        tokens = tokens.absolutePath,
                        dataDir = espeak?.absolutePath ?: "",
                        lang = if (v.lang == "en") "" else v.lang
                    ),
                    numThreads = threads(), debug = false, provider = "cpu"
                )
            }
            Kind.NAWA -> throw IllegalStateException("Nawa voice does not use sherpa")
            Kind.VITS -> OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = model.absolutePath,
                    lexicon = "",
                    tokens = tokens.absolutePath,
                    dataDir = espeak?.absolutePath ?: "",
                    dictDir = ""
                ),
                numThreads = threads(), debug = false, provider = "cpu"
            )
        }
        val t = OfflineTts(config = OfflineTtsConfig(model = cfg, ruleFsts = "", maxNumSentences = 1))
        
        return t
    }

    /** [onSamples] gets audio as it is produced and returns 1 to go on or 0 to stop. */
    fun generate(tts: OfflineTts, text: String, sid: Int, speed: Float, onSamples: (FloatArray) -> Int) {
        tts.generateWithCallback(text = text, sid = sid, speed = speed, callback = onSamples)
    }

    /** What the native library itself said (it writes to logcat); only this app's own lines can be read. */
    fun nativeLog(max: Int = 60, match: String? = null): String = try {
        val p = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", "3000", "-v", "brief"))
        val lines = p.inputStream.bufferedReader().readLines()
            .filter { it.contains("sherpa", true) || it.contains("espeak", true) || it.contains("onnx", true) }
            .map { it.substringAfter("): ").trim() }
            .filter { it.isNotEmpty() && !it.startsWith("/home/runner") && (match == null || it.contains(match, true)) }
        lines.take(max).joinToString("\n")
    } catch (e: Throwable) { "logcat unavailable: ${e.message}" }

    /** Plain (non-streaming) generation, used when the streaming callback delivered nothing. */
    fun generateAll(tts: OfflineTts, text: String, sid: Int, speed: Float): FloatArray =
        tts.generate(text = text, sid = sid, speed = speed).samples

    /** A tiny throw-away sentence, so the first real sentence starts without the cold-start delay. */
    fun warmUp(tts: OfflineTts, sid: Int) {
        try { generateAll(tts, "Hi.", sid, 1f) } catch (_: Throwable) { }
    }

    fun sampleRate(tts: OfflineTts): Int = tts.sampleRate()

    fun release(tts: OfflineTts) {
        try { tts.release() } catch (_: Throwable) { }
    }
}
