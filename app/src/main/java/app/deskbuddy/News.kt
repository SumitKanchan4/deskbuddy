package app.deskbuddy

import android.content.Context
import android.util.Log
import com.google.gson.JsonParser
import java.io.IOException
import java.net.URL
import kotlin.concurrent.thread

/** One headline, who published it, and where to read it. */
data class Story(val title: String, val publisher: String, val address: String)

/** The three latest Indian headlines from Currents, looked up only when you ask, with your own key. */
object News {
    private const val TAG = "DeskBuddyNews"
    private const val KEY_NEWS = "newsKey"

    /** There's no news key, or Currents doesn't take it. */
    class NoKey : IOException()

    /** What Kubo told last, for the links in the settings. Never saved. */
    @Volatile
    var last = emptyList<Story>()
        private set

    fun key(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_NEWS, null)

    /** Null forgets the key. */
    fun setKey(context: Context, key: String?) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_NEWS, key).apply()

    private var next = emptyList<Story>() // not told yet, in the language asked for last

    /**
     * Fails with [NoKey], or without the internet. With [more] it goes on where it stopped, and an empty answer means
     * that was all. Answers on the main thread.
     */
    fun ask(context: Context, english: Boolean, more: Boolean, onAnswer: (Result<List<Story>>) -> Unit) {
        fun tell(stories: List<Story>) {
            next = stories.drop(3)
            if (stories.isNotEmpty()) last = stories.take(3)
            onAnswer(Result.success(stories.take(3)))
        }
        if (more) return tell(next)
        val key = key(context)
        thread(name = "news") {
            val result = runCatching {
                parseStories(Net.text(newsAddress(english), key ?: throw NoKey()))
            }.recoverCatching { throw if (it is Net.Refused && it.code in listOf(401, 403)) NoKey() else it }
                .onFailure { Log.w(TAG, "no news: ${it.javaClass.simpleName}") }
            context.mainExecutor.execute { result.onSuccess(::tell).onFailure { onAnswer(Result.failure(it)) } }
        }
    }
}

/** The word "government" keeps out most recipes, film gossip and horoscopes, which Currents doesn't tell apart in Hindi. */
internal fun newsAddress(english: Boolean) = "https://api.currentsapi.services/v1/search?page_size=20&" +
    if (english) "language=en&country=IN&keywords=government" else "language=hi&keywords=%E0%A4%B8%E0%A4%B0%E0%A4%95%E0%A4%BE%E0%A4%B0" // सरकार

internal fun validNewsKey(key: String) = Regex("[A-Za-z0-9_-]{20,200}").matches(key)

/** The first nine stories, three for each time you ask, general news before business and sports. Anything without stories is an [IOException]. */
internal fun parseStories(json: String): List<Story> {
    val stories = try {
        JsonParser.parseString(json).asJsonObject.getAsJsonArray("news").map { it.asJsonObject }
            .sortedByDescending { "general" in it["category"].toString() } // keeps the newest first within each half
            .mapNotNull { runCatching { story(it["title"].asString, it["url"].asString) }.getOrNull() } // one broken story doesn't cost the rest
    } catch (e: RuntimeException) { // Gson's many ways to say that something is missing or isn't text
        throw IOException("not Currents' answer", e)
    }
    return stories.distinctBy { it.title }.take(9).ifEmpty { throw IOException("no stories") }
}

private fun story(title: String, address: String): Story? {
    val url = URL(address)
    val clean = Feeling.unmarked(title).replace(PAUSE, " ").replace(SITE_NAME, "").replace(Regex("\\s+"), " ").trim()
    return if (url.protocol !in listOf("https", "http") || url.host.isEmpty() || clean.length !in 1..300) null else Story(clean, publisher(url.host), address)
}

/** Some publishers end their headlines with their own name, which Kubo says anyway. */
private val SITE_NAME = Regex("\\s+(\\| Mint|- The Economic Times)\\s*$")

private val PUBLISHERS = mapOf(
    "aajtak.in" to "Aaj Tak", "amarujala.com" to "Amar Ujala", "indiatoday.in" to "India Today", "ndtv.com" to "NDTV", "ndtvprofit.com" to "NDTV Profit",
    "economictimes.indiatimes.com" to "The Economic Times", "timesofindia.indiatimes.com" to "The Times of India", "news18.com" to "News 18",
    "thehindubusinessline.com" to "Business Line", "business-standard.com" to "Business Standard", "livemint.com" to "Mint",
)

private fun publisher(host: String) =
    PUBLISHERS.entries.find { host == it.key || host.endsWith(".${it.key}") }?.value ?: host.removePrefix("www.")

/** What Kubo says and shows: where the news is from, then one story at a time, in the publisher's own words. */
fun newsText(stories: List<Story>, language: BuddyLanguage): String {
    val first = when (language) {
        BuddyLanguage.HINDI -> "ताज़ा ख़बरें, Currents News API से।"
        BuddyLanguage.HINGLISH -> "ताज़ा news, Currents News API से।"
        BuddyLanguage.ENGLISH -> "Here's the latest from India, powered by Currents News API."
    }
    val lines = stories.mapIndexed { i, (title, publisher) ->
        if (language == BuddyLanguage.ENGLISH) "${listOf("First", "Second", "Third")[i]}, from $publisher: $title"
        else "${listOf("पहली", "दूसरी", "तीसरी")[i]} ख़बर, $publisher से: $title"
    }
    return (listOf(first) + lines).joinToString(PAUSE)
}

private val NEWS = Regex("(?<!गुड |बैड |फेक )न्यूज(?! ?पेपर)|समाचार(?! ?पत्र)|हेडलाइ[नं]|खबरें|(आज की|ताजा|नई|बडी|मुख्य) खबर|खबर (सुना|बता|क्या)|क्या खबर")

/** [plainText] is what was heard, as [plain] spells it. */
internal fun asksNews(plainText: String) = NEWS.containsMatchIn(plainText)

private val IN_ENGLISH = Regex("इंग्लिश|अंग्रेजी|अंगरेजी")
private val IN_HINDI = Regex("हिंदी|हिन्दी")
private val ASKED_IN_ENGLISH = Regex("वॉट|व्हाट|वहाट|व्हेट|टेल मी|गिव मी|रीड मी| द न्यूज| द हेडलाइ|टुडे")
private val ASKED_IN_HINDI = Regex("सुना|बता|क्या|खबर|समाचार|आज| की ")

/** The language for the news: the one you name, else the one you ask in, else Kubo's own. */
internal fun newsLanguage(heard: String, own: BuddyLanguage): BuddyLanguage {
    val t = " ${plain(heard)} "
    val hindi = if (own == BuddyLanguage.ENGLISH) BuddyLanguage.HINGLISH else own
    return when {
        IN_ENGLISH.containsMatchIn(t) -> BuddyLanguage.ENGLISH
        IN_HINDI.containsMatchIn(t) -> hindi
        ASKED_IN_ENGLISH.containsMatchIn(t) -> BuddyLanguage.ENGLISH
        ASKED_IN_HINDI.containsMatchIn(t) -> hindi
        else -> own
    }
}
