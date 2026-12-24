package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagesTest {

    @Test
    fun tellsABurstOnlyOnce() {
        val burst = Burst()
        assertTrue(burst.isNew(Message("Priya", 1_000_000)))
        assertFalse("the same one, updated", burst.isNew(Message("Priya", 1_000_000)))
        assertFalse(burst.isNew(Message("Priya", 1_060_000)))
        assertTrue("someone else", burst.isNew(Message("Rahul", 1_060_000)))
        assertTrue(burst.isNew(Message("Priya", 1_120_000)))
        assertFalse("an older one", burst.isNew(Message("Priya", 1_060_000)))
    }

    @Test
    fun cleansNames() {
        assertEquals("Priya Sharma", cleanName("  Priya\n Sharma\u202E "))
        assertEquals("माँ", cleanName("माँ"))
        assertEquals("A B", cleanName("${Feeling.ANGRY.mark}A${PAUSE}B"))
        assertEquals(40, cleanName("x".repeat(5000))!!.length)
        for (nothing in listOf(null, "", " \n", PAUSE)) assertNull(cleanName(nothing))
    }

    @Test
    fun saysWhoWrote() {
        fun said(vararg names: String) = BuddyLanguage.entries.map { Lines.of(it).wrote(names.toList()) }
        assertEquals(listOf("सुनिए! Priya का संदेश आया है।", "सुनिए! Priya का message आया है।", "Hey! Priya sent you a message."), said("Priya"))
        assertEquals(listOf("सुनिए! Priya, माँ और Rahul के संदेश आए हैं।", "सुनिए! Priya, माँ और Rahul के messages आए हैं।",
            "Hey! Priya, माँ and Rahul sent you messages."), said("Priya", "माँ", "Rahul"))
    }

    @Test
    fun staysQuietAtNightAndWhenAsked() {
        val day = Signals(hour = 8)
        assertTrue(canAnnounce(day) && canAnnounce(day.copy(hour = 21)) && canAnnounce(day.copy(focus = FocusPhase.FOCUS)))
        for (s in listOf(day.copy(hour = 7), day.copy(hour = 22), day.copy(hour = 3), day.copy(dnd = true), day.copy(hushed = true), day.copy(inCall = true)))
            assertFalse("$s", canAnnounce(s))
    }
}
