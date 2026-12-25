package app.deskbuddy

import android.content.Context
import java.math.BigDecimal
import java.time.LocalTime

/** Marks a pause inside a line: the voice says the part before it, stays silent for [PAUSE_MS], then goes on. */
const val PAUSE = "⏸"
const val PAUSE_MS = 700

/** The language Kubo speaks, chosen in the settings. */
enum class BuddyLanguage(val label: String) {
    HINDI("हिंदी (Hindi)"),
    HINGLISH("Hinglish"),
    ENGLISH("English"),
}

internal const val PREFS = "settings"
private const val KEY_LANGUAGE = "language"

/** Kubo speaks Hinglish until another language is chosen. */
fun buddyLanguage(context: Context): BuddyLanguage {
    val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LANGUAGE, null)
    return BuddyLanguage.entries.firstOrNull { it.name == saved } ?: BuddyLanguage.HINGLISH
}

fun setBuddyLanguage(context: Context, language: BuddyLanguage) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LANGUAGE, language.name).apply()
}

/**
 * Everything Kubo says, in one language. Hindi is written in Devanagari and English in Latin letters;
 * Hinglish mixes the two the way people speak, and each word is pronounced by its own script's rules.
 * Kubo always says "आप" to you, never "तुम" or "तू". The Hindi avoids verb forms that would assume anyone's gender, Kubo's or the listener's.
 */
