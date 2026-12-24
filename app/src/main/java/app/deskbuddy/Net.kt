package app.deskbuddy

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** The only code in DeskBuddy that uses the network: HTTPS, to a fixed list of hosts. Blocks, so never on the main thread. */
object Net {
    /** GitHub, and where it sends you for a release file; the weather; and the news. */
    private val HOSTS = setOf("github.com", "release-assets.githubusercontent.com", "api.open-meteo.com", "api.currentsapi.services")
    private const val TIMEOUT_MS = 20_000
    private const val TEXT_MAX = 500_000

    /** The server answered, but not with what was asked for. */
    class Refused(val code: Int, host: String) : IOException("HTTP $code from $host")

    fun allowed(url: URL) = url.protocol == "https" && url.host in HOSTS && url.port == -1 && url.userInfo == null

    /** The text at [address], for an answer someone is waiting for. [key] goes only to the host in [address], never on to another. */
    fun text(address: String, key: String? = null): String = open(address, null, 8_000, key).use {
        val bytes = it.readNBytes(TEXT_MAX + 1)
        if (bytes.size > TEXT_MAX) throw IOException("too long")
        String(bytes)
    }

    /** What's at [address], from byte [from] on if given. Callers must cap how much they read. Closing the stream ends the connection. */
    fun open(address: String, from: Long?, timeoutMs: Int = TIMEOUT_MS, key: String? = null): InputStream {
        var url = URL(address)
        val first = url.host
        repeat(4) {
            if (!allowed(url)) throw IOException("not an allowed address: ${url.protocol}://${url.host}")
            val connection = url.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false // so that every hop is checked above
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.setRequestProperty("User-Agent", "DeskBuddy") // Android's own one names the phone model
            if (key != null && url.host == first) connection.setRequestProperty("Authorization", "Bearer $key")
            connection.setRequestProperty("Accept-Encoding", "identity")
            if (from != null) connection.setRequestProperty("Range", "bytes=$from-")
            val code = connection.responseCode
            if (code == (if (from != null) HttpURLConnection.HTTP_PARTIAL else HttpURLConnection.HTTP_OK)) return connection.inputStream
            val next = connection.getHeaderField("Location")
            connection.disconnect()
            if (code !in 300..399 || next == null) throw Refused(code, url.host)
            url = URL(url, next)
        }
        throw IOException("too many redirects")
    }
}
