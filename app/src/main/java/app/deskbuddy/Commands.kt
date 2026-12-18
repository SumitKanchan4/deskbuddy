package app.deskbuddy

import java.text.Normalizer

/** What you can ask Kubo to do by voice, without Gemma. */
enum class Command { TIME, FOCUS_START, FOCUS_STOP, HUSH }

/**
 * Finds the command in what the Hindi speech model wrote, or null if there is none. The model writes everything in
 * Devanagari, so "start a focus timer" arrives as "स्टार्ट अ फोकस टाइमर" and one set of words covers Hindi, Hinglish
 * and English. The spellings come from real transcripts; see CommandsTest.
 */
fun parseCommand(text: String): Command? {
    val t = " ${plain(text)} " // spaces around, so a word can be matched whole
    fun has(words: List<String>) = words.any { it in t }
    val focus = has(FOCUS)
    return when {
        has(HUSH) || t.trim() in HUSH_ALONE -> Command.HUSH
        has(NOT) -> null // "don't start the timer" must not start it
        focus && has(STOP) -> Command.FOCUS_STOP
        (focus || "ध्यान" in t) && has(START) -> Command.FOCUS_START
        focus || has(NOT_NOW) -> null // "how much time is left" is another question
        (has(TIME) && has(ASKING)) || KITNE_BAJE.containsMatchIn(t) -> Command.TIME
        else -> null
    }
}

/** One spelling for sounds the model writes in several ways: no nukta (फ़ is फ) and ँ as ं. */
private fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD)
    .replace("\u093C", "").replace('ँ', 'ं').replace(Regex("[।,.?!]"), " ").replace(Regex("\\s+"), " ").trim()

private val HUSH = listOf("चुप", "क्वाइट", "क्वायट", "शांत ", "खामोश", "साइलेंट", "शट अप", "टॉकिंग", "मत बोल", "बोलना बंद")
private val HUSH_ALONE = setOf("हश", "हुश", "होश", "शश") // "hush"; होश is also a word of its own, so only alone
private val NOT = listOf(" मत ", "नहीं", "डोंट")
private val FOCUS = listOf("फोकस", "टाइमर", "टाइमा", "पोमोडोरो")
private val STOP = listOf("स्टॉप", "स्टाप", "बंद", "बैंड", "रोक", "खत्म", "कैंसल")
private val START = listOf("स्टार्ट", "स्टारट", "शुरू", "शुरु", "चालू", "चला", "लगा", "सेट")
private val TIME = listOf("टाइम", "समय", "वक्त")
private val ASKING = listOf("क्या", "कितना हुआ", "बता", "वॉट", "वट ", "व्हाट", "वहाट", "व्हेट", "मी द टाइम", "इज", "इट")
private val NOT_NOW = listOf("बचा", "बाकी", "लेफ्ट", "हाउ मच", "रिमाइंड", "अलार्म", "इस समय", "इस टाइम")
private val KITNE_BAJE = Regex("कितन\\S* ब[ाे]?ज")
