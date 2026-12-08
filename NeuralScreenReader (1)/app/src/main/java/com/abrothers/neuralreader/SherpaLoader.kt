package com.abrothers.neuralreader

import android.content.Context
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig

/** The only file that touches the sherpa-onnx API. If a new sherpa-onnx version changes names, fix them here. */
object SherpaLoader {
    fun load(ctx: Context, v: Voice): OfflineTts {
        val dir = VoiceStore.dir(ctx, v)
        val files = dir.walkTopDown().filter { it.isFile }.toList()
        val model = files.filter { it.extension == "onnx" }.maxByOrNull { it.length() }
            ?: throw IllegalStateException("no .onnx model in ${v.pack}")
        val tokens = files.firstOrNull { it.name == "tokens.txt" }
            ?: throw IllegalStateException("no tokens.txt in ${v.pack}")
        val espeak = dir.walkTopDown().firstOrNull { it.isDirectory && it.name == "espeak-ng-data" }
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

        val modelConfig = when (v.kind) {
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
                    numThreads = threads, debug = false, provider = "cpu"
                )
            }
            Kind.VITS -> {
                val lexicon = files.firstOrNull { it.name == "lexicon.txt" }
                OfflineTtsModelConfig(
                    vits = OfflineTtsVitsModelConfig(
                        model = model.absolutePath,
                        lexicon = lexicon?.absolutePath ?: "",
                        tokens = tokens.absolutePath,
                        dataDir = espeak?.absolutePath ?: "",
                        dictDir = ""
                    ),
                    numThreads = threads, debug = false, provider = "cpu"
                )
            }
        }
        return OfflineTts(config = OfflineTtsConfig(model = modelConfig, ruleFsts = "", maxNumSentences = 1))
    }

    /** [onSamples] gets audio as it is produced and returns 1 to go on or 0 to stop. */
    fun generate(tts: OfflineTts, text: String, sid: Int, speed: Float, onSamples: (FloatArray) -> Int) {
        tts.generateWithCallback(text = text, sid = sid, speed = speed, callback = onSamples)
    }

    fun sampleRate(tts: OfflineTts): Int = tts.sampleRate()

    fun release(tts: OfflineTts) {
        try { tts.release() } catch (_: Throwable) { }
    }
}
