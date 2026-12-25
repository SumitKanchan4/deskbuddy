package app.deskbuddy

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * Something Kubo heard that it could keep: a reminder for [at], or a note if there is no time. With [aboutYou] it's something
 * to remember about you. Nothing is kept before your tap.
 */
data class Proposal(val text: String, val at: LocalDateTime?, val aboutYou: Boolean = false, val repeat: Repeat? = null)

/** How often a reminder comes back. */
enum class Repeat(val days: Long) { DAILY(1), WEEKLY(7) }

/** When a reminder first due [at] comes on [day], or null if it doesn't. */
fun comesOn(day: LocalDate, at: LocalDateTime, repeat: Repeat?): LocalDateTime? {
    val since = ChronoUnit.DAYS.between(at.toLocalDate(), day)
    return at.plusDays(since).takeIf { since == 0L || repeat != null && since > 0 && since % repeat.days == 0L }
}

/** The first time after [now] that a reminder due [at] comes again. */
fun nextAfter(now: LocalDateTime, at: LocalDateTime, repeat: Repeat): LocalDateTime =
    generateSequence(at) { it.plusDays(repeat.days) }.first { it.isAfter(now) }

/** What became of a request for a reminder or a note. */
sealed interface Asked {
    data class Keep(val proposal: Proposal) : Asked
    /** A reminder without a time Kubo understands. */
    data object NoTime : Asked
    /** Again and again, but not simply every day or on one day of the week. */
    data object TooOften : Asked
    /** "Note this", and nothing after it. */
    data object NoText : Asked
    /** To see or delete what is kept, which the settings are for. */
    data object Look : Asked
}

/**
 * Finds a reminder or a note in what the Hindi speech model wrote (all in Devanagari, English words included), or null if
 * nobody asked for one. Code reads the time, never Gemma, and the card shows the result before anything is saved.
 */
fun parseReminder(text: String, now: LocalDateTime): Asked? {
    val said = text.split(Regex("\\s+")).filter { plain(it).isNotEmpty() }
    val words = said.map(::plain)
    val taken = BooleanArray(words.size) // not part of what to remember
    val reminder = words.indices.firstOrNull { i ->
        words[i].startsWith("रिमाइ") || words[i].startsWith("रिमांइ") || words[i] == "याद" && words.getOrNull(i + 1).orEmpty().let { it.startsWith("दिल") || it.startsWith("करा") }
    }
    val note = if (reminder != null) null else words.indices.firstOrNull { i ->
        val around = listOfNotNull(words.getOrNull(i - 1), words.getOrNull(i + 1))
        words[i] == "नोट" && around.any { w -> NOTE_VERBS.any(w::startsWith) } || words[i] == "लिख" && words.getOrNull(i + 1) in KEEP_VERBS ||
            words[i] == "याद" && words.getOrNull(i + 1).orEmpty().startsWith("रख")
    }
    val look = words.any { it.startsWith("रिमाइंडर") || it.startsWith("नोट्स") } && words.any { it in LOOKING }
    val asked = reminder ?: note ?: return if (look) Asked.Look else null
    taken[asked] = true
    for (i in asked + 1 until words.size) if (HELPERS.any(words[i]::startsWith)) taken[i] = true else break
    for (i in asked - 1 downTo 0) if (words[i] in BEFORE_ASKING) taken[i] = true else break

    if (note != null && words[note] == "याद") factIn(words.indices.filterNot { taken[it] }.map { said[it] }, now.toLocalDate())?.let { return Asked.Keep(Proposal(it, null, aboutYou = true)) }

    var repeat: Repeat? = null
    val at = if (reminder == null) null else {
        if (words.any { it in REPEATING }) {
            repeat = howOften(words, taken) ?: return Asked.TooOften // saving it once would look like a yes
            if (clock(words) == null && words.none { it in PARTS }) return Asked.NoTime
        }
        if ("तारीख" in words) return Asked.NoTime // no dates yet
        val first = whenSaid(words, taken, now) ?: return if (look) Asked.Look else Asked.NoTime
        // "हर सोमवार शाम छह बजे", said on a Monday morning, starts today.
        if (repeat == Repeat.WEEKLY && first.minusDays(7).isAfter(now)) first.minusDays(7) else first
    }
    val left = words.indices.filterNot { taken[it] }.dropWhile { words[it] in LEADING }.dropLastWhile { words[it] in TRAILING }
    var what = left.joinToString(" ") { said[it] }.trim('।', ',', '.', '?', '!', ' ').take(MAX_TEXT)
    // Without its "की याद", "दूध लाने" has to become "दूध लाना".
    if (what.endsWith("ने") && words.getOrNull(left.last() + 1) in setOf("की", "का", "के")) what = what.dropLast(1) + "ा"
    return if (note != null && what.isEmpty()) Asked.NoText else Asked.Keep(Proposal(what, at, repeat = repeat))
}

