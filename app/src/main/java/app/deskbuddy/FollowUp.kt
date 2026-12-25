package app.deskbuddy

import java.time.LocalDateTime

/** What Kubo last talked about, if you can go on from there without saying it all again. */
enum class Topic { WEATHER, MEETINGS, NEWS, STORY, TREAT, OFFER, WHEN_TO_REMIND, WHAT_TO_NOTE, QUIZ }

/** The [words] that led to [topic]. */
data class LastSaid(val topic: Topic, val words: String)

/** What someone meant, said in full. [more] asks for the next headlines rather than the same ones. */
data class Meant(val words: String, val more: Boolean = false)

/**
 * "और कल?" after the weather, "एक और" after the news or a story, "शाम छह बजे" after "when?", the note after "what?".
 * Null if [heard] stands on its own. Only a few known words count, so a new question is never taken for an old one.
 */
fun followUp(heard: String, last: LastSaid, now: LocalDateTime): Meant? {
    val t = plain(heard)
    val words = t.split(" ")
    fun only(known: Regex) = words.all(known::matches)
    return when (last.topic) {
        Topic.WEATHER -> if (!only(DAY_TALK)) null else when {
            asksTomorrow(t) -> Meant(if (asksFog(last.words)) "कल कोहरा होगा क्या" else "कल का मौसम कैसा रहेगा")
            words.any { it == "आज" || it == "टुडे" } -> Meant(if (asksFog(last.words)) "आज कोहरा होगा क्या" else "आज का मौसम कैसा है")
            else -> null
        }
        Topic.MEETINGS -> if (!only(DAY_TALK)) null else dayNamed(words, now.toLocalDate())?.let { Meant("${words.first { w -> dayNamed(listOf(w), now.toLocalDate()) != null }} की मीटिंग बताओ") }
        Topic.NEWS -> when {
            only(MORE_TALK) && words.any(MORE::matches) -> Meant(last.words, more = true)
            only(LANGUAGE_TALK) && words.any(LANGUAGE::matches) -> Meant("$t न्यूज")
            else -> null
        }
        Topic.STORY, Topic.TREAT -> if (only(MORE_TALK) && words.any(MORE::matches)) Meant(last.words) else null
        Topic.OFFER -> if (saysYes(heard)) Meant(last.words) else null
        Topic.QUIZ -> null // the quiz itself takes your answer
        Topic.WHEN_TO_REMIND -> "$heard ${last.words}".takeIf {
            parseReminder(heard, now) == null && (parseReminder(it, now) is Asked.Keep || TIME_TALK.containsMatchIn(t) && words.size <= 6)
        }?.let { Meant(it) }
        Topic.WHAT_TO_NOTE -> if (parseReminder(heard, now) != null || parseCommand(heard) != null || asksMessages(heard, recent = false) != null) null
            else Meant("नोट करो $heard")
    }
}

/**
 * Whether [heard] is surely meant for Kubo. When Kubo spoke first nobody called it, so the mic may pick up people talking
 * to each other, and only what code understands counts.
 */
fun surelyForKubo(heard: String, before: LastSaid?, recentMessages: Boolean, now: LocalDateTime) =
    before != null && followUp(heard, before, now) != null || asksMessages(heard, recentMessages) != null || asksBrief(heard, now) != null || asksTreat(heard) != null || asksQuiz(heard) ||
        before?.topic == Topic.OFFER && saysNo(heard) ||
        parseReminder(heard, now) != null || parseCommand(heard) != null || dangerIn(heard) != null

private const val SMALL = "और|एंड|अच्छा|फिर|तो|भी|का|के|की|लिए|क्या|बताओ|बताइए|बता|दो|दीजिए|सुनाओ|सुनाइए|सुना|प्लीज|टेल|मी"
private val DAY_TALK = Regex("$SMALL|आज|कल|टुडे|ट[ुू]म[ाॉो]र[ोौ]|कैसा|कैसी|रहेगा|होगा|है|वॉट|वट|व्हाट|अबाउट|हाउ")
private val MORE = Regex("और|दूसर[ाी]|अगल[ाी]|नेक्स्ट|मोर|अनदर|एनदर|अनादर")
private val MORE_TALK = Regex("$SMALL|${MORE.pattern}|एक|वन|कुछ|कोई|खबर|खबरें|न्यूज|कहानी|स्टोरी|द")
private val LANGUAGE = Regex("इंग्लिश|अंग्रेजी|हिंदी|हिन्दी")
private val LANGUAGE_TALK = Regex("$SMALL|${LANGUAGE.pattern}|में|इन|अब")
private val TIME_TALK = Regex("बज[ेक]|मिनट|मिनिट|घंट|सुबह|शाम|दोपहर|रात|कल")
