package app.deskbuddy

import java.text.Normalizer

/*
 * Text preparation for Kubo's Kokoro voice. The engine's own front end only reads whole words from its
 * dictionary and silently skips everything else, so DeskBuddy turns text into phonemes itself:
 * numbers become words, words come from the dictionary (with plural, past-tense and -ing endings
 * added by rule), compounds are split, and unknown names get a spelling-based guess.
 */

private val ONES = arrayOf(
    "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
    "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
)
private val TENS = arrayOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
private val SCALES = listOf(
    1_000_000_000_000L to "trillion", 1_000_000_000L to "billion", 1_000_000L to "million", 1_000L to "thousand",
)

/** 21 -> "twenty one", 1905 -> "one thousand nine hundred five" (American style, no "and"). */
fun numberToWords(n: Long): String {
    if (n < 0) return "minus " + numberToWords(-n)
    if (n < 20) return ONES[n.toInt()]
    if (n < 100) return TENS[(n / 10).toInt()] + if (n % 10 != 0L) " " + ONES[(n % 10).toInt()] else ""
    if (n < 1000) return ONES[(n / 100).toInt()] + " hundred" + if (n % 100 != 0L) " " + numberToWords(n % 100) else ""
    for ((scale, name) in SCALES) {
        if (n >= scale) return numberToWords(n / scale) + " " + name + if (n % scale != 0L) " " + numberToWords(n % scale) else ""
    }
    error("unreachable")
}

/** 1 -> "first", 22 -> "twenty second", 40 -> "fortieth". */
fun ordinalToWords(n: Long): String {
    val words = numberToWords(n)
    val last = words.substringAfterLast(' ')
    val ord = when (last) {
        "one" -> "first"; "two" -> "second"; "three" -> "third"; "five" -> "fifth"
        "eight" -> "eighth"; "nine" -> "ninth"; "twelve" -> "twelfth"
        else -> if (last.endsWith("y")) last.dropLast(1) + "ieth" else last + "th"
    }
    return words.dropLast(last.length) + ord
}

private fun digitsToWords(d: String) = d.map { ONES[it - '0'] }.joinToString(" ")

private fun intWords(d: String) = if (d.length <= 15) numberToWords(d.toLong()) else digitsToWords(d)

private fun decimalWords(d: String): String {
    val parts = d.split('.')
    return if (parts.size == 2) intWords(parts[0]) + " point " + digitsToWords(parts[1]) else intWords(d)
}

private val NUM = "\\d+(?:\\.\\d+)?"

/** Rewrites digits, times, money, temperatures and symbols as words. */
fun normalizeForSpeech(text: String): String {
    var t = text.replace('’', '\'').replace(Regex("(?<=\\d),(?=\\d{3})"), "")
    t = Regex("\\b(\\d{1,2}):(\\d{2})(?:\\s*([aApP])\\.?\\s?[mM]\\.?(?![a-zA-Z]))?").replace(t) { m ->
        val h = m.groupValues[1].toLong()
        val min = m.groupValues[2].toInt()
        val minutes = when {
            min == 0 -> if (m.groupValues[3].isEmpty()) " o'clock" else ""
            min < 10 -> " oh " + ONES[min]
            else -> " " + numberToWords(min.toLong())
        }
        val half = m.groupValues[3].lowercase()
        // "p.m." at the end of a sentence also ends the sentence.
        val after = t.substring(m.range.last + 1)
        val stop = if (m.value.endsWith(".") && (after.isBlank() || Regex("^\\s+[A-Z]").containsMatchIn(after))) "." else ""
        numberToWords(h) + minutes + (if (half.isEmpty()) "" else " ${half.uppercase()}M") + stop // AM/PM are spelled out
    }
    t = Regex("([₹$])\\s?($NUM)(?:\\s?-?(crores?|cr|lakhs?|million|billion|trillion|bn|करो\\S+|लाख)(?![\\p{L}\\p{M}]))?").replace(t) { m ->
        val amount = m.groupValues[2]
        val unit = if (m.groupValues[1] == "₹") "rupee" else "dollar"
        val scale = when (val s = m.groupValues[3]) { "" -> ""; "cr" -> " crore"; "bn" -> " billion"; else -> " $s" } // "₹5 crore" is five crore rupees
        decimalWords(amount) + scale + " " + unit + if (amount == "1" && scale.isEmpty()) "" else "s"
    }
    t = Regex("(-?$NUM)\\s?°\\s?([CF](?![a-zA-Z]))?").replace(t) { m ->
        val scale = when (m.groupValues[2]) { "C" -> " Celsius"; "F" -> " Fahrenheit"; else -> "" }
        val v = m.groupValues[1]
        val words = if (v.startsWith("-")) "minus " + decimalWords(v.drop(1)) else decimalWords(v)
        words + (if (v == "1") " degree" else " degrees") + scale
    }
    t = Regex("($NUM)\\s?%").replace(t) { m -> decimalWords(m.groupValues[1]) + " percent" }
    t = Regex("\\b(\\d+)(st|nd|rd|th)\\b").replace(t) { m -> ordinalToWords(m.groupValues[1].toLong()) }
    t = Regex("(?<![\\w.])-(\\d)").replace(t) { m -> "minus " + m.groupValues[1] }
    t = Regex("\\d+\\.\\d+").replace(t) { m -> decimalWords(m.value) }
    t = Regex("\\d+").replace(t) { m -> " " + intWords(m.value) + " " }
    t = t.replace("&", " and ").replace("+", " plus ")
    return t.replace(Regex("[ \\t]+"), " ").replace(Regex(" (?=[,.!?;:])"), "").trim()
}

