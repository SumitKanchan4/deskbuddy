package app.deskbuddy

import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Everything Kubo's face can show. */
enum class Mood { NEUTRAL, CHEERFUL, HAPPY, SURPRISED, SLEEPY, DIZZY, QUIET, FOCUSED, LISTENING, THINKING, SAD, SCARED, ANGRY, ALERT }

/** The small silent things Kubo does by itself when it's left alone, and how long each takes. */
enum class Antic(val ms: Long) { LOOK_AROUND(4000), FUNNY_FACE(3500), YAWN(3500), PEEK(5500), WINK(2500), SNEEZE(3500), BALL(7000), DANCE(4500) }

/** What Kubo may do now: it dances only when it's glad. */
fun anticsFor(joy: Joy) = Antic.entries.filter { it != Antic.DANCE || joy != Joy.USUAL }

/**
 * How happy talking with you has made Kubo. It only ever adds to the usual Kubo: nobody is made to feel bad for being away.
 * [from] is the points it takes, and [restMs] about how long Kubo waits between antics.
 */
enum class Joy(val from: Float, val restMs: Long) { USUAL(0f, 60_000), GLAD(5f, 40_000), DELIGHTED(12f, 25_000);
    companion object {
        fun of(points: Float) = entries.last { points >= it.from }
    }
}

private const val MOST_JOY = 20f
private const val A_DAY_MS = 24 * 60 * 60_000f

/** What's left of [points] after [ms]: half of it each day, so after two or three days Kubo is its usual self. */
fun joyLeft(points: Float, ms: Long) = points * 0.5f.pow(max(ms, 0) / A_DAY_MS)

/** One more point for each time you talk to Kubo. */
fun moreJoy(points: Float) = min(points + 1, MOST_JOY)

private const val FIRST_MARK = '\uE000'

/**
 * How Kubo looks and sounds in one part of a story. The voice model has no feelings of its own, so they are made from
 * [speed] and [pitch]. [words] give it away in a story by Gemma, as [plain] spells them.
 */
enum class Feeling(val mood: Mood, val speed: Float, val pitch: Float, val words: Regex?) {
    ANGRY(Mood.ANGRY, 1.02f, 0.92f, Regex("गुस्स|चिल्ला|दहाड|गरज|angry|angrily|roar|shout")),
    SCARED(Mood.SCARED, 1f, 1.08f, Regex("डर|कांप|घबरा|खतर|बचाओ|scared|afraid|fear|danger|help!")),
    SAD(Mood.SAD, 0.82f, 0.95f, Regex("दुख|उदास|रोन|रोय|आंसू|खो गय|अकेल|sad|cried|tears|lost|lonely")),
    SURPRISED(Mood.SURPRISED, 0.95f, 1.1f, Regex("अचानक|तभी|हैरान|अरे|जादु|suddenly|surpris|magic|wow")),
    HAPPY(Mood.HAPPY, 1.04f, 1.06f, Regex("खुश|हंस|मुस्कुर|नाच|मजा|दोस्त|happy|happily|laugh|smil|danc|friend")),
    CALM(Mood.NEUTRAL, 0.95f, 1f, null),

    /** For the words before a story, while Kubo is still thinking of it. */
    IMAGINING(Mood.THINKING, 1f, 1f, null);

    /** Goes in front of a part to be spoken. A private symbol, which no voice reads out. */
    val mark = FIRST_MARK + ordinal

    companion object {
        /** The feeling marked at the start of [part], if any. */
        fun of(part: String) = part.firstOrNull()?.let { c -> entries.find { it.mark == c } }

        /** [text] as it can be read: without marks. */
        fun unmarked(text: String) = text.filter { c -> entries.none { it.mark == c } }
    }
}

/** What Kubo knows about the phone and the day, apart from touches. */
data class Signals(
    val hour: Int,
    val batteryPct: Int = 100,
    val inCall: Boolean = false,
    val dnd: Boolean = false,
    val faceDown: Boolean = false,
    val focus: FocusPhase = FocusPhase.IDLE,
    /** Asked to be quiet, until you talk to Kubo again. */
    val hushed: Boolean = false,
    /** One of your meetings is on. */
    val meeting: Boolean = false,
    val charging: Boolean = false,
    /** The room has been dark for a while; see [Darkness]. */
    val dark: Boolean = false,
    val joy: Joy = Joy.USUAL,
) {
    /** In the dark on the charger, Kubo's face is a clock. */
    val asClock get() = dark && charging
}

