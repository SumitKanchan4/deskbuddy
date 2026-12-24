package app.deskbuddy

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.util.Log
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.concurrent.thread

/** Something in your calendar; [name] is null if it has none that may be said. */
data class Meeting(val begin: LocalDateTime, val end: LocalDateTime, val name: String?)

/**
 * The meetings in the phone's calendar, which Kubo only reads. They stay in memory while Kubo is on the screen, are never
 * logged, and never reach Gemma, because anyone can put words into your calendar with an invitation.
 */
object Meetings {
    class CannotSee : Exception()

    private const val DAYS_AHEAD = 8L // so "on Monday" works on a Monday too

    fun allowed(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Everything from now on, the earliest first. Fails with [CannotSee]. Calls back on the main thread. */
    fun ask(context: Context, onAnswer: (Result<List<Meeting>>) -> Unit) {
        if (!allowed(context)) return onAnswer(Result.failure(CannotSee()))
        thread(name = "calendar") {
            val result = runCatching { read(context) }.recoverCatching {
                Log.w("DeskBuddy", "no calendar: ${it.javaClass.simpleName}")
                throw CannotSee()
            }
            context.mainExecutor.execute { onAnswer(result) }
        }
    }

    /** Leaves out whole days like holidays, what you declined or marked as free, and calendars you hid. */
    private fun read(context: Context): List<Meeting> {
        val now = System.currentTimeMillis()
        val uri = Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uri, now)
        ContentUris.appendId(uri, now + DAYS_AHEAD * 24 * 60 * 60_000)
        val zone = ZoneId.systemDefault()
        fun at(ms: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)
        val cursor = context.contentResolver.query(
            uri.build(), arrayOf(Instances.BEGIN, Instances.END, Instances.TITLE),
            "${Events.ALL_DAY} = 0 AND ${Calendars.VISIBLE} = 1 AND ${Events.STATUS} IS NOT ${Events.STATUS_CANCELED} AND " +
                "${Events.SELF_ATTENDEE_STATUS} IS NOT 2 AND ${Events.AVAILABILITY} IS NOT ${Events.AVAILABILITY_FREE}", // 2 is declined
            null, "${Instances.BEGIN} ASC",
        ) ?: throw CannotSee()
        return cursor.use {
            buildList { while (it.moveToNext()) add(Meeting(at(it.getLong(0)), at(it.getLong(1)), cleanMessage(it.getString(2))?.take(80))) }
        }.distinct() // the same one can be in two calendars
    }
}

private const val MEETING_MAX_H = 8L

/** Whether one is on now. A trip or a whole working day in the calendar doesn't count, or Kubo would never speak. */
fun inMeeting(meetings: List<Meeting>, now: LocalDateTime) =
    meetings.any { !now.isBefore(it.begin) && now.isBefore(it.end) && it.end.isBefore(it.begin.plusHours(MEETING_MAX_H)) }

/** What you can ask about meetings: the next one, or those on [day]. [name] is true if you ask what it's about. */
data class MeetingAsk(val day: LocalDate?, val name: Boolean)

private val MEETING = Regex("म[िी]टिंग|म[िी]टींग|क[ैे]ल[ेै]?[ंन]्?डर|अपॉ[इय][ंन]्?टम[ेै][ंन]्?ट")
private val ASKING = Regex("कब|कितन|कोई|क्या|कौन|किस|अगल[ाी]|नेक्स्ट|व्हेन|वेन|एनी|डू आई|व्हाट|वॉट|वट|बता|दिखा|सुना|टेल|शो")
private val NAME = Regex("किस (बारे|चीज|बात)|किसके|किसकी|कौन सी|कौनसी|नाम|अबाउट|हू इज")
private val NOT_ASKING = Regex("जोड|ऐड |एड |बना|शेड्यूल|श[ेै]ड्यूल|सेट|बुक|क[ैे]ंस[लि]|हटा|डिलीट|रख|लगा|टाइमर|फोकस|मतलब|मीनिंग|कैस[ाीे]|चाहिए| (था|थी|थे|हुई|हुआ|वाज) ")

/** What [heard] asks about your meetings, or null. */
internal fun asksMeetings(heard: String, today: LocalDate): MeetingAsk? {
    val t = " ${plain(heard)} "
    if (!MEETING.containsMatchIn(t) || !ASKING.containsMatchIn(t) || NOT_ASKING.containsMatchIn(t)) return null
    return MeetingAsk(dayNamed(t.trim().split(" "), today), NAME.containsMatchIn(t))
}

