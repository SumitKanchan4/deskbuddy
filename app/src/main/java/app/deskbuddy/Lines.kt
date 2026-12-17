package app.deskbuddy

import android.content.Context

/** Marks a pause inside a line: the voice says the part before it, stays silent for [PAUSE_MS], then goes on. */
const val PAUSE = "⏸"
const val PAUSE_MS = 700

/** The language Wall-E speaks, chosen in the DeskBuddy app. */
enum class BuddyLanguage(val label: String) {
    HINDI("हिंदी (Hindi)"),
    HINGLISH("Hinglish"),
    ENGLISH("English"),
}

private const val PREFS = "settings"
private const val KEY_LANGUAGE = "language"

/** Wall-E speaks Hinglish until another language is chosen. */
fun buddyLanguage(context: Context): BuddyLanguage {
    val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LANGUAGE, null)
    return BuddyLanguage.entries.firstOrNull { it.name == saved } ?: BuddyLanguage.HINGLISH
}

fun setBuddyLanguage(context: Context, language: BuddyLanguage) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LANGUAGE, language.name).apply()
}

/**
 * Everything Wall-E says, in one language. Hindi is written in Devanagari and English in Latin letters;
 * Hinglish mixes the two the way people speak, and each word is pronounced by its own script's rules.
 * The Hindi avoids verb forms that would assume anyone's gender, Wall-E's or the listener's.
 */
class Lines(
    private val morning: String,
    private val afternoon: String,
    private val evening: String,
    private val night: String,
    /** Wall-E's voice takes its tone from the whole sentence, so reactions are full exclamations, not one word. */
    val shakes: List<String>,
    val focusStart: String,
    val focusStop: String,
    val breakStart: String,
    val breakEnd: String,
    /** Said before every greeting. */
    private val salutation: String? = null,
) {
    fun greeting(hour: Int): String {
        val line = when (hour) {
            in 5..11 -> morning
            in 12..16 -> afternoon
            in 17..21 -> evening
            else -> night
        }
        return if (salutation == null) line else "$salutation$PAUSE$line"
    }

    /** A shake reaction, never the same as [previous], so they don't get old. */
    fun shake(previous: String?, pick: (Int) -> Int): String {
        val choices = shakes.filter { it != previous }
        return choices[pick(choices.size)]
    }

    /** Lines Wall-E says often enough to be worth preparing ahead, so reactions don't lag. */
    fun usual(hour: Int) = listOf(greeting(hour)) + shakes + listOf(focusStart, focusStop, breakStart, breakEnd)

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
            focusStart = "चलो, पच्चीस मिनट ध्यान लगाते हैं।",
            focusStop = "ठीक है, अभी के लिए बस।",
            breakStart = "अब थोड़ा आराम कर लो। बहुत बढ़िया काम!",
            breakEnd = "आराम ख़त्म! जब तैयार हो, बताना।",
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
            focusStart = "चलो, 25 minutes focus करते हैं।",
            focusStop = "Okay, focus बंद।",
            breakStart = "Break time! थोड़ा पानी पी लो। Nice work!",
            breakEnd = "Break ख़त्म! जब ready हो, बताना।",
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
            focusStart = "Let's focus for 25 minutes.",
            focusStop = "Okay, focus stopped.",
            breakStart = "Time for a break. Nice work!",
            breakEnd = "Break's over. Ready when you are.",
        )

        fun of(language: BuddyLanguage) = when (language) {
            BuddyLanguage.HINDI -> HINDI
            BuddyLanguage.HINGLISH -> HINGLISH
            BuddyLanguage.ENGLISH -> ENGLISH
        }
    }
}
