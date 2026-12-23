package app.deskbuddy

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class NewsTest {

    /** Built like Wikipedia's answer, with made-up stories. */
    private fun answer(vararg stories: String) = Gson().toJson(mapOf("parse" to mapOf("title" to "Template:In the news", "text" to
        """<div class="mw-parser-output"><style>.a{b:c}</style><div role="figure"><img alt="Not this" /></div>
        ${if (stories.isEmpty()) "" else "<ul>" + stories.joinToString("\n") { "<li>$it</li>" } + "</ul>"}
        <div class="itn-footer"><b>Ongoing</b>: <ul><li><a href="/wiki/War">Not this either</a></li></ul></div></div>""")))

    @Test
    fun takesThreeCleanStories() = assertEquals(
        listOf("A cat & a dog win the Tea Cup.", "In Peru, José's “Moon” opens.", "A bridge (the longest) opens."),
        parseHeadlines(answer("A <b><a href=\"/wiki/Cat\" title=\"Cat\">cat</a></b> &amp; a&#160;dog <i>(pictured)</i> win the\n Tea Cup.$PAUSE", " ",
            "In Peru, José&#39;s “Moon” (rendering shown) opens.", "A".repeat(301), "A bridge (the longest) opens.", "A fourth one.")))

    @Test
    fun believesNothingElse() {
        for (bad in listOf("", "[]", "{}", "<html>Log in to the Wi-Fi</html>", """{"error":{"code":"ratelimited"}}""", """{"parse":{"text":null}}""", answer(), answer(" ")))
            assertThrows(bad, IOException::class.java) { parseHeadlines(bad) }
    }

    @Test
    fun saysWhereTheNewsIsFrom() {
        for (language in BuddyLanguage.entries) assertTrue(newsText(listOf("One."), language).split(PAUSE)[0].contains(Regex("Wikipedia|विकिपीडिया")))
        assertEquals("दुनिया की news, Wikipedia से, English में।${PAUSE}पहली ख़बर: One.${PAUSE}दूसरी ख़बर: Two.", newsText(listOf("One.", "Two."), BuddyLanguage.HINGLISH))
    }

    @Test
    fun doesNotSkipAccentedLetters() {
        val p = Phonemizer(emptyMap())
        for ((name, plain) in listOf("Pogačar" to "Pogacar", "Jerí" to "Jeri", "Jürgen" to "Jurgen")) assertEquals(p.sentences(plain), p.sentences(name))
    }
}
