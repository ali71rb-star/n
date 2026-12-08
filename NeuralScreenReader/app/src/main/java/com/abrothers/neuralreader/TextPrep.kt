package com.abrothers.neuralreader

/** One piece of text that is spoken by one language's voice. */
data class Seg(val lang: String, val text: String)

/**
 * Cleans the text and cuts it into pieces by script (Latin = English, Arabic script = Urdu or Arabic,
 * Devanagari = Hindi), so every piece is read by the voice chosen for its language.
 * Digits become words and are read by the "Numbers Voice". Emoji and punctuation follow the settings.
 */
object TextPrep {
    private const val EN = 0
    private const val AR = 1   // Arabic script (Urdu or Arabic, decided later)
    private const val HI = 2
    private const val NUM = 3
    private const val EMOJI = 4

    private class Run(val kind: Int, val sb: StringBuilder = StringBuilder(), var lang: String = "")

    // Letters that exist in Urdu but not in Arabic.
    private const val URDU_ONLY = "ٹڈڑںےھہۃگچپژکیۓۂ۔"

    fun segments(raw: String, prefs: Prefs): List<Seg> {
        val enabled = prefs.enabledLangs
        val text = normalize(raw)
        val runs = ArrayList<Run>()
        var pending = StringBuilder()   // spaces / punctuation waiting for the next run
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val n = Character.charCount(cp)
            val c = text[i]
            when {
                isInvisible(cp) -> { }
                isDigit(c) -> {
                    var j = i
                    val sb = StringBuilder()
                    while (j < text.length) {
                        val d = text[j]
                        if (isDigit(d)) { sb.append(d); j++ }
                        else if ((d == '.' || d == ',') && sb.isNotEmpty() && j + 1 < text.length && isDigit(text[j + 1])) { sb.append(d); j++ }
                        else break
                    }
                    runs.add(Run(NUM, sb))
                    pending = StringBuilder()
                    i = j
                    continue
                }
                isEmoji(cp) -> {
                    if (prefs.readEmoji) {
                        val name = try { Character.getName(cp) } catch (_: Throwable) { null }
                        if (!name.isNullOrBlank()) runs.add(Run(EMOJI, StringBuilder(name.lowercase().replace('_', ' '))))
                    }
                    pending = StringBuilder()
                }
                Character.isLetter(cp) -> {
                    val kind = when (Character.UnicodeScript.of(cp)) {
                        Character.UnicodeScript.LATIN -> EN
                        Character.UnicodeScript.ARABIC -> AR
                        Character.UnicodeScript.DEVANAGARI -> HI
                        else -> -1
                    }
                    if (kind >= 0) {
                        val last = runs.lastOrNull()
                        val run = if (last != null && last.kind == kind) last else Run(kind).also { runs.add(it) }
                        if (pending.isNotEmpty()) { run.sb.append(pending); pending = StringBuilder() }
                        run.sb.appendCodePoint(cp)
                    }
                }
                Character.getType(cp) == Character.NON_SPACING_MARK.toInt() ||
                    Character.getType(cp) == Character.COMBINING_SPACING_MARK.toInt() -> {
                    val last = runs.lastOrNull()
                    if (last != null && pending.isEmpty() && last.kind != NUM && last.kind != EMOJI) last.sb.appendCodePoint(cp)
                }
                else -> pending.appendCodePoint(cp)   // spaces and punctuation
            }
            i += n
        }
        // trailing punctuation stays with the last text run
        val lastRun = runs.lastOrNull()
        if (pending.isNotEmpty() && lastRun != null && lastRun.kind != NUM && lastRun.kind != EMOJI) lastRun.sb.append(pending)

        // decide the language of every text run
        val hasUr = "ur" in enabled
        val hasAr = "ar" in enabled
        for (r in runs) {
            r.lang = when (r.kind) {
                EN -> "en"
                HI -> "hi"
                AR -> {
                    val urSpecific = r.sb.any { it in URDU_ONLY }
                    when {
                        urSpecific && hasUr -> "ur"
                        hasUr && !hasAr -> "ur"
                        hasAr -> "ar"
                        else -> "ur"
                    }
                }
                EMOJI -> "en"
                else -> ""
            }
        }
        // numbers: use the Numbers Voice, or the language of the nearby text
        val fallbackNum = listOf("en", "ur", "hi").firstOrNull { it in enabled } ?: "en"
        for ((idx, r) in runs.withIndex()) {
            if (r.kind != NUM) continue
            val setting = prefs.numbersLang
            r.lang = if (setting != "auto" && setting in enabled) setting else {
                val prev = runs.subList(0, idx).lastOrNull { it.kind != NUM && it.kind != EMOJI }
                val next = runs.subList(idx + 1, runs.size).firstOrNull { it.kind != NUM && it.kind != EMOJI }
                val near = (prev ?: next)?.lang
                if (near != null && near in enabled && NumberWords.supports(near)) near else fallbackNum
            }
        }

        val level = prefs.punctuation
        val out = ArrayList<Seg>()
        for (r in runs) {
            if (r.lang !in enabled) continue
            val spoken = when (r.kind) {
                NUM -> NumberWords.say(r.sb.toString(), r.lang)
                EMOJI -> r.sb.toString()
                else -> Punctuation.apply(r.sb.toString(), r.lang, level)
            }
            if (spoken.none { Character.isLetterOrDigit(it) }) continue
            val prev = out.lastOrNull()
            if (prev != null && prev.lang == r.lang) out[out.size - 1] = Seg(r.lang, prev.text + " " + spoken.trim())
            else out.add(Seg(r.lang, spoken.trim()))
        }
        return out
    }

    private fun isDigit(c: Char) = c in '0'..'9'

    private fun isInvisible(cp: Int) = cp == 0x200B || cp == 0x200C || cp == 0x200D || cp == 0x200E ||
        cp == 0x200F || cp == 0x061C || cp == 0xFE0E || cp == 0xFE0F || cp == 0x00AD || cp == 0xFEFF ||
        cp in 0x1F3FB..0x1F3FF || cp in 0x202A..0x202E || cp in 0x2066..0x2069

    private fun isEmoji(cp: Int): Boolean =
        cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF || cp in 0x2300..0x23FF ||
            cp == 0x2B50 || cp == 0x2B55

    /** Arabic-Indic, Persian/Urdu and Devanagari digits become ordinary digits. */
    private fun normalize(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            when (ch) {
                in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                in '०'..'९' -> sb.append('0' + (ch - '०'))
                ' ', ' ', ' ' -> sb.append(' ')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
