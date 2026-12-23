package app.deskbuddy

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModelsTest {
    @get:Rule val folder = TemporaryFolder()

    private val bytes = ByteArray(250_000) { (it * 31 % 251).toByte() }
    private val file = ModelFile("gemma/big.bin", bytes.size.toLong(),
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) })
    private val pieces = mapOf("gemma-big.bin.0" to bytes.copyOfRange(0, 100_000),
        "gemma-big.bin.1" to bytes.copyOfRange(100_000, 200_000), "gemma-big.bin.2" to bytes.copyOfRange(200_000, 250_000))

    @Test
    fun goesOnWhereItStoppedAndJoinsThePieces() {
        val asked = mutableListOf<Pair<String, Long>>()
        // The connection drops partway through the second piece.
        assertThrows(IOException::class.java) {
            Models.fetch(file, folder.root, 100_000) { name, from ->
                asked += name to from
                ByteArrayInputStream(pieces.getValue(name), from.toInt(), if (name.endsWith("1")) 30_000 else 100_000)
            }
        }
        assertFalse(File(folder.root, file.path).exists())
        Models.fetch(file, folder.root, 100_000) { name, from ->
            asked += name to from
            ByteArrayInputStream(pieces.getValue(name), from.toInt(), 100_000)
        }
        assertEquals(listOf("gemma-big.bin.0" to 0L, "gemma-big.bin.1" to 0L, "gemma-big.bin.1" to 30_000L, "gemma-big.bin.2" to 0L), asked)
        assertArrayEquals(bytes, File(folder.root, file.path).readBytes())
        assertFalse(File(folder.root, file.path + ".part").exists())
    }

    @Test
    fun throwsAwayAFileThatIsNotTheRightOne() {
        // Longer than promised as well: the extra bytes must never be read.
        val swapped = ByteArray(300_000) { 7 }
        assertThrows(Models.Damaged::class.java) { Models.fetch(file, folder.root) { _, _ -> ByteArrayInputStream(swapped) } }
        assertEquals(emptyList<File>(), folder.root.walk().filter { it.isFile }.toList())
    }

    @Test
    fun talksOnlyToItsHostsOverHttps() {
        for (ok in listOf("https://github.com/a/b", "https://release-assets.githubusercontent.com/a?b=c", forecastAddress(1.0, 2.0),
            newsAddress(BuddyLanguage.HINDI), newsAddress(BuddyLanguage.ENGLISH))) assertTrue(ok, Net.allowed(URL(ok)))
        for (bad in listOf("http://github.com/a", "https://github.com.evil.example/a", "https://evil.example/github.com", "https://github.com@evil.example/a",
            "https://github.com:8443/a", "https://me@github.com/a", "https://raw.githubusercontent.com/a", "file:///data/a")) assertFalse(bad, Net.allowed(URL(bad)))
    }
}
