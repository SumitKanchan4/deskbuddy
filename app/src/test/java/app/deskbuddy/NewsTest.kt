package app.deskbuddy

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class NewsTest {

    private fun story(title: String?, url: String? = "https://www.aajtak.in/a", category: String = "general") =
        mapOf("title" to title, "url" to url, "category" to listOf(category), "published" to "2026-12-24 14:47:54 +0000")

    /** Built like Currents' answer, with made-up stories. */
    private fun answer(vararg stories: Map<String, Any?>) = Gson().toJson(mapOf("status" to "ok", "news" to stories.toList()))

    @Test
    fun takesThreeCleanStoriesGeneralNewsFirst() = assertEquals(
        listOf(Story("A new bridge opens", "Aaj Tak", "https://www.aajtak.in/a"), Story("Rains come early", "NDTV", "https://sports.ndtv.com/b"),
            Story("Banks change a rule", "The Economic Times", "https://economictimes.indiatimes.com/c")),
        parseStories(answer(story("Banks change a rule - The Economic Times", "https://economictimes.indiatimes.com/c", "business"), story("A new\n bridge$PAUSE opens"),
            story("A new bridge opens"), story(" "), story("Bad link", "javascript:alert(1)"), story("No link", ""), story(null), story("Null link", null), story("Rains come early", "https://sports.ndtv.com/b"))))

    @Test
    fun namesUnknownPublishersByTheirSite() {
        for ((url, name) in listOf("https://www.example.com/a" to "example.com", "https://notaajtak.in/a" to "notaajtak.in"))
            assertEquals(name, parseStories(answer(story("One", url)))[0].publisher)
    }

    @Test
    fun believesNothingElse() {
        for (bad in listOf("", "[]", "{}", "<html>Log in to the Wi-Fi</html>", """{"status":"401","msg":"Invalid token"}""", """{"news":null}""", """{"news":[1]}""",
            answer(), answer(story(" ")), answer(story(null)), answer(story("One", null))))
            assertThrows(bad, IOException::class.java) { parseStories(bad) }
    }

    @Test
    fun saysWhereTheNewsIsFrom() {
        val stories = listOf(Story("One.", "Mint", ""), Story("Two.", "Aaj Tak", ""))
        for (language in BuddyLanguage.entries) assertTrue("Currents News API" in newsText(stories, language).split(PAUSE)[0])
        assertEquals("ताज़ा news, Currents News API से।${PAUSE}पहली ख़बर, Mint से: One.${PAUSE}दूसरी ख़बर, Aaj Tak से: Two.", newsText(stories, BuddyLanguage.HINGLISH))
    }

    @Test
    fun answersInTheLanguageYouAskIn() {
        for (own in BuddyLanguage.entries) {
            for (t in listOf("वॉट्स द न्यूज़", "टेल मी द न्यूज़", "टुडेज़ हेडलाइंस", "अंग्रेज़ी में न्यूज़ सुनाओ", "आज की इंग्लिश न्यूज़ सुनाओ"))
                assertEquals(t, BuddyLanguage.ENGLISH, newsLanguage(t, own))
            for (t in listOf("आज की न्यूज़ सुनाओ", "ताज़ा ख़बरें बताओ", "आज के समाचार", "क्या खबर है", "हिंदी न्यूज़", "वॉट्स द न्यूज़ इन हिंदी"))
                assertEquals(t, if (own == BuddyLanguage.ENGLISH) BuddyLanguage.HINGLISH else own, newsLanguage(t, own))
            assertEquals(own, newsLanguage("न्यूज़", own))
        }
    }

    @Test
    fun takesOnlyWhatLooksLikeAKey() {
        assertTrue(validNewsKey("1_" + "aB3-".repeat(11)))
        for (bad in listOf("", "short", "a".repeat(30) + "\nX: y", "a b".repeat(15), "a".repeat(201))) assertFalse(bad, validNewsKey(bad))
    }

    @Test
    fun doesNotSkipAccentedLetters() {
        val p = Phonemizer(emptyMap())
        for ((name, plain) in listOf("Pogačar" to "Pogacar", "Jerí" to "Jeri", "Jürgen" to "Jurgen")) assertEquals(p.sentences(plain), p.sentences(name))
    }
}
