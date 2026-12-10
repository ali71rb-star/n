package com.abrothers.neuralreader

/** Speaks punctuation marks and symbols by name, depending on the Punctuation setting. */
object Punctuation {
    // canonical key for every supported character
    private val keys: Map<Char, String> = buildMap {
        put('.', "dot"); put('۔', "dot"); put('।', "dot"); put('…', "dot")
        put(',', "comma"); put('،', "comma")
        put('?', "question"); put('؟', "question")
        put('!', "exclaim")
        put(':', "colon")
        put(';', "semicolon"); put('؛', "semicolon")
        put('-', "dash"); put('–', "dash"); put('—', "dash")
        put('(', "lparen"); put(')', "rparen")
        put('[', "lbracket"); put(']', "rbracket")
        put('{', "lbrace"); put('}', "rbrace")
        put('"', "quote"); put('“', "quote"); put('”', "quote"); put('«', "quote"); put('»', "quote")
        put('\'', "apostrophe"); put('’', "apostrophe"); put('‘', "apostrophe")
        put('/', "slash"); put('\\', "backslash")
        put('@', "at"); put('#', "hash"); put('%', "percent"); put('&', "and")
        put('*', "star"); put('+', "plus"); put('=', "equals"); put('_', "underscore")
        put('<', "less"); put('>', "greater"); put('~', "tilde"); put('^', "caret"); put('|', "pipe")
        put('$', "dollar")
    }

    // Marks that are always kept as they are (they make natural pauses) unless level = All.
    private val sentence = setOf("dot", "comma", "question", "exclaim", "colon", "semicolon")
    // Symbols spoken at level Some and All.
    private val symbols = setOf("at", "hash", "percent", "and", "star", "plus", "equals", "underscore",
        "slash", "backslash", "less", "greater", "tilde", "caret", "pipe", "dollar")

    private fun table(s: String): Map<String, String> =
        s.split(";").associate { val (k, v) = it.trim().split("=", limit = 2); k to v }

    private val en = table("dot=dot;comma=comma;question=question mark;exclaim=exclamation mark;colon=colon;" +
        "semicolon=semicolon;dash=dash;lparen=open bracket;rparen=close bracket;lbracket=open square bracket;" +
        "rbracket=close square bracket;lbrace=open brace;rbrace=close brace;quote=quote;apostrophe=apostrophe;" +
        "slash=slash;backslash=backslash;at=at;hash=hash;percent=percent;and=and;star=star;plus=plus;" +
        "equals=equals;underscore=underscore;less=less than;greater=greater than;tilde=tilde;caret=caret;" +
        "pipe=pipe;dollar=dollar")
    private val ur = table("dot=فل اسٹاپ;comma=کوما;question=سوالیہ نشان;exclaim=فجائیہ نشان;colon=کولن;" +
        "semicolon=سیمی کولن;dash=ڈیش;lparen=قوسین کھلا;rparen=قوسین بند;lbracket=چوکور قوسین کھلا;" +
        "rbracket=چوکور قوسین بند;lbrace=بریس کھلا;rbrace=بریس بند;quote=اقتباس;apostrophe=اپوسٹروفی;" +
        "slash=سلیش;backslash=بیک سلیش;at=ایٹ;hash=ہیش;percent=فیصد;and=اینڈ;star=اسٹار;plus=پلس;" +
        "equals=برابر;underscore=انڈر اسکور;less=سے کم;greater=سے زیادہ;tilde=ٹلڈا;caret=کیرٹ;pipe=پائپ;dollar=ڈالر")
    private val hi = table("dot=पूर्ण विराम;comma=अल्पविराम;question=प्रश्नवाचक चिह्न;exclaim=विस्मयादिबोधक चिह्न;colon=कोलन;" +
        "semicolon=अर्धविराम;dash=डैश;lparen=कोष्ठक खुला;rparen=कोष्ठक बंद;lbracket=चौकोर कोष्ठक खुला;" +
        "rbracket=चौकोर कोष्ठक बंद;lbrace=ब्रेस खुला;rbrace=ब्रेस बंद;quote=उद्धरण;apostrophe=एपॉस्ट्रोफ़ी;" +
        "slash=स्लैश;backslash=बैकस्लैश;at=एट;hash=हैश;percent=प्रतिशत;and=एंड;star=स्टार;plus=प्लस;" +
        "equals=बराबर;underscore=अंडरस्कोर;less=से कम;greater=से ज़्यादा;tilde=टिल्डा;caret=कैरेट;pipe=पाइप;dollar=डॉलर")
    private val ar = table("dot=نقطة;comma=فاصلة;question=علامة استفهام;exclaim=علامة تعجب;colon=نقطتان;" +
        "semicolon=فاصلة منقوطة;dash=شرطة;lparen=قوس مفتوح;rparen=قوس مغلق;lbracket=قوس مربع مفتوح;" +
        "rbracket=قوس مربع مغلق;lbrace=قوس معقوف مفتوح;rbrace=قوس معقوف مغلق;quote=علامة اقتباس;apostrophe=فاصلة عليا;" +
        "slash=شرطة مائلة;backslash=شرطة مائلة عكسية;at=في;hash=هاش;percent=بالمئة;and=و;star=نجمة;plus=زائد;" +
        "equals=يساوي;underscore=شرطة سفلية;less=أقل من;greater=أكبر من;tilde=تيلدا;caret=علامة الإقحام;pipe=خط عمودي;dollar=دولار")

    private fun names(lang: String) = when (lang) { "ur" -> ur; "hi" -> hi; "ar" -> ar; else -> en }

    /** level 0 = none, 1 = some, 2 = all */
    fun apply(text: String, lang: String, level: Int): String {
        val names = names(lang)
        val sb = StringBuilder(text.length + 16)
        for (ch in text) {
            val key = keys[ch]
            if (key == null) { sb.append(ch); continue }
            val speak = when (level) {
                0 -> false
                1 -> key in symbols
                else -> true
            }
            when {
                speak -> sb.append(' ').append(names[key] ?: "").append(' ')
                key in sentence -> sb.append(ch)   // natural pause
                else -> sb.append(' ')
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }
}
