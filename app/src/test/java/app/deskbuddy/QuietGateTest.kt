package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuietGateTest {

    /** Feeds [seconds] of one loudness and returns how much of it was let through, 0 to 1. */
    private fun QuietGate.hear(level: Float, seconds: Int): Float {
        val n = seconds * 1000 / 32
        return (1..n).count { open(level) } / n.toFloat()
    }

    @Test
    fun restsInAQuietRoomAndOpensForSpeech() {
        val gate = QuietGate()
        gate.hear(0.001f, 60) // learns the room
        assertEquals(0f, gate.hear(0.001f, 60), 0f)
        assertTrue(gate.open(0.003f)) // at once
        assertEquals(1f, gate.hear(0.003f, 5), 0f)
        assertTrue(gate.hear(0.001f, 1) > 0.9f) // a little longer, so the end of the speech is heard too
        assertFalse(gate.open(0.001f))
    }

    @Test
    fun staysOpenUntilItKnowsTheRoom() = assertTrue(QuietGate().open(0.001f))

    @Test
    fun neverClosesInALoudRoom() {
        val gate = QuietGate()
        gate.hear(0.02f, 600)
        assertEquals(1f, gate.hear(0.02f, 60), 0f)
    }
}
