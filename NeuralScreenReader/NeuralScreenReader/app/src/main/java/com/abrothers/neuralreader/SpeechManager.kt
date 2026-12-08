package com.abrothers.neuralreader

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.k2fsa.sherpa.onnx.OfflineTts
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Speaks text: splits it by language, then uses a neural voice (sherpa-onnx) or the phone's own TTS. */
class SpeechManager(context: Context) {
    private val app = context.applicationContext
    private val prefs = Prefs(app)
    private val worker = Executors.newSingleThreadExecutor()
    private val generation = AtomicInteger(0)

    @Volatile private var track: AudioTrack? = null

    // phone's own TTS
    private var sys: TextToSpeech? = null
    @Volatile private var sysReady = false
    @Volatile private var sysLatch: CountDownLatch? = null

    // loaded neural voices (kept in memory, at most two)
    private val loaded = LinkedHashMap<String, OfflineTts>()

    init {
        try {
            sys = TextToSpeech(app) { status ->
                sysReady = status == TextToSpeech.SUCCESS
                if (!sysReady) AppLog.add("Phone TTS could not start (status $status)")
            }
            sys?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { sysLatch?.countDown() }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { AppLog.add("Phone TTS error"); sysLatch?.countDown() }
                override fun onStop(utteranceId: String?, interrupted: Boolean) { sysLatch?.countDown() }
            })
        } catch (e: Throwable) {
            AppLog.error("Phone TTS init", e)
        }
    }

    /** [interrupt] = true cuts off whatever is being spoken. */
    fun speak(text: String, interrupt: Boolean = true) {
        if (text.isBlank()) return
        if (interrupt) stop()
        val myGen = generation.get()
        worker.execute {
            try {
                val segs = TextPrep.segments(text, prefs)
                for (s in segs) {
                    if (generation.get() != myGen) return@execute
                    speakSegment(s, myGen)
                }
            } catch (e: Throwable) {
                AppLog.error("speak", e)
            }
        }
    }

    fun stop() {
        generation.incrementAndGet()
        try { track?.stop() } catch (_: Throwable) { }
        try { sys?.stop() } catch (_: Throwable) { }
        sysLatch?.countDown()
    }

    /** Drops loaded neural voices from memory (used after a voice was changed or deleted). */
    @Synchronized
    fun unloadAll() {
        loaded.values.forEach { SherpaLoader.release(it) }
        loaded.clear()
    }

    // ---------------------------------------------------------------------------------------

    private fun speakSegment(seg: Seg, myGen: Int) {
        val voice = Voices.byId(prefs.voiceFor(seg.lang)) ?: Voices.byId(Voices.defaultId(seg.lang))!!
        if (!voice.system) {
            if (VoiceStore.installed(app, voice)) {
                val tts = loadVoice(voice)
                if (tts != null) {
                    try { speakNeural(tts, seg.text, myGen); return }
                    catch (e: Throwable) { AppLog.error("Neural voice ${voice.id}", e) }
                }
            } else {
                AppLog.add("Voice ${voice.label} is not downloaded yet; using the phone's TTS")
            }
        }
        speakSystem(seg.lang, seg.text, myGen)
    }

    @Synchronized
    private fun loadVoice(v: Voice): OfflineTts? {
        loaded[v.id]?.let { return it }
        return try {
            AppLog.add("Loading voice ${v.label} ...")
            val tts = SherpaLoader.load(app, v)
            while (loaded.size >= 2) {
                val first = loaded.keys.first()
                loaded.remove(first)?.let { SherpaLoader.release(it) }
            }
            loaded[v.id] = tts
            tts
        } catch (e: Throwable) {
            AppLog.error("Load voice ${v.id}", e)
            null
        }
    }

    private fun speakNeural(tts: OfflineTts, text: String, myGen: Int) {
        val pitch = prefs.pitch.coerceIn(0.5f, 2f)
        val speed = prefs.speed.coerceIn(0.3f, 4f)
        val gain = prefs.volume.coerceIn(0f, 2.5f)
        val rate = SherpaLoader.sampleRate(tts)
        // Pitch trick: play faster/slower than recorded (changes pitch and speed together),
        // and generate with the opposite speed so the overall speed stays what the user chose.
        val outRate = (rate * pitch).toInt().coerceAtLeast(8000)
        val minBuf = AudioTrack.getMinBufferSize(outRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val at = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(outRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuf, outRate * 2))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = at
        var written = 0L
        try {
            at.play()
            SherpaLoader.generate(tts, text, speed / pitch) { samples ->
                if (generation.get() != myGen) {
                    0
                } else {
                    if (gain != 1f) for (k in samples.indices) samples[k] = (samples[k] * gain).coerceIn(-1f, 1f)
                    val n = at.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
                    if (n > 0) written += n
                    1
                }
            }
            if (generation.get() == myGen) {
                at.stop()   // in stream mode this lets the queued audio finish
                val deadline = System.currentTimeMillis() + 60_000
                while (generation.get() == myGen && at.playbackHeadPosition < written &&
                    System.currentTimeMillis() < deadline) {
                    Thread.sleep(20)
                }
            }
        } finally {
            try { at.stop() } catch (_: Throwable) { }
            at.release()
            if (track === at) track = null
        }
    }

    private fun speakSystem(lang: String, text: String, myGen: Int) {
        val t = sys
        if (t == null || !sysReady) { AppLog.add("Phone TTS is not ready"); return }
        val r = t.setLanguage(Langs.get(lang).locale)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            AppLog.add("Phone TTS has no ${Langs.get(lang).name} voice. Pick a downloadable voice under Select Voices.")
            return
        }
        t.setSpeechRate(prefs.speed)
        t.setPitch(prefs.pitch)
        t.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, prefs.volume.coerceIn(0f, 1f)) }
        val latch = CountDownLatch(1)
        sysLatch = latch
        if (t.speak(text, TextToSpeech.QUEUE_FLUSH, params, "u${System.nanoTime()}") != TextToSpeech.SUCCESS) {
            AppLog.add("Phone TTS refused the text")
            return
        }
        val deadline = System.currentTimeMillis() + 120_000
        while (generation.get() == myGen && !latch.await(50, TimeUnit.MILLISECONDS) &&
            System.currentTimeMillis() < deadline) { /* wait */ }
        if (generation.get() != myGen) try { t.stop() } catch (_: Throwable) { }
    }
}
