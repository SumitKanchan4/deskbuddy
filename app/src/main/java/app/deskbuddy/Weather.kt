package app.deskbuddy

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.location.LocationRequest
import android.os.SystemClock
import android.util.Log
import com.google.gson.JsonParser
import java.io.IOException
import java.time.LocalDate
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.roundToInt

/** The sky, as Kubo tells it apart. */
enum class Sky { CLEAR, CLOUDS, FOG, RAIN, SNOW, STORM }

/** One day's weather, in °C. [rain] is the chance of it in the hours still to come, in percent, if known; [fog] is whether some is still to come. */
data class Day(val sky: Sky, val high: Int, val low: Int, val rain: Int?, val fog: Boolean)

data class Forecast(val degrees: Int, val sky: Sky, val today: Day, val tomorrow: Day)

/**
 * The weather where the phone is, looked up only when you ask. The place is approximate, rounded to about 10 km before it
 * leaves the phone, and never saved or logged. Main thread only.
 */
object Weather {
    class NoPlace : Exception()

    private const val TAG = "DeskBuddyWeather"
    private const val HOUR_MS = 60 * 60_000L
    private const val FRESH_MS = 30 * 60_000L

    private var last: Forecast? = null
    private var lastAt = 0L
    private var lastDay: LocalDate? = null

    fun allowed(context: Context) =
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Fails with [NoPlace] without the permission or a location, and with another exception without the internet. */
    fun ask(context: Context, onAnswer: (Result<Forecast>) -> Unit) {
        if (!allowed(context)) return onAnswer(Result.failure(NoPlace()))
        last?.takeIf { SystemClock.elapsedRealtime() - lastAt < FRESH_MS && lastDay == LocalDate.now() }?.let { return onAnswer(Result.success(it)) }
        find(context) { place ->
            if (place == null) return@find onAnswer(Result.failure(NoPlace()))
            thread(name = "weather") {
                val result = runCatching { parseForecast(Net.text(forecastAddress(place.latitude, place.longitude))) }
                context.mainExecutor.execute {
                    result.onSuccess { last = it; lastAt = SystemClock.elapsedRealtime(); lastDay = LocalDate.now() }
                        .onFailure { Log.w(TAG, "no weather: ${it.javaClass.simpleName}") } // its message may hold the address, and so the place
                    onAnswer(result)
                }
            }
        }
    }

    @SuppressLint("MissingPermission") // checked in ask
    private fun find(context: Context, onPlace: (Location?) -> Unit) {
        val manager = context.getSystemService(LocationManager::class.java)
        val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER).firstOrNull(manager::isProviderEnabled)
            ?: return onPlace(null)
        val known = manager.getLastKnownLocation(provider)
        if (known != null && known.elapsedRealtimeAgeMillis < HOUR_MS) return onPlace(known)
        val request = LocationRequest.Builder(0).setQuality(LocationRequest.QUALITY_LOW_POWER).setDurationMillis(8_000).build()
        manager.getCurrentLocation(provider, request, null, context.mainExecutor) { onPlace(it ?: known) }
    }
}

/** One decimal is about 10 km. */
internal fun forecastAddress(latitude: Double, longitude: Double) =
    "https://api.open-meteo.com/v1/forecast?latitude=%.1f&longitude=%.1f".format(Locale.ROOT, latitude, longitude) +
        "&current=temperature_2m,weather_code&hourly=weather_code,precipitation_probability&daily=weather_code,temperature_2m_max,temperature_2m_min" +
        "&timezone=auto&forecast_days=2"

