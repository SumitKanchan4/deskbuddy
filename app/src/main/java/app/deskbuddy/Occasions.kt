package app.deskbuddy

import java.time.LocalDate
import java.time.Month
import java.time.MonthDay

/*
 * The days Kubo celebrates: festivals, and the birthdays you told it about. It wishes you once, when you're there,
 * and wears two small pictures all day.
 */

private fun every(month: Int, day: Int): (LocalDate) -> Boolean = { it.monthValue == month && it.dayOfMonth == day }
private fun on(vararg days: String): (LocalDate) -> Boolean = days.map(LocalDate::parse).let { dates -> { it in dates } }

/**
 * shortcut: the days that move are known only for 2027, from the Government of India's holiday list (DoPT order of 16 July 2026;
 * the first day of Navratri from two panchangs). Add 2028 when its list is out, in the middle of 2027.
 */
enum class Festival(private val isOn: (LocalDate) -> Boolean, val pictures: String, private val hindi: String, private val english: String) {
    NEW_YEAR(every(1, 1), "🎆 🎉", "नया साल मुबारक हो! यह साल आपके लिए ख़ुशियाँ लाए।", "Happy New Year! May it bring you lots of joy."),
    REPUBLIC_DAY(every(1, 26), "🇮🇳 ✨", "गणतंत्र दिवस की शुभकामनाएँ! जय हिंद!", "Happy Republic Day! Jai Hind!"),
    EID(on("2027-03-10", "2027-05-17"), "🌙 ⭐", "ईद मुबारक! आपके घर में ख़ुशियाँ रहें।", "Eid Mubarak! May your home be full of joy."), // the moon may move it by a day
    HOLI(on("2027-03-22", "2027-03-23"), "🎨 💧", "होली की शुभकामनाएँ! रंग ख़ूब लगाइए, पर मुझे सूखा ही रहने दीजिए!", "Happy Holi! Play with colours, but please keep me dry!"), // 22 by the panchangs, 23 by the list
    INDEPENDENCE_DAY(every(8, 15), "🇮🇳 ✨", "स्वतंत्रता दिवस की शुभकामनाएँ! जय हिंद!", "Happy Independence Day! Jai Hind!"),
    RAKSHA_BANDHAN(on("2027-08-17"), "🎁 💛", "रक्षाबंधन की शुभकामनाएँ!", "Happy Raksha Bandhan!"),
    JANMASHTAMI(on("2027-08-25"), "🦚 ✨", "जन्माष्टमी की शुभकामनाएँ! राधे राधे!", "Happy Janmashtami!"),
    GANESH_CHATURTHI(on("2027-09-04"), "🐘 🌺", "गणेश चतुर्थी की शुभकामनाएँ! गणपति बप्पा मोरया!", "Happy Ganesh Chaturthi!"),
    NAVRATRI(on("2027-09-30"), "🪔 🌺", "नवरात्रि की शुभकामनाएँ! जय माता दी!", "Happy Navratri!"),
    DUSSEHRA(on("2027-10-09"), "🏹 ✨", "दशहरे की शुभकामनाएँ! जीत हमेशा अच्छाई की होती है।", "Happy Dussehra! Good always wins."),
    DIWALI(on("2027-10-29"), "🪔 🎆", "दिवाली की शुभकामनाएँ! आपका घर रोशनी से भरा रहे।", "Happy Diwali! May your home be full of light."),
    GURU_NANAK_JAYANTI(on("2027-11-14"), "🪔 🙏", "गुरु नानक जयंती की शुभकामनाएँ!", "Happy Guru Nanak Jayanti!"),
    CHRISTMAS(every(12, 25), "🎄 🎁", "क्रिसमस की बधाई हो! आपका दिन मिठास से भरा रहे।", "Merry Christmas! Have a sweet day.");

    fun wish(language: BuddyLanguage) = if (language == BuddyLanguage.ENGLISH) english else hindi

    companion object {
        fun on(day: LocalDate) = entries.find { it.isOn(day) }
    }
}

