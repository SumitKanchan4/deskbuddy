package app.deskbuddy

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** The only code in DeskBuddy that uses the network: HTTPS, to a fixed list of hosts. Blocks, so never on the main thread. */
object Net {
    /** GitHub, and where it sends you for a release file. */
    private val HOSTS = setOf("github.com", "release-assets.githubusercontent.com")
    private const val TIMEOUT_MS = 20_000

    fun allowed(url: URL) = url.protocol == "https" && url.host in HOSTS && url.port == -1 && url.userInfo == null

    /** What's at [address] from byte [from] on. Callers must cap how much they read. Closing the stream ends the connection. */
    fun open(address: String, from: Long): InputStream {
        var url = URL(address)
        repeat(4) {
            if (!allowed(url)) throw IOException("not an allowed address: ${url.protocol}://${url.host}")
            val connection = url.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false // so that every hop is checked above
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("User-Agent", "DeskBuddy") // Android's own one names the phone model
            connection.setRequestProperty("Accept-Encoding", "identity")
            connection.setRequestProperty("Range", "bytes=$from-")
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_PARTIAL) return connection.inputStream
            val next = connection.getHeaderField("Location")
            connection.disconnect()
            if (code !in 300..399 || next == null) throw IOException("HTTP $code from ${url.host}")
            url = URL(url, next)
        }
        throw IOException("too many redirects")
    }
}
