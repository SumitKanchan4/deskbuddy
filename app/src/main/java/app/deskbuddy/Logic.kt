package app.deskbuddy

import kotlin.math.sqrt

const val BUDDY_NAME = "Pip"

fun greeting(hour: Int): String = when (hour) {
    in 5..11 -> "Good morning!"
    in 12..16 -> "Good afternoon!"
    in 17..21 -> "Good evening!"
    else -> "Hello, night owl!"
} + " $BUDDY_NAME here."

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
