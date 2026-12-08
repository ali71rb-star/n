package com.abrothers.neuralreader

import android.content.Context

class Prefs(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("neural_reader", Context.MODE_PRIVATE)

    /** Languages the engine speaks. Text in any other language is skipped. */
    var enabledLangs: Set<String>
        get() = HashSet(p.getStringSet("langs", setOf("en", "ur")) ?: setOf("en", "ur"))
        set(v) { p.edit().putStringSet("langs", HashSet(v)).apply() }

    fun voiceFor(lang: String): String {
        val id = p.getString("voice_$lang", null)
        return if (id != null && Voices.byId(id)?.lang == lang) id else Voices.defaultId(lang)
    }

    fun setVoice(lang: String, id: String) { p.edit().putString("voice_$lang", id).apply() }

    var speed: Float
        get() = p.getFloat("speed", 1.0f)
        set(v) { p.edit().putFloat("speed", v).apply() }

    var pitch: Float
        get() = p.getFloat("pitch", 1.0f)
        set(v) { p.edit().putFloat("pitch", v).apply() }

    var volume: Float
        get() = p.getFloat("volume", 1.0f)
        set(v) { p.edit().putFloat("volume", v).apply() }

    /** 0 = none, 1 = some, 2 = all */
    var punctuation: Int
        get() = p.getInt("punct", 1)
        set(v) { p.edit().putInt("punct", v).apply() }

    var readEmoji: Boolean
        get() = p.getBoolean("emoji", true)
        set(v) { p.edit().putBoolean("emoji", v).apply() }

    /** "auto" (same language as the nearby text) or en / ur / hi */
    var numbersLang: String
        get() = p.getString("numbers", "auto") ?: "auto"
        set(v) { p.edit().putString("numbers", v).apply() }

    var firstRunDone: Boolean
        get() = p.getBoolean("firstRunDone", false)
        set(v) { p.edit().putBoolean("firstRunDone", v).apply() }
}
