package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class MeetingsTest {

    private val now = LocalDateTime.of(2026, 12, 24, 15, 0) // a Thursday
    private val today = now.toLocalDate()
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 12, day, hour, minute)
    private fun meeting(begin: LocalDateTime, name: String?, hours: Long = 1) = Meeting(begin, begin.plusHours(hours), name)
    private val all = listOf(meeting(at(24, 14, 30), "Standup"), meeting(at(24, 16, 30), "Doctor"), meeting(at(25, 9), "Interview"), meeting(at(25, 13, 10), null))
    private fun line(ask: String, names: Boolean, language: BuddyLanguage = BuddyLanguage.HINGLISH, meetings: List<Meeting> = all) =
        meetingLine(meetings, asksMeetings(ask, today)!!, names, now, language)

    @Test
    fun knowsQuestionsAboutMeetings() {
        for (t in listOf("मेरी अगली मीटिंग कब है", "नेक्स्ट मीटिंग कब है", "व्हेन इज माय नेक्स्ट मीटिंग", "मेरी मीटिंग कितने बजे है", "मेरी मीटिंग का टाइम क्या है"))
            assertEquals(t, MeetingAsk(null, false), asksMeetings(t, today))
        for (t in listOf("आज कोई मीटिंग है क्या", "आज कितनी मीटिंग्स हैं", "डू आई हैव एनी मीटिंग्स टुडे", "आज कैलेंडर में क्या है"))
            assertEquals(t, MeetingAsk(today, false), asksMeetings(t, today))
        assertEquals(MeetingAsk(today.plusDays(1), false), asksMeetings("कल मेरी कोई मीटिंग है", today))
        assertEquals(MeetingAsk(LocalDate.of(2026, 12, 28), false), asksMeetings("सोमवार को मीटिंग कब है", today))
        assertEquals(MeetingAsk(null, true), asksMeetings("अगली मीटिंग किस बारे में है", today))
        for (t in listOf("मैं मीटिंग में हूं", "कल की मीटिंग कैसी थी", "कल एक मीटिंग बना दो क्या", "मीटिंग कैंसल कर दो", "मीटिंग का मतलब क्या है", "आज मौसम कैसा है", "मीटिंग के लिए फोकस टाइमर लगा दो"))
            assertNull(t, asksMeetings(t, today))
    }

    @Test
    fun remindersAndChangesAreNotQuestions() {
        assertTrue(parseReminder("शाम छह बजे मीटिंग की याद दिलाना", now) is Asked.Keep)
        for (t in listOf("कल एक मीटिंग बना दो", "मीटिंग कैंसल कर दो", "मीटिंग कैंसल करो", "मीटिंग जोडो", "शेड्यूल अ मीटिंग"))
            assertEquals(t, Lines.HINGLISH.cannotDo, answerFromCode(t, Lines.HINGLISH))
        for (t in listOf("मीटिंग बहुत लंबी थी", "मीटिंग के लिए प्रेजेंटेशन कैसे बनाएं", "मीटिंग में अच्छा लगा")) assertNull(t, answerFromCode(t, Lines.HINGLISH))
    }

    @Test
    fun aLockedPhoneGivesOnlyTimes() {
        for (language in BuddyLanguage.entries) for (ask in listOf("अगली मीटिंग कब है", "अगली मीटिंग किस बारे में है", "आज कोई मीटिंग है", "कल कोई मीटिंग है")) {
            val said = line(ask, names = false, language)
            for (m in all) if (m.name != null) assertFalse(said, m.name in said)
        }
        assertEquals("आपकी अगली meeting आज शाम साढ़े चार बजे है।", line("अगली मीटिंग कब है", names = false))
        assertTrue(line("अगली मीटिंग किस बारे में है", names = false).endsWith("पहले phone unlock कर दीजिए।"))
    }

    @Test
    fun anUnlockedPhoneGivesNamesToo() {
        assertEquals("आपकी अगली meeting आज शाम साढ़े चार बजे है: Doctor", line("अगली मीटिंग कब है", names = true))
        assertEquals("Your next meeting is today at 4:30 in the afternoon: Doctor", line("अगली मीटिंग कब है", names = true, BuddyLanguage.ENGLISH))
        assertEquals("कल 2 meetings हैं: सुबह नौ बजे, Interview${PAUSE}दोपहर एक बजकर दस मिनट पर", line("कल कोई मीटिंग है", names = true))
        assertEquals("आज एक मीटिंग है: शाम साढ़े चार बजे, Doctor", line("आज कोई मीटिंग है", names = true, BuddyLanguage.HINDI))
    }

    @Test
    fun saysWhenThereAreNone() {
        assertEquals("अगले सात दिन में कोई meeting नहीं है।", line("अगली मीटिंग कब है", names = true, meetings = emptyList()))
        assertEquals("आज अब कोई meeting नहीं है।", line("आज कोई मीटिंग है", names = true, meetings = all.take(1)))
        assertEquals("You have no meetings on Monday.", line("सोमवार को मीटिंग कब है", names = true, BuddyLanguage.ENGLISH))
        assertEquals("सोमवार को कोई मीटिंग नहीं है।", line("सोमवार को मीटिंग कब है", names = true, BuddyLanguage.HINDI))
    }

    @Test
    fun knowsWhenOneIsOn() {
        val one = listOf(meeting(at(24, 15), "Standup"))
        assertTrue(inMeeting(one, now) && inMeeting(one, now.plusMinutes(59)))
        assertFalse(inMeeting(one, now.minusMinutes(1)) || inMeeting(one, now.plusHours(1)))
        assertFalse(inMeeting(listOf(meeting(at(24, 9), "Office", hours = 9)), now)) // a whole working day
    }

    @Test
    fun goesOnWithAnotherDay() {
        val last = LastSaid(Topic.MEETINGS, "आज कोई मीटिंग है")
        for (t in listOf("और कल", "कल का बताओ")) assertEquals(t, MeetingAsk(today.plusDays(1), false), asksMeetings(followUp(t, last, now)!!.words, today))
        assertNull(followUp("कल छुट्टी है क्या", last, now))
        assertFalse(surelyForKubo("कल मीटिंग कब है", null, false, now)) // people in the room say that to each other
    }
}
