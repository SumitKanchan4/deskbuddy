package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class WeatherTest {

    /** What Open-Meteo really sent on 23 December 2026, without the parts Kubo doesn't read. */
    private val delhi = """{"latitude":28.576448,"longitude":77.18678,"timezone":"Asia/Kolkata",
        "current":{"time":"2026-12-23T22:15","interval":900,"temperature_2m":15.8,"weather_code":0},
        "hourly":{"time":["2026-12-23T08:00","2026-12-23T22:00","2026-12-24T07:00","2026-12-24T12:00"],"weather_code":[45,0,48,null],
        "precipitation_probability":[90,20,null,null]},
        "daily":{"time":["2026-12-23","2026-12-24"],"weather_code":[45,61],"temperature_2m_max":[21.6,23.1],
        "temperature_2m_min":[12.4,-2.6]}}"""

    @Test
    fun readsTheForecast() = assertEquals(
        Forecast(16, Sky.CLEAR, Day(Sky.FOG, 22, 12, 20, fog = false), Day(Sky.RAIN, 23, -3, null, fog = true)), parseForecast(delhi))

    @Test
    fun believesNothingElse() {
        for (bad in listOf("", "null", "[]", "{}", "<html>Log in to the Wi-Fi</html>", """{"error":true,"reason":"x"}""",
            delhi.replace("15.8", "\"hot\""), delhi.replace("15.8", "900"), delhi.replace("15.8", "null"), delhi.replace("[45,61]", "[45]"), delhi.replace("[45,61]", "[45,7]"),
            delhi.take(200))) assertThrows(bad, IOException::class.java) { parseForecast(bad) }
    }

    @Test
    fun sendsOnlyARoundedPlace() {
        val address = forecastAddress(28.613939, -77.209023)
        assertTrue(address, "latitude=28.6&longitude=-77.2&" in address)
        assertFalse(address, "61" in address || "20" in address)
    }

    @Test
    fun saysTheWeatherInEachLanguage() {
        val f = parseForecast(delhi)
        fun said(tomorrow: Boolean, forecast: Forecast = f) = BuddyLanguage.entries.map { weatherLine(forecast, tomorrow, it) }
        assertEquals(listOf(
            "अभी यहाँ सोलह डिग्री है, और आसमान साफ़ है। आज का तापमान सबसे ज़्यादा बाईस और सबसे कम बारह डिग्री है। बारिश के आसार नहीं हैं।",
            "अभी यहाँ 16 degree है, और आसमान साफ़ है। आज का temperature सबसे ज़्यादा 22 और सबसे कम 12 degree है। बारिश के आसार नहीं हैं।",
            "It's 16 degrees here now, with clear skies. Today's high is 22 and the low is 12. Rain isn't likely."), said(false))
        assertEquals(listOf(
            "कल यहाँ बारिश हो सकती है। तापमान सबसे ज़्यादा तेईस और सबसे कम माइनस तीन डिग्री रहेगा। कोहरा भी हो सकता है। छाता साथ रखिए।",
            "कल यहाँ बारिश हो सकती है। temperature सबसे ज़्यादा 23 और सबसे कम minus 3 degree रहेगा। कोहरा भी हो सकता है। छाता साथ रखिए।",
            "Expect rain here tomorrow, with a high of 23 and a low of minus 3 degrees. There may be fog too. Take an umbrella."), said(true))
        assertTrue("कोहरे के आसार कम हैं।" in weatherLine(f, false, BuddyLanguage.HINDI, aboutFog = true))
        for ((chance, words) in listOf(29 to "Rain isn't likely.", 30 to "It may rain a little.", 60 to "Rain is likely, so take an umbrella."))
            assertTrue(said(false, f.copy(today = f.today.copy(rain = chance)))[2].endsWith(words))
        val p = Phonemizer(emptyMap())
        for (sky in Sky.entries) for (tomorrow in listOf(true, false))
            for (line in said(tomorrow, f.copy(sky = sky, tomorrow = f.tomorrow.copy(sky = sky)))) assertTrue(line, p.sentences(line).size in 2..4)
    }
}