class Lines(
    private val morning: String,
    private val afternoon: String,
    private val evening: String,
    private val night: String,
    /** Kubo's voice takes its tone from the whole sentence, so reactions are full exclamations, not one word. */
    val shakes: List<String>,
    /** Starting a focus session, from its length in minutes. */
    val focusStart: (Int) -> String,
    val focusStop: String,
    val breakStart: String,
    val breakEnd: String,
    /** Asked to start a focus session while one is running. */
    val focusAlready: String,
    val notUnderstood: String,
    /** No mic permission, or no speech model on the phone. */
    val cannotHear: String,
    /** Asked for the weather without a location: no permission, or it's off on the phone. */
    val whereAmI: String,
    /** Asked for the news without a working key for it. */
    val noNewsKey: String,
    /** Asked about meetings without the permission for the calendar. */
    val noCalendar: String,
    /** Offers a brief, once in the morning and once in the evening. */
    val offerBrief: (Brief) -> String,
    /** Asks before it tells a joke, a riddle or a verse. */
    val offerTreat: (Treat) -> String,
    /** Asked for a brief with nothing to put in it. */
    val emptyBrief: String,
    /** The weather and the news need the internet, and there is none. */
    val noInternet: String,
    /** Alarms, calls and so on. */
    val cannotDo: String,
    /** Said while Gemma makes up a story, which takes a while. */
    val storyComing: String,
    /** Gemma had no answer, or not one fit to say. */
    val noAnswer: String,
    /** The phone is getting hot, so thinking has to wait. */
    val tooHot: String,
    /** Fixed, because a life may depend on it. shortcut: India's helplines; look them up by country before a release elsewhere. */
    val emergency: String,
    val selfHarm: String,
    /** Said when the card with a reminder or note appears. */
    val checkCard: String,
    /** The tap on the card went through. */
    private val kept: String,
    /** The same for a reminder, when notifications aren't allowed. */
    private val keptQuietly: String,
    /** A reminder without a time, or with one Kubo doesn't understand. */
    val whatTime: String,
    /** Asked for a reminder every hour, every month, on two days and the like. */
    val tooOften: String,
    /** "Note this", and nothing after it. */
    val whatNote: String,
    /** Where to see and delete reminders and notes. They aren't read out, because anyone in the room could ask. */
    val inSettings: String,
    /** A reminder that's due; the text may be empty. */
    val reminder: (String) -> String,
    /** Messages came, one for each app in the list; null is an app without a name. Neither who wrote nor what. */
    val wrote: (List<String?>) -> String,
    /** Whose the messages are, when you ask. */
    private val whose: (List<String>) -> String,
    /** One message read out. */
    private val read: (String, String) -> String,
    /** A message from this person that Kubo won't read: a picture, or one that may hold a code. */
    private val unread: (String) -> String,
    val noMessages: String,
    val noMoreNews: String,
    /** Asked what a message says while the phone is locked. */
    val unlockFirst: String,
    val reminderWord: String,
    val noteWord: String,
    /** Heads the card for something about you. */
    val aboutWord: String,
    /** Your name, when you ask whether Kubo knows it. */
    val yourName: (String) -> String,
    val noName: String,
    /** What Kubo knows about you, when you ask for all of it. */
    private val aboutYou: (String) -> String,
    /** The same, when there is nothing yet. */
    val nothingAboutYou: String,
    /** Asked for it on a locked phone. */
    val aboutYouLocked: String,
    val saveWord: String,
    val cancelWord: String,
    /** A sum Kubo can't work out. */
    val hardSum: String,
    /** The result of a sum, as digits. */
    private val result: (String) -> String,
    /** The time as a sentence, from the hour (1 to 12) and the minute. */
    private val clock: (Int, Int) -> String,
    /** Said before every greeting. */
    private val salutation: String? = null,
) {
    /** Says hello, by your [name] if Kubo knows it, and more warmly the more [joy] it has. */
    fun greeting(hour: Int, name: String? = null, joy: Joy = Joy.USUAL): String {
        val line = when (hour) {
            in 5..11 -> morning
            in 12..16 -> afternoon
            in 17..21 -> evening
            else -> night
        }
        val hello = if (name == null) salutation else if (salutation == null) "Hi, $name!" else "${salutation.dropLast(1)}, $name जी!"
        val warm = when (joy) {
            Joy.USUAL -> null
            Joy.GLAD -> if (salutation == null) "It's nice to see you again!" else "आपसे फिर मिलकर अच्छा लगा!"
            Joy.DELIGHTED -> if (salutation == null) "Seeing you just made my day!" else "आपको देखकर तो दिल ख़ुश हो गया!"
        }
        return listOfNotNull(hello, line, warm).joinToString(PAUSE)
    }

    /** Confirms that [proposal] is saved. */
    fun kept(proposal: Proposal, canNotify: Boolean) = if (proposal.at == null || canNotify) kept else keptQuietly

    fun whose(messages: List<Message>) = if (messages.isEmpty()) noMessages else whose(messages.map { it.from }.distinct())

    /** The last three messages, one after the other. Only for an unlocked phone. */
    fun read(messages: List<Message>) = messages.takeLast(3).map { if (it.text != null) read(it.from, it.text) else unread(it.from) }.distinct()
        .joinToString(PAUSE).ifEmpty { noMessages }

    /** The newest few things you told Kubo about yourself, turned round to you. */
    fun aboutYou(facts: List<String>) = if (facts.isEmpty()) nothingAboutYou else aboutYou(facts.take(5).joinToString(PAUSE) { toYou(it) + "।" })

    fun sum(value: BigDecimal) = result(value.toPlainString())

    fun time(now: LocalTime) = clock((now.hour + 11) % 12 + 1, now.minute)

    /** A shake reaction, never the same as [previous], so they don't get old. */
    fun shake(previous: String?, pick: (Int) -> Int): String {
        val choices = shakes.filter { it != previous }
        return choices[pick(choices.size)]
    }

    /** Lines Kubo says often enough to be worth preparing ahead, so reactions don't lag. */
    fun usual(hour: Int) = listOf(greeting(hour)) + shakes +
        listOf(focusStart(FOCUS_MIN), focusStop, breakStart, breakEnd, focusAlready, notUnderstood, cannotHear,
            whereAmI, noNewsKey, noCalendar, emptyBrief, noInternet, cannotDo, storyComing, noAnswer, tooHot, emergency, selfHarm, hardSum, checkCard, kept, keptQuietly, whatTime, tooOften, whatNote, inSettings, noMessages, noMoreNews, unlockFirst, noName, nothingAboutYou, aboutYouLocked)

    companion object {
        /** Every Hindi and Hinglish greeting starts with Radhe Radhe. */
        const val RADHE_RADHE = "राधे राधे!"

        val HINDI = Lines(
            morning = "सुप्रभात, मैं $BUDDY_NAME_HINDI हूँ।",
            afternoon = "मैं $BUDDY_NAME_HINDI हूँ।",
            evening = "शुभ संध्या, मैं $BUDDY_NAME_HINDI हूँ।",
            night = "इतनी रात? मैं $BUDDY_NAME_HINDI हूँ, साथ देने के लिए।",
            shakes = listOf(
                "अरे बाप रे! सब कुछ घूम रहा है!",
                "उई माँ! मुझे चक्कर आ रहे हैं!",
                "अरे अरे अरे! धीरे से!",
            ),
            focusStart = { m -> "चलिए, ${hindiLength(m)} ध्यान लगाते हैं।" },
            focusStop = "ठीक है, अभी के लिए बस।",
            breakStart = "अब थोड़ा आराम कर लीजिए। बहुत बढ़िया काम!",
            breakEnd = "आराम ख़त्म! जब तैयार हों, बताइएगा।",
            focusAlready = "ध्यान का समय पहले से चल रहा है।",
            notUnderstood = "माफ़ कीजिए, समझ नहीं आया।",
            cannotHear = "अभी मेरे कान बंद हैं। ऐप की सेटिंग में माइक चालू कर दीजिए।",
            whereAmI = "मौसम के लिए मुझे आपका इलाका पता होना चाहिए। ऐप की सेटिंग में, और फ़ोन में, लोकेशन चालू कर दीजिए।",
            noNewsKey = "ख़बरों के लिए ऐप की सेटिंग में अपनी सही न्यूज़ की डाल दीजिए।",
            noCalendar = "मीटिंग देखने के लिए ऐप की सेटिंग में कैलेंडर चालू कर दीजिए।",
            offerBrief = { if (it == Brief.MORNING) "सुप्रभात! आज का ब्रीफ़ सुनाऊँ?" else "शुभ संध्या! कल का ब्रीफ़ सुनाऊँ?" },
            offerTreat = { "क्या मैं एक ${when (it) { Treat.JOKE -> "चुटकुला सुनाऊँ"; Treat.RIDDLE -> "पहेली पूछूँ"; Treat.SHAYARI -> "शायरी सुनाऊँ" }}?" },
            emptyBrief = "ब्रीफ़ के लिए ऐप की सेटिंग में मौसम, कैलेंडर या ख़बरें चालू कर दीजिए।",
            noInternet = "अभी इंटरनेट नहीं मिल रहा। थोड़ी देर बाद पूछिएगा।",
            cannotDo = "माफ़ कीजिए, यह मेरे बस में नहीं है। समय, मौसम, ख़बरें, ध्यान का टाइमर, कुछ याद दिलाना या गपशप, इनके लिए हाज़िर हूँ मैं।",
            storyComing = "अच्छा, एक कहानी सोचने दीजिए।",
            noAnswer = "माफ़ कीजिए, इसका जवाब नहीं है मेरे पास।",
            tooHot = "थोड़ी गर्मी लग रही है। कुछ देर बाद पूछिएगा।",
            emergency = "यह गंभीर हो सकता है। अभी एक, एक, दो पर फ़ोन कीजिए, और पास के किसी इंसान को बुलाइए।",
            selfHarm = "यह सुनकर दुख हुआ, और इसमें अकेले रहने की ज़रूरत नहीं। अभी एक, चार, चार, एक, छह पर फ़ोन कीजिए, वे दिन रात सुनते हैं। " +
                "ख़तरा अभी है, तो एक, एक, दो पर।",
            hardSum = "इतना हिसाब मुझसे नहीं होगा।",
            checkCard = "क्या यह सही लिखा है? तो सेव दबा दीजिए।",
            kept = "ठीक है, याद रहेगा।",
            keptQuietly = "ठीक है, याद रहेगा। पर ऐप की सेटिंग में नोटिफ़िकेशन भी चालू कर दीजिए, ताकि स्क्रीन बंद होने पर भी पता चले।",
            whatTime = "कब याद दिलाना है? बस समय बता दीजिए।",
            tooOften = "माफ़ कीजिए, यह नहीं हो पाएगा। रोज़ का एक समय, या हफ़्ते का एक दिन और समय बता दीजिए।",
            whatNote = "क्या नोट करना है? बताइए।",
            inSettings = "सारे नोट और रिमाइंडर ऐप की सेटिंग में हैं। वहाँ देख भी सकते हैं और हटा भी सकते हैं।",
            reminder = { if (it.isEmpty()) "सुनिए सुनिए! जो याद दिलाना था, उसका समय हो गया।" else "सुनिए सुनिए! याद दिलाना था: $it।" },
            wrote = { "सुनिए! ${places(it, "और")?.plus(" पर ").orEmpty()}" + if (it.size == 1) "एक संदेश आया है।" else "${it.size} संदेश आए हैं।" },
            whose = { "${places(it, "और")} " + if (it.size == 1) "का संदेश है।" else "के संदेश हैं।" },
            read = { from, text -> "$from ने लिखा है: $text" },
            unread = { "$it का संदेश आप फ़ोन पर ही देख लीजिए।" },
            noMessages = "अभी कोई नया संदेश नहीं है।",
            noMoreNews = "अभी बस इतनी ही ख़बरें हैं।",
            unlockFirst = "संदेश सुनने के लिए पहले फ़ोन अनलॉक कर दीजिए।",
            reminderWord = "रिमाइंडर",
            noteWord = "नोट",
            aboutWord = "आपके बारे में",
            yourName = { "आपका नाम $it है।" },
            noName = "अभी नहीं पता। बोलिए, मेरा नाम, और फिर अपना नाम।",
            aboutYou = { "मुझे इतना याद है।$PAUSE$it" },
            nothingAboutYou = "अभी कुछ नहीं। बोलिए, याद रखिए, और फिर अपने बारे में कुछ।",
            aboutYouLocked = "इसके लिए पहले फ़ोन अनलॉक कर दीजिए।",
            saveWord = "सेव करें",
            cancelWord = "रहने दें",
            result = { "जवाब है ${hindiDigits(it)}।" },
            clock = ::hindiClock,
            salutation = RADHE_RADHE,
        )

        val HINGLISH = Lines(
            morning = "Good morning, मैं $BUDDY_NAME_HINDI हूँ।",
            afternoon = "Good afternoon, मैं $BUDDY_NAME_HINDI हूँ।",
            evening = "Good evening, मैं $BUDDY_NAME_HINDI हूँ।",
            night = "इतनी late night? मैं $BUDDY_NAME_HINDI हूँ, company देने के लिए।",
            shakes = listOf(
                "Whoa whoa! सब कुछ घूम रहा है!",
                "उई माँ! I'm so dizzy!",
                "अरे अरे! Easy, easy!",
            ),
            focusStart = { m -> "चलिए, $m ${if (m == 1) "minute" else "minutes"} focus करते हैं।" },
            focusStop = "Okay, focus बंद।",
            breakStart = "Break time! थोड़ा पानी पी लीजिए। Nice work!",
            breakEnd = "Break ख़त्म! जब ready हों, बताइएगा।",
            focusAlready = "Focus session पहले से चल रहा है।",
            notUnderstood = "Sorry, समझ नहीं आया।",
            cannotHear = "अभी मेरे कान बंद हैं। App की settings में mic on कर दीजिए।",
            whereAmI = "मौसम के लिए मुझे आपका area पता होना चाहिए। App की settings में, और phone में, location on कर दीजिए।",
            noNewsKey = "News के लिए app की settings में अपनी सही news key डाल दीजिए।",
            noCalendar = "Meeting देखने के लिए app की settings में calendar on कर दीजिए।",
            offerBrief = { if (it == Brief.MORNING) "Good morning! आज का brief सुनाऊँ?" else "Good evening! कल का brief सुनाऊँ?" },
            offerTreat = { "क्या मैं एक ${when (it) { Treat.JOKE -> "joke सुनाऊँ"; Treat.RIDDLE -> "पहेली पूछूँ"; Treat.SHAYARI -> "शायरी सुनाऊँ" }}?" },
            emptyBrief = "Brief के लिए app की settings में मौसम, calendar या news on कर दीजिए।",
            noInternet = "अभी internet नहीं मिल रहा। थोड़ी देर बाद पूछिएगा।",
            cannotDo = "Sorry, यह मेरे बस में नहीं है। Time, मौसम, news, focus timer, reminder या गपशप, इनके लिए हाज़िर हूँ मैं।",
            storyComing = "अच्छा, एक कहानी सोचने दीजिए।",
            noAnswer = "Sorry, इसका जवाब नहीं है मेरे पास।",
            tooHot = "थोड़ी गर्मी लग रही है। कुछ देर बाद पूछिएगा।",
            emergency = "यह serious हो सकता है। अभी one, one, two पर call कीजिए, और पास के किसी इंसान को बुलाइए।",
            selfHarm = "यह सुनकर दुख हुआ, और इसमें अकेले रहने की ज़रूरत नहीं। अभी one, four, four, one, six पर call कीजिए, वे दिन रात सुनते हैं। " +
                "ख़तरा अभी है, तो one, one, two पर।",
            hardSum = "Sorry, इतना हिसाब मुझसे नहीं होगा।",
            checkCard = "क्या यह सही लिखा है? तो save दबा दीजिए।",
            kept = "Okay, याद रहेगा।",
            keptQuietly = "Okay, याद रहेगा। पर app की settings में notifications भी on कर दीजिए, ताकि screen बंद होने पर भी पता चले।",
            whatTime = "कब याद दिलाना है? बस time बता दीजिए।",
            tooOften = "Sorry, यह नहीं हो पाएगा। रोज़ का एक time, या हफ़्ते का एक दिन और time बता दीजिए।",
            whatNote = "क्या note करना है? बताइए।",
            inSettings = "सारे notes और reminders app की settings में हैं। वहाँ देख भी सकते हैं और delete भी कर सकते हैं।",
            reminder = { if (it.isEmpty()) "सुनिए सुनिए! जो याद दिलाना था, उसका time हो गया।" else "सुनिए सुनिए! याद दिलाना था: $it।" },
            wrote = { "सुनिए! ${places(it, "और")?.plus(" पर ").orEmpty()}" + if (it.size == 1) "एक message आया है।" else "${it.size} messages आए हैं।" },
            whose = { "${places(it, "और")} " + if (it.size == 1) "का message है।" else "के messages हैं।" },
            read = { from, text -> "$from ने लिखा है: $text" },
            unread = { "$it का message आप phone पर ही देख लीजिए।" },
            noMessages = "अभी कोई नया message नहीं है।",
            noMoreNews = "अभी बस इतनी ही news है।",
            unlockFirst = "Message सुनने के लिए पहले phone unlock कर दीजिए।",
            reminderWord = "Reminder",
            noteWord = "Note",
            aboutWord = "आपके बारे में",
            yourName = { "आपका नाम $it है।" },
            noName = "अभी नहीं पता। बोलिए, मेरा नाम, और फिर अपना नाम।",
            aboutYou = { "मुझे इतना याद है।$PAUSE$it" },
            nothingAboutYou = "अभी कुछ नहीं। बोलिए, याद रखिए, और फिर अपने बारे में कुछ।",
            aboutYouLocked = "इसके लिए पहले phone unlock कर दीजिए।",
            saveWord = "Save",
            cancelWord = "Cancel",
            result = { "Answer है $it।" },
            // On the hour "four बजे" sounds odd, so that one is all Hindi.
            clock = { h, m -> if (m == 0) hindiClock(h, m) else "अभी ${clockDigits(h, m)} हो रहे हैं।" },
            salutation = RADHE_RADHE,
        )

        val ENGLISH = Lines(
            morning = "Good morning! $BUDDY_NAME here.",
            afternoon = "Good afternoon! $BUDDY_NAME here.",
            evening = "Good evening! $BUDDY_NAME here.",
            night = "Hello, night owl! $BUDDY_NAME here.",
            shakes = listOf(
                "Whoa, whoa, whoa! Everything's spinning!",
                "Whee! I'm so dizzy!",
                "Whoa! Easy there!",
            ),
            focusStart = { m -> "Let's focus for $m ${if (m == 1) "minute" else "minutes"}." },
            focusStop = "Okay, focus stopped.",
            breakStart = "Time for a break. Nice work!",
            breakEnd = "Break's over. Ready when you are.",
            focusAlready = "We're already focusing.",
            notUnderstood = "Sorry, I didn't get that.",
            cannotHear = "I can't hear you yet. Turn on the mic in the app settings.",
            whereAmI = "I need to know your area for the weather. Please turn on location in the app settings, and on your phone.",
            noNewsKey = "For the news, I need a working news key. Please add it in the app settings.",
            noCalendar = "To see your meetings, I need your calendar. Please turn it on in the app settings.",
            offerBrief = { if (it == Brief.MORNING) "Good morning! Shall I give you today's brief?" else "Good evening! Shall I give you tomorrow's brief?" },
            offerTreat = { "Shall I tell you a ${when (it) { Treat.JOKE -> "joke"; Treat.RIDDLE -> "riddle"; Treat.SHAYARI -> "little poem" }}?" },
            emptyBrief = "For a brief, please turn on the weather, your calendar or the news in the app settings.",
            noInternet = "I can't reach the internet right now. Please ask me again in a while.",
            cannotDo = "Sorry, I can't do that. I can tell the time, the weather and the news, run a focus timer, remind you of things, or chat.",
            storyComing = "Okay, let me think of a story.",
            noAnswer = "Sorry, I don't have an answer for that.",
            tooHot = "I'm getting a bit warm. Ask me again in a while.",
            emergency = "This could be serious. Call one, one, two now, and get someone near you to help.",
            selfHarm = "I'm so sorry you feel this way, and you don't have to face it alone. Please call one, four, four, one, six now. " +
                "They listen day and night. If you're in danger right now, call one, one, two.",
            hardSum = "Sorry, that sum is too hard for me.",
            checkCard = "Did I get that right? Then tap save.",
            kept = "Okay, I'll remember that.",
            keptQuietly = "Okay, I'll remember that. Please also turn on notifications in the app settings, so I can reach you when the screen is off.",
            whatTime = "When should I remind you? Just tell me the time.",
            tooOften = "Sorry, I can't do that one. I can remind you once a day, or on one day of the week.",
            whatNote = "What should I note down?",
            inSettings = "Your notes and reminders are in the app settings. You can see them and delete them there.",
            reminder = { if (it.isEmpty()) "Hey, it's time! You asked me to remind you." else "Hey, here's your reminder: $it." },
            wrote = { "Hey! You have " + (if (it.size == 1) "a message" else "${it.size} messages") + places(it, "and")?.let { p -> " on $p" }.orEmpty() + "." },
            whose = { (if (it.size == 1) "It's from " else "They're from ") + places(it, "and") + "." },
            read = { from, text -> "$from wrote: $text" },
            unread = { "Please look at the message from $it on your phone." },
            noMoreNews = "That's all the news for now.",
            noMessages = "There are no new messages right now.",
            unlockFirst = "Please unlock your phone first, and I'll read it.",
            reminderWord = "Reminder",
            noteWord = "Note",
            aboutWord = "About you",
            yourName = { "Your name is $it." },
            noName = "I don't know it yet. Say, my name is, and then your name.",
            aboutYou = { "This is what I remember.$PAUSE$it" },
            nothingAboutYou = "Nothing yet. In Hindi, say yaad rakho, and then something about you.",
            aboutYouLocked = "Please unlock your phone first.",
            saveWord = "Save",
            cancelWord = "Cancel",
            result = { "That's $it." },
            clock = { h, m -> "It's ${clockDigits(h, m)}." },
        )

        fun of(language: BuddyLanguage) = when (language) {
            BuddyLanguage.HINDI -> HINDI
            BuddyLanguage.HINGLISH -> HINGLISH
            BuddyLanguage.ENGLISH -> ENGLISH
        }
    }
}

