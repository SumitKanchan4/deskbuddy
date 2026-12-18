package app.deskbuddy

import kotlin.math.sqrt

/** The buddy's name: written in English, written in Hindi, and how its voice says it in both. */
const val BUDDY_NAME = "Kubo"
const val BUDDY_NAME_HINDI = "कूबो"
const val BUDDY_NAME_SOUND = "kˈuːboː"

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
