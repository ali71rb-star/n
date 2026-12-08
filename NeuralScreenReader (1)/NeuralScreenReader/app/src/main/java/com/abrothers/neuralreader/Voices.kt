package com.abrothers.neuralreader

import java.util.Locale

data class Lang(val code: String, val name: String, val locale: Locale, val sample: String)

object Langs {
    val all = listOf(
        Lang("ur", "Urdu", Locale("ur", "PK"), "یہ اردو آواز کا ٹیسٹ ہے۔ نمبر 1234 ہے۔"),
        Lang("en", "English", Locale.US, "This is a test of the English voice. The number is 1234."),
        Lang("hi", "Hindi", Locale("hi", "IN"), "यह हिंदी आवाज़ का परीक्षण है। संख्या 1234 है।"),
        Lang("ar", "Arabic", Locale("ar", "SA"), "هذا اختبار للصوت العربي. الرقم 1234.")
    )

    fun get(code: String): Lang = all.firstOrNull { it.code == code } ?: all[1]
}

/** Where a neural voice pack can be downloaded from. The first source that works is used. */
sealed class Source {
    /** A .tar.bz2 archive (model.onnx / *.onnx, tokens.txt, optional espeak-ng-data folder). */
    class Archive(val url: String) : Source()

    /** Plain files that are put next to each other (model.onnx + tokens.txt). */
    class Files(val urls: List<String>) : Source()
}

data class Voice(
    val id: String,
    val lang: String,
    val label: String,
    val sizeMb: Int = 0,
    val system: Boolean = false,
    val sources: List<Source> = emptyList()
)

object Voices {
    private const val GH = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/"
    private const val HF = "https://huggingface.co/willwade/mms-tts-multilingual-models-onnx/resolve/main/"

    private fun mms(code: String) = listOf(
        Source.Archive(GH + "vits-mms-$code.tar.bz2"),
        Source.Files(listOf(HF + "$code/model.onnx", HF + "$code/tokens.txt"))
    )

    val all: List<Voice> = listOf(
        // ---- Urdu ----
        Voice("sys_ur", "ur", "Phone's own TTS (Urdu)", system = true),
        Voice("ur_mms", "ur", "Urdu neural (MMS)", 115, sources = mms("urd-script_arabic")),
        // ---- English ----
        Voice("sys_en", "en", "Phone's own TTS (English)", system = true),
        Voice("en_amy", "en", "Amy - US female (neural)", 65,
            sources = listOf(Source.Archive(GH + "vits-piper-en_US-amy-medium.tar.bz2"))),
        Voice("en_lessac", "en", "Lessac - US female (neural)", 65,
            sources = listOf(Source.Archive(GH + "vits-piper-en_US-lessac-medium.tar.bz2"))),
        Voice("en_ryan", "en", "Ryan - US male (neural)", 65,
            sources = listOf(Source.Archive(GH + "vits-piper-en_US-ryan-medium.tar.bz2"))),
        // ---- Hindi ----
        Voice("sys_hi", "hi", "Phone's own TTS (Hindi)", system = true),
        Voice("hi_mms", "hi", "Hindi neural (MMS)", 115, sources = mms("hin")),
        // ---- Arabic ----
        Voice("sys_ar", "ar", "Phone's own TTS (Arabic)", system = true),
        Voice("ar_kareem", "ar", "Kareem - male (neural)", 65,
            sources = listOf(Source.Archive(GH + "vits-piper-ar_JO-kareem-medium.tar.bz2"))),
        Voice("ar_mms", "ar", "Arabic neural (MMS)", 115, sources = mms("ara"))
    )

    fun byId(id: String): Voice? = all.firstOrNull { it.id == id }
    fun defaultId(lang: String) = "sys_$lang"
    fun forLang(lang: String) = all.filter { it.lang == lang }
}