/** Every day or on one day of the week, or null if it's anything else, like every month. Marks the words that say so in [taken]. */
private fun howOften(words: List<String>, taken: BooleanArray): Repeat? {
    val weekdays = words.mapNotNull { word -> WEEKDAYS.entries.firstOrNull { word.startsWith(it.key) }?.value }.distinct()
    if (weekdays.size > 1 || words.mapNotNull { PARTS[it] }.distinct().size > 1) return null // one reminder has one time
    for ((i, word) in words.withIndex()) {
        if (word !in REPEATING) continue
        taken[i] = true
        if (word !in EVERY) continue
        val next = words.getOrNull(i + 1).orEmpty()
        if (next in EACH_DAY || next in EACH_WEEK) taken[i + 1] = true
        else if (next !in REPEATING && next !in PARTS && WEEKDAYS.keys.none(next::startsWith)) return null
        if (next in EACH_WEEK && weekdays.isEmpty()) return null
    }
    if ("वीकली" in words && weekdays.isEmpty()) return null
    return if (weekdays.isEmpty()) Repeat.DAILY else Repeat.WEEKLY
}

/** The moment [words] name, if it's clear and still to come. Marks the words that name it in [taken]. */
private fun whenSaid(words: List<String>, taken: BooleanArray, now: LocalDateTime): LocalDateTime? {
    fun take(from: Int, to: Int) { for (i in from..to) if (i in words.indices) taken[i] = true }

    // "दस मिनट में", "एक घंटा बीस मिनट बाद", "इन हाफ एन आवर"
    val unit = words.indices.lastOrNull { i -> isUnit(words[i]) && (words.getOrNull(i + 1) in LATER || words.getOrNull(i + 1) == "के" && words.getOrNull(i + 2) == "बाद" ||
        (i - 1 downTo maxOf(0, i - 6)).any { words[it] in IN }) }
    if (unit != null) {
        var minutes = 0
        var i: Int = unit
        while (i >= 0 && isUnit(words[i])) {
            val (amount, start) = amountBefore(words, i) ?: return null
            minutes += amount
            i = start - 1
            if (words.getOrNull(i) in AND && isUnit(words.getOrNull(i - 1).orEmpty())) i--
        }
        if (minutes !in 1..MAX_MINUTES) return null
        take(if (words.getOrNull(i) in IN) i else i + 1, unit)
        take(unit + 1, unit + when { words.getOrNull(unit + 1) in LATER -> 1; words.getOrNull(unit + 1) == "के" -> 2; else -> 0 })
        return now.plusMinutes(minutes.toLong())
    }

    var part: Part? = null
    var days: Int? = null
    var weekday: DayOfWeek? = null
    for ((i, word) in words.withIndex()) {
        val p = PARTS[word]
        val d = DAYS[word]
        val w = WEEKDAYS.entries.firstOrNull { word.startsWith(it.key) }?.value
        if (p == null && d == null && w == null) continue
        part = p ?: part
        days = d ?: days
        weekday = w ?: weekday
        take(i, if (words.getOrNull(i + 1) in setOf("को", "में", "से")) i + 1 else i)
        if (words.getOrNull(i - 1) in setOf("द", "दी", "दि") && words.getOrNull(i - 2) in IN) take(i - 2, i) else if (words.getOrNull(i - 1) in setOf("ऑन", "ओन")) take(i - 1, i)
    }

    val clock = clock(words)
    if (clock != null) {
        take(clock.from, clock.to)
        if (words.getOrNull(clock.from - 1) in AT) take(clock.from - 1, clock.from)
        if (words.getOrNull(clock.to + 1) in setOf("को", "पर", "के")) take(clock.to + 1, clock.to + 1)
        part = clock.part ?: part
    }
    val date = now.toLocalDate()
    val day = if (weekday != null) date.with(TemporalAdjusters.next(weekday)) else date.plusDays((days ?: 0).toLong())
    val fixedDay = weekday != null || (days ?: 0) > 0
    if (clock == null) { // "कल सुबह": a usual hour for it, which the card shows
        if (part == null && !fixedDay) return null
        val usual = day.atTime(part?.usual ?: Part.MORNING.usual, 0)
        return if (usual.isAfter(now)) usual else if (days == null) usual.plusDays(1) else null
    }
    val h = clock.hour
    if (clock.minute !in 0..59 || h !in 1..23) return null
    if (h > 12 || part != null) {
        val hour = if (h > 12) h else part!!.hour(h)
        val at = day.atTime(LocalTime.of(hour, clock.minute))
        // Twelve or two "at night" belongs to the night before it.
        if (part == Part.NIGHT && hour < 5 && fixedDay) return at.plusDays(1)
        return if (at.isAfter(now)) at else if (days == null || part == Part.NIGHT && hour < 5) at.plusDays(1) else null
    }
    if (fixedDay) return day.atTime(if (h in 7..11) h else h % 12 + 12, clock.minute) // "कल छह बजे" is rarely six in the morning
    val next = listOf(h % 12, h % 12 + 12).map { day.atTime(it, clock.minute) }.firstOrNull { it.isAfter(now) }
    return next ?: if (days == null) day.plusDays(1).atTime(h % 12, clock.minute) else null
}

