package com.abrothers.neuralreader

import android.content.Context
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig

/** The only file that touches the sherpa-onnx API. If a new sherpa-onnx version changes names, fix them here. */
object SherpaLoader {
    fun load(ctx: Context, v: Voice): OfflineTts {
        val dir = VoiceStore.dir(ctx, v)
        val files = dir.walkTopDown().filter { it.isFile }.toList()
        val model = files.filter { it.extension == "onnx" }.maxByOrNull { it.length() }
            ?: throw IllegalStateException("no .onnx model in ${v.id}")
        val tokens = files.firstOrNull { it.name == "tokens.txt" }
            ?: throw IllegalStateException("no tokens.txt in ${v.id}")
        val lexicon = files.firstOrNull { it.name == "lexicon.txt" }
        val espeak = dir.walkTopDown().firstOrNull { it.isDirectory && it.name == "espeak-ng-data" }

        val vits = OfflineTtsVitsModelConfig(
            model = model.absolutePath,
            lexicon = lexicon?.absolutePath ?: "",
            tokens = tokens.absolutePath,
            dataDir = espeak?.absolutePath ?: "",
            dictDir = ""
        )
        val modelConfig = OfflineTtsModelConfig(
            vits = vits,
            numThreads = 2,
            debug = false,
            provider = "cpu"
        )
        val config = OfflineTtsConfig(model = modelConfig, ruleFsts = "", maxNumSentences = 1)
        return OfflineTts(config = config)
    }

    /** Speaks [text]; [onSamples] gets audio as it is produced and returns 1 to go on or 0 to stop. */
    fun generate(tts: OfflineTts, text: String, speed: Float, onSamples: (FloatArray) -> Int) {
        tts.generateWithCallback(text = text, sid = 0, speed = speed, callback = onSamples)
    }

    fun sampleRate(tts: OfflineTts): Int = tts.sampleRate()

    fun release(tts: OfflineTts) {
        try { tts.release() } catch (_: Throwable) { }
    }
}
