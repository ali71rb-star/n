package com.abrothers.neuralreader

import java.util.Locale

data class Lang(
    val code: String, val name: String, val locale: Locale,
    val iso3: String, val country3: String, val sample: String
)

object Langs {
    val all = listOf(
        Lang("ur", "Urdu", Locale("ur", "PK"), "urd", "PAK", "یہ اردو آواز کا ٹیسٹ ہے۔ نمبر 1234 ہے۔"),
        Lang("en", "English", Locale.US, "eng", "USA", "This is a test of the English voice. The number is 1234."),
        Lang("hi", "Hindi", Locale("hi", "IN"), "hin", "IND", "यह हिंदी आवाज़ का परीक्षण है। संख्या 1234 है।"),
        Lang("ar", "Arabic", Locale("ar", "SA"), "ara", "SAU", "هذا اختبار للصوت العربي. الرقم 1234.")
    )

    fun get(code: String): Lang = all.firstOrNull { it.code == code } ?: all[1]

    /** Accepts "en", "eng", "ENG", "urd", "ur", "hin", "ara" ... */
    fun fromTag(tag: String?): Lang? {
        if (tag.isNullOrEmpty()) return null
        val t = tag.lowercase()
        return all.firstOrNull { it.code == t || it.iso3 == t }
    }
}

/** Where an optional (not bundled) voice pack can be downloaded from. */
sealed class Source {
    class Archive(val url: String) : Source()
    /** Separate files (model, voices, tokens) downloaded one after the other into one folder. */
    class Files(val urls: List<String>) : Source()
}

enum class Kind { VITS, KOKORO, NAWA }

data class Voice(
    val id: String,
    val lang: String,
    val name: String,            // only the person's name, shown in the lists
    val pack: String,            // folder name; several voices can share one pack
    val kind: Kind,
    val sid: Int = 0,            // speaker number inside the pack
    val bundled: Boolean = false,  // true = inside the APK, nothing to download
    val sizeMb: Int = 0,
    val sources: List<Source> = emptyList(),
    val sampleUrl: String? = null  // sample to stream before downloading
)

object Voices {
    private const val GH = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/"
    private const val NABRA = "https://huggingface.co/Aziiizco/nabra-saudi-7m-sherpa-onnx/resolve/main/"
    private const val PIPER = "https://huggingface.co/rhasspy/piper-voices/resolve/main/"

    private fun piper(name: String) = listOf(Source.Archive(GH + "vits-piper-$name.tar.bz2"))
    private val kokoroSources = listOf(Source.Archive(GH + "kokoro-en-v0_19.tar.bz2"))

    private fun kokoro(id: String, name: String, sid: Int) =
        Voice(id, "en", name, "kokoro_en_v0_19", Kind.KOKORO, sid, false, 330, kokoroSources)

    /** Packs inside the APK. build.gradle.kts downloads and unpacks the same list at build time. */
    val all: List<Voice> = listOf(
        // ---- English ----
        kokoro("en_sara", "Sara", 3),
        Voice("en_amy", "en", "Amy", "piper_en_amy", Kind.VITS, 0, false, 65, piper("en_US-amy-medium"),
            PIPER + "en/en_US/amy/medium/samples/speaker_0.mp3"),
        Voice("en_ryan", "en", "Ryan", "piper_en_ryan", Kind.VITS, 0, false, 65, piper("en_US-ryan-medium"),
            PIPER + "en/en_US/ryan/medium/samples/speaker_0.mp3"),
        // ---- Urdu ----
        // Nawa-TTS (MIT licence): tiny, fast, inside the APK. Fasih is optional now (download).
        Voice("ur_ayesha", "ur", "Ayesha", "nawa_ur", Kind.NAWA, 0, bundled = true),
        Voice("ur_bilal", "ur", "Bilal", "nawa_ur", Kind.NAWA, 1, bundled = true),
        Voice("ur_fasih", "ur", "Fasih", "piper_ur_fasih", Kind.VITS, 0, false, 64, piper("ur_PK-fasih-medium")),
        // ---- Hindi ----
        Voice("hi_priyamvada", "hi", "Priyamvada", "piper_hi_priyamvada", Kind.VITS, 0, false, 65, piper("hi_IN-priyamvada-medium"),
            PIPER + "hi/hi_IN/priyamvada/medium/samples/speaker_0.mp3"),
        Voice("hi_pratham", "hi", "Pratham", "piper_hi_pratham", Kind.VITS, 0, false, 65, piper("hi_IN-pratham-medium"),
            PIPER + "hi/hi_IN/pratham/medium/samples/speaker_0.mp3"),
        Voice("hi_rohan", "hi", "Rohan", "piper_hi_rohan", Kind.VITS, 0, false, 65, piper("hi_IN-rohan-medium"),
            PIPER + "hi/hi_IN/rohan/medium/samples/speaker_0.mp3"),
        // ---- Arabic ----
        Voice("ar_kareem", "ar", "Kareem", "piper_ar_kareem", Kind.VITS, 0, false, 65, piper("ar_JO-kareem-medium"),
            PIPER + "ar/ar_JO/kareem/medium/samples/speaker_0.mp3"),
        Voice("ar_dii", "ar", "Noor", "piper_ar_dii", Kind.VITS, 0, false, 64, piper("ar_JO-SA_dii-high")),
        Voice("ar_miro", "ar", "Sahar", "piper_ar_miro", Kind.VITS, 0, false, 64, piper("ar_JO-SA_miro-high")),
        Voice("ar_miro2", "ar", "Rahat", "piper_ar_miro2", Kind.VITS, 0, false, 64, piper("ar_JO-SA_miro_V2-high")),
        Voice("ar_nabra7", "ar", "Zainab", "nabra_saudi_7m", Kind.KOKORO, 0, false, 32, listOf(Source.Files(listOf(
            NABRA + "model.onnx", NABRA + "voices.bin", NABRA + "tokens.txt"))))
    )

    fun byId(id: String): Voice? = all.firstOrNull { it.id == id }
    fun defaultId(lang: String) = when (lang) {
        "en" -> "en_amy"; "ur" -> "ur_ayesha"; "hi" -> "hi_priyamvada"; else -> "ar_kareem"
    }
    /** A voice that is inside the APK, used while the chosen voice is not downloaded yet. */
    fun fallback(lang: String): Voice? = all.firstOrNull { it.lang == lang && it.bundled }
    /** All voices that come in the same download pack. */
    fun packVoices(v: Voice): List<Voice> = all.filter { it.pack == v.pack }

    /** For example: "English voice pack: Sara, Bella, Nicole". */
    fun packTitle(v: Voice): String =
        Langs.get(v.lang).name + " voice pack: " + packVoices(v).joinToString(", ") { it.name }

    fun forLang(lang: String) = all.filter { it.lang == lang }
}
