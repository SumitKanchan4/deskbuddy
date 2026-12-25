package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionDoorTest {
    private var locked = false
    private val done = mutableListOf<Proposal>()
    private val door = ActionDoor({ locked }, { done += it })
    private val milk = Proposal("दूध", null)

    @Test
    fun refusesWithoutATap() {
        assertNull(door.open())
        assertTrue(done.isEmpty())
    }

    @Test
    fun refusesOnALockedPhoneAndGoesOnOnceUnlocked() {
        locked = true
        door.tapped(milk)
        assertNull(door.open())
        assertTrue(done.isEmpty())
        locked = false
        assertEquals(milk, door.open())
        assertEquals(listOf(milk), done)
    }

    @Test
    fun refusesAfterTheUnlockWasGivenUp() {
        locked = true
        door.tapped(milk)
        door.close()
        locked = false
        assertNull(door.open())
        assertTrue(done.isEmpty())
    }

    @Test
    fun oneTapWorksOnce() {
        door.tapped(milk)
        assertEquals(milk, door.open())
        assertNull(door.open())
        assertEquals(listOf(milk), done)
    }

    @Test
    fun storesTextAndTimeUnchanged() {
        for (item in listOf(Kept("1", "दवाई | रात की", 1766147400000), Kept("2", "a|b", null), Kept("3", "", 5), Kept("4", "D|W", 1766147400000, Repeat.DAILY), Kept("5", "", 5, Repeat.WEEKLY), Kept("6", "D", null)))
            assertEquals(item, kept(item.id, stored(item.text, item.at, item.repeat)))
    }
}