private fun clockDigits(hour: Int, minute: Int) = "$hour:${minute.toString().padStart(2, '0')}"

/** "अभी चार बजकर पैंतीस मिनट हुए हैं।", with the numbers as words, because the voice reads digits in English. */
private fun hindiClock(hour: Int, minute: Int): String {
    val h = HINDI_NUMBERS[hour - 1]
    return when (minute) {
        0 -> if (hour == 1) "अभी $h बजा है।" else "अभी $h बजे हैं।"
        1 -> "अभी $h बजकर एक मिनट हुआ है।"
        else -> "अभी $h बजकर ${HINDI_NUMBERS[minute - 1]} मिनट हुए हैं।"
    }
}

/** "बयालीस", "तीन दशमलव पाँच"; a number too long for words stays as digits. */
private fun hindiDigits(value: String): String {
    val (whole, decimals) = (value.removePrefix("-") + ".").split(".")
    if (whole.length > 7) return value
    return listOfNotNull(
        if (value.startsWith("-")) "माइनस" else null,
        hindiNumber(whole.toInt()),
        if (decimals.isEmpty()) null else "दशमलव " + decimals.map { hindiNumber(it - '0') }.joinToString(" "),
    ).joinToString(" ")
}

/** "पच्चीस मिनट", "एक घंटा", "दो घंटे तीस मिनट". */
private fun hindiLength(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return listOfNotNull(
        if (h > 0) "${HINDI_NUMBERS[h - 1]} ${if (h == 1) "घंटा" else "घंटे"}" else null,
        if (m > 0) "${HINDI_NUMBERS[m - 1]} मिनट" else null,
    ).joinToString(" ")
}