private enum class Part(val usual: Int) {
    MORNING(9), NOON(13), EVENING(18), NIGHT(21), AM(9), PM(18);

    fun hour(h: Int) = when (this) {
        MORNING, AM -> h % 12
        NOON -> if (h in 10..12) h else h + 12
        EVENING, PM -> h % 12 + 12
        NIGHT -> if (h == 12 || h < 5) h % 12 else h + 12
    }
}

private class Clock(val hour: Int, val minute: Int, val from: Int, val to: Int, val part: Part? = null)

/** "छह बजे", "साढे छह बजे", "छह बजकर दस मिनट", "सिक्स थर्टी पीएम", "एट सिक्स". */
private fun clock(words: List<String>): Clock? {
    for ((i, word) in words.withIndex()) {
        if (word in OCLOCK) {
            val before = words.getOrNull(i - 1)
            if (before == "डेढ") return Clock(1, 30, i - 1, i)
            if (before == "ढाई") return Clock(2, 30, i - 1, i)
            val c = hourAndMinute(words, i - 1) ?: continue
            when (words.getOrNull(c.from - 1)) {
                "साढे" -> return Clock(c.hour, 30, c.from - 1, i)
                "सवा" -> return Clock(c.hour, 15, c.from - 1, i)
                "पौने" -> return Clock(if (c.hour == 1) 12 else c.hour - 1, 45, c.from - 1, i)
            }
            if (word in PAST) {
                val unit = (i + 2..i + 3).firstOrNull { words.getOrNull(it).orEmpty().startsWith("मिन") } ?: return null
                return Clock(c.hour, numberAt(words, unit - 1)?.first ?: return null, c.from, if (words.getOrNull(unit + 1) == "पर") unit + 1 else unit)
            }
            return Clock(c.hour, c.minute, c.from, i)
        }
        val apart = word in setOf("पी", "ए") && words.getOrNull(i + 1) == "एम"
        val half = if (word in setOf("पीएम", "पिएम") || apart && word == "पी") Part.PM else if (word == "एएम" || apart) Part.AM else null
        val clockWord = if (word == "ओ" && words.getOrNull(i + 1).orEmpty().startsWith("क्लॉ")) i + 1 else if (word.startsWith("ओक्लॉ") || word.startsWith("क्लॉक")) i else null
        if (half != null || clockWord != null) {
            val c = hourAndMinute(words, i - 1) ?: continue
            return Clock(c.hour, c.minute, c.from, clockWord ?: if (apart) i + 1 else i, half)
        }
    }
    for (i in words.indices) if (words[i] in AT) { // "remind me at six"; एट is also eight
        var end = i
        while (end + 1 < words.size && numberAt(words, end + 1) != null) end++
        if (end > i + 1 && end + 1 < words.size && words[end] in TO_OR_FOR) end-- // "at six to take", not "at six two"
        if (end > i) hourAndMinute(words, end)?.takeIf { it.from > i || it.minute > 0 }?.let { return it }
    }
    return null
}

