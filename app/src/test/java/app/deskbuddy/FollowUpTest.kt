package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class FollowUpTest {

    private val now = LocalDateTime.of(2026, 12, 24, 15, 0)
    private fun after(topic: Topic, before: String, heard: String) = followUp(heard, LastSaid(topic, before), now)

    @Test
    fun goesOnAboutTheWeather() {
        for (t in listOf("और कल", "कल का", "कल कैसा रहेगा", "और कल का बताओ", "व्हाट अबाउट टुमॉरो", "एंड टुमारो")) {
            val meant = after(Topic.WEATHER, "आज मौसम कैसा है", t)!!.words
            assertTrue(t, parseCommand(meant) == Command.WEATHER && asksTomorrow(meant) && !asksFog(meant))
        }
        val fog = after(Topic.WEATHER, "क्या आज कोहरा है", "और कल")!!.words
        assertTrue(parseCommand(fog) == Command.WEATHER && asksTomorrow(fog) && asksFog(fog))
        val today = after(Topic.WEATHER, "कल बारिश होगी क्या", "और आज")!!.words
        assertTrue(parseCommand(today) == Command.WEATHER && !asksTomorrow(today))
        for (t in listOf("कल छुट्टी है क्या", "कल मम्मी को फोन करना है", "और बताओ", "एक जोक सुनाओ", "कल क्रिकेट मैच है क्या")) assertNull(t, after(Topic.WEATHER, "आज मौसम कैसा है", t))
    }

    @Test
    fun goesOnWithTheNews() {
        for (t in listOf("और सुनाओ", "एक और", "और खबरें सुनाओ", "अगली खबर", "टेल मी मोर", "और बताइए", "और न्यूज़ बताओ"))
            assertEquals(t, Meant("आज की न्यूज़ सुनाओ", more = true), after(Topic.NEWS, "आज की न्यूज़ सुनाओ", t))
        val english = after(Topic.NEWS, "आज की न्यूज़ सुनाओ", "इंग्लिश में सुनाओ")!!
        assertTrue(!english.more && parseCommand(english.words) == Command.NEWS && newsLanguage(english.words, BuddyLanguage.HINGLISH) == BuddyLanguage.ENGLISH)
        for (t in listOf("आज की न्यूज़ सुनाओ", "एक कहानी सुनाओ", "और तुम कैसे हो", "एक और जोक सुनाओ")) assertNull(t, after(Topic.NEWS, "न्यूज़ सुनाओ", t))
    }

    @Test
    fun tellsAnotherStory() {
        assertEquals("एक कहानी सुनाओ", after(Topic.STORY, "एक कहानी सुनाओ", "एक और सुनाओ")!!.words)
        assertNull(after(Topic.STORY, "एक कहानी सुनाओ", "कहानी अच्छी थी"))
        assertEquals(Treat.RIDDLE, asksTreat(after(Topic.TREAT, Treat.RIDDLE.ask, "एक और")!!.words))
        assertEquals(Treat.JOKE, asksTreat(after(Topic.OFFER, Treat.JOKE.ask, "हाँ सुनाओ")!!.words))
    }

    @Test
    fun takesTheTimeOrTheNoteAlone() {
        val meant = after(Topic.WHEN_TO_REMIND, "मुझे दवाई की याद दिलाना", "शाम छह बजे")!!.words
        assertEquals(Asked.Keep(Proposal("दवाई", LocalDateTime.of(2026, 12, 24, 18, 0))), parseReminder(meant, now))
        val later = after(Topic.WHEN_TO_REMIND, "रिमाइंड मी टू कॉल मॉम", "दस मिनट में")!!.words
        assertEquals(now.plusMinutes(10), (parseReminder(later, now) as Asked.Keep).proposal.at)
        assertNull(after(Topic.WHEN_TO_REMIND, "मुझे दवाई की याद दिलाना", "एक जोक सुनाओ"))
        assertEquals(Asked.Keep(Proposal("दूध लाना है", null)), parseReminder(after(Topic.WHAT_TO_NOTE, "नोट करो", "दूध लाना है")!!.words, now))
        for (t in listOf("आज मौसम कैसा है", "चुप हो जाओ", "शाम छह बजे दवाई की याद दिलाना")) assertNull(t, after(Topic.WHAT_TO_NOTE, "नोट करो", t))
    }

    @Test
    fun ignoresPeopleTalkingToEachOther() {
        val joke = LastSaid(Topic.TREAT, Treat.JOKE.ask)
        for (t in listOf("एक और", "और सुनाओ", "आज मौसम कैसा है", "चुप हो जाओ", "मैसेज किसका है")) assertTrue(t, surelyForKubo(t, joke, false, now))
        assertTrue(surelyForKubo("किसका है", null, true, now) && !surelyForKubo("किसका है", null, false, now))
        for (t in listOf("खाना बन गया क्या", "कल ऑफिस जाना है", "अरे सुनो इधर आओ", "मम्मी ने बुलाया है")) assertFalse(t, surelyForKubo(t, joke, true, now))
    }
}