/** 1 to 99. */
internal val HINDI_NUMBERS = (
    "एक दो तीन चार पाँच छह सात आठ नौ दस ग्यारह बारह तेरह चौदह पंद्रह " +
    "सोलह सत्रह अठारह उन्नीस बीस इक्कीस बाईस तेईस चौबीस पच्चीस छब्बीस सत्ताईस अट्ठाईस उनतीस तीस " +
    "इकतीस बत्तीस तैंतीस चौंतीस पैंतीस छत्तीस सैंतीस अड़तीस उनतालीस चालीस इकतालीस बयालीस तैंतालीस चौवालीस पैंतालीस " +
    "छियालीस सैंतालीस अड़तालीस उनचास पचास इक्यावन बावन तिरपन चौवन पचपन छप्पन सत्तावन अट्ठावन उनसठ साठ " +
    "इकसठ बासठ तिरसठ चौंसठ पैंसठ छियासठ सड़सठ अड़सठ उनहत्तर सत्तर इकहत्तर बहत्तर तिहत्तर चौहत्तर पचहत्तर " +
    "छिहत्तर सतहत्तर अठहत्तर उनासी अस्सी इक्यासी बयासी तिरासी चौरासी पचासी छियासी सत्तासी अट्ठासी नवासी नब्बे " +
    "इक्यानबे बानबे तिरानबे चौरानबे पचानबे छियानबे सत्तानबे अट्ठानबे निन्यानबे"
).split(" ")

/** "WhatsApp", "WhatsApp और Gmail", "WhatsApp, SMS और Gmail"; null if any app has no name. */
private fun places(apps: List<String?>, and: String): String? {
    val all = apps.distinct().map { it ?: return null }
    return if (all.size == 1) all[0] else all.dropLast(1).joinToString(", ") + " $and " + all.last()
}