// shortcut: both are guesses, 10 being about a dim lamp; set them from the "someone's here" lines in the log after a few days.
internal const val LIT_LUX = 10f
private const val DARK_LUX = 3f
private const val DARK_MS = 10_000L

/** Tells when the room is dark: after ten seconds of it, so a hand over the phone doesn't count, until it's lit again. */
class Darkness {
    var dark = false
        private set
    private var since: Long? = null

    /** Call every second or so. [lux] is null if the phone can't tell. */
    fun check(lux: Float?, now: Long): Boolean {
        if (lux == null || lux >= LIT_LUX) dark = false
        if (lux == null || lux >= DARK_LUX) since = null // in between it stays as it was, or Kubo's own light would make it flicker
        else if (now - (since ?: now.also { since = it }) >= DARK_MS) dark = true
        return dark
    }
}

const val LOW_BATTERY_PCT = 20

fun isMorning(hour: Int) = hour in 5..11
fun isNight(hour: Int) = hour >= 22 || hour < 5

/**
 * Kubo's resting mood, before any touch reaction. Earlier rules win:
 * calls and face down hush Kubo, focus comes next, then tiredness, then Do Not Disturb, a meeting or being told to hush, then the time of day and how happy you made it.
 */
fun baseMood(s: Signals): Mood = when {
    s.inCall || s.faceDown -> Mood.QUIET
    s.focus == FocusPhase.FOCUS -> Mood.FOCUSED
    s.focus == FocusPhase.BREAK -> Mood.CHEERFUL
    isNight(s.hour) || s.batteryPct <= LOW_BATTERY_PCT -> Mood.SLEEPY
    s.dnd || s.meeting || s.hushed -> Mood.QUIET
    isMorning(s.hour) || s.joy != Joy.USUAL -> Mood.CHEERFUL
    else -> Mood.NEUTRAL
}

/** Kubo never talks over a call, during Do Not Disturb or a meeting, while face down, or after being told to hush. */
fun canSpeak(s: Signals) = !s.inCall && !s.dnd && !s.meeting && !s.faceDown && !s.hushed

/** Left alone, Kubo keeps itself busy, but not while it's tired, a clock or has to stay quiet, or while you focus. */
fun canPlay(s: Signals) = canSpeak(s) && !s.asClock && s.focus == FocusPhase.IDLE && baseMood(s) != Mood.SLEEPY

/** Kubo speaks first only from 8, later than it wakes up: the phone may be charging beside someone still asleep. */
fun canTalkFirst(s: Signals) = canPlay(s) && s.hour >= 8

/** Someone important wrote: said aloud only by day, because the phone may be charging beside someone asleep. */
fun canAnnounce(s: Signals) = canSpeak(s) && s.hour >= 8 && !isNight(s.hour)

/** The mic stays shut during calls and while the phone lies face down. */
fun canListen(s: Signals) = !s.inCall && !s.faceDown

/** Waiting for "Suno Kubo" would write down a whole meeting, so there it takes a double-tap. */
fun canWait(s: Signals) = canListen(s) && !s.meeting

enum class FocusPhase { IDLE, FOCUS, BREAK }

const val FOCUS_MIN = 25
const val FOCUS_MS = FOCUS_MIN * 60 * 1000L
const val BREAK_MS = 5 * 60 * 1000L

/** The Pomodoro phase for a session of [focusMs] started at [startedAt] (wall clock ms; 0 means none). */
fun focusPhase(startedAt: Long, now: Long, focusMs: Long): FocusPhase {
    if (startedAt <= 0 || now < startedAt) return FocusPhase.IDLE
    val elapsed = now - startedAt
    return when {
        elapsed < focusMs -> FocusPhase.FOCUS
        elapsed < focusMs + BREAK_MS -> FocusPhase.BREAK
        else -> FocusPhase.IDLE
    }
}

/** Time left in the current phase, or 0 when idle. */
fun focusRemainingMs(startedAt: Long, now: Long, focusMs: Long): Long = when (focusPhase(startedAt, now, focusMs)) {
    FocusPhase.FOCUS -> startedAt + focusMs - now
    FocusPhase.BREAK -> startedAt + focusMs + BREAK_MS - now
    FocusPhase.IDLE -> 0
}

/** "24:59" style, rounding up so the timer reads 25:00 at the start and 0:01 in the last second. */
fun clockText(ms: Long): String {
    val total = (ms + 999) / 1000
    return String.format(Locale.ROOT, "%d:%02d", total / 60, total % 60)
}
