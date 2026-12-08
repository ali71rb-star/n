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
            return OfflineTts(assetManager = ctx.assets, config = OfflineTtsConfig(model = cfg, ruleFsts = "", maxNumSentences = 1))
        }

        val dir = VoiceStore.dir(ctx, v)
        val files = dir.walkTopDown().filter { it.isFile }.toList()
        val model = files.filter { it.extension == "onnx" }.maxByOrNull { it.length() }
            ?: throw IllegalStateException("no .onnx model in ${v.pack}")
        val tokens = files.firstOrNull { it.name == "tokens.txt" }
            ?: throw IllegalStateException("no tokens.txt in ${v.pack}")
        val espeak = dir.walkTopDown().firstOrNull { it.isDirectory && it.name == "espeak-ng-data" }
        val cfg = when (v.kind) {
            Kind.KOKORO -> {
                val voices = files.firstOrNull { it.name == "voices.bin" }
                    ?: throw IllegalStateException("no voices.bin in ${v.pack}")
                OfflineTtsModelConfig(
                    kokoro = OfflineTtsKokoroModelConfig(
                        model = model.absolutePath,
                        voices = voices.absolutePath,
                        tokens = tokens.absolutePath,
                        dataDir = espeak?.absolutePath ?: ""
                    ),
                    numThreads = threads(), debug = false, provider = "cpu"
                )
            }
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
        return OfflineTts(config = OfflineTtsConfig(model = cfg, ruleFsts = "", maxNumSentences = 1))
    }

    /** [onSamples] gets audio as it is produced and returns 1 to go on or 0 to stop. */
    fun generate(tts: OfflineTts, text: String, sid: Int, speed: Float, onSamples: (FloatArray) -> Int) {
        tts.generateWithCallback(text = text, sid = sid, speed = speed, callback = onSamples)
    }

    /** Plain (non-streaming) generation, used when the streaming callback delivered nothing. */
    fun generateAll(tts: OfflineTts, text: String, sid: Int, speed: Float): FloatArray =
        tts.generate(text = text, sid = sid, speed = speed).samples

    /** A tiny throw-away sentence, so the first real sentence starts without the cold-start delay. */
    fun warmUp(tts: OfflineTts, sid: Int) {
        try { generate(tts, "Hi.", sid, 1f) { 0 } } catch (_: Throwable) { }
    }

    fun sampleRate(tts: OfflineTts): Int = tts.sampleRate()

    fun release(tts: OfflineTts) {
        try { tts.release() } catch (_: Throwable) { }
    }
}