/** Anything but a whole and believable forecast is an [IOException]. */
internal fun parseForecast(json: String): Forecast = try {
    fun degrees(value: Double) = value.roundToInt().also { require(it in -90..60) }
    val root = JsonParser.parseString(json).asJsonObject
    val now = root.getAsJsonObject("current")
    val daily = root.getAsJsonObject("daily")
    val hourly = root.getAsJsonObject("hourly")
    val thisHour = now["time"].asString.take(13) // "2026-12-23T22"
    fun toCome(i: Int, what: String) = hourly.getAsJsonArray("time").map { it.asString }.zip(hourly.getAsJsonArray(what))
        .filter { (time, value) -> time >= thisHour && time.startsWith(daily.getAsJsonArray("time")[i].asString) && !value.isJsonNull }.map { it.second.asInt }
    fun day(i: Int) = Day(
        skyOf(daily.getAsJsonArray("weather_code")[i].asInt),
        degrees(daily.getAsJsonArray("temperature_2m_max")[i].asDouble),
        degrees(daily.getAsJsonArray("temperature_2m_min")[i].asDouble),
        toCome(i, "precipitation_probability").maxOrNull(),
        toCome(i, "weather_code").any { skyOf(it) == Sky.FOG },
    )
    Forecast(degrees(now["temperature_2m"].asDouble), skyOf(now["weather_code"].asInt), day(0), day(1))
} catch (e: RuntimeException) { // Gson's many ways to say that something is missing or isn't a number
    throw IOException("not a forecast", e)
}

/** From the World Meteorological Organization's codes. */
private fun skyOf(code: Int) = when (code) {
    0, 1 -> Sky.CLEAR
    2, 3 -> Sky.CLOUDS
    45, 48 -> Sky.FOG
    in 51..67, in 80..82 -> Sky.RAIN
    in 71..77, 85, 86 -> Sky.SNOW
    in 95..99 -> Sky.STORM
    else -> throw IllegalArgumentException("sky $code")
}

/** What Kubo says, about fog too if there is some or you asked [aboutFog]. Always "here", because it doesn't know the weather anywhere else. */
fun weatherLine(f: Forecast, tomorrow: Boolean, language: BuddyLanguage, aboutFog: Boolean = false): String {
    val sky = if (tomorrow) f.tomorrow.sky else f.sky
    val day = if (tomorrow) f.tomorrow else f.today
    val wet = sky == Sky.RAIN || sky == Sky.STORM
    val rain = day.rain ?: if (day.sky == Sky.RAIN || day.sky == Sky.STORM) 50 else 0
    if (language == BuddyLanguage.ENGLISH) {
        val skies = when (sky) {
            Sky.CLEAR -> "clear skies"; Sky.CLOUDS -> "clouds"; Sky.FOG -> "fog"; Sky.RAIN -> "rain"; Sky.SNOW -> "snow"; Sky.STORM -> "a thunderstorm"
        }
        fun d(n: Int) = if (n < 0) "minus ${abs(n)}" else "$n"
        return (if (tomorrow) "Expect $skies here tomorrow, with a high of ${d(day.high)} and a low of ${d(day.low)} degrees. "
        else "It's ${d(f.degrees)} degrees here now, with $skies. Today's high is ${d(day.high)} and the low is ${d(day.low)}. ") +
            (if (sky == Sky.FOG) "" else if (day.fog) "There may be fog too. " else if (aboutFog) "Fog isn't likely. " else "") + when {
            wet || rain >= 60 -> if (wet) "Take an umbrella." else "Rain is likely, so take an umbrella."
            rain >= 30 -> "It may rain a little."
            else -> "Rain isn't likely."
        }
    }
    val hinglish = language == BuddyLanguage.HINGLISH
    fun d(n: Int) = if (!hinglish) hindiNumber(n) else if (n < 0) "minus ${abs(n)}" else "$n"
    val degree = if (hinglish) "degree" else "डिग्री"
    val temperature = if (hinglish) "temperature" else "तापमान"
    val skies = when (sky) {
        Sky.CLEAR -> if (tomorrow) "आसमान साफ़ रहेगा" else "आसमान साफ़ है"
        Sky.CLOUDS -> if (tomorrow) "बादल रहेंगे" else "बादल छाए हैं"
        Sky.FOG -> if (tomorrow) "कोहरा रहेगा" else "कोहरा है"
        Sky.RAIN -> if (tomorrow) "बारिश हो सकती है" else "बारिश हो रही है"
        Sky.SNOW -> if (tomorrow) "बर्फ़ गिर सकती है" else "बर्फ़ गिर रही है"
        Sky.STORM -> if (tomorrow) "गरज के साथ बारिश हो सकती है" else "गरज के साथ बारिश हो रही है"
    }
    return (if (tomorrow) "कल यहाँ $skies। $temperature सबसे ज़्यादा ${d(day.high)} और सबसे कम ${d(day.low)} $degree रहेगा। "
    else "अभी यहाँ ${d(f.degrees)} $degree है, और $skies। आज का $temperature सबसे ज़्यादा ${d(day.high)} और सबसे कम ${d(day.low)} $degree है। ") +
        (if (sky == Sky.FOG) "" else if (day.fog) "कोहरा भी हो सकता है। " else if (aboutFog) "कोहरे के आसार कम हैं। " else "") + when {
        wet || rain >= 60 -> if (wet) "छाता साथ रखिए।" else "बारिश के पूरे आसार हैं, छाता साथ रखिए।"
        rain >= 30 -> "थोड़ी बारिश हो सकती है।"
        else -> "बारिश के आसार नहीं हैं।"
    }
}

