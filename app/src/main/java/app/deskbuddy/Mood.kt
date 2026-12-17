package app.deskbuddy

import java.util.Locale

/** Everything Wall-E's face can show. */
enum class Mood { NEUTRAL, CHEERFUL, HAPPY, SURPRISED, SLEEPY, DIZZY, QUIET, FOCUSED }

/** What Wall-E knows about the phone and the day, apart from touches. */
data class Signals(
    val hour: Int,
    val batteryPct: Int = 100,
    val inCall: Boolean = false,
    val dnd: Boolean = false,
    val faceDown: Boolean = false,
    val focus: FocusPhase = FocusPhase.IDLE,
)

const val LOW_BATTERY_PCT = 20
const val IDLE_SLEEP_MS = 10 * 60 * 1000L

fun isMorning(hour: Int) = hour in 5..11
fun isNight(hour: Int) = hour >= 22 || hour < 5

/**
 * Wall-E's resting mood, before any touch reaction. Earlier rules win:
 * calls and face down hush Wall-E, focus comes next, then tiredness, then Do Not Disturb, then the time of day.
 */
fun baseMood(s: Signals, idleMs: Long): Mood = when {
    s.inCall || s.faceDown -> Mood.QUIET
    s.focus == FocusPhase.FOCUS -> Mood.FOCUSED
    s.focus == FocusPhase.BREAK -> Mood.CHEERFUL
    isNight(s.hour) || s.batteryPct <= LOW_BATTERY_PCT -> Mood.SLEEPY
    s.dnd -> Mood.QUIET
    idleMs >= IDLE_SLEEP_MS -> Mood.SLEEPY
    isMorning(s.hour) -> Mood.CHEERFUL
    else -> Mood.NEUTRAL
}

/** Wall-E never talks over a call, during Do Not Disturb, or while face down. */
fun canSpeak(s: Signals) = !s.inCall && !s.dnd && !s.faceDown

enum class FocusPhase { IDLE, FOCUS, BREAK }

const val FOCUS_MS = 25 * 60 * 1000L
const val BREAK_MS = 5 * 60 * 1000L

/** The Pomodoro phase for a session started at [startedAt] (wall clock ms; 0 means none). */
fun focusPhase(startedAt: Long, now: Long): FocusPhase {
    if (startedAt <= 0 || now < startedAt) return FocusPhase.IDLE
    val elapsed = now - startedAt
    return when {
        elapsed < FOCUS_MS -> FocusPhase.FOCUS
        elapsed < FOCUS_MS + BREAK_MS -> FocusPhase.BREAK
        else -> FocusPhase.IDLE
    }
}

/** Time left in the current phase, or 0 when idle. */
fun focusRemainingMs(startedAt: Long, now: Long): Long = when (focusPhase(startedAt, now)) {
    FocusPhase.FOCUS -> startedAt + FOCUS_MS - now
    FocusPhase.BREAK -> startedAt + FOCUS_MS + BREAK_MS - now
    FocusPhase.IDLE -> 0
}

/** "24:59" style, rounding up so the timer reads 25:00 at the start and 0:01 in the last second. */
fun clockText(ms: Long): String {
    val total = (ms + 999) / 1000
    return String.format(Locale.ROOT, "%d:%02d", total / 60, total % 60)
}