const val BIRTHDAY_PICTURES = "🎂 🎈"

/** Whose birthday it is, in words said to you ("आपकी बहन प्रिया"), or null for your own. */
data class Birthday(val who: String?, val on: MonthDay) {
    /** Someone born on 29 February has it on the 28th in most years. */
    fun isOn(day: LocalDate) = on.atYear(day.year) == day
}

private val MONTHS = listOf(
    "जनवरी जैनुअरी जेनुअरी जनुअरी", "फरवरी फेब्रुअरी फरबरी", "मार्च", "अप्रैल एप्रिल", "मई", "जून", "जुलाई", "अगस्त ऑगस्ट", "सितंबर सेप्टेंबर", "अक्टूबर अक्तूबर ऑक्टोबर",
    "नवंबर नोवेंबर", "दिसंबर डिसेंबर",
).flatMapIndexed { i, names -> names.split(" ").map { plain(it) to Month.of(i + 1) } }.toMap()

/** "मेरी बहन प्रिया का जन्मदिन पाँच मार्च को है", or null if [text] doesn't name a birthday and its date. */
fun birthdayIn(text: String): Birthday? {
    val said = text.split(Regex("\\s+")).filter { plain(it).isNotEmpty() }
    val words = said.map { plain(it).replace("म्ब", "ंब") }
    if ("क्या" in words) return null
    val at = words.indices.firstOrNull { i ->
        words[i].startsWith("जन्मदिन") || words[i].startsWith("बर्थडे") || words[i] in setOf("जन्म", "बर्थ") && words.getOrNull(i + 1) in setOf("दिन", "डे")
    } ?: return null
    val m = words.indices.firstOrNull { words[it] in MONTHS } ?: return null
    val month = MONTHS.getValue(words[m])
    val before = numberAt(words, m - 1)
    val end = (m + 2 downTo m + 1).firstOrNull { e -> numberAt(words, e)?.second == m + 1 } // "मार्च फाइव"
    val day = before?.first ?: end?.let { numberAt(words, it)?.first } ?: return null
    if (day !in 1..month.maxLength()) return null
    val date = (before?.second ?: m)..(end ?: m)
    val who = said.indices.filter { it < at && it !in date && !(it == date.last + 1 && words[it] == "को") }.dropWhile { words[it] in AROUND }.dropLastWhile { words[it] in OF }
    return Birthday(toYou(who.joinToString(" ") { said[it] }).ifEmpty { null }, MonthDay.of(month, day)).takeUnless { who.isEmpty() && words.none { it in ME } }
}

private val OF = setOf("का", "की", "के", "मेरा", "मेरे", "माय", "इज", "है")

/** The birthdays on [day], or null if there are none. [names] only on an unlocked phone, as with meetings; your own is always wished. */
fun birthdayLine(facts: List<String>, day: LocalDate, names: Boolean, today: LocalDate, language: BuddyLanguage): String? {
    val (own, others) = facts.mapNotNull(::birthdayIn).filter { it.isOn(day) }.distinct().partition { it.who == null }
    val now = day == today
    val word = dayWords(day, today, language)
    val who = others.joinToString(if (language == BuddyLanguage.ENGLISH) ", " else " और ") { it.who!! }
    return listOfNotNull(
        when {
            own.isEmpty() -> null
            language == BuddyLanguage.ENGLISH -> if (now) "Happy birthday! I hope it's a wonderful year for you." else "It's your birthday $word!"
            else -> if (now) "जन्मदिन मुबारक हो! यह साल आपके लिए बहुत अच्छा रहे।" else "$word आपका जन्मदिन है!"
        },
        when {
            others.isEmpty() -> null
            language == BuddyLanguage.ENGLISH -> if (names) "There's a birthday $word: $who." else "Someone close to you has a birthday $word."
            else -> (if (names) "$word $who का जन्मदिन है।" else "$word आपके किसी अपने का जन्मदिन है।") + if (now) " बधाई देना मत भूलिएगा!" else ""
        },
    ).joinToString(PAUSE).ifEmpty { null }
}
