package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinesTest {

    private val all = BuddyLanguage.entries.map { Lines.of(it) }

    @Test
    fun greetingBoundaries() {
        val en = Lines.ENGLISH
        assertTrue(en.greeting(4).startsWith("Hello, night owl"))
        assertTrue(en.greeting(5).startsWith("Good morning"))
        assertTrue(en.greeting(11).startsWith("Good morning"))
        assertTrue(en.greeting(12).startsWith("Good afternoon"))
        assertTrue(en.greeting(17).startsWith("Good evening"))
        assertTrue(en.greeting(22).startsWith("Hello, night owl"))
        assertEquals("राधे राधे!${PAUSE}सुप्रभात, मैं वॉली हूँ।", Lines.HINDI.greeting(8))
        assertEquals("राधे राधे!${PAUSE}Good evening, मैं वॉली हूँ।", Lines.HINGLISH.greeting(19))
    }

    @Test
    fun hindiAndHinglishGreetingsStartWithRadheRadheThenAPause() {
        for (lines in listOf(Lines.HINDI, Lines.HINGLISH)) for (h in 0..23) {
            assertTrue(lines.greeting(h), lines.greeting(h).startsWith("राधे राधे!$PAUSE"))
        }
        for (h in 0..23) assertFalse(Lines.ENGLISH.greeting(h).contains("राधे"))
    }

    @Test
    fun shakeNeverRepeats() {
        for (lines in all) {
            for (previous in lines.shakes) {
                for (i in 0 until lines.shakes.size - 1) assertNotEquals(previous, lines.shake(previous) { i })
            }
            assertEquals(lines.shakes[0], lines.shake(null) { 0 })
        }
    }

    @Test
    fun hindiIsAllHindiAndEnglishAllEnglish() {
        val latin = Regex("[A-Za-z]")
        for (line in Lines.HINDI.usual(8) + Lines.HINDI.usual(23)) assertFalse(line, latin.containsMatchIn(line))
        for (line in Lines.ENGLISH.usual(8) + Lines.ENGLISH.usual(23)) assertFalse(line, line.any { Hindi.isHindi("$it") })
        // Hinglish really mixes.
        assertTrue(Lines.HINGLISH.usual(8).any { latin.containsMatchIn(it) && Hindi.isHindi(it) })
    }

    @Test
    fun everyLineCanBeSpoken() {
        val p = Phonemizer(emptyMap())
        for (lines in all) for (h in listOf(8, 14, 19, 23)) for (line in lines.usual(h)) {
            assertTrue(line, p.sentences(line).isNotEmpty())
        }
    }
}
