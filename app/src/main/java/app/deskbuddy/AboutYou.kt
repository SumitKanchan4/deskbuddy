package app.deskbuddy

import java.time.LocalDate

/*
 * What Kubo remembers about you: your name, and what you say after "याद रखो". Like a note, it's kept only after your tap,
 * and you see and delete it in the settings. On a locked phone Kubo uses only the name.
 */

private const val NAME = "(?!क्या|कौन|किस|बहुत|नहीं|याद|पता|भी |तो |अच्छा)(\\S+(?: \\S+){0,2}?)"
private val MY_NAME = Regex("^(?:हेलो |हाय |नमस्ते |अरे |जी )?(?:मेरा नाम (?:है $NAME|$NAME है)|माय नेम इ[जस] $NAME)$")
private val ASKS_NAME = Regex("मेरा नाम (क्या|याद|पता|बता|मालूम)|(इ[जस]|नो|रिमेंबर) माय नेम$")
private val ASKS_ALL = Regex("मेरे बारे में.*(क्या|याद|पता|बता|जानत|मालूम)|(नो|रिमेंबर) अबाउट मी")
private val FORGET = Regex("(मेरे बारे में|मेरा नाम).*भूल(?!ना)|फॉरगेट.*(अबाउट मी|माय नेम)")
internal val ME = setOf("मैं", "मैंने", "मुझे", "मुझको", "मुझसे", "मेरा", "मेरी", "मेरे", "माय", "आई")
internal val AROUND = setOf("कि", "प्लीज", "और", "यार", "अरे", "तो", "यह", "ये", "जरा", "दैट", "बात")

private val REMIND_ME = Regex("(?: की| का| को)? (?:याद दिल|रिमाइ).*$")

/** What [heard] says about you without "याद रखो": your name, or a birthday, also when you ask to be reminded of one. Null if it's neither. */
fun factTold(heard: String): String? = heard.takeIf { nameIn(it) != null } ?: heard.replace(REMIND_ME, "").takeIf { birthdayIn(it) != null && "नोट" !in it && "याद" !in it }

/** "मेरा नाम सुमित है": the name, as it was written down, or null. */
fun nameIn(heard: String): String? {
    val said = heard.split(Regex("\\s+")).filter { plain(it).isNotEmpty() }
    val found = MY_NAME.find(plain(heard))?.groups?.drop(1)?.firstNotNullOfOrNull { it } ?: return null
    val name = found.value.split(" ")
    val at = said.map(::plain).windowed(name.size).lastIndexOf(name)
    return said.subList(at, at + name.size).joinToString(" ") { it.trim('।', ',', '.', '?', '!') }
}

/** What there is to keep about you in the words [said] beside "याद रखो", or null if it isn't about you or belongs in a note. */
internal fun factIn(said: List<String>, today: LocalDate): String? {
    val left = said.dropWhile { plain(it) in AROUND }.dropLastWhile { plain(it) in AROUND }
    val words = left.map(::plain)
    if (words.size < 3 || birthdayIn(left.joinToString(" ")) == null && (words.none { it in ME } || dayNamed(words, today) != null)) return null // "मुझे कल दूध लाना है" is a note
    return left.joinToString(" ").trim('।', ',', '.', '?', '!', ' ').take(FACT_MAX).takeUnless(::isSecret)
}

enum class AboutAsk { NAME, ALL, FORGET }

/** Whether [heard] asks what Kubo knows about you, or tells it to forget it. */
fun asksAboutYou(heard: String): AboutAsk? = plain(heard).let { t ->
    when {
        FORGET.containsMatchIn(t) -> AboutAsk.FORGET
        ASKS_NAME.containsMatchIn(t) -> AboutAsk.NAME
        ASKS_ALL.containsMatchIn(t) -> AboutAsk.ALL
        else -> null
    }
}

private val TO_YOU = mapOf(
    "मैं" to "आप", "मैंने" to "आपने", "मुझे" to "आपको", "मुझको" to "आपको", "मुझसे" to "आपसे", "मेरा" to "आपका", "मेरी" to "आपकी", "मेरे" to "आपके",
    "हूं" to "हैं", "माय" to "योर", "आई" to "यू", "एम" to "आर",
)

/** Your words turned round: "मैं पुणे में रहता हूँ" becomes "आप पुणे में रहते हैं". */
internal fun toYou(fact: String): String {
    val said = fact.split(" ")
    return said.indices.joinToString(" ") { i ->
        val word = plain(said[i])
        TO_YOU[word] ?: if (plain(said.getOrElse(i + 1) { "" }) == "हूं" && word.endsWith("ा")) said[i].dropLast(1) + "े" else said[i]
    }
}

/** What Kubo may use of [facts], newest first: on a locked phone only your name. */
fun usable(facts: List<String>, unlocked: Boolean): List<String> = facts.filter { unlocked || nameIn(it) != null }.sortedBy { nameIn(it) == null }

/**
 * [facts] for Gemma, cleaned like everything it hears, and short enough for its small memory. Empty if there are none.
 * shortcut: the name and the newest that fit; pick them by the question once people keep more than a handful.
 */
internal fun aboutYou(facts: List<String>, language: BuddyLanguage): String {
    var room = ABOUT_MAX
    val fit = facts.map { harmless(toYou(it)) }.takeWhile { room -= it.length + 2; room >= 0 }.ifEmpty { return "" }.joinToString("; ")
    return when (language) {
        BuddyLanguage.HINGLISH -> "(सामने वाले के बारे में याद है: $fit। काम आए तभी बोलो।)"
        BuddyLanguage.HINDI -> "(सामने वाले के बारे में याद है: $fit। काम आए तभी बोलो।)"
        BuddyLanguage.ENGLISH -> "(You remember about the person talking to you: $fit. Mention it only when it helps.)"
    }
}

private const val FACT_MAX = 120
private const val ABOUT_MAX = 260
