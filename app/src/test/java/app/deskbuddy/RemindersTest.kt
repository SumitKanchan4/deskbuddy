package app.deskbuddy

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class RemindersTest {
    /** A Saturday, half past four in the afternoon. */
    private val now = LocalDateTime.of(2026, 12, 19, 16, 30)

    private fun check(text: String, what: String, at: String?, from: LocalDateTime = now) =
        assertEquals(text, Asked.Keep(Proposal(what, at?.let(LocalDateTime::parse))), parseReminder(text, from))

    @Test
    fun clockTimes() {
        check("मुझे शाम छह बजे दवाई की याद दिलाना", "दवाई", "2026-12-19T18:00")
        check("कल सुबह आठ बजे माँ को फ़ोन करने की याद दिला देना", "माँ को फ़ोन करना", "2026-12-20T08:00")
        check("दवाई लेनी है रात को साढ़े नौ बजे याद दिला दो", "दवाई लेनी है", "2026-12-19T21:30")
        check("मुझे पौने सात बजे दूध लाने की याद दिलाना", "दूध लाना", "2026-12-19T18:45")
        check("छह बजकर दस मिनट पर मीटिंग की याद दिलाओ", "मीटिंग", "2026-12-19T18:10")
        check("रिमाइंड मी टू कॉल मॉम एट सिक्स पीएम", "कॉल मॉम", "2026-12-19T18:00")
        check("रिमाइंड मी एट एट थर्टी पी एम टू टेक मेडिसिन", "टेक मेडिसिन", "2026-12-19T20:30")
        check("रिमाइंड मी एट थर्टी टू टेक मेडिसिन", "टेक मेडिसिन", "2026-12-19T20:30")
        check("रिमाइंड मी एट सिक्स टू टेक मेडिसिन", "टेक मेडिसिन", "2026-12-19T18:00")
        check("रिमाइंड मी एट टू टू कॉल मॉम", "कॉल मॉम", "2026-12-20T02:00")
        check("रिमाइंड मी एट फाइव फोर मीटिंग", "मीटिंग", "2026-12-19T17:00")
        check("रिमाइंड मी एट टेन टू टेक मेडिसिन", "टेक मेडिसिन", "2026-12-19T22:00")
        check("रिमाइंड मी टू टेक मेडिसिन एट एट", "टेक मेडिसिन", "2026-12-19T20:00")
        check("रिमाइंड मी टुमॉरो एट सिक्स फोर्टी फाइव एएम टू गो फॉर अ वॉक", "गो फॉर अ वॉक", "2026-12-20T06:45")
        check("सेट अ रिमाइंडर फॉर मीटिंग एट फाइव ओ क्लॉक", "मीटिंग", "2026-12-19T17:00")
        check("मुझे डेढ़ बजे लंच की याद दिलाना", "लंच", "2026-12-20T01:30")
    }

    @Test
    fun inAWhile() {
        check("दस मिनट में गैस बंद करने की याद दिलाना", "गैस बंद करना", "2026-12-19T16:40")
        check("मुझे आधे घंटे बाद चाय की याद दिला देना", "चाय", "2026-12-19T17:00")
        check("एक घंटा बीस मिनट बाद याद दिलाना कि कपड़े सुखाने हैं", "कपड़े सुखाने हैं", "2026-12-19T17:50")
        check("ढाई घंटे के बाद पानी पीने की याद दिलाओ", "पानी पीना", "2026-12-19T19:00")
        check("रिमाइंड मी इन ट्वेंटी मिनट्स टू चेक द ओवन", "चेक द ओवन", "2026-12-19T16:50")
        check("रिमाइंड मी टू स्ट्रेच इन हाफ एन आवर", "स्ट्रेच", "2026-12-19T17:00")
        check("रिमाइंड मी इन ट्वेंटी फाइव मिनट्स", "", "2026-12-19T16:55")
        check("बीस मिनट की वॉक की शाम सात बजे याद दिलाना", "बीस मिनट की वॉक", "2026-12-19T19:00")
    }

    @Test
    fun daysAndPartsOfTheDay() {
        check("कल छह बजे जिम की याद दिलाना", "जिम", "2026-12-20T18:00")
        check("परसों दोपहर दो बजे डॉक्टर की याद दिलाना", "डॉक्टर", "2026-12-21T14:00")
        check("सोमवार को सुबह दस बजे बैंक जाने की याद दिलाना", "बैंक जाना", "2026-12-21T10:00")
        check("शनिवार को शाम पाँच बजे पार्टी की याद दिलाना", "पार्टी", "2026-12-26T17:00")
        check("कल सुबह बिल भरने की याद दिलाना", "बिल भरना", "2026-12-20T09:00")
        check("रिमाइंड मी इन द इवनिंग टू वॉटर द प्लांट्स", "वॉटर द प्लांट्स", "2026-12-19T18:00")
        check("रात बारह बजे केक काटने की याद दिलाना", "केक काटना", "2026-12-20T00:00")
        check("कल रात बारह बजे केक काटने की याद दिलाना", "केक काटना", "2026-12-21T00:00")
        check("सुबह सात बजे उठने की याद दिलाना", "उठना", "2026-12-20T07:00")
        check("चार बजे चाय की याद दिलाना", "चाय", "2026-12-20T04:00") // just gone, so the next four o'clock
        check("रात दो बजे दवाई की याद दिलाना", "दवाई", "2026-12-20T02:00", LocalDateTime.of(2026, 12, 20, 0, 30))
    }

    @Test
    fun againAndAgain() {
        fun check(text: String, what: String, at: String, repeat: Repeat, from: LocalDateTime = now) =
            assertEquals(text, Asked.Keep(Proposal(what, LocalDateTime.parse(at), repeat = repeat)), parseReminder(text, from))
        check("रोज़ रात नौ बजे दवाई याद दिलाना", "दवाई", "2026-12-19T21:00", Repeat.DAILY)
        check("हर रोज़ सुबह आठ बजे दवाई की याद दिलाना", "दवाई", "2026-12-20T08:00", Repeat.DAILY)
        check("हर शाम छह बजे पौधों को पानी देने की याद दिलाना", "पौधों को पानी देना", "2026-12-19T18:00", Repeat.DAILY)
        check("हर दिन रात को दस बजे सोने की याद दिलाना", "सोना", "2026-12-19T22:00", Repeat.DAILY)
        check("कल से रोज़ सुबह सात बजे योगा की याद दिलाना", "योगा", "2026-12-20T07:00", Repeat.DAILY)
        check("रिमाइंड मी एवरी डे एट सिक्स पीएम टू टेक मेडिसिन", "टेक मेडिसिन", "2026-12-19T18:00", Repeat.DAILY)
        check("हर सोमवार को सुबह दस बजे मीटिंग की याद दिलाना", "मीटिंग", "2026-12-21T10:00", Repeat.WEEKLY)
        check("रिमाइंड मी एवरी मंडे एट नाइन एएम टू कॉल मॉम", "कॉल मॉम", "2026-12-21T09:00", Repeat.WEEKLY)
        check("हर हफ़्ते शनिवार को शाम छह बजे सफ़ाई की याद दिलाना", "सफ़ाई", "2026-12-19T18:00", Repeat.WEEKLY) // it's Saturday
        for (text in listOf("हर घंटे पानी पीने की याद दिलाना", "हर महीने किराए की याद दिलाना", "हर सोमवार और बुधवार शाम छह बजे जिम की याद दिलाना",
            "रोज़ सुबह और शाम दवाई की याद दिलाना", "हर हफ़्ते शाम छह बजे सफ़ाई की याद दिलाना")) assertEquals(text, Asked.TooOften, parseReminder(text, now))
        val meant = followUp("रात नौ बजे", LastSaid(Topic.WHEN_TO_REMIND, "हर रोज़ दवाई की याद दिलाना"), now)!!.words
        check(meant, "दवाई", "2026-12-19T21:00", Repeat.DAILY)
    }

    @Test
    fun comesBackOnTheRightDays() {
        val at = LocalDateTime.of(2026, 12, 19, 21, 0)
        val day = at.toLocalDate()
        assertEquals(listOf(null, at, null), listOf(-1L, 0, 1).map { comesOn(day.plusDays(it), at, null) })
        assertEquals(listOf(null, at, at.plusDays(1)), listOf(-1L, 0, 1).map { comesOn(day.plusDays(it), at, Repeat.DAILY) })
        assertEquals(listOf(null, null, at.plusDays(7)), listOf(-7L, 1, 7).map { comesOn(day.plusDays(it), at, Repeat.WEEKLY) })
        assertEquals(at.plusDays(1), nextAfter(at, at, Repeat.DAILY)) // told on the minute
        assertEquals(at.plusDays(3), nextAfter(at.plusDays(2).plusHours(1), at, Repeat.DAILY)) // the phone was off for two days
        assertEquals(at.plusDays(7), nextAfter(at.plusMinutes(5), at, Repeat.WEEKLY))
        assertEquals("Every day, 9:00 PM", whenText(at, BuddyLanguage.HINGLISH, Repeat.DAILY).uppercaseEnd())
        assertEquals("Every Saturday, 9:00 PM", whenText(at, BuddyLanguage.ENGLISH, Repeat.WEEKLY).uppercaseEnd())
    }

    private fun String.uppercaseEnd() = dropLast(2) + takeLast(2).uppercase()

    @Test
    fun notes() {
        check("नोट करो दूध और ब्रेड लाना है", "दूध और ब्रेड लाना है", null)
        check("यह नोट कर लो गाड़ी की चाबी दराज में है", "गाड़ी की चाबी दराज में है", null)
        check("नोट दिस बाय मिल्क", "बाय मिल्क", null)
        check("मेक अ नोट टू कॉल द प्लंबर", "कॉल द प्लंबर", null)
        check("लिख लो कल छह बजे मीटिंग है", "कल छह बजे मीटिंग है", null)
        check("याद रखना कि पार्किंग बी टू में है", "पार्किंग बी टू में है", null)
        assertEquals(Asked.NoText, parseReminder("नोट करो", now))
    }

    @Test
    fun asksAgainRatherThanGuess() {
        for (text in listOf("मुझे दवाई की याद दिलाना", "रिमाइंड मी टू कॉल मॉम", "हर रोज़ दवाई की याद दिलाना", "हर सोमवार कचरे की याद दिलाना",
            "आज सुबह आठ बजे की याद दिलाना", "पच्चीस तारीख को याद दिलाना", "तीस बजे याद दिलाना", "एक सौ बीस मिनट में याद दिलाना"))
            assertEquals(text, Asked.NoTime, parseReminder(text, now))
    }

    @Test
    fun sendsYouToTheSettingsForWhatIsKept() {
        for (text in listOf("मेरे रिमाइंडर क्या हैं", "रिमाइंडर कैंसल कर दो", "शो माय नोट्स", "मेरे नोट्स दिखाओ", "व्हाट आर माय रिमाइंडर्स"))
            assertEquals(text, Asked.Look, parseReminder(text, now))
        check("रिमाइंड मी टू कैंसल द ऑर्डर एट फाइव", "कैंसल द ऑर्डर", "2026-12-19T17:00")
    }

    @Test
    fun leavesOtherTalkAlone() {
        for (text in listOf("", "टाइम क्या हुआ है", "दस मिनट का टाइमर लगाओ", "मुझे तुम्हारी याद आती है", "पाँच सौ का नोट", "एक कहानी सुनाओ", "कल मौसम कैसा होगा", "मुझे याद नहीं"))
            assertEquals(text, null, parseReminder(text, now))
    }
}
