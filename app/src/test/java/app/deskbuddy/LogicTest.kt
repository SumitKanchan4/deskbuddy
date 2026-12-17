package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Test

class LogicTest {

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
