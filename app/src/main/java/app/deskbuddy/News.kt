package app.deskbuddy

import android.content.Context
import android.util.Log
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import java.io.IOException
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.concurrent.thread

/** The top headlines from the BBC's public news feeds, looked up only when you ask. Only headlines, never articles. */
object News {
    private const val TAG = "DeskBuddyNews"

    /** Fails without the internet. Answers on the main thread. */
    fun ask(context: Context, language: BuddyLanguage, onAnswer: (Result<List<String>>) -> Unit) {
        thread(name = "news") {
            val result = runCatching { parseHeadlines(Net.text(newsAddress(language))) }
                .onFailure { Log.w(TAG, "no news: ${it.javaClass.simpleName}") }
            context.mainExecutor.execute { onAnswer(result) }
        }
    }
}

internal fun newsAddress(language: BuddyLanguage) =
    "https://feeds.bbci.co.uk/" + if (language == BuddyLanguage.ENGLISH) "news/world/asia/india/rss.xml" else "hindi/rss.xml"

/** The first three headlines in a news feed, as plain text. Anything but a feed with headlines is an [IOException]. */
internal fun parseHeadlines(xml: String): List<String> {
    if ("<!DOCTYPE" in xml) throw IOException("a feed needs no DOCTYPE, and one could make the parser read other things")
    val items = try {
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(InputSource(StringReader(xml))).getElementsByTagName("item")
    } catch (e: SAXException) {
        throw IOException("not a feed", e)
    }
    return (0 until items.length).asSequence().mapNotNull { i ->
        val parts = items.item(i).childNodes
        (0 until parts.length).map(parts::item).find { it.nodeName == "title" }?.textContent
    }.map { Feeling.unmarked(it).replace(PAUSE, " ").replace(Regex("<[^>]*>"), "").replace(Regex("\\s+"), " ").trim() }
        .filter { it.length in 1..200 }.take(3).toList().ifEmpty { throw IOException("no headlines") }
}

/** What Kubo says and shows: where the news is from, then one headline at a time. */
fun newsText(headlines: List<String>, language: BuddyLanguage): String {
    val english = language == BuddyLanguage.ENGLISH
    val first = if (english) "Here's the news from the BBC." else "बीबीसी हिंदी की ख़बरें।"
    val order = if (english) listOf("First", "Second", "Third") else listOf("पहली ख़बर", "दूसरी ख़बर", "तीसरी ख़बर")
    return (listOf(first) + headlines.zip(order) { headline, which ->
        val said = if (language == BuddyLanguage.HINDI) hindiNumbersIn(headline) else headline
        "$which: $said" + if (said.last() in ".?!।") "" else if (english) "." else "।"
    }).joinToString(PAUSE)
}

private val NEWS = Regex("(?<!गुड |बैड |फेक )न्यूज(?! ?पेपर)|समाचार(?! ?पत्र)|हेडलाइ[नं]|खबरें|(आज की|ताजा|नई|बडी|मुख्य) खबर|खबर (सुना|बता|क्या)|क्या खबर")

/** [plainText] is what was heard, as [plain] spells it. */
internal fun asksNews(plainText: String) = NEWS.containsMatchIn(plainText)
