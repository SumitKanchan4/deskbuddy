package app.deskbuddy

import java.time.LocalDate
import java.time.LocalDateTime

/** The two times a day when Kubo offers a brief, once each. */
enum class Brief { MORNING, EVENING }

// shortcut: a guess, about a dim lamp; set it from the "someone's here" lines in the log after a few mornings.
private const val LIT_LUX = 10f

/** The brief to offer when someone is there at [hour]. The morning one waits for a lit room; null [lux] means the phone can't tell. */
fun briefToOffer(hour: Int, lux: Float?): Brief? = when {
    isMorning(hour) -> Brief.MORNING.takeIf { lux == null || lux >= LIT_LUX }
    hour >= 20 -> Brief.EVENING
    else -> null
}

private val BRIEF = Regex("(^| )(ब्र[ीि]फ|बर[ीि]फ)(?!केस)|(मेरा|आज का|कल का) दिन (कैसा|कैसे)( रहेगा| होगा| है|$)|माय डे लुक")

/** The day [heard] wants a brief for, or null. Late in the day that's tomorrow, unless you say today. */
internal fun asksBrief(heard: String, now: LocalDateTime): LocalDate? {
    val t = plain(heard)
    if (!BRIEF.containsMatchIn(t)) return null
    val today = now.toLocalDate()
    val named = t.split(" ").any { it == "आज" || it == "टुडे" }
    return if (asksTomorrow(t) || !named && briefToOffer(now.hour, null) == Brief.EVENING) today.plusDays(1) else today
}

private const val NICE = "है|आज|कल|का|की|तो|दो|दीजिए|प्लीज|अच्छा|ब्रीफ|मुझे|ना|गो|अहेड"
private val YES = Regex("हां|हा|जी|यस|येस|या|ओके|ठीक|श्योर|शुअर|बिल्कुल|बिलकुल|जरूर|सुना|सुनाओ|सुनाइए|सुनाना|बता|बताओ|बताइए|बोलो|बोलिए")
private val YES_TALK = Regex("${YES.pattern}|$NICE")

/** A yes and nothing else, so "हां कल ऑफिस जाना है" said to someone else isn't one. */
internal fun saysYes(heard: String) = plain(heard).split(" ").let { words -> words.all(YES_TALK::matches) && words.any(YES::matches) }

private val NO = Regex("नहीं|मत|रहने दो|रहने दीजिए|नो|नॉट|बाद में|लेटर|अभी नहीं")

internal fun saysNo(heard: String) = plain(heard).let { t -> t.split(" ").size <= 5 && NO.findAll(t).any { " ${it.value} " in " $t " } }

/** The reminders saved for [day], or null if there are none. [names] only on an unlocked phone, as with meetings. */
fun remindersLine(kept: List<Pair<LocalDateTime, String>>, day: LocalDate, names: Boolean, now: LocalDateTime, language: BuddyLanguage): String? =
    kept.filter { it.first.isAfter(now) && it.first.toLocalDate() == day }.ifEmpty { null }
        ?.let { due -> dayLine(due.map { (at, text) -> at to text.ifEmpty { null }.takeIf { names } }, dayWords(day, now.toLocalDate(), language), if (language == BuddyLanguage.HINDI) "रिमाइंडर" else "reminder", language) }
