package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {

    @Test
    fun shakeLineNeverRepeats() {
        for (previous in SHAKE_LINES) {
            for (i in 0 until SHAKE_LINES.size - 1) {
                assertNotEquals(previous, shakeLine(previous) { i })
            }
        }
        assertEquals(SHAKE_LINES[0], shakeLine(null) { 0 })
    }
    @Test
    fun greetingBoundaries() {
        assertTrue(greeting(4).startsWith("Hello, night owl"))
        assertTrue(greeting(5).startsWith("Good morning"))
        assertTrue(greeting(11).startsWith("Good morning"))
        assertTrue(greeting(12).startsWith("Good afternoon"))
        assertTrue(greeting(17).startsWith("Good evening"))
        assertTrue(greeting(22).startsWith("Hello, night owl"))
        assertTrue(greeting(0).endsWith("$BUDDY_NAME here."))
    }

    @Test
    fun rmsLevels() {
        assertEquals(0.0, rms(ShortArray(100), 100), 0.0)
        assertEquals(0.0, rms(ShortArray(0), 0), 0.0)
        val square = ShortArray(100) { if (it % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE }
        assertEquals(1.0, rms(square, 100), 0.001)
        // Only the first n samples count.
        val half = ShortArray(4) { if (it < 2) 16384 else 0 }
        assertEquals(0.5, rms(half, 2), 0.001)
    }
}
