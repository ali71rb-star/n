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

/** Where a voice pack can be downloaded from. The first source that works is used. */
sealed class Source {
    /** A .tar.bz2 archive. */
    class Archive(val url: String) : Source()
    /** Plain files that are put next to each other. */
    class Files(val urls: List<String>) : Source()
}

enum class Kind { VITS, KOKORO }

data class Voice(
    val id: String,
    val lang: String,
    val label: String,
    val sizeMb: Int,
    val pack: String,            // folder name; several voices can share one downloaded pack
    val kind: Kind,
    val sid: Int = 0,            // speaker number inside the pack
    val sources: List<Source>
)

object Voices {
    private const val GH = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/"
    private const val HF = "https://huggingface.co/willwade/mms-tts-multilingual-models-onnx/resolve/main/"

    private fun mms(code: String) = listOf(
        Source.Files(listOf(HF + "$code/model.onnx", HF + "$code/tokens.txt")),
        Source.Archive(GH + "vits-mms-$code.tar.bz2")
    )

    private fun piper(name: String) = listOf(Source.Archive(GH + "vits-piper-$name.tar.bz2"))

    private val kokoroSources = listOf(Source.Archive(GH + "kokoro-en-v0_19.tar.bz2"))

    private fun kokoro(id: String, label: String, sid: Int) =
        Voice(id, "en", label, 330, "kokoro_en_v0_19", Kind.KOKORO, sid, kokoroSources)

    val all: List<Voice> = listOf(
        // ---- English ----
        kokoro("en_sara", "Sara - US female (Kokoro af_sarah, neural)", 3),
        kokoro("en_bella", "Bella - US female (Kokoro)", 1),
        kokoro("en_nicole", "Nicole - US female (Kokoro)", 2),
        kokoro("en_sky", "Sky - US female (Kokoro)", 4),
        kokoro("en_adam", "Adam - US male (Kokoro)", 5),
        kokoro("en_michael", "Michael - US male (Kokoro)", 6),
        kokoro("en_emma", "Emma - UK female (Kokoro)", 7),
        kokoro("en_george", "George - UK male (Kokoro)", 9),
        Voice("en_amy", "en", "Amy - US female (Piper, small)", 65, "piper_en_amy", Kind.VITS, 0, piper("en_US-amy-medium")),
        Voice("en_ryan", "en", "Ryan - US male (Piper, small)", 65, "piper_en_ryan", Kind.VITS, 0, piper("en_US-ryan-medium")),
        // ---- Urdu ----
        Voice("ur_mms", "ur", "Urdu (MMS neural)", 115, "mms_urd", Kind.VITS, 0, mms("urd-script_arabic")),
        // ---- Hindi ----
        Voice("hi_mms", "hi", "Hindi (MMS neural)", 115, "mms_hin", Kind.VITS, 0, mms("hin")),
        // ---- Arabic ----
        Voice("ar_kareem", "ar", "Kareem - male (Piper neural)", 65, "piper_ar_kareem", Kind.VITS, 0, piper("ar_JO-kareem-medium")),
        Voice("ar_mms", "ar", "Arabic (MMS neural)", 115, "mms_ara", Kind.VITS, 0, mms("ara"))
    )

    fun byId(id: String): Voice? = all.firstOrNull { it.id == id }
    fun defaultId(lang: String) = when (lang) {
        "en" -> "en_sara"; "ur" -> "ur_mms"; "hi" -> "hi_mms"; else -> "ar_kareem"
    }
    fun forLang(lang: String) = all.filter { it.lang == lang }
}
