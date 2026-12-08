package com.abrothers.neuralreader

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.OfflineTts
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * The speech brain shared by the Android TTS engine service and the app's Play button.
 * Output is always 16-bit mono PCM at [OUT_RATE] Hz, whatever voice made it.
 */
class TtsCore(context: Context) {
    private val app = context.applicationContext
    val prefs = Prefs(app)

    // neural voices kept in memory (packs, at most two)
    private val loaded = LinkedHashMap<String, OfflineTts>()
    private val previewGen = AtomicInteger(0)
    @Volatile private var previewTrack: AudioTrack? = null

    @Synchronized
    private fun loadPack(v: Voice): OfflineTts? {
        loaded[v.pack]?.let { return it }
        return try {
            AppLog.add("Loading voice ${v.label} ...")
            val tts = SherpaLoader.load(app, v)
            while (loaded.size >= 2) {
                val first = loaded.keys.first()
                loaded.remove(first)?.let { SherpaLoader.release(it) }
            }
            loaded[v.pack] = tts
            tts
        } catch (e: Throwable) {
            AppLog.error("Load voice ${v.id}", e)
            null
        }
    }

    @Synchronized
    fun unloadAll() {
        loaded.values.forEach { SherpaLoader.release(it) }
        loaded.clear()
    }

    /** Loads the voices of the enabled languages in the background so the first sentence is not slow. */
    fun preload() {
        thread(name = "preload") {
            for (lang in prefs.enabledLangs.sorted().take(2)) {
                val v = Voices.byId(prefs.voiceFor(lang)) ?: continue
                if (VoiceStore.installed(app, v)) loadPack(v)
            }
        }
    }

    /** Languages (among the enabled ones) whose chosen voice is not downloaded yet. */
    fun missingVoices(): List<Voice> =
        prefs.enabledLangs.mapNotNull { Voices.byId(prefs.voiceFor(it)) }
            .filter { !VoiceStore.installed(app, it) }
            .distinctBy { it.pack }

    /**
     * Turns [text] into speech. [sink] receives PCM16 bytes (buffer, length) and returns false to stop.
     * Returns true if everything was delivered.
     */
    fun synthesize(
        text: String,
        speedMul: Float,
        pitchMul: Float,
        cancelled: () -> Boolean,
        sink: (ByteArray, Int) -> Boolean
    ): Boolean {
        val segs = TextPrep.segments(text, prefs)
        val pitch = (prefs.pitch * pitchMul).coerceIn(0.5f, 2f)
        val speed = (prefs.speed * speedMul).coerceIn(0.3f, 4f)
        val gain = prefs.volume.coerceIn(0f, 2.5f)
        for (seg in segs) {
            if (cancelled()) return false
            val voice = Voices.byId(prefs.voiceFor(seg.lang)) ?: continue
            if (!VoiceStore.installed(app, voice)) {
                AppLog.add("Voice \"${voice.label}\" is not downloaded - open the app, Select Voices")
                continue
            }
            val tts = loadPack(voice) ?: continue
            try {
                val rate = SherpaLoader.sampleRate(tts)
                // Pitch: read the audio faster/slower (changes pitch and speed together),
                // and generate with the opposite speed so the overall speed stays as chosen.
                val resampler = Resampler(rate.toDouble() * pitch / OUT_RATE)
                var stop = false
                SherpaLoader.generate(tts, seg.text, voice.sid, speed / pitch) { samples ->
                    if (stop || cancelled()) {
                        stop = true
                        0
                    } else {
                        val bytes = resampler.process(samples, gain)
                        if (bytes.isNotEmpty() && !sink(bytes, bytes.size)) { stop = true; 0 } else 1
                    }
                }
                if (stop) return false
            } catch (e: Throwable) {
                AppLog.error("Speak ${voice.id}", e)
            }
        }
        return !cancelled()
    }

    // ------------------------------------------------------------------ preview (Play button)

    fun stopPreview() {
        previewGen.incrementAndGet()
        try { previewTrack?.stop() } catch (_: Throwable) { }
    }

    fun playPreview(text: String, done: (() -> Unit)? = null) {
        stopPreview()
        val gen = previewGen.get()
        thread(name = "preview") {
            val at = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
                )
                .setAudioFormat(
                    AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(OUT_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                )
                .setBufferSizeInBytes(OUT_RATE * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            previewTrack = at
            var frames = 0L
            try {
                at.play()
                synthesize(text, 1f, 1f, { previewGen.get() != gen }) { buf, len ->
                    val n = at.write(buf, 0, len)
                    if (n > 0) frames += n / 2
                    n >= 0
                }
                if (previewGen.get() == gen) {
                    at.stop()
                    val deadline = System.currentTimeMillis() + 120_000
                    while (previewGen.get() == gen && at.playbackHeadPosition < frames &&
                        System.currentTimeMillis() < deadline) Thread.sleep(20)
                }
            } catch (e: Throwable) {
                AppLog.error("Play", e)
            } finally {
                try { at.stop() } catch (_: Throwable) { }
                at.release()
                if (previewTrack === at) previewTrack = null
                done?.invoke()
            }
        }
    }

    companion object {
        const val OUT_RATE = 22050
    }
}

/** Streaming linear resampler: float samples in, 16-bit little-endian bytes out. */
class Resampler(private val step: Double) {
    private var pos = 0.0
    private var prev = 0f
    private var started = false

    fun process(x: FloatArray, gain: Float): ByteArray {
        if (x.isEmpty()) return ByteArray(0)
        if (!started) { prev = x[0]; started = true }
        // conceptual input s = [prev] + x
        val size = x.size + 1
        fun s(i: Int): Float = if (i == 0) prev else x[i - 1]
        val maxOut = ((size - 1 - pos) / step).toInt() + 2
        val out = ByteArray(maxOut * 2)
        var o = 0
        while (pos < size - 1) {
            val i = pos.toInt()
            val f = (pos - i).toFloat()
            var v = (s(i) * (1f - f) + s(i + 1) * f) * gain
            if (v > 1f) v = 1f else if (v < -1f) v = -1f
            val iv = (v * 32767f).toInt()
            out[o++] = (iv and 0xFF).toByte()
            out[o++] = ((iv shr 8) and 0xFF).toByte()
            pos += step
            if (o + 2 > out.size) break
        }
        pos -= (size - 1)
        if (pos < 0) pos = 0.0
        prev = x[x.size - 1]
        return out.copyOf(o)
    }
}