/** Phoneme symbols the voice model knows that count as vowels, for stress placement. */
private const val VOWELS = "aeiouæɑɐɒɔəɚɛɜɪʊʌᵻAIOWYQ"
private const val VOICELESS = "ptkfθ"
private const val SIBILANT = "szʃʒʧʤ"

private val LETTER_NAMES = mapOf(
    'a' to "ˈA", 'b' to "bˈi", 'c' to "sˈi", 'd' to "dˈi", 'e' to "ˈi", 'f' to "ˈɛf", 'g' to "ʤˈi",
    'h' to "ˈAʧ", 'i' to "ˈI", 'j' to "ʤˈA", 'k' to "kˈA", 'l' to "ˈɛl", 'm' to "ˈɛm", 'n' to "ˈɛn",
    'o' to "ˈO", 'p' to "pˈi", 'q' to "kjˈu", 'r' to "ˈɑɹ", 's' to "ˈɛs", 't' to "tˈi", 'u' to "jˈu",
    'v' to "vˈi", 'w' to "dˈʌbəljˌu", 'x' to "ˈɛks", 'y' to "wˈI", 'z' to "zˈi",
)

/** Spelling-to-sound rules for words not in the dictionary, mostly names. Longest match wins. */
private val GUESS_RULES = listOf(
    "tch" to "ʧ", "sch" to "sk", "chh" to "ʧ",
    "ch" to "ʧ", "sh" to "ʃ", "th" to "θ", "ph" to "f", "ck" to "k", "ng" to "ŋ", "qu" to "kw", "wh" to "w",
    "kh" to "k", "gh" to "ɡ", "bh" to "b", "dh" to "d", "jh" to "ʤ",
    "ee" to "i", "ea" to "i", "iy" to "i", "oo" to "u", "ai" to "I", "ay" to "A", "ei" to "A", "ey" to "A", "oa" to "O",
    "ou" to "W", "ow" to "W", "au" to "ɔ", "aw" to "ɔ", "oi" to "Y", "oy" to "Y", "ie" to "i", "ue" to "u",
    "a" to "ɑ", "b" to "b", "c" to "k", "d" to "d", "e" to "ɛ", "f" to "f", "g" to "ɡ", "h" to "h", "i" to "ɪ",
    "j" to "ʤ", "k" to "k", "l" to "l", "m" to "m", "n" to "n", "o" to "O", "p" to "p", "q" to "k", "r" to "ɹ",
    "s" to "s", "t" to "t", "u" to "ʊ", "v" to "v", "w" to "w", "x" to "ks", "y" to "j", "z" to "z",
)

/**
 * Joins sentences into pieces of up to [max] symbols. The voice mumbles or rushes a very short piece
 * on its own ("Whoa!" is four symbols), so short sentences go along with their neighbours.
 */
