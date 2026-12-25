package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class QuizTest {

    private val now = LocalDateTime.of(2026, 12, 25, 15, 0)
    private fun about(word: String) = QUESTIONS.single { word in it.ask }
    private fun quiz(language: BuddyLanguage = BuddyLanguage.HINGLISH): Quiz {
        var i = 0
        return Quiz(language) { QUESTIONS[i++] }
    }

    @Test
    fun everyQuestionTakesItsOwnAnswerAndNoOther() {
        assertEquals(0, QUESTIONS.size % QUIZ_LENGTH)
        assertEquals(QUESTIONS.size, QUESTIONS.map { it.ask }.toSet().size)
        val p = Phonemizer(emptyMap())
        for (q in QUESTIONS) {
            assertTrue(q.ask, q.isRight(q.answer) && q.isRight("मेरे ख्याल से ${q.answer} है"))
            assertFalse(q.ask, q.isRight(q.ask)) // Kubo mustn't give it away
            assertNull(q.ask, dangerIn(q.answer))
            for (other in QUESTIONS) if (other.answer != q.answer) assertFalse("${other.answer} for ${q.ask}", q.isRight(other.answer))
            for (t in listOf(q.ask, q.answer, q.askEnglish, q.answerEnglish)) assertTrue(t, p.sentences(t).isNotEmpty())
            assertFalse(q.ask, Regex("[A-Za-z]").containsMatchIn(q.ask + q.answer))
        }
    }

    @Test
    fun understandsEnglishAnswersInHindiLetters() {
        for ((word, answers) in mapOf(
            "पक्षी" to "पीकॉक", "ताजमहल" to "इट्स आगरा", "लाल ग्रह" to "मार्स", "पर्वत" to "माउंट एवरेस्ट", "मधुमक्खी" to "हनी", "राष्ट्रगान" to "रबिंद्रनाथ टैगोर",
            "पशु" to "टाइगर", "दिशा" to "ईस्ट", "बोर्ड" to "सिक्सटी फोर", "बड़ा ग्रह" to "जुपिटर", "थैली" to "कैंगरू", "राष्ट्रपिता" to "गाँधी जी", "गुलाबी" to "जैपुर",
            "दुनिया का सबसे बड़ा जानवर" to "ब्लू व्हेल", "भारत की राजधानी" to "न्यू डेल्ही", "पिरामिड" to "इजिप्ट", "जंगल" to "लायन", "महासागर" to "पैसिफिक ओशन",
            "राष्ट्रीय फल" to "मैंगो", "सेब" to "न्यूटन ने", "सबसे पास" to "मरकरी", "ज़मीन पर" to "एलिफेंट", "गेटवे" to "मुम्बई में", "सदी" to "वन हंड्रेड", "बर्फ़" to "ज़ीरो डिग्री",
        )) assertTrue("$answers for $word", about(word).isRight(answers))
        assertFalse(about("इंद्रधनुष").isRight("ट्वेंटी सेवन"))
        assertTrue(about("इंद्रधनुष").isRight("7"))
    }

    @Test
    fun playsAGame() {
        val quiz = quiz()
        assertTrue(quiz.begin().endsWith(QUESTIONS[0].ask))
        val second = quiz.reply("मोर", now)!!
        assertTrue(second, "सही" in second && second.endsWith(QUESTIONS[1].ask))
        assertTrue(quiz.reply("फिर से बोलिए", now)!!.endsWith(QUESTIONS[1].ask))
        assertTrue(quiz.silence().endsWith(QUESTIONS[1].ask))
        assertTrue("आठ" in quiz.reply("छह", now)!!) // wrong, so Kubo tells
        assertTrue("आगरा" in quiz.reply("पता नहीं", now)!!)
        assertTrue("आख़िरी" in quiz.reply("मंगल ग्रह", now)!!)
        assertFalse(quiz.over)
        val end = quiz.reply("चीता", now)!!
        assertTrue(end, quiz.over && "पाँच में से तीन सही" in end)
    }

    @Test
    fun stopsWhenYouStop() {
        val stopped = quiz().also { it.reply("मोर", now) }
        assertTrue("एक में से एक सही" in stopped.reply("क्विज़ बंद करो", now)!! && stopped.over)
        val alone = quiz()
        assertTrue(alone.silence().endsWith(QUESTIONS[0].ask) && !alone.over)
        assertTrue("मोर" in alone.silence() && alone.over)
        for (t in listOf("आज मौसम कैसा है", "चुप हो जाओ", "एक जोक सुनाओ", "मेरी अगली मीटिंग कब है", "दस मिनट में चाय की याद दिलाना")) assertNull(t, quiz().reply(t, now))
    }

    @Test
    fun countsInEnglish() {
        val quiz = quiz(BuddyLanguage.ENGLISH)
        var said = quiz.begin()
        for (i in 0 until QUIZ_LENGTH) said += quiz.reply(QUESTIONS[i].answer, now)
        assertTrue(quiz.over && "five out of five" in said)
        assertFalse(said, said.any { Hindi.isHindi("$it") })
    }

    @Test
    fun knowsWhenYouWantToPlay() {
        for (t in listOf(QUIZ_ASK, "क्विज़", "एक क्विज़ खेलते हैं", "कोई गेम खेलो", "मुझसे सवाल पूछिए", "लेट्स प्ले अ क्विज", "प्ले अ गेम", "क्विज स्टार्ट करो", "मेरे साथ खेलो")) assertTrue(t, asksQuiz(t))
        for (t in listOf("मैं गेम खेल रहा था", "क्विज क्या होता है", "एक सवाल है", "खेल", "क्रिकेट का खेल कब शुरू होगा", "एक कहानी सुनाओ", "क्या", "")) assertFalse(t, asksQuiz(t))
        assertNotNull(followUp("एक और", LastSaid(Topic.TREAT, QUIZ_ASK), now))
        assertTrue(surelyForKubo(QUIZ_ASK, null, false, now))
    }
}
