package com.abrothers.neuralreader

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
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
    @Volatile private var previewPlayer: MediaPlayer? = null

    private val loadLocks = HashMap<String, Any>()

    /** Loading happens outside the main lock, so several voices can load at the same time. */
    private fun loadPack(v: Voice, warm: Boolean = false): OfflineTts? {
        synchronized(this) { loaded[v.pack]?.let { return it } }
        val lock = synchronized(this) { loadLocks.getOrPut(v.pack) { Any() } }
        return synchronized(lock) {
            synchronized(this) { loaded[v.pack]?.let { return it } }
            try {
                AppLog.add("Loading voice ${v.name} ...")
                val t0 = System.currentTimeMillis()
                val tts = SherpaLoader.load(app, v)
                AppLog.add("DELAY NOTE: ${v.name} was not in memory, loading took ${System.currentTimeMillis() - t0} ms")
                synchronized(this) {
                    val limit = prefs.enabledLangs.size.coerceIn(2, 4)
                    while (loaded.size >= limit) {
                        val chosen = prefs.enabledLangs.mapNotNull { Voices.byId(prefs.voiceFor(it))?.pack }.toSet()
                        val victim = loaded.keys.firstOrNull { it !in chosen && it != v.pack } ?: loaded.keys.first()
                        AppLog.add("DELAY NOTE: memory limit ($limit voices) reached, unloading $victim" + if (victim in chosen) " (a chosen voice - using it again will be slow)" else " (not a chosen voice)")
                        loaded.remove(victim)?.let { SherpaLoader.release(it) }
                    }
                    loaded[v.pack] = tts
                }
                val w0 = System.currentTimeMillis()
                if (warm) SherpaLoader.warmUp(tts, v.sid)
                AppLog.add("Voice ${v.name} ready (warm-up ${System.currentTimeMillis() - w0} ms)")
                tts
            } catch (e: Throwable) {
                AppLog.error("Load voice ${v.id}", e)
                null
            }
        }
    }

    /** Short first piece = sound starts sooner; later pieces are longer = smoother. */
    // small memory of recently made phrases (about 8 MB at most)
    private val phraseCache = object : LinkedHashMap<String, FloatArray>(64, 0.75f, true) {}
    private var cacheFloats = 0L
    @Synchronized private fun cacheGet(k: String): FloatArray? = phraseCache[k]
    @Synchronized private fun cachePut(k: String, v: FloatArray) {
        phraseCache.put(k, v)?.let { cacheFloats -= it.size }
        cacheFloats += v.size
        val it = phraseCache.entries.iterator()
        while (cacheFloats > 2_000_000 && it.hasNext()) { val e = it.next(); cacheFloats -= e.value.size; it.remove() }
    }

    private fun splitSentences(t: String, whole: Boolean = false): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (ch in t) {
            sb.append(ch)
            val first = out.isEmpty()
            val comma = !whole && (ch == ',' || ch == '،') && sb.length >= (if (first) 6 else 20)
            val longRun = ch == ' ' && sb.length >= (if (whole) 220 else if (first) 26 else 120)
            if (ch in ".!?;:\n۔؟।" || comma || longRun) {
                if (sb.any { it.isLetterOrDigit() }) out.add(sb.toString().trim())
                sb.setLength(0)
            }
        }
        if (sb.any { it.isLetterOrDigit() }) out.add(sb.toString().trim())
        return out
    }

    @Synchronized
    fun unloadAll() {   // only for real memory emergencies
        loaded.values.forEach { SherpaLoader.release(it) }
        loaded.clear()
    }

    /** Loads the voices of the enabled languages in the background so the first sentence is not slow. */
    fun preload() {
        for (lang in listOf("en", "ur", "hi", "ar").filter { it in prefs.enabledLangs }) {
            thread(name = "preload-$lang") {
                var v = Voices.byId(prefs.voiceFor(lang)) ?: return@thread
                if (!VoiceStore.installed(app, v)) v = Voices.fallback(lang) ?: return@thread
                if (v.kind == Kind.NAWA) { try { NawaRunner.get(app) } catch (e: Throwable) { AppLog.error("preload Nawa", e) }; return@thread }
                try { loadPack(v, true) } catch (e: Throwable) { AppLog.error("preload " + v.id, e) }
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
        voiceOverride: Voice? = null,
        source: String = "APP",
        sink: (ByteArray, Int) -> Boolean
    ): Result {
        var produced = 0L
        val tag = "[$source]"
        AppLog.add("Speak request $tag; speed x${"%.2f".format(speedMul * prefs.speed)} (asked by app x${"%.2f".format(speedMul)}), pitch x${"%.2f".format(pitchMul)}; ${DeviceInfo.engineLine(app)}")
        val tStart = System.currentTimeMillis()
        var firstAudio = true
        val segs = TextPrep.segments(text, prefs)
        AppLog.add("TEXT $tag ${text.length} chars [${text.take(50).replace('\n', ' ')}] -> " +
            segs.joinToString(" | ") { "${it.lang}:${it.text.length}ch" } +
            (if (segs.sumOf { it.text.length } < text.count { it.isLetterOrDigit() } / 2) " (WARNING: more than half of the letters were dropped before speaking)" else ""))
        val pitch = (prefs.pitch * pitchMul).coerceIn(0.5f, 2f)
        val speed = (prefs.speed * speedMul).coerceIn(0.3f, 4f)
        val gain = prefs.volume.coerceIn(0f, 2.5f)
        for (seg in segs) {
            if (cancelled()) return Result(false, produced)
            var voice: Voice = (if (voiceOverride != null && voiceOverride.lang == seg.lang) voiceOverride else null)
                ?: Voices.byId(prefs.voiceFor(seg.lang)) ?: continue
            if (!VoiceStore.installed(app, voice)) {
                val fb = Voices.fallback(seg.lang)
                if (fb == null) {
                    AppLog.add("Voice ${voice.name} is not downloaded yet - downloading it now (internet needed)")
                    BackgroundDownloads.ensure(app, voice)
                    continue
                }
                AppLog.add("Voice ${voice.name} is not downloaded yet, ${fb.name} speaks instead")
                voice = fb
            }
            val tLoad = System.currentTimeMillis()
            val nawa: NawaRunner? = if (voice.kind == Kind.NAWA) {
                try { NawaRunner.get(app) } catch (e: Throwable) { AppLog.error("Nawa voice", e); null }
            } else null
            if (voice.kind == Kind.NAWA && nawa == null) {
                val fb = Voices.all.firstOrNull { it.lang == voice.lang && it.kind != Kind.NAWA && VoiceStore.installed(app, it) }
                if (fb == null) {
                    val ur = Voices.byId("ur_fasih")
                    if (ur != null && voice.lang == "ur") {
                        AppLog.add("Nawa could not start (see NAWA WHY lines), so the backup Urdu voice Fasih is being downloaded now (internet needed)")
                        BackgroundDownloads.ensure(app, ur)
                    }
                    continue
                }
                AppLog.add("Nawa could not start, using ${fb.name} instead")
                voice = fb
            }
            val tts = if (nawa == null) (loadPack(voice) ?: continue) else null
            val waited = System.currentTimeMillis() - tLoad
            if (waited > 150) AppLog.add("DELAY $tag: waited $waited ms for voice ${voice.name} (loading, or another voice was loading)")
            try {
                val rate = if (nawa != null) nawa.rate else SherpaLoader.sampleRate(tts!!)
                // Pitch: read the audio faster/slower (changes pitch and speed together),
                // and generate with the opposite speed so the overall speed stays as chosen.
                val resampler = Resampler(rate.toDouble() * pitch / OUT_RATE)
                // No streaming callback (it crashed inside the engine on some phones):
                // the text is cut into sentences and each one is generated and played in turn.
                val pieces = splitSentences(seg.text, nawa != null)
                if (pieces.size > 1) AppLog.add("SPLIT ${seg.lang}: ${pieces.size} pieces " + pieces.joinToString(" | ") { it.take(18) + "(" + it.length + ")" })
                for (piece in pieces) {
                    if (cancelled()) return Result(false, produced)
                    val g0 = System.currentTimeMillis()
                    // Piper clips the last sound when a piece ends without punctuation, so one is added
                    val spoken = if (piece.last() in ".!?,;:،۔؟।") piece else piece + (if (nawa != null) "۔" else if (seg.lang == "ur" || seg.lang == "ar") "،" else ",")
                    // short phrases that were spoken before (keys, buttons, menu names) come from memory = no delay
                    val key = voice.pack + "|" + voice.sid + "|" + spoken + "|" + (speed / pitch)
                    val cached = if (spoken.length <= 80) cacheGet(key) else null
                    val all = cached ?: (if (nawa != null) nawa.generate(spoken, voice.sid, speed / pitch) else SherpaLoader.generateAll(tts!!, spoken, voice.sid, speed / pitch)).also {
                        if (spoken.length <= 80 && it.isNotEmpty()) cachePut(key, it)
                    }
                    val genMs = System.currentTimeMillis() - g0
                    val audioMs = all.size * 1000L / rate
                    if (firstAudio && all.isNotEmpty()) {
                        firstAudio = false
                        AppLog.add("DELAY $tag: first sound after ${System.currentTimeMillis() - tStart} ms (${voice.name}, " + (if (cached != null) "from memory" else "generating took $genMs ms") + " for ${audioMs} ms of audio)")
                    } else if (genMs > audioMs && audioMs > 0) {
                        AppLog.add("DELAY $tag: ${voice.name} is slower than speech: $genMs ms to make ${audioMs} ms (phone too slow for this voice or too few CPU threads)")
                    }
                    if (all.isEmpty()) { AppLog.add("Engine gave no audio for [${piece.take(30)}]"); continue }
                    var peak = 0f
                    for (x in all) { val a = if (x < 0) -x else x; if (a > peak) peak = a }
                    // quiet voices are lifted (up to 3x) so every voice has a similar loudness
                    val boost = if (peak > 0.01f) (0.85f / peak).coerceIn(1f, 3f) else 1f
                    val bytes = resampler.process(all, gain * boost)
                    var off = 0
                    while (off < bytes.size) {
                        if (cancelled()) return Result(false, produced)
                        val n = minOf(8192, bytes.size - off)
                        produced += n
                        if (!sink(bytes.copyOfRange(off, off + n), n)) return Result(false, produced)
                        off += n
                    }
                }
            } catch (e: Throwable) {
                AppLog.error("Speak ${voice.id}", e)
            }
        }
        if (produced == 0L) AppLog.add("No audio was produced for: ${text.take(40)}")
        return Result(!cancelled(), produced)
    }

    // ------------------------------------------------------------------ preview (Play button)

    fun stopPreview() {
        previewGen.incrementAndGet()
        try { previewTrack?.stop() } catch (_: Throwable) { }
        try { previewPlayer?.release() } catch (_: Throwable) { }
        previewPlayer = null
    }

    /** Speaks [text] with the chosen voices (or only [voice] for its language). [done] gets the bytes of audio made. */
    fun playPreview(text: String, voice: Voice? = null, done: ((Long) -> Unit)? = null) {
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
                .setBufferSizeInBytes(OUT_RATE)   // half a second: low delay
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            previewTrack = at
            var frames = 0L
            var made = 0L
            try {
                at.play()
                val r = synthesize(text, 1f, 1f, { previewGen.get() != gen }, voice, "APP Play button") { buf, len ->
                    val n = at.write(buf, 0, len)
                    if (n > 0) frames += n / 2
                    n >= 0
                }
                made = r.bytes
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
                done?.invoke(made)
            }
        }
    }

    /**
     * Plays a sample of [v]: made on the phone if the voice is available, otherwise streamed from the internet
     * (before downloading). Returns a short message if nothing could be started.
     */
    fun playVoiceSample(v: Voice, done: ((Long) -> Unit)? = null): String? {
        if (VoiceStore.installed(app, v)) {
            playPreview(Langs.get(v.lang).sample, v, done)
            return null
        }
        val url = v.sampleUrl ?: return "No sample is available for ${v.name}. Download the voice to hear it."
        stopPreview()
        return try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            )
            mp.setDataSource(url)
            mp.setOnPreparedListener { it.start() }
            mp.setOnCompletionListener { it.release(); if (previewPlayer === it) previewPlayer = null }
            mp.setOnErrorListener { p, _, _ -> p.release(); if (previewPlayer === p) previewPlayer = null; AppLog.add("Sample could not be streamed"); true }
            previewPlayer = mp
            mp.prepareAsync()
            null
        } catch (e: Throwable) {
            AppLog.error("Sample", e)
            "The sample could not be played (internet needed)."
        }
    }

    class Result(val completed: Boolean, val bytes: Long)

    companion object {
        const val OUT_RATE = 22050
        const val MAX_LOADED = 2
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
            // soft limiter: loud peaks are rounded off instead of cut flat (cutting sounds like distortion)
            val a = Math.abs(v)
            if (a > 0.85f) { val t = Math.tanh(((a - 0.85f) / 0.15f).toDouble()).toFloat(); v = Math.signum(v) * (0.85f + 0.15f * t) }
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