fun bundle(sentences: List<String>, max: Int = 200): List<String> {
    val out = mutableListOf<String>()
    var cur = ""
    for (s in sentences) {
        cur = when {
            cur.isEmpty() -> s
            cur.length + 1 + s.length <= max -> "$cur $s"
            else -> { out += cur; s }
        }
    }
    if (cur.isNotEmpty()) out += cur
    return out
}

/** Turns text into Kokoro phoneme strings, one per sentence. */
class Phonemizer(
    private val lexicon: Map<String, String>,
    /** Symbols the model knows; anything else is dropped. Null keeps everything (tests). */
    private val known: Set<Char>? = null,
) {

    fun sentences(text: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        fun flush() {
            val s = sb.toString().trim()
            if (s.any { it.isLetter() }) out += s
            sb.clear()
        }
        val tokens = TOKEN.findAll(normalizeForSpeech(text)).map { it.value }.toList()
        val phones = tokens.map { tok ->
            if (tok.equals(BUDDY_NAME, ignoreCase = true) || tok == BUDDY_NAME_HINDI) BUDDY_NAME_SOUND
            else if (tok[0].isLetter() || tok[0] == '\'' || Hindi.isHindi(tok)) {
                tok.split('-').filter { p -> p.any { it.isLetter() } }.joinToString(" ") { if (Hindi.isHindi(it)) Hindi.word(it) else word(it) }
            }
            else null
        }
        for ((i, tok) in tokens.withIndex()) {
            when {
                phones[i] != null -> {
                    // The next word, or null when a pause or the end comes first.
                    val next = (i + 1 until tokens.size).firstOrNull { !tokens[it].isBlank() }?.let { phones[it] }
                    val ph = inContext(tok, next) ?: phones[i]!!
                    if (ph.isNotEmpty()) {
                        if (sb.isNotEmpty() && !sb.endsWith(" ")) sb.append(' ')
                        sb.append(ph)
                    }
                }
                tok.isBlank() -> if (sb.isNotEmpty()) sb.append(' ')
                tok == "..." || tok in PUNCT -> {
                    val p = when (tok) { "-", "–" -> ","; "..." -> "…"; "।", "॥" -> "."; else -> tok }
                    while (sb.endsWith(" ")) sb.setLength(sb.length - 1)
                    if (sb.isNotEmpty()) sb.append(p)
                    if (p in ".!?…") flush()
                }
                else -> Unit // quotes, brackets and symbols are not spoken
            }
        }
        flush()
        return if (known == null) out else out.map { s -> s.filter { it in known } }
    }

    /**
     * Short words that sound different depending on what follows, as the voice's own text system says them:
     * "the" is "thee" only before a vowel, "a" is "uh" rather than the letter name, "to" softens.
     */
    private fun inContext(tok: String, next: String?): String? {
        val nextVowel = next?.firstOrNull { it != 'ˈ' && it != 'ˌ' }?.let { it in VOWELS }
        return when (tok) {
            "a", "A" -> "ɐ"
            "an", "An" -> "ɐn"
            "I" -> "ˌI"
            "the", "The" -> if (nextVowel == true) "ði" else "ðə"
            "to", "To" -> when (nextVowel) { null -> "tu"; true -> "tʊ"; false -> "tə" }
            else -> null
        }
    }

    /** Phonemes for one word, never empty. */
    fun word(raw: String): String {
        val w = Normalizer.normalize(raw.trim('\''), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "") // "Pogačar" as "Pogacar"
        val lower = w.lowercase()
        // Short all-caps words are initials: AM, TV, OK. Longer ones (NASA) are read as words when known.
        if (w.length in 2..3 && w.all { it.isUpperCase() }) return spell(lower)
        lexicon[lower]?.let { return it }
        if (w.length in 4..5 && w.all { it.isUpperCase() }) return spell(lower)
        return endings(lower) ?: compound(lower) ?: guess(lower)
    }

    private fun spell(w: String) = w.map { LETTER_NAMES[it] ?: "" }.joinToString(" ")

    /** Adds plural, possessive, past and -ing endings to a dictionary word. */
    private fun endings(w: String): String? {
        fun base(vararg candidates: String) = candidates.firstNotNullOfOrNull { lexicon[it] }
        if (w.endsWith("'s")) base(w.dropLast(2))?.let { return it + plural(it) }
        if (w.endsWith("s'")) base(w.dropLast(1))?.let { return it }
        if (w.endsWith("ies") && w.length > 4) base(w.dropLast(3) + "y")?.let { return it + "z" }
        if (w.endsWith("es") && w.length > 3) {
            val b = w.dropLast(2)
            if (b.endsWith("s") || b.endsWith("x") || b.endsWith("z") || b.endsWith("ch") || b.endsWith("sh")) {
                base(b)?.let { return it + "ᵻz" }
            }
        }
        if (w.endsWith("s") && !w.endsWith("ss") && w.length > 2) base(w.dropLast(1))?.let { return it + plural(it) }
        if (w.endsWith("ied") && w.length > 4) base(w.dropLast(3) + "y")?.let { return it + "d" }
        if (w.endsWith("ed") && w.length > 3) {
            val b = w.dropLast(2)
            base(b, w.dropLast(1), undouble(b))?.let { return it + past(it) }
        }
        if (w.endsWith("ing") && w.length > 4) {
            val b = w.dropLast(3)
            base(b, b + "e", undouble(b))?.let { return it + "ɪŋ" }
        }
        if (w.endsWith("ly") && w.length > 4) base(w.dropLast(2))?.let { return it + "li" }
        return null
    }

    private fun undouble(b: String) = if (b.length > 2 && b[b.length - 1] == b[b.length - 2]) b.dropLast(1) else b

    private fun plural(ph: String): String {
        val last = ph.lastOrNull { it.isLetter() } ?: return "z"
        return when { last in SIBILANT -> "ᵻz"; last in VOICELESS -> "s"; else -> "z" }
    }

    private fun past(ph: String): String {
        val last = ph.lastOrNull { it.isLetter() } ?: return "d"
        return when { last == 't' || last == 'd' -> "ᵻd"; last in VOICELESS || last in "sʃʧ" -> "t"; else -> "d" }
    }

    /** "deskbuddy" -> "desk" + "buddy". */
    private fun compound(w: String): String? {
        for (i in 3..w.length - 3) {
            val a = lexicon[w.substring(0, i)] ?: continue
            val b = lexicon[w.substring(i)] ?: endings(w.substring(i)) ?: continue
            return a + b.replace('ˈ', 'ˌ')
        }
        return null
    }

    /** A spelling-based guess with stress on the first vowel, e.g. "sumit" -> "sˈʊmɪt". */
    fun guess(w: String): String {
        val letters = w.filter { it in 'a'..'z' }
        val sb = StringBuilder()
        var i = 0
        while (i < letters.length) {
            // Doubled consonants sound once; a final silent e after a consonant is dropped.
            if (i > 0 && letters[i] == letters[i - 1] && letters[i] !in "aeiou") { i++; continue }
            if (i == letters.length - 1 && letters[i] == 'e' && letters.length > 3 && letters[i - 1] !in "aeiou") break
            val c = letters[i]
            val next = letters.getOrNull(i + 1)
            if (c == 'c' && next != null && next in "eiy") { sb.append('s'); i++; continue }
            if (c == 'y' && i > 0) { sb.append(if (i == letters.length - 1) "i" else "ɪ"); i++; continue }
            val (pattern, sound) = GUESS_RULES.first { letters.startsWith(it.first, i) }
            sb.append(sound)
            i += pattern.length
        }
        val v = sb.indexOfFirst { it in VOWELS }
        if (v >= 0) sb.insert(v, 'ˈ')
        return sb.toString()
    }

    companion object {
        private const val PUNCT = ",.!?;:…—–-।॥"
        // Words may carry Devanagari vowel signs, which are marks rather than letters.
        private val TOKEN = Regex("[\\p{L}\\p{M}'][\\p{L}\\p{M}'\\-]*|\\.\\.\\.|[,.!?;:…—–।॥-]|\\s+|.")

        /** Reads a lexicon file: "word p h o n e s" per line. */
        fun loadLexicon(lines: Sequence<String>): Map<String, String> {
            val map = HashMap<String, String>(200_000)
            for (line in lines) {
                val sp = line.indexOf(' ')
                if (sp <= 0) continue
                map.putIfAbsent(line.substring(0, sp), line.substring(sp + 1).replace(" ", ""))
            }
            return map
        }
    }
}
