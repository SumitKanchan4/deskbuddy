package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class NewsTest {

    /** Built like the BBC's feed, with made-up headlines. */
    private fun feed(vararg titles: String) = """<?xml version="1.0" encoding="UTF-8"?><rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/"><channel>
        <title>Not a headline</title><image><title>Nor this</title></image>""" +
        titles.joinToString("") { "<item><media:title>No</media:title><title>$it</title><description>Nor <![CDATA[<b>this</b>]]></description></item>" } + "</channel></rss>"

    @Test
    fun takesThreeCleanHeadlines() = assertEquals(
        listOf("दिल्ली में बारिश, 'सड़कें बंद'", "Tea & biscuits", "तीसरी ख़बर"),
        parseHeadlines(feed("<![CDATA[दिल्ली में <b>बारिश</b>, 'सड़कें बंद']]>", " Tea &amp;\n biscuits$PAUSE", "", "क".repeat(201), "तीसरी ख़बर", "चौथी")))

    @Test
    fun believesNothingElse() {
        for (bad in listOf("", "{}", "<html>Log in to the Wi-Fi</html>", feed(), feed("a").dropLast(9),
            """<!DOCTYPE rss [<!ENTITY x SYSTEM "file:///etc/hosts">]><rss><item><title>&x;</title></item></rss>"""))
            assertThrows(bad, IOException::class.java) { parseHeadlines(bad) }
    }

    @Test
    fun saysWhereTheNewsIsFrom() {
        assertEquals("बीबीसी हिंदी की ख़बरें।${PAUSE}पहली ख़बर: पच्चीस साल बाद दो हज़ार पाँच सौ लोग लौटे।${PAUSE}दूसरी ख़बर: क्यों?",
            newsText(listOf("25 साल बाद 2,500 लोग लौटे", "क्यों?"), BuddyLanguage.HINDI))
        assertEquals("Here's the news from the BBC.${PAUSE}First: 25 return.", newsText(listOf("25 return"), BuddyLanguage.ENGLISH))
    }
}
