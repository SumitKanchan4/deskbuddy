package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class BriefTest {

    private val morning = LocalDateTime.of(2026, 12, 25, 7, 0)
    private val evening = LocalDateTime.of(2026, 12, 25, 21, 0)
    private val today = morning.toLocalDate()

    @Test
    fun offersOneInALitMorningAndOneInTheEvening() {
        assertEquals(Brief.MORNING, briefToOffer(7, 80f))
        assertNull(briefToOffer(7, 0f)) // someone looks at the time in the dark
        assertEquals(Brief.MORNING, briefToOffer(7, null)) // no light sensor
        assertEquals(listOf(5, 6, 7, 8, 9, 10, 11), (0..23).filter { briefToOffer(it, 80f) == Brief.MORNING })
        assertEquals(listOf(20, 21, 22, 23), (0..23).filter { briefToOffer(it, 0f) == Brief.EVENING })
    }

    @Test
    fun knowsWhichDayYouAskAbout() {
        for (t in listOf("आज का ब्रीफ सुनाओ", "ब्रीफ सुनाओ", "द्रीप सुनाओ", "मेरा दिन कैसा रहेगा", "गिव मी माय ब्रीफ")) assertEquals(t, today, asksBrief(t, morning))
        assertEquals(today.plusDays(1), asksBrief("कल का ब्रीफ सुनाओ", morning))
        assertEquals(today.plusDays(1), asksBrief("ब्रीफ सुनाओ", evening))
        assertEquals(today, asksBrief("आज का ब्रीफ सुनाओ", evening))
        for (t in listOf("मेरा ब्रीफकेस कहां है", "आज का दिन बहुत लंबा था", "आज मौसम कैसा है", "द्वीप कहां है")) assertNull(t, asksBrief(t, morning))
    }

    @Test
    fun takesOnlyAClearYes() {
        val offered = LastSaid(Topic.OFFER, "आज का ब्रीफ")
        for (t in listOf("हाँ", "हां जी", "हाँ सुनाओ", "जी हाँ", "यस प्लीज", "ओके", "ठीक है", "हाँ बताइए", "हाँ पूछिए")) {
            assertEquals(t, "आज का ब्रीफ", followUp(t, offered, morning)?.words)
            assertFalse(t, saysNo(t))
        }
        for (t in listOf("नहीं", "जी नहीं", "अभी नहीं", "रहने दो", "नो", "बाद में")) assertTrue(t, saysNo(t) && followUp(t, offered, morning) == null)
        for (t in listOf("हां कल ऑफिस जाना है", "चाय बना दो", "कल", "है")) assertNull(t, followUp(t, offered, morning))
        assertTrue(surelyForKubo("हाँ", offered, false, morning) && !surelyForKubo("हाँ", null, false, morning))
        assertTrue(surelyForKubo("द्रीप सुनाओ", offered, false, morning) && !surelyForKubo("चाय बना दो", offered, false, morning))
        assertTrue(surelyForKubo("नहीं", offered, false, morning) && !surelyForKubo("नहीं", null, false, morning)) // a no gets a smile
        assertEquals(today, asksBrief(offered.words, evening)) // the yes may come late
    }

    @Test
    fun remindersFollowTheRuleForMeetings() {
        val kept = listOf(morning.withHour(18) to "दवाई", morning.plusDays(1) to "दूध", morning.minusHours(1) to "पुराना")
        assertEquals("आज एक reminder है: शाम छह बजे", remindersLine(kept, today, false, morning, BuddyLanguage.HINGLISH))
        assertEquals("आज एक reminder है: शाम छह बजे, दवाई", remindersLine(kept, today, true, morning, BuddyLanguage.HINGLISH))
        assertEquals("You have 1 reminder tomorrow: at 7:00 in the morning, दूध", remindersLine(kept, today.plusDays(1), true, morning, BuddyLanguage.ENGLISH))
        assertNull(remindersLine(kept, today.plusDays(2), true, morning, BuddyLanguage.HINDI))
    }
}
