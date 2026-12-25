package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class MoodTest {
    private val afternoon = Signals(hour = 14)

    @Test
    fun timeOfDay() {
        assertEquals(Mood.CHEERFUL, baseMood(Signals(hour = 5)))
        assertEquals(Mood.CHEERFUL, baseMood(Signals(hour = 11)))
        assertEquals(Mood.NEUTRAL, baseMood(Signals(hour = 12)))
        assertEquals(Mood.NEUTRAL, baseMood(Signals(hour = 21)))
        assertEquals(Mood.SLEEPY, baseMood(Signals(hour = 22)))
        assertEquals(Mood.SLEEPY, baseMood(Signals(hour = 4)))
    }

    @Test
    fun lowBatteryMakesSleepy() {
        assertEquals(Mood.SLEEPY, baseMood(afternoon.copy(batteryPct = LOW_BATTERY_PCT)))
        assertEquals(Mood.NEUTRAL, baseMood(afternoon.copy(batteryPct = LOW_BATTERY_PCT + 1)))
    }

    @Test
    fun callsAndFaceDownWinOverEverything() {
        val busy = Signals(hour = 23, batteryPct = 5, dnd = true, focus = FocusPhase.FOCUS)
        assertEquals(Mood.QUIET, baseMood(busy.copy(inCall = true)))
        assertEquals(Mood.QUIET, baseMood(busy.copy(faceDown = true)))
    }

    @Test
    fun focusWinsOverTiredness() {
        val night = Signals(hour = 23, batteryPct = 5, dnd = true)
        assertEquals(Mood.FOCUSED, baseMood(night.copy(focus = FocusPhase.FOCUS)))
        assertEquals(Mood.CHEERFUL, baseMood(night.copy(focus = FocusPhase.BREAK)))
    }

    @Test
    fun doNotDisturbIsQuietByDayButSleepyAtNight() {
        assertEquals(Mood.QUIET, baseMood(afternoon.copy(dnd = true)))
        assertEquals(Mood.QUIET, baseMood(Signals(hour = 8, dnd = true)))
        assertEquals(Mood.SLEEPY, baseMood(Signals(hour = 23, dnd = true)))
    }

    @Test
    fun speakingRules() {
        assertTrue(canSpeak(afternoon))
        assertTrue(canSpeak(afternoon.copy(focus = FocusPhase.FOCUS, batteryPct = 5)))
        assertFalse(canSpeak(afternoon.copy(inCall = true)))
        assertFalse(canSpeak(afternoon.copy(dnd = true)))
        assertFalse(canSpeak(afternoon.copy(faceDown = true)))
        assertFalse(canSpeak(afternoon.copy(hushed = true)))
    }

    @Test
    fun startsSomethingItselfOnlyWhenItSuits() {
        val quiet = listOf(
            afternoon.copy(inCall = true), afternoon.copy(dnd = true), afternoon.copy(faceDown = true), afternoon.copy(hushed = true),
            afternoon.copy(focus = FocusPhase.FOCUS), afternoon.copy(focus = FocusPhase.BREAK), afternoon.copy(batteryPct = LOW_BATTERY_PCT),
        )
        for (s in quiet) assertFalse("$s", canPlay(s) || canTalkFirst(s))
        assertEquals((5..21).toList(), (0..23).filter { canPlay(Signals(hour = it)) })
        assertEquals((8..21).toList(), (0..23).filter { canTalkFirst(Signals(hour = it)) }) // no jokes at dawn
    }

    @Test
    fun hushedLooksQuietAndStillListens() {
        assertEquals(Mood.QUIET, baseMood(afternoon.copy(hushed = true)))
        assertEquals(Mood.FOCUSED, baseMood(afternoon.copy(hushed = true, focus = FocusPhase.FOCUS)))
        assertTrue(canListen(afternoon.copy(hushed = true, dnd = true)))
        assertFalse(canListen(afternoon.copy(inCall = true)))
        assertFalse(canListen(afternoon.copy(faceDown = true)))
    }

    @Test
    fun focusPhases() {
        val start = 1_000_000L
        assertEquals(FocusPhase.IDLE, focusPhase(0, start, FOCUS_MS))
        assertEquals(FocusPhase.IDLE, focusPhase(start, start - 1, FOCUS_MS)) // clock moved back
        assertEquals(FocusPhase.FOCUS, focusPhase(start, start, FOCUS_MS))
        assertEquals(FocusPhase.FOCUS, focusPhase(start, start + FOCUS_MS - 1, FOCUS_MS))
        assertEquals(FocusPhase.BREAK, focusPhase(start, start + FOCUS_MS, FOCUS_MS))
        assertEquals(FocusPhase.BREAK, focusPhase(start, start + FOCUS_MS + BREAK_MS - 1, FOCUS_MS))
        assertEquals(FocusPhase.IDLE, focusPhase(start, start + FOCUS_MS + BREAK_MS, FOCUS_MS))
        assertEquals(FOCUS_MS, focusRemainingMs(start, start, FOCUS_MS))
        assertEquals(BREAK_MS, focusRemainingMs(start, start + FOCUS_MS, FOCUS_MS))
        assertEquals(0L, focusRemainingMs(start, start + FOCUS_MS + BREAK_MS, FOCUS_MS))
        val tenMin = 10 * 60_000L
        assertEquals(FocusPhase.FOCUS, focusPhase(start, start + tenMin - 1, tenMin))
        assertEquals(FocusPhase.BREAK, focusPhase(start, start + tenMin, tenMin))
        assertEquals(tenMin, focusRemainingMs(start, start, tenMin))
    }

    @Test
    fun clockTextRoundsUp() {
        assertEquals("25:00", clockText(FOCUS_MS))
        assertEquals("25:00", clockText(FOCUS_MS - 1))
        assertEquals("0:01", clockText(1))
        assertEquals("0:00", clockText(0))
        assertEquals("4:05", clockText(245_000))
    }

    @Test
    fun keepsQuietInMeetings() {
        val s = afternoon.copy(meeting = true)
        assertEquals(Mood.QUIET, baseMood(s))
        assertTrue(!canSpeak(s) && !canPlay(s) && !canTalkFirst(s) && !canAnnounce(s) && !canWait(s))
        assertTrue(canListen(s)) // a double-tap still works, and gets a written answer
        assertTrue(canWait(afternoon) && !canWait(afternoon.copy(inCall = true)))
    }

    @Test
    fun knowsWhenTheRoomIsDark() {
        val d = Darkness()
        assertTrue(!d.check(0f, 0) && !d.check(0f, 9_000) && d.check(0f, 10_000))
        assertTrue("its own light doesn't end it", d.check(6f, 11_000))
        assertTrue("a lamp does", !d.check(40f, 12_000) && !d.check(6f, 60_000))
        assertTrue("a hand over the phone is too short", !d.check(0f, 61_000) && !d.check(40f, 65_000) && !d.check(0f, 72_000))
        assertTrue("no sensor", !Darkness().check(null, 0) && !Darkness().check(null, 99_000))
    }

    @Test
    fun isAClockOnlyInTheDarkOnTheCharger() {
        val s = afternoon.copy(dark = true, charging = true)
        assertTrue(s.asClock && !s.copy(charging = false).asClock && !s.copy(dark = false).asClock)
        assertTrue("no jokes or funny faces then, but it answers", !canPlay(s) && !canTalkFirst(s) && canSpeak(s) && canWait(s))
        assertEquals("9" to "05", clockEyes(LocalTime.of(21, 5), hours24 = false))
        assertEquals("12" to "00", clockEyes(LocalTime.of(0, 0), hours24 = false))
        assertEquals("00" to "30", clockEyes(LocalTime.of(0, 30), hours24 = true))
    }

    @Test
    fun growsHappierAndOnlyGoesBackToUsual() {
        var points = 0f
        repeat(5) { points = moreJoy(points) }
        assertEquals(Joy.GLAD, Joy.of(points))
        repeat(100) { points = moreJoy(points) }
        assertEquals(Joy.DELIGHTED, Joy.of(points))
        val day = 24 * 60 * 60_000L
        assertEquals(Joy.GLAD, Joy.of(joyLeft(points, day)))
        assertEquals(Joy.USUAL, Joy.of(joyLeft(points, 3 * day)))
        assertEquals(Joy.USUAL, Joy.of(joyLeft(points, 20_000 * day))) // years away, and still not sad
        assertEquals(points, joyLeft(points, -day), 0f) // the clock was set back
    }

    @Test
    fun joyShowsOnlyWhereKuboWouldBePlain() {
        for (joy in listOf(Joy.GLAD, Joy.DELIGHTED)) {
            assertEquals(Mood.CHEERFUL, baseMood(Signals(hour = 14, joy = joy)))
            assertEquals(Mood.SLEEPY, baseMood(Signals(hour = 23, joy = joy)))
            assertEquals(Mood.QUIET, baseMood(Signals(hour = 14, inCall = true, joy = joy)))
            assertEquals(Antic.entries, anticsFor(joy))
        }
        assertEquals(Antic.entries - Antic.DANCE, anticsFor(Joy.USUAL))
    }
}
