package app.deskbuddy

import java.text.Normalizer

/** What you can ask Kubo to do by voice, without Gemma. */
enum class Command { TIME, FOCUS_START, FOCUS_STOP, HUSH, WEATHER, NEWS }

/**
 * Finds the command in what the Hindi speech model wrote, or null if there is none. The model writes everything in
 * Devanagari, so "start a focus timer" arrives as "स्टार्ट अ फोकस टाइमर" and one set of words covers Hindi, Hinglish
 * and English. The spellings come from real transcripts; see CommandsTest.
 */
fun parseCommand(text: String): Command? {
    val t = " ${plain(text)} " // spaces around, so a word can be matched whole
    fun has(words: List<String>) = words.any { it in t }
    val focus = has(FOCUS) || has(TIME) && has(UNITS) && has(START) // "दस मिनट का टाइम स्टार्ट करो"
    return when {
        has(HUSH) || t.trim() in HUSH_ALONE -> Command.HUSH
        asksWeather(t) -> Command.WEATHER
        asksNews(t) -> Command.NEWS
        has(NOT) -> null // "don't start the timer" must not start it
        focus && has(STOP) -> Command.FOCUS_STOP
        (focus || "ध्यान" in t) && (has(START) || has(UNITS) && !has(NOT_NOW)) ->
            if (parseMinutes(text) == null) null else Command.FOCUS_START // better to ask again than to guess a length
        focus || has(NOT_NOW) -> null // "how much time is left" is another question
        (has(TIME) && has(ASKING)) || KITNE_BAJE.containsMatchIn(t) -> Command.TIME
        else -> null
    }
}

/** How long a focus session should last: [FOCUS_MIN] if no length was said, null if one was but it isn't clear. */
fun parseMinutes(text: String): Int? {
    val words = plain(text).split(" ")
    if (words.any { it in UNCLEAR || it.startsWith("सेक") }) return null // "one and a half", "thirty seconds"
    var total = 0
    for ((i, word) in words.withIndex()) {
        if (UNITS.none { word.startsWith(it) }) continue
        val before = words.take(i).dropLastWhile { it == "एन" || it == "अन" } // "half an hour"
        total += when {
            word.startsWith("मिन") -> number(before) ?: return null
            before.lastOrNull() in HALF -> 30
            before.lastOrNull() == "डेढ" -> 90
            else -> 60 * (number(before) ?: return null)
        }
    }
    return if (total == 0) FOCUS_MIN else total
}

/** The number at the end of [words]: "दस", "ट्वेंटी फाइव". */
private fun number(words: List<String>): Int? {
    val last = NUMBERS[words.lastOrNull().orEmpty()] ?: return null
    val previous = NUMBERS[words.dropLast(1).lastOrNull().orEmpty()] ?: return last
    return when {
        previous < 10 -> last // "to five minutes" sounds like "two five minutes"
        previous in 20..90 && previous % 10 == 0 && last < 10 -> previous + last
        else -> null // "दस बीस मिनट", "एक सौ बीस मिनट"
    }
}

/** What was said after "Suno Kubo" (empty if nothing was), or null if nobody called Kubo. */
fun afterWakePhrase(text: String): String? =
    SUNO_KUBO.findAll(text).lastOrNull()?.let { text.substring(it.range.last + 1).trim() }

/** True for speech that may have been "Suno Kubo" written in a way [afterWakePhrase] doesn't know. For tuning. */
fun nearWakePhrase(text: String) = NEAR.containsMatchIn(text) && afterWakePhrase(text) == null

/**
 * "Suno Kubo" ("listen, Kubo"), as whole words. It replaced "Hey Kubo", which also set off "Hey Google", and that closed
 * Kubo. The spellings of the name are the ones the Hindi model wrote in spike S3 (कुबो, कूबो, गूबो, उबो), and for Hindi
 * computer voices (कुबॉय, कूब, कुब्बो), and from across the room (कुको, कूपो, को वो, कबो). "सुनो खूब" is everyday speech, so it doesn't count.
 */