private const val THINGS = "(मौसम|बारिश|बरसात|को[हु]र|कुहर|धुंध|धूप|बर्फ|आंधी|तूफान|बादल|ठंड|सर्दी|गर्मी|फ[ॉाो]ग|रेन|स्नो)"
private val WEATHER = Regex("मौसम (कैसा|कैसी|का हाल|बता|क्या)|(आज|कल|अभी|बाहर|यहां) का मौसम|वेदर|" +
    "$THINGS\\S*( तो)?( (?!की |का |के |में |से )\\S+)? (हो[गं]|रहे[गं]|पडे[गं]|गिरे[गं]|आए[गं]|आये[गं]|निकले[गं]|छाए[गं])|" + // "कोहरा होगा", "बारिश तो नहीं होगी"
    "बारिश हो रही|(आज|कल|अभी|बाहर|यहां|क्या) (.* )?(बारिश|को[हु]र|कुहर|धुंध|धूप|बर्फ|आंधी|तूफान|बादल)\\S* (है|हैं|छाए|गिर रही)( |$)|" +
    "(छाता|छाते|छतरी) .*(ले|चाहिए|जरूरत|रख)|(नीड|टेक|कैरी) .*(अम्ब्रेला|अंब्रेला)|" +
    "(विल|इज) इट (बी |गोइंग टू )?(रेन|स्नो|फ[ॉाो]ग|सनी|क्लाउडी|कोल्ड|हॉट)|(विल|इज) देयर (बी )?(रेन|स्नो|फ[ॉाो]ग)|" +
    "(आज|कल|अभी|बाहर|यहां|आउटसाइड|टुडे).*(तापमान|टे(म्|ं)प\\S*चर|कितनी (ठंड|सर्दी|गर्मी))|टे(म्|ं)प\\S*चर (आउटसाइड|टुडे|टुमारो)")
private val PAST = Regex(" (था|थी|थे)( |$)") // Kubo only knows today and tomorrow, and कल is yesterday too
private val TOMORROW = Regex("(^| )(कल|ट[ुू]म[ाॉो]र[ोौ])( |$)")
private val FOG = Regex("को[हु]र|कुहर|धुंध|फ[ॉाो]ग")

/** [plainText] is what was heard, as [plain] spells it. */
internal fun asksWeather(plainText: String) = WEATHER.containsMatchIn(plainText) && !PAST.containsMatchIn(plainText)

fun asksTomorrow(text: String) = TOMORROW.containsMatchIn(plain(text))

fun asksFog(text: String) = FOG.containsMatchIn(plain(text))
