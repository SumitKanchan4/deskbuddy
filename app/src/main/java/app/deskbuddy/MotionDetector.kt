package app.deskbuddy

import kotlin.math.abs

/**
 * Turns accelerometer samples (m/s², time in ms) into shake and face-down events.
 * Shake: in the last half second, at least 3 of every 4 samples are well above gravity.
 */
class MotionDetector {

    enum class Event { SHAKE, FACE_DOWN, FACE_UP }

    var faceDown = false
        private set

    private val times = ArrayDeque<Long>()
    private val strong = ArrayDeque<Boolean>()
    private var strongCount = 0
    private var lastShake = Long.MIN_VALUE / 2
    private var downSince = -1L
    private var upSince = -1L

    fun onSample(x: Float, y: Float, z: Float, t: Long): Event? {
        val isStrong = x * x + y * y + z * z > SHAKE_ACCEL * SHAKE_ACCEL
        times.addLast(t)
        strong.addLast(isStrong)
        if (isStrong) strongCount++
        while (t - times.first() > SHAKE_WINDOW_MS) {
            times.removeFirst()
            if (strong.removeFirst()) strongCount--
        }
        if (times.size >= 4 && t - times.first() >= SHAKE_WINDOW_MS / 2 &&
            strongCount * 4 >= times.size * 3 && t - lastShake > SHAKE_COOLDOWN_MS
        ) {
            lastShake = t
            times.clear()
            strong.clear()
            strongCount = 0
            downSince = -1
            return Event.SHAKE
        }

        if (!faceDown) {
            val flatDown = z < -FLAT_Z && abs(x) < FLAT_TILT && abs(y) < FLAT_TILT
            if (!flatDown) downSince = -1
            else if (downSince < 0) downSince = t
            else if (t - downSince >= FACE_DOWN_MS) {
                faceDown = true
                upSince = -1
                return Event.FACE_DOWN
            }
        } else {
            if (z <= -UP_Z) upSince = -1
            else if (upSince < 0) upSince = t
            else if (t - upSince >= FACE_UP_MS) {
                faceDown = false
                downSince = -1
                return Event.FACE_UP
            }
        }
        return null
    }

    private companion object {
        const val SHAKE_ACCEL = 13f // m/s²; gravity alone is 9.8
        const val SHAKE_WINDOW_MS = 500L
        const val SHAKE_COOLDOWN_MS = 2000L
        const val FLAT_Z = 8f
        const val FLAT_TILT = 3f
        const val UP_Z = 5f
        const val FACE_DOWN_MS = 800L
        const val FACE_UP_MS = 300L
    }
}