/** The hour, and the minutes if they were said, in the words that end at [end]: "छह", "सिक्स फोर्टी फाइव". */
private fun hourAndMinute(words: List<String>, end: Int): Clock? {
    val (last, from) = numberAt(words, end) ?: return null
    val before = numberAt(words, from - 1)
    // "एट टेन" is "at ten", but "एट थर्टी" and "एट एट टेन" are after eight.
    val eight = words.getOrNull(from - 1) !in AT || last > 12 || words.getOrNull(from - 2) in AT
    if (before != null && before.first in 1..12 && last in 10..59 && eight) return Clock(before.first, last, before.second, end)
    return Clock(last, 0, from, end)
}

/** The number that ends at [end], and where it starts. */
internal fun numberAt(words: List<String>, end: Int): Pair<Int, Int>? {
    val last = words.getOrNull(end)?.let { NUMBERS[it] ?: it.toIntOrNull() } ?: return null
    val before = words.getOrNull(end - 1)?.let { NUMBERS[it] } ?: return last to end
    return if (before in 20..90 && before % 10 == 0 && last < 10) before + last to end - 1 else last to end
}

/** How many minutes the amount before the unit at [unit] is, and where it starts. */
private fun amountBefore(words: List<String>, unit: Int): Pair<Int, Int>? {
    val size = if (words[unit].startsWith("मिन")) 1 else 60
    var i = unit - 1
    if (words.getOrNull(i) in setOf("एन", "अन") && words.getOrNull(i - 1) == "हाफ") i-- // "half an hour"
    when (words.getOrNull(i)) {
        "आधा", "आधे", "अधे", "हाफ" -> return size / 2 to i
        "डेढ" -> return size * 3 / 2 to i
        "ढाई" -> return size * 5 / 2 to i
        "सवा" -> return size * 5 / 4 to i
        "पौने", "पौन" -> return size * 3 / 4 to i
        "एन", "अन" -> return size to i // "in an hour"
    }
    val (n, from) = numberAt(words, i) ?: return null
    return when (words.getOrNull(from - 1)) {
        "साढे" -> n * size + size / 2 to from - 1
        "सवा" -> n * size + size / 4 to from - 1
        "पौने" -> n * size - size / 4 to from - 1
        else -> if (words.getOrNull(from - 1)?.let { NUMBERS[it] } != null && words[from - 1] !in AT) null else n * size to from // "एक सौ बीस"
    }
}

/** The day [words], as [plain] spells them, name for something to come: "कल", "सोमवार", "टुडे"; null if none. */
internal fun dayNamed(words: List<String>, today: LocalDate): LocalDate? = words.firstNotNullOfOrNull { word ->
    DAYS[word]?.let { today.plusDays(it.toLong()) }
        ?: WEEKDAYS.entries.firstOrNull { word.startsWith(it.key) }?.let { today.with(TemporalAdjusters.next(it.value)) }
}

private fun isUnit(word: String) = UNITS.any(word::startsWith)

private const val MAX_TEXT = 200
private const val MAX_MINUTES = 48 * 60

private val HELPERS = listOf("दिल", "करा", "रख", "दो", "दे", "दी", "कर", "लगा", "सेट", "बना", "लो", "ले", "दिस", "डाउन", "मी", "प्लीज", "ना", "सकत", "हो", "डाल", "जोड")
private val BEFORE_ASKING = setOf("सेट", "अ", "ए", "एक", "मेक", "टेक", "क्रिएट", "गिव", "मी", "प्लीज", "ऐड", "एड", "यह", "ये", "इसे", "इसको", "मेरा")
private val NOTE_VERBS = listOf("कर", "दिस", "डाउन", "बना", "लिख", "ले", "सेव", "अ", "ए", "जोड", "डाल")
private val KEEP_VERBS = setOf("लो", "ले", "लेना", "दो", "देना", "के", "कर", "रखो")
private val LEADING = setOf("मुझे", "मुझको", "मेरे", "मेरेको", "हमें", "हमे", "मैं", "प्लीज", "अरे", "जरा", "कि", "की", "के", "का", "को", "लिए", "मी", "टू", "टु", "दैट", "अबाउट", "फॉर", "फोर", "और", "एंड",
    "कैन", "यू", "यार", "क्या", "तुम", "आप", "पर", "में", "एट", "ऐट")
