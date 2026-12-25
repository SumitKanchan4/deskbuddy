package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.MonthDay

class OccasionsTest {

    private val fifth = LocalDate.of(2027, 3, 5)

    @Test
    fun knowsTheFestivalsOf2027() {
        val days = generateSequence(LocalDate.of(2027, 1, 1)) { it.plusDays(1) }.takeWhile { it.year == 2027 }.mapNotNull { d -> Festival.on(d)?.let { "$it ${d.monthValue}/${d.dayOfMonth}" } }.toList()
        assertEquals(listOf("NEW_YEAR 1/1", "REPUBLIC_DAY 1/26", "EID 3/10", "HOLI 3/22", "HOLI 3/23", "EID 5/17", "INDEPENDENCE_DAY 8/15", "RAKSHA_BANDHAN 8/17", "JANMASHTAMI 8/25",
            "GANESH_CHATURTHI 9/4", "NAVRATRI 9/30", "DUSSEHRA 10/9", "DIWALI 10/29", "GURU_NANAK_JAYANTI 11/14", "CHRISTMAS 12/25"), days)
        assertEquals(Festival.CHRISTMAS, Festival.on(LocalDate.of(2026, 12, 25)))
        val p = Phonemizer(emptyMap())
        for (f in Festival.entries) {
            assertEquals(2, f.pictures.split(" ").size)
            assertFalse(f.name, Regex("[A-Za-z]").containsMatchIn(f.wish(BuddyLanguage.HINGLISH)) || f.wish(BuddyLanguage.ENGLISH).any { Hindi.isHindi("$it") })
            for (language in BuddyLanguage.entries) assertTrue(p.sentences(f.wish(language)).isNotEmpty())
        }
    }

    @Test
    fun findsBirthdays() {
        val on = MonthDay.of(3, 5)
        for (t in listOf("मेरी बहन प्रिया का जन्मदिन पाँच मार्च को है", "पांच मार्च को मेरी बहन प्रिया का बर्थडे है", "मेरी बहन प्रिया का जन्म दिन मार्च फाइव को है"))
            assertEquals(t, Birthday("आपकी बहन प्रिया", on), birthdayIn(t))
        assertEquals(Birthday("प्रिया", on), birthdayIn("प्रिया का जन्मदिन पांच मार्च को है"))
        for (t in listOf("मेरा जन्मदिन पांच मार्च को है", "माय बर्थडे इज़ ऑन मार्च फाइव", "पांच मार्च को मेरा जन्मदिन है")) assertEquals(t, Birthday(null, on), birthdayIn(t))
        assertEquals(MonthDay.of(12, 25), birthdayIn("पापा का जन्मदिन पच्चीस दिसम्बर को है")!!.on)
        for (t in listOf("प्रिया का जन्मदिन कब है", "क्या प्रिया का जन्मदिन पांच मार्च को है", "प्रिया का जन्मदिन इकतीस जून को है", "पांच मार्च को मीटिंग है", "जन्मदिन पांच मार्च को है")) assertNull(t, birthdayIn(t))
        assertTrue(Birthday(null, MonthDay.of(2, 29)).isOn(LocalDate.of(2027, 2, 28)))
    }

    @Test
    fun keepsABirthdayHoweverYouSayIt() {
        val now = LocalDateTime.of(2026, 12, 25, 10, 0)
        assertEquals(Asked.Keep(Proposal("प्रिया का जन्मदिन पांच मार्च को है", null, aboutYou = true)), parseReminder("याद रखो प्रिया का जन्मदिन पांच मार्च को है", now))
        assertEquals("मेरी बहन का जन्मदिन पांच मार्च को है", factTold("मेरी बहन का जन्मदिन पांच मार्च को है"))
        val asked = "पांच मार्च को प्रिया के जन्मदिन की याद दिलाना"
        assertTrue(parseReminder(asked, now) !is Asked.Keep)
        assertEquals(Birthday("प्रिया", MonthDay.of(3, 5)), birthdayIn(factTold(asked)!!))
        assertEquals("मेरा नाम आशा है", factTold("मेरा नाम आशा है"))
        for (t in listOf("प्रिया का जन्मदिन कब है", "नोट करो प्रिया का जन्मदिन पांच मार्च को है", "आज मौसम कैसा है")) assertNull(t, factTold(t))
    }

    @Test
    fun tellsOfABirthdayWithoutTheNameOnALockedPhone() {
        val facts = listOf("मेरी बहन प्रिया का जन्मदिन पांच मार्च को है", "मुझे क्रिकेट पसंद है", "रवि का जन्मदिन पांच मार्च को है")
        fun line(names: Boolean, today: LocalDate, language: BuddyLanguage = BuddyLanguage.HINGLISH) = birthdayLine(facts, fifth, names, today, language)
        assertEquals("आज आपकी बहन प्रिया और रवि का जन्मदिन है। बधाई देना मत भूलिएगा!", line(true, fifth))
        assertEquals("आज आपके किसी अपने का जन्मदिन है। बधाई देना मत भूलिएगा!", line(false, fifth))
        assertEquals("कल आपकी बहन प्रिया और रवि का जन्मदिन है।", line(true, fifth.minusDays(1)))
        assertEquals("Someone close to you has a birthday today.", line(false, fifth, BuddyLanguage.ENGLISH))
        assertNull(birthdayLine(facts, fifth.plusDays(1), true, fifth, BuddyLanguage.HINDI))
        assertTrue(birthdayLine(listOf("मेरा जन्मदिन पांच मार्च को है"), fifth, false, fifth, BuddyLanguage.HINDI)!!.startsWith("जन्मदिन मुबारक"))
    }
}
