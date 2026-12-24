package app.deskbuddy

import app.deskbuddy.MotionDetector.Event
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionDetectorTest {
    private val g = 9.81f
    private val d = MotionDetector()
    private var t = 0L

    /** Feeds [ms] of 50 Hz samples and returns the events, with the time each happened. */
    private fun feed(ms: Long, sample: (Long) -> Triple<Float, Float, Float>): List<Pair<Event, Long>> {
        val out = mutableListOf<Pair<Event, Long>>()
        val end = t + ms
        while (t < end) {
            val (x, y, z) = sample(t)
            d.onSample(x, y, z, t)?.let { out += it to t }
            t += 20
        }
        return out
    }

    private val faceUp = { _: Long -> Triple(0f, 0f, g) }
    private val faceDown = { _: Long -> Triple(0.5f, -0.3f, -g) }
    private val shaking = { ms: Long -> Triple(if ((ms / 20) % 2 == 0L) 20f else -20f, 0f, g) }

    @Test
    fun stillPhoneDoesNothing() {
        assertTrue(feed(3000, faceUp).isEmpty())
        assertFalse(d.faceDown)
    }

    @Test
    fun flipFaceDownThenBackUp() {
        feed(500, faceUp)
        val down = feed(1500, faceDown)
        assertEquals(listOf(Event.FACE_DOWN), down.map { it.first })
        assertTrue("needs about 0.8 s face down", down[0].second - 500 in 780..840)
        assertTrue(d.faceDown)

        val up = feed(1000, faceUp)
        assertEquals(listOf(Event.FACE_UP), up.map { it.first })
        assertFalse(d.faceDown)
    }

    @Test
    fun briefFaceDownIsIgnored() {
        feed(500, faceDown)
        assertTrue(feed(1000, faceUp).isEmpty())
        assertFalse(d.faceDown)
    }

    @Test
    fun shakeOnceWithCooldown() {
        feed(200, faceUp)
        val events = feed(1500, shaking)
        assertEquals("one shake per 2 s cooldown", listOf(Event.SHAKE), events.map { it.first })
        assertTrue("needs at least 0.25 s of shaking", events[0].second - 200 >= 250)
    }

    @Test
    fun singleBumpIsNotAShake() {
        feed(200, faceUp)
        feed(60) { Triple(25f, 0f, g) }
        assertTrue(feed(1000, faceUp).isEmpty())
    }

    @Test
    fun liftedFromTheDesk() {
        assertTrue(feed(4000, faceUp).isEmpty())
        assertTrue("a knock isn't a lift", feed(100) { Triple(4f, 0f, g) }.isEmpty() && feed(500, faceUp).isEmpty())
        val inHand = { _: Long -> Triple(0f, 6.9f, 6.9f) }
        assertEquals(listOf(Event.LIFTED), feed(2000, inHand).map { it.first })
        assertTrue("held still, it's lifted no more", feed(5000, inHand).isEmpty())
    }
}