private const val KUBO = "(?:(?!खूब(?:\\s|$))[कख]़?[ुू]+[बभव]्?ब?[ोूवाऊुॉ]*य?|[कख]ोब[ोू]+|क[ुू]+को|क[ुू]+प[ोू]+|क[ोुू]+\\s?वो|कब[ोू]+|ग[ुू]+[बभ][ोू]+|क्यू\\s?ब[ोूाॉ]+य?|[उऊ]ओ?[बभव][ोूऊु]+)"
private const val SUNO = "(?:[सश][ुूो]?न[ोूुौा]+क?|स[ुि]न(?=\\s))"
private val SUNO_KUBO = Regex("(?:^|\\s)$SUNO\\s*$KUBO(?=\\s|$)")
private val NEAR = Regex("(?:^|\\s)[सशज][ुूोि]?न\\S*\\s*[कखगउऊब]|[कखग][ुूो]+[बभव][ोूऊु]")

/** One spelling for sounds the model writes in several ways: no nukta (फ़ is फ), ँ as ं, and one vowel sign at a time. */
internal fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD)
    .replace("\u093C", "").replace('ँ', 'ं').replace(Regex("([\u093E-\u094C])[\u093E-\u094C]+"), "$1").replace(Regex("[।,.?!]"), " ").replace(Regex("\\s+"), " ").trim()

private val HUSH = listOf("चुप", "क्वाइट", "क्वायट", "शांत ", "खामोश", "साइलेंट", "शट अप", "टॉकिंग", "मत बोल", "बोलना बंद")
private val HUSH_ALONE = setOf("हश", "हुश", "होश", "शश") // "hush"; होश is also a word of its own, so only alone
private val NOT = listOf(" मत ", "नहीं", "डोंट")
private val FOCUS = listOf("फोकस", "टाइमर", "टाइमा", "टाइमल", "टइमा", "पोमोडोरो")
private val STOP = listOf("स्टॉप", "स्टाप", "बंद", "बैंड", "रोक", "खत्म", "कैंसल")
private val START = listOf("स्टार्ट", "स्टारट", "शुरू", "शुरु", "चालू", "चला", "लगा", "सेट")
private val TIME = listOf("टाइम", "समय", "वक्त")
private val ASKING = listOf("क्या", "कितना हुआ", "बता", "वॉट", "वट ", "व्हाट", "वहाट", "व्हेट", "मी द टाइम", "इज", "इट")
private val NOT_NOW = listOf("बचा", "बचे", "बची", "बाकी", "लेफ्ट", "हाउ मच", "रिमाइंड", "अलार्म", "इस समय", "इस टाइम")
private val KITNE_BAJE = Regex("कितन\\S* ब[ाे]?ज")

internal val UNITS = listOf("मिनट", "मिनिट", "घंट", "आवर", "अवर")
private val UNCLEAR = setOf("एंड", "साढे", "सवा", "पौने", "पौन")
private val HALF = setOf("आधा", "आधे", "अधे", "हाफ")
internal val NUMBERS = HINDI_NUMBERS.withIndex().associate { (i, word) -> plain(word) to i + 1 } + mapOf(
    "पाच" to 5, "छः" to 6, "छे" to 6, "सौ" to 100,
    "वन" to 1, "ओन" to 1, "टू" to 2, "थ्री" to 3, "फोर" to 4, "फाइव" to 5, "सिक्स" to 6, "सेवन" to 7, "एट" to 8, "नाइन" to 9,
    "टेन" to 10, "तेन" to 10, "ट्वेल्व" to 12, "त्वेल्व" to 12, "इलेवन" to 11, "थर्टीन" to 13, "फोर्टीन" to 14, "फिफ्टीन" to 15,
    "सिक्सटीन" to 16, "सेवनटीन" to 17, "सेवंटीन" to 17, "एटीन" to 18, "नाइनटीन" to 19, "ट्वेंटी" to 20, "त्वेंटी" to 20,
    "थर्टी" to 30, "तिर्टी" to 30, "फोर्टी" to 40, "फिफ्टी" to 50, "सिक्सटी" to 60, "सेवेंटी" to 70, "सेवंटी" to 70, "एटी" to 80, "नाइनटी" to 90, "हंड्रेड" to 100,
)
