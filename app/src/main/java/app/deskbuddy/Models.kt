package app.deskbuddy

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import kotlin.concurrent.thread

/** One of Kubo's model files. Its SHA-256 ships in the app, so a damaged or swapped file is never used. */
class ModelFile(val path: String, val size: Long, val sha256: String)

/** Kubo's voice, hearing and thinking: downloaded once from this project's GitHub release, and checked. */
object Models {
    private const val TAG = "DeskBuddyModels"
    private const val RELEASE = "https://github.com/SumitKanchan4/deskbuddy/releases/download/models-v1/"

    /** GitHub takes files under 2 GiB, so a bigger one is published in pieces of this size, named .0, .1 and so on. */
    private const val PIECE = 1_500_000_000L
    private const val SPARE_SPACE = 500_000_000L

    private val FILES = listOf(
        ModelFile("kokoro/tokens.txt", 687, "6ebb6bb288f20f3ae8d004d3c2ca27697da27c037d75e81a60e2a6a663f95425"),
        ModelFile("kokoro/lexicon-us-en.txt", 5_956_885, "7daaab53a181be9885b853a8582bf1838186317e5dadacbcef9c426d6fa0da14"),
        ModelFile("kokoro/voices.bin", 28_200_960, "1c5a5b983d3d50d8586d437a51f3faa2da7919ce76a013c081e65671a3447c29"),
        ModelFile("kokoro/model.onnx", 325_560_556, "b40f62b166ac8164b0627ef48a0b358eda0985e272fb03ef5252e7206305da11"),
        ModelFile("asr/silero_vad.onnx", 643_854, "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6"),
        ModelFile("asr/hi/tokens.txt", 67_605, "ee60967630213f31951817ac8b402b92ec18cce80718a24a49b388e56672dfb2"),
        ModelFile("asr/hi/model.int8.onnx", 197_595_593, "915c71e04dd7e5378a4057fdebb252b3a587188e4e99db6d7ce0909ad5ad05fa"),
        ModelFile("gemma/gemma-4-E2B-it.litertlm", 2_481_831_936, "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415"),
    )
    val total = FILES.sumOf { it.size }

    @Volatile var busy = false
        private set
    /** Why the last download ended early, for the person to read. */
    @Volatile var problem: String? = null
        private set
    @Volatile private var pausing = false

    private class Paused : Exception()
    class Damaged(path: String) : Exception(path)

    private fun installed(context: Context, file: ModelFile) = File(context.filesDir, file.path).isFile
    private fun partOf(dir: File, file: ModelFile) = File(dir, file.path + ".part")

    fun complete(context: Context) = FILES.all { installed(context, it) }

    /** Bytes already on the phone, half-done files included. */
    fun have(context: Context) =
        FILES.sumOf { if (installed(context, it)) it.size else partOf(context.filesDir, it).length() }

    fun pause() { pausing = true }

    /**
     * Fetches what's missing, over Wi-Fi only, going on from where an earlier try stopped. Main thread only.
     * shortcut: Android may freeze this once you leave the app, so the screen has to stay open. Make it a user-started
     * background job before a wide release.
     */
    fun download(context: Context) {
        if (busy) return
        val app = context.applicationContext
        problem = null
        if (app.filesDir.usableSpace < total - have(app) + SPARE_SPACE) {
            problem = "There isn't enough free space on this phone. Free up %.1f GB, then try again."
                .format((total - have(app) + SPARE_SPACE - app.filesDir.usableSpace) / 1e9)
            return
        }
        busy = true
        pausing = false
        thread(name = "models") {
            try {
                for (file in FILES) if (!installed(app, file)) fetchPatiently(app, file)
            } catch (_: Paused) {
            } catch (e: Damaged) {
                Log.w(TAG, "wrong SHA-256: ${e.message}")
                problem = "A file arrived damaged, so it was thrown away. Please try again."
            } catch (e: IOException) {
                Log.w(TAG, "download stopped", e)
                problem = "The download stopped. Check that you're on Wi-Fi, then go on from here."
            } finally {
                busy = false
            }
        }
    }

    /** Wi-Fi comes and goes, so this gives up only after several tries in a row that brought nothing new. */
    private fun fetchPatiently(context: Context, file: ModelFile) {
        val network = context.getSystemService(ConnectivityManager::class.java)
        var most = -1L
        var failures = 0
        while (true) try {
            return fetch(file, context.filesDir, onBytes = { if (pausing) throw Paused() }) { name, from ->
                if (pausing) throw Paused()
                // Checked for every connection, so losing Wi-Fi halfway never moves 3 GB to mobile data.
                if (network.isActiveNetworkMetered) throw IOException("not on Wi-Fi")
                Net.open(RELEASE + name, from)
            }
        } catch (e: IOException) {
            val now = partOf(context.filesDir, file).length()
            failures = if (now > most) 0 else failures + 1
            most = now
            if (failures == 4) throw e
            Thread.sleep(5_000)
        }
    }

    /** Downloads [file] into [dir]. It gets its real name only once it's whole and its SHA-256 is right. */
    fun fetch(file: ModelFile, dir: File, piece: Long = PIECE, onBytes: () -> Unit = {}, open: (name: String, from: Long) -> InputStream) {
        val part = partOf(dir, file)
        part.parentFile!!.mkdirs()
        if (part.length() > file.size) part.delete()
        val buffer = ByteArray(64 * 1024)
        FileOutputStream(part, true).use { out ->
            var have = part.length()
            while (have < file.size) {
                val number = have / piece
                val end = minOf((number + 1) * piece, file.size)
                val name = file.path.replace('/', '-') + if (file.size > piece) ".$number" else ""
                open(name, have % piece).use { input ->
                    while (have < end) {
                        val n = input.read(buffer, 0, minOf(buffer.size.toLong(), end - have).toInt())
                        if (n < 0) throw IOException("$name was cut short")
                        out.write(buffer, 0, n)
                        have += n
                        onBytes()
                    }
                }
            }
            out.fd.sync()
        }
        val digest = MessageDigest.getInstance("SHA-256")
        part.inputStream().use { while (true) { val n = it.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) } }
        if (digest.digest().joinToString("") { "%02x".format(it) } != file.sha256) {
            part.delete()
            throw Damaged(file.path)
        }
        if (!part.renameTo(File(dir, file.path))) throw IOException("couldn't rename $part")
    }
}
