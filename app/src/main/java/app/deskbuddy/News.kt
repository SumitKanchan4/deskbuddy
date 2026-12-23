package app.deskbuddy

import android.content.Context
import android.util.Log
import com.google.gson.JsonParser
import java.io.IOException
import kotlin.concurrent.thread

/** The top stories from "In the news" on Wikipedia's front page, one sentence each, looked up only when you ask. */
object News {
    private const val TAG = "DeskBuddyNews"

    /** Fails without the internet. Answers on the main thread. */
    fun ask(context: Context, onAnswer: (Result<List<String>>) -> Unit) {
        thread(name = "news") {
            val result = runCatching { parseHeadlines(Net.text(NEWS_ADDRESS)) }.onFailure { Log.w(TAG, "no news: ${it.javaClass.simpleName}") }
            context.mainExecutor.execute { onAnswer(result) }
        }
    }
}

internal const val NEWS_ADDRESS = "https://en.wikipedia.org/w/api.php?action=parse&page=Template:In_the_news&prop=text&format=json&formatversion=2"

/** The first three stories, as plain text. They are the first list in the box; anything without them is an [IOException]. */
internal fun parseHeadlines(json: String): List<String> {
    val box = try {
        JsonParser.parseString(json).asJsonObject.getAsJsonObject("parse")["text"].asString
    } catch (e: RuntimeException) { // Gson's many ways to say that something is missing or isn't text
        throw IOException("not Wikipedia's answer", e)
    }
    val stories = box.substringBefore("itn-footer").substringAfter("<ul>", "").substringBefore("</ul>")
    return stories.split("</li>").asSequence()
        .map { Feeling.unmarked(textOf(it)).replace(PAUSE, " ").replace(PICTURED, "").replace(Regex("\\s+"), " ").trim() }
        .filter { it.length in 1..300 }.take(3).toList().ifEmpty { throw IOException("no stories") }
}

/** "(pictured)", "(landslide pictured)", "(rendering shown)": Kubo has no picture. */
private val PICTURED = Regex("\\s*\\([^()]*(pictured|shown)\\)")

private fun textOf(html: String) = html.replace(Regex("<[^>]*>"), "").replace(Regex("&(#?\\w+);")) {
    val name = it.groupValues[1]
    when (name) {
        "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "nbsp" -> " "
        else -> name.removePrefix("#").toIntOrNull()?.takeIf(Character::isBmpCodePoint)?.let { code -> if (code == 160) " " else "${code.toChar()}" } ?: ""
    }
}

/** What Kubo says and shows: where the news is from, then one story at a time. The stories stay in English, because Gemma could change the facts. */
fun newsText(headlines: List<String>, language: BuddyLanguage): String {
    val first = when (language) {
        BuddyLanguage.HINDI -> "दुनिया की ख़बरें, विकिपीडिया से, अंग्रेज़ी में।"
        BuddyLanguage.HINGLISH -> "दुनिया की news, Wikipedia से, English में।"
        BuddyLanguage.ENGLISH -> "Here's the world news from Wikipedia."
    }
    val order = if (language == BuddyLanguage.ENGLISH) listOf("First", "Second", "Third") else listOf("पहली ख़बर", "दूसरी ख़बर", "तीसरी ख़बर")
    return (listOf(first) + headlines.zip(order) { headline, which -> "$which: $headline" }).joinToString(PAUSE)
}

private val NEWS = Regex("(?<!गुड |बैड |फेक )न्यूज(?! ?पेपर)|समाचार(?! ?पत्र)|हेडलाइ[नं]|खबरें|(आज की|ताजा|नई|बडी|मुख्य) खबर|खबर (सुना|बता|क्या)|क्या खबर")

/** [plainText] is what was heard, as [plain] spells it. */
internal fun asksNews(plainText: String) = NEWS.containsMatchIn(plainText)