/**
 * The answer to [ask], in code, so nothing can be made up. [names] only on an unlocked phone: anyone in the room may be
 * asking, so otherwise they hear just the times.
 */
fun meetingLine(meetings: List<Meeting>, ask: MeetingAsk, names: Boolean, now: LocalDateTime, language: BuddyLanguage): String {
    val today = now.toLocalDate()
    val toCome = meetings.filter { it.begin.isAfter(now) && (ask.day == null || it.begin.toLocalDate() == ask.day) }
    val english = language == BuddyLanguage.ENGLISH
    val word = if (language == BuddyLanguage.HINDI) "मीटिंग" else "meeting"
    val unlock = if (!ask.name || names || toCome.isEmpty()) "" else PAUSE + when (language) {
        BuddyLanguage.HINDI -> "नाम सुनने के लिए पहले फ़ोन अनलॉक कर दीजिए।"
        BuddyLanguage.HINGLISH -> "नाम सुनने के लिए पहले phone unlock कर दीजिए।"
        BuddyLanguage.ENGLISH -> "To hear its name, please unlock your phone first."
    }
    if (ask.day == null) {
        val next = toCome.firstOrNull() ?: return if (english) "You have no meetings in the next seven days." else "अगले सात दिन में कोई $word नहीं है।"
        val name = next.name.takeIf { names }
        val at = "${dayWords(next.begin.toLocalDate(), today, language)} ${timeWords(next.begin, english)}"
        return (if (english) "Your next meeting is $at" else "आपकी अगली $word $at है") + (name?.let { ": $it" } ?: if (english) "." else "।") + unlock
    }
    val on = dayWords(ask.day, today, language)
    if (toCome.isEmpty()) return if (english) "You have no ${if (ask.day == today) "more " else ""}meetings $on." else "$on ${if (ask.day == today) "अब " else ""}कोई $word नहीं है।"
    return dayLine(toCome.map { m -> m.begin to m.name.takeIf { names } }, on, word, language) + unlock
}

/** "आज", "on Monday". */
internal fun dayWords(day: LocalDate, today: LocalDate, language: BuddyLanguage): String {
    val english = language == BuddyLanguage.ENGLISH
    return when (day) {
        today -> if (english) "today" else "आज"
        today.plusDays(1) -> if (english) "tomorrow" else "कल"
        else -> day.dayOfWeek.getDisplayName(TextStyle.FULL, if (english) Locale.ENGLISH else Locale.forLanguageTag("hi-IN")).let { if (english) "on $it" else "$it को" }
    }
}

/** How many of [word] there are on a day, and when each is, with its name if it has one here. */
internal fun dayLine(items: List<Pair<LocalDateTime, String?>>, on: String, word: String, language: BuddyLanguage): String {
    val english = language == BuddyLanguage.ENGLISH
    val count = items.size
    return when {
        english -> "You have $count $word${if (count == 1) "" else "s"} $on: "
        language == BuddyLanguage.HINDI -> "$on ${hindiNumber(count)} $word ${if (count == 1) "है" else "हैं"}: "
        else -> "$on ${if (count == 1) "एक $word है" else "$count ${word}s हैं"}: "
    } + items.joinToString(PAUSE) { (at, name) -> timeWords(at, english) + name?.let { ", $it" }.orEmpty() }
}

/** "शाम साढ़े चार बजे", "सुबह नौ बजकर दस मिनट पर", "at 4:30 in the afternoon". Hinglish says times in Hindi too. */
private fun timeWords(at: LocalDateTime, english: Boolean): String {
    val h = (at.hour + 11) % 12 + 1
    if (english) return "at $h:${at.minute.toString().padStart(2, '0')} " +
        when (at.hour) { in 0..3 -> "at night"; in 4..11 -> "in the morning"; in 12..16 -> "in the afternoon"; in 17..20 -> "in the evening"; else -> "at night" }
    val part = when (at.hour) { in 0..3 -> "रात"; in 4..11 -> "सुबह"; in 12..15 -> "दोपहर"; in 16..19 -> "शाम"; else -> "रात" }
    val hour = HINDI_NUMBERS[h - 1]
    return "$part " + when (at.minute) {
        0 -> "$hour बजे"
        30 -> when (h) { 1 -> "डेढ़ बजे"; 2 -> "ढाई बजे"; else -> "साढ़े $hour बजे" }
        else -> "$hour बजकर ${HINDI_NUMBERS[at.minute - 1]} मिनट पर"
    }
}