private val TRAILING = setOf("की", "का", "के", "को", "कि", "लिए", "बारे", "में", "टू", "टु", "एट", "ऐट", "और", "एंड", "प्लीज", "मुझे", "मुझको", "यह", "ये", "इसे", "अ", "ए", "पर", "तो", "जरा", "मी", "इन", "ऑन")
private val EVERY = setOf("हर", "एवरी", "एव्री", "एव्हरी")
private val REPEATING = EVERY + setOf("रोज", "रोजाना", "डेली", "एवरीडे", "एव्रीडे", "प्रतिदिन", "वीकली")
private val EACH_DAY = setOf("दिन", "डे")
private val EACH_WEEK = setOf("हफ्ते", "हफ्ता", "सप्ताह", "वीक")

private val LOOKING = setOf("क्या", "कौन", "कितने", "दिखाओ", "दिखा", "बताओ", "बता", "पढो", "सुनाओ", "लिस्ट", "शो", "रीड", "वॉट", "व्हाट", "कैंसल", "डिलीट", "हटा", "हटाओ", "मिटा", "मिटाओ")

private val IN = setOf("इन", "आफ्टर", "विदिन")
private val LATER = setOf("में", "मे", "बाद", "लेटर")
private val AND = setOf("और", "एंड")
private val AT = setOf("एट", "ऐट", "अट")
private val TO_OR_FOR = setOf("टू", "टु", "फोर")
private val PAST = setOf("बजकर", "बजके", "बज")
private val OCLOCK = PAST + setOf("बजे", "बाजे", "बजें")
private val DAYS = mapOf("आज" to 0, "टुडे" to 0, "कल" to 1, "टुमारो" to 1, "टुमोरो" to 1, "टुमॉरो" to 1, "टूमोरो" to 1, "टूमॉरो" to 1, "टूमारो" to 1, "परसों" to 2, "परसो" to 2)
private val PARTS = mapOf(
    "सुबह" to Part.MORNING, "सवेरे" to Part.MORNING, "मॉर्निंग" to Part.MORNING, "मोर्निंग" to Part.MORNING, "मार्निंग" to Part.MORNING,
    "दोपहर" to Part.NOON, "दुपहर" to Part.NOON, "आफ्टरनून" to Part.NOON, "नून" to Part.NOON,
    "शाम" to Part.EVENING, "इवनिंग" to Part.EVENING, "ईवनिंग" to Part.EVENING, "इवेनिंग" to Part.EVENING,
    "रात" to Part.NIGHT, "नाइट" to Part.NIGHT, "टुनाइट" to Part.NIGHT, "टूनाइट" to Part.NIGHT,
)
/** By how the word starts: सोमवार, मंडे. */
private val WEEKDAYS = mapOf(
    "सोमवार" to DayOfWeek.MONDAY, "मंडे" to DayOfWeek.MONDAY, "मंगलवार" to DayOfWeek.TUESDAY, "ट्यूसडे" to DayOfWeek.TUESDAY, "ट्यूजडे" to DayOfWeek.TUESDAY,
    "बुधवार" to DayOfWeek.WEDNESDAY, "वेडनेसडे" to DayOfWeek.WEDNESDAY, "वेन्सडे" to DayOfWeek.WEDNESDAY, "गुरुवार" to DayOfWeek.THURSDAY, "गुरूवार" to DayOfWeek.THURSDAY,
    "वीरवार" to DayOfWeek.THURSDAY, "थर्सडे" to DayOfWeek.THURSDAY, "शुक्रवार" to DayOfWeek.FRIDAY, "फ्राइडे" to DayOfWeek.FRIDAY, "शनिवार" to DayOfWeek.SATURDAY,
    "सैटरडे" to DayOfWeek.SATURDAY, "रविवार" to DayOfWeek.SUNDAY, "इतवार" to DayOfWeek.SUNDAY, "संडे" to DayOfWeek.SUNDAY,
)
