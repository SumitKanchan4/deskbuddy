package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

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
        assertEquals("राधे राधे!${PAUSE}सुप्रभात, मैं कूबो हूँ।", Lines.HINDI.greeting(8))
        assertEquals("राधे राधे!${PAUSE}Good evening, मैं कूबो हूँ।", Lines.HINGLISH.greeting(19))
    }

    @Test
    fun hindiAndHinglishGreetingsStartWithRadheRadheThenAPause() {
        for (lines in listOf(Lines.HINDI, Lines.HINGLISH)) for (h in 0..23) {
            assertTrue(lines.greeting(h), lines.greeting(h).startsWith("राधे राधे!$PAUSE"))
        }
        for (h in 0..23) assertFalse(Lines.ENGLISH.greeting(h).contains("राधे"))
        for (lines in all) {
            val hellos = Joy.entries.map { lines.greeting(8, joy = it) }
            assertTrue(hellos.toSet().size == 3 && hellos.all { it.startsWith(lines.greeting(8)) })
        }
        for (joy in Joy.entries) assertFalse(Lines.ENGLISH.greeting(8, joy = joy).any { Hindi.isHindi("$it") })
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
    fun saysHowLongTheFocusIs() {
        fun at(m: Int) = all.map { it.focusStart(m) }
        assertEquals(listOf("चलिए, दस मिनट ध्यान लगाते हैं।", "चलिए, 10 minutes focus करते हैं।", "Let's focus for 10 minutes."), at(10))
        assertEquals("Let's focus for 1 minute.", Lines.ENGLISH.focusStart(1))
        assertEquals("चलिए, एक घंटा तीस मिनट ध्यान लगाते हैं।", Lines.HINDI.focusStart(90))
        assertEquals("चलिए, दो घंटे ध्यान लगाते हैं।", Lines.HINDI.focusStart(120))
    }

    @Test
    fun tellsTheTimeInEachLanguage() {
        fun at(h: Int, m: Int) = all.map { it.time(LocalTime.of(h, m)) }
        assertEquals(listOf("अभी चार बजकर पैंतीस मिनट हुए हैं।", "अभी 4:35 हो रहे हैं।", "It's 4:35."), at(16, 35))
        assertEquals(listOf("अभी बारह बजकर एक मिनट हुआ है।", "अभी 12:01 हो रहे हैं।", "It's 12:01."), at(0, 1))
        assertEquals(listOf("अभी एक बजा है।", "अभी एक बजा है।", "It's 1:00."), at(13, 0))
        assertEquals("अभी बारह बजे हैं।", Lines.HINDI.time(LocalTime.NOON))
        assertEquals("अभी ग्यारह बजकर उनसठ मिनट हुए हैं।", Lines.HINDI.time(LocalTime.of(23, 59)))
        assertEquals(99, HINDI_NUMBERS.toSet().size)
    }

    @Test
    fun startersAreDifferentSpeakableAndInOneLanguage() {
        val p = Phonemizer(emptyMap())
        fun all(language: BuddyLanguage) = Treat.entries.map { treats(it, language) } + listOf(nudges(language))
        val hindi = all(BuddyLanguage.HINDI)
        val english = all(BuddyLanguage.ENGLISH)
        assertEquals(hindi, all(BuddyLanguage.HINGLISH))
        for (list in hindi + english) {
            assertTrue(list.size >= 6 && list.toSet().size == list.size)
            for (line in list) for (part in line.split(PAUSE)) assertTrue(part, Feeling.of(part) != null && p.sentences(Feeling.unmarked(part)).isNotEmpty())
        }
        for (line in hindi.flatten()) assertFalse(line, Regex("[A-Za-z]").containsMatchIn(line))
        for (line in english.flatten()) assertFalse(line, line.any { Hindi.isHindi("$it") })
        for (lines in all) for (kind in Treat.entries) assertTrue(p.sentences(lines.offerTreat(kind)).isNotEmpty())
    }

    @Test
    fun knowsWhenYouAskForAJoke() {
        for (t in listOf("एक जोक सुनाओ", "टेल मी अ जोक", "मुझे एक छोटा सा जोक सुनाओ", "चुटकुला सुनाइए", "एक और जोक", "जोक")) assertEquals(t, Treat.JOKE, asksTreat(t))
        for (t in listOf("पहेली पूछो", "कोई पहेली सुनाओ", "टेल मी अ रिडल")) assertEquals(t, Treat.RIDDLE, asksTreat(t))
        for (t in listOf("शायरी सुनाओ", "एक अच्छी सी शायरी")) assertEquals(t, Treat.SHAYARI, asksTreat(t))
        for (t in listOf("जोक मत सुनाओ", "वो जोक अच्छा था", "उसने मुझे जोक सुनाया", "एक कहानी सुनाओ", "पहेली वाली कहानी सुनाओ", "")) assertNull(t, asksTreat(t))
        for (kind in Treat.entries) assertEquals(kind, asksTreat(kind.ask))
    }

    @Test
    fun alwaysSaysAapToYou() {
        val informal = Regex("(?<![\\p{L}\\p{M}])(तुम|तुम्ह\\S*|तू|तुझ\\S*|तेर[ाीे]|चलो|लो|करो|बोलो|सुनो|सोचो|देखो|बुलाओ|लगाओ|डालो|पियो|" +
            "(कर|दबा|रहने|सोचने|पकने|आराम) दो|माफ़ करना|बताना|पूछना|\\S+ोगे)(?![\\p{L}\\p{M}])")
        assertTrue(informal.containsMatchIn("चलो, पानी पी लो।") && informal.containsMatchIn("माफ़ करना") && !informal.containsMatchIn("एक, दो, तीन! सुनिए, आप लोग"))
        val said = listOf(Lines.HINDI, Lines.HINGLISH).flatMap { l ->
            (0..23).flatMap(l::usual) + Joy.entries.map { l.greeting(8, "आशा", it) } + l.reminder("") + l.reminder("दवाई") + l.saveWord + l.cancelWord + l.focusStart(90) + Treat.entries.map(l.offerTreat)
        } + Treat.entries.flatMap { treats(it, BuddyLanguage.HINDI) } + nudges(BuddyLanguage.HINDI) + tales(BuddyLanguage.HINDI).map { it.parts.last().second } +
            listOf(BuddyLanguage.HINDI, BuddyLanguage.HINGLISH).flatMap { examples(it).map { (_, answer) -> answer } }
        for (line in said) { // people in jokes may still say "tum" to each other
            val toYou = line.replace(Regex("\"[^\"]*\""), "")
            assertFalse("${informal.find(toYou)?.value} in $line", informal.containsMatchIn(toYou))
        }
    }

    @Test
    fun everyLineCanBeSpoken() {
        val p = Phonemizer(emptyMap())
        for (lines in all) for (h in listOf(8, 14, 19, 23)) for (line in lines.usual(h)) {
            assertTrue(line, p.sentences(line).isNotEmpty())
        }
    }
}
