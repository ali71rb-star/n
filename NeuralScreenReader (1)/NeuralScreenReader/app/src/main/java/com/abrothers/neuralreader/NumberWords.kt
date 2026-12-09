package com.abrothers.neuralreader

/** Turns digits into words, so neural voices that cannot read digits (MMS) still speak numbers. */
object NumberWords {
    private val enOnes = ("zero one two three four five six seven eight nine ten eleven twelve thirteen " +
        "fourteen fifteen sixteen seventeen eighteen nineteen").split(" ")
    private val enTens = "_ _ twenty thirty forty fifty sixty seventy eighty ninety".split(" ")

    // 0..99
    private val ur = ("صفر ایک دو تین چار پانچ چھ سات آٹھ نو " +
        "دس گیارہ بارہ تیرہ چودہ پندرہ سولہ سترہ اٹھارہ انیس بیس " +
        "اکیس بائیس تئیس چوبیس پچیس چھبیس ستائیس اٹھائیس انتیس تیس " +
        "اکتیس بتیس تینتیس چونتیس پینتیس چھتیس سینتیس اڑتیس انتالیس چالیس " +
        "اکتالیس بیالیس تینتالیس چوالیس پینتالیس چھیالیس سینتالیس اڑتالیس انچاس پچاس " +
        "اکیاون باون تریپن چون پچپن چھپن ستاون اٹھاون انسٹھ ساٹھ " +
        "اکسٹھ باسٹھ تریسٹھ چونسٹھ پینسٹھ چھیاسٹھ سڑسٹھ اڑسٹھ انہتر ستر " +
        "اکہتر بہتر تہتر چوہتر پچھتر چھہتر ستتر اٹھہتر اناسی اسی " +
        "اکیاسی بیاسی تراسی چوراسی پچاسی چھیاسی ستاسی اٹھاسی نواسی نوے " +
        "اکیانوے بانوے ترانوے چورانوے پچانوے چھیانوے ستانوے اٹھانوے ننانوے").split(" ")

    private val hi = ("शून्य एक दो तीन चार पाँच छह सात आठ नौ " +
        "दस ग्यारह बारह तेरह चौदह पंद्रह सोलह सत्रह अठारह उन्नीस बीस " +
        "इक्कीस बाईस तेईस चौबीस पच्चीस छब्बीस सत्ताईस अट्ठाईस उनतीस तीस " +
        "इकतीस बत्तीस तैंतीस चौंतीस पैंतीस छत्तीस सैंतीस अड़तीस उनतालीस चालीस " +
        "इकतालीस बयालीस तैंतालीस चौवालीस पैंतालीस छियालीस सैंतालीस अड़तालीस उनचास पचास " +
        "इक्यावन बावन तिरपन चौवन पचपन छप्पन सत्तावन अट्ठावन उनसठ साठ " +
        "इकसठ बासठ तिरसठ चौंसठ पैंसठ छियासठ सड़सठ अड़सठ उनहत्तर सत्तर " +
        "इकहत्तर बहत्तर तिहत्तर चौहत्तर पचहत्तर छिहत्तर सतहत्तर अठहत्तर उन्यासी अस्सी " +
        "इक्यासी बयासी तिरासी चौरासी पचासी छियासी सत्तासी अट्ठासी नवासी नब्बे " +
        "इक्यानवे बानवे तिरानवे चौरानवे पचानवे छियानवे सत्तानवे अट्ठानवे निन्यानवे").split(" ")

    fun supports(lang: String) = lang == "en" || lang == "ur" || lang == "hi"

    /** [raw] looks like 1234 or 1,234.56. Languages other than en/ur/hi are spoken in English words. */
    fun say(raw: String, lang: String): String {
        val l = if (supports(lang)) lang else "en"
        val cleaned = raw.replace(",", "")
        val ip = cleaned.substringBefore('.')
        val fp = if ('.' in cleaned) cleaned.substringAfter('.').filter { it in '0'..'9' } else ""
        val sb = StringBuilder(intWords(ip.filter { it in '0'..'9' }, l))
        if (fp.isNotEmpty()) {
            sb.append(' ').append(when (l) { "ur" -> "اعشاریہ"; "hi" -> "दशमलव"; else -> "point" })
            for (c in fp) sb.append(' ').append(digitWord(c - '0', l))
        }
        return sb.toString().trim()
    }

    private fun digitWord(d: Int, lang: String): String = when (lang) {
        "ur" -> ur[d]
        "hi" -> hi[d]
        else -> enOnes[d]
    }

    private fun intWords(digits: String, lang: String): String {
        if (digits.isEmpty()) return ""
        // Long numbers, phone numbers and numbers with leading zeros are read digit by digit.
        if (digits.length > 9 || (digits.length > 1 && digits[0] == '0')) {
            return digits.map { digitWord(it - '0', lang) }.joinToString(" ")
        }
        val n = digits.toInt()
        return when (lang) {
            "ur" -> indian(n, ur, "سو", "ہزار", "لاکھ", "کروڑ")
            "hi" -> indian(n, hi, "सौ", "हज़ार", "लाख", "करोड़")
            else -> english(n)
        }
    }

    private fun enBelow1000(n: Int): String {
        val parts = ArrayList<String>()
        val h = n / 100
        val r = n % 100
        if (h > 0) parts.add(enOnes[h] + " hundred")
        if (r > 0) {
            if (r < 20) parts.add(enOnes[r])
            else parts.add(enTens[r / 10] + if (r % 10 > 0) " " + enOnes[r % 10] else "")
        }
        return parts.joinToString(" ")
    }

    private fun english(n: Int): String {
        if (n == 0) return "zero"
        val parts = ArrayList<String>()
        val million = n / 1_000_000
        val thousand = (n / 1000) % 1000
        val rest = n % 1000
        if (million > 0) parts.add(enBelow1000(million) + " million")
        if (thousand > 0) parts.add(enBelow1000(thousand) + " thousand")
        if (rest > 0) parts.add(enBelow1000(rest))
        return parts.joinToString(" ")
    }

    private fun indian(n: Int, t: List<String>, sau: String, hazar: String, lakh: String, crore: String): String {
        if (n == 0) return t[0]
        var x = n
        val cr = x / 10_000_000; x %= 10_000_000
        val lk = x / 100_000; x %= 100_000
        val hz = x / 1000; x %= 1000
        val sa = x / 100
        val rest = x % 100
        val parts = ArrayList<String>()
        if (cr > 0) parts.add(t[cr] + " " + crore)
        if (lk > 0) parts.add(t[lk] + " " + lakh)
        if (hz > 0) parts.add(t[hz] + " " + hazar)
        if (sa > 0) parts.add(t[sa] + " " + sau)
        if (rest > 0) parts.add(t[rest])
        return parts.joinToString(" ")
    }
}
