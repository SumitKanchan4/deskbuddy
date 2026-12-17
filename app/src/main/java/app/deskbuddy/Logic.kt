package app.deskbuddy

import kotlin.math.sqrt

const val BUDDY_NAME = "Pip"

fun greeting(hour: Int): String = when (hour) {
    in 5..11 -> "Good morning!"
    in 12..16 -> "Good afternoon!"
    in 17..21 -> "Good evening!"
    else -> "Hello, night owl!"
} + " $BUDDY_NAME here."

/*
 * Pip's voice takes its tone from the whole sentence, so a lone "Whoa!" comes out flat.
 * Longer exclamations sound excited, and taking turns keeps them from getting old.
 */
val SHAKE_LINES = listOf(
    "Whoa, whoa, whoa! Everything's spinning!",
    "Whee! I'm so dizzy!",
    "Whoa! Easy there!",
)

/** A shake line, never the same as [previous]. */
fun shakeLine(previous: String?, pick: (Int) -> Int): String {
    val choices = SHAKE_LINES.filter { it != previous }
    return choices[pick(choices.size)]
}

const val FOCUS_START_LINE = "Let's focus for 25 minutes."
const val FOCUS_STOP_LINE = "Okay, focus stopped."
const val BREAK_START_LINE = "Time for a break. Nice work!"
const val BREAK_END_LINE = "Break's over. Ready when you are."

/** Lines Pip says often enough to be worth preparing ahead, so reactions don't lag. */
fun usualLines(hour: Int) =
    listOf(greeting(hour)) + SHAKE_LINES + listOf(FOCUS_START_LINE, FOCUS_STOP_LINE, BREAK_START_LINE, BREAK_END_LINE)

/** Root-mean-square level of 16-bit PCM, 0.0 (silence) to 1.0 (full scale). */
fun rms(buf: ShortArray, n: Int): Double {
    if (n <= 0) return 0.0
    var sum = 0.0
    for (i in 0 until n) {
        val v = buf[i] / 32768.0
        sum += v * v
    }
    return sqrt(sum / n)
}
