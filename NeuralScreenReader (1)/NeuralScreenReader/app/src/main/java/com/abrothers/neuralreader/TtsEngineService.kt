package com.abrothers.neuralreader

import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import android.speech.tts.Voice as AndroidVoice

/** The Android Text-to-Speech engine. Choose it under Settings > Text-to-speech output > Preferred engine. */
class TtsEngineService : TextToSpeechService() {
    private val core get() = App.core
    private val generation = AtomicInteger(0)
    @Volatile private var currentLang = "en"

    override fun onCreate() {
        super.onCreate()
        core.preload()
    }

    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?): Int {
        val l = Langs.fromTag(lang) ?: return TextToSpeech.LANG_NOT_SUPPORTED
        if (l.code !in core.prefs.enabledLangs) return TextToSpeech.LANG_NOT_SUPPORTED
        return if (country.isNullOrEmpty()) TextToSpeech.LANG_AVAILABLE else TextToSpeech.LANG_COUNTRY_AVAILABLE
    }

    override fun onGetLanguage(): Array<String> {
        val l = Langs.get(currentLang)
        return arrayOf(l.iso3, l.country3, "")
    }

    override fun onLoadLanguage(lang: String?, country: String?, variant: String?): Int {
        val r = onIsLanguageAvailable(lang, country, variant)
        if (r >= TextToSpeech.LANG_AVAILABLE) Langs.fromTag(lang)?.let { currentLang = it.code }
        return r
    }

    private fun callerName(r: SynthesisRequest): String = try {
        packageManager.getNameForUid(r.callerUid) ?: "uid ${r.callerUid}"
    } catch (_: Throwable) { "unknown app" }

    override fun onStop() {
        generation.incrementAndGet()
    }

    override fun onSynthesizeText(request: SynthesisRequest, callback: SynthesisCallback) {
        if (!Integrity.ok(this)) { callback.error(); return }
        val myGen = generation.get()
        @Suppress("DEPRECATION")
        val text = request.charSequenceText?.toString() ?: request.text ?: ""
        callback.start(TtsCore.OUT_RATE, AudioFormat.ENCODING_PCM_16BIT, 1)
        try {
            val speedMul = request.speechRate / 100f
            val pitchMul = request.pitch / 100f
            val r = core.synthesize(text, speedMul, pitchMul, { generation.get() != myGen }, null, "SYSTEM TTS, asked by " + callerName(request)) { buf, len ->
                var off = 0
                val max = callback.maxBufferSize
                var good = true
                while (off < len && good) {
                    val n = minOf(max, len - off)
                    good = callback.audioAvailable(buf, off, n) == TextToSpeech.SUCCESS
                    off += n
                }
                good
            }
            if (r.completed) callback.done()
            // if it was stopped the framework already knows; no more calls are needed
        } catch (e: Throwable) {
            AppLog.error("onSynthesizeText", e)
            callback.error()
        }
    }

    // ----- voice list (Android 5+ apps and screen readers can pick a voice by name)

    override fun onGetVoices(): List<AndroidVoice> {
        val out = ArrayList<AndroidVoice>()
        for (v in Voices.all) {
            if (v.lang !in core.prefs.enabledLangs) continue
            out.add(AndroidVoice(v.id, Langs.get(v.lang).locale, AndroidVoice.QUALITY_VERY_HIGH,
                AndroidVoice.LATENCY_NORMAL, false, emptySet()))
        }
        return out
    }

    override fun onIsValidVoiceName(name: String?): Int =
        if (name != null && Voices.byId(name) != null) TextToSpeech.SUCCESS else TextToSpeech.ERROR

    override fun onLoadVoice(name: String?): Int {
        val v = Voices.byId(name ?: return TextToSpeech.ERROR) ?: return TextToSpeech.ERROR
        core.prefs.setVoice(v.lang, v.id)
        currentLang = v.lang
        return TextToSpeech.SUCCESS
    }

    override fun onGetDefaultVoiceNameFor(lang: String?, country: String?, variant: String?): String? {
        val l = Langs.fromTag(lang) ?: return null
        return core.prefs.voiceFor(l.code)
    }
}
