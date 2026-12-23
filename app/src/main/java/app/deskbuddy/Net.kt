package app.deskbuddy

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** The only code in DeskBuddy that uses the network: HTTPS, to a fixed list of hosts. Blocks, so never on the main thread. */
object Net {
    /** GitHub, and where it sends you for a release file; the weather; and Wikipedia, for the news. */
    private val HOSTS = setOf("github.com", "release-assets.githubusercontent.com", "api.open-meteo.com", "en.wikipedia.org")
    private const val TIMEOUT_MS = 20_000
    private const val TEXT_MAX = 500_000

    fun allowed(url: URL) = url.protocol == "https" && url.host in HOSTS && url.port == -1 && url.userInfo == null

    /** The text at [address], for an answer someone is waiting for. */
    fun text(address: String): String = open(address, null, 8_000).use {
        val bytes = it.readNBytes(TEXT_MAX + 1)
        if (bytes.size > TEXT_MAX) throw IOException("too long")
        String(bytes)
    }

    /** What's at [address], from byte [from] on if given. Callers must cap how much they read. Closing the stream ends the connection. */
    fun open(address: String, from: Long?, timeoutMs: Int = TIMEOUT_MS): InputStream {
        var url = URL(address)
        repeat(4) {
            if (!allowed(url)) throw IOException("not an allowed address: ${url.protocol}://${url.host}")
            val connection = url.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false // so that every hop is checked above
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.setRequestProperty("User-Agent", "DeskBuddy") // Android's own one names the phone model
            // shortcut: Wikipedia asks for contact details in it and may block apps without; add the public address before a release
            connection.setRequestProperty("Accept-Encoding", "identity")
            if (from != null) connection.setRequestProperty("Range", "bytes=$from-")
            val code = connection.responseCode
            if (code == (if (from != null) HttpURLConnection.HTTP_PARTIAL else HttpURLConnection.HTTP_OK)) return connection.inputStream
            val next = connection.getHeaderField("Location")
            connection.disconnect()
            if (code !in 300..399 || next == null) throw IOException("HTTP $code from ${url.host}")
            url = URL(url, next)
        }
        throw IOException("too many redirects")
    }
}
