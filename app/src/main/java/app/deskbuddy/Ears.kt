package app.deskbuddy

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

/**
 * Kubo's hearing: takes down one spoken phrase, fully on the phone. The speech detector (Silero) finds where the
 * phrase starts and ends, and the Hindi model (IndicConformer) writes it down in Devanagari, English words included.
 * The mic is open only from [listen] to the end of the phrase. Audio stays in memory and is dropped at once.
 * Calls come from the main thread, and the callbacks return there.
 */
class Ears(context: Context) {

    private val dir = modelDir(context)
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    // Both belong to the worker thread.
    private var model: OfflineRecognizer? = null
    private var detector: Vad? = null

    /** Goes up with every new request, so an older one knows to give way. Changed only on the main thread. */
    @Volatile private var turn = 0

    /** How loud the room is while the mic is open, 0 (silent) to 1. */
    @Volatile var level = 0f
        private set

    init {
        worker.execute(::load)
    }

    private fun load() {
        val t0 = SystemClock.elapsedRealtime()
        try {
            model = OfflineRecognizer(null, OfflineRecognizerConfig(
                modelConfig = OfflineModelConfig(
                    nemo = OfflineNemoEncDecCtcModelConfig(model = File(dir, MODEL).path),
                    tokens = File(dir, TOKENS).path,
                    numThreads = 4,
                    provider = "cpu",
                ),
                decodingMethod = "greedy_search",
            ))
            // Settings from spike S3, where they caught quiet speech from across the room.
            detector = Vad(null, VadModelConfig(
                sileroVadModelConfig = SileroVadModelConfig(
                    model = File(dir, DETECTOR).path,
                    threshold = 0.3f,
                    minSilenceDuration = 0.5f,
                    minSpeechDuration = 0.15f,
                    windowSize = WINDOW,
                    maxSpeechDuration = MAX_S.toFloat(),
                ),
                sampleRate = RATE,
                numThreads = 1,
                provider = "cpu",
            ))
            Log.i(TAG, "ready in ${SystemClock.elapsedRealtime() - t0} ms")
        } catch (t: Throwable) {
            Log.e(TAG, "speech models failed to load", t)
        }
    }

    /**
     * Listens for one phrase. [onOpen] runs once the mic is really open. [onHeard] gets the text, which is empty if
     * nobody spoke, or null if listening failed. Neither runs after [stop], [release] or a newer call.
     */
    fun listen(onOpen: () -> Unit, onHeard: (String?) -> Unit) {
        val t = ++turn
        worker.execute {
            // A mic or model error must not take the screen saver down with it.
            val text = try { hear(t, onOpen) } catch (e: Exception) { Log.e(TAG, "listening failed", e); null }
            post(t) { onHeard(text) }
        }
    }

    /** Closes the mic and forgets what was heard. */
    fun stop() {
        turn++
    }

    private fun post(t: Int, block: () -> Unit) {
        main.post { if (t == turn) block() }
    }

    @SuppressLint("MissingPermission") // BuddyDream makes Ears only with the permission; if it goes away, opening fails
    private fun hear(t: Int, onOpen: () -> Unit): String? {
        val vad = detector ?: return null
        if (t != turn) return null
        val minBytes = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, max(minBytes, RATE * 2)) // 1 s of buffer, so writing down loses nothing
        try {
            check(mic.state == AudioRecord.STATE_INITIALIZED) { "mic not available" }
            mic.startRecording()
            check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "mic did not start" }
            post(t, onOpen)
            vad.reset()
            val audio = FloatArray(RATE * MAX_S)
            val buf = ShortArray(WINDOW)
            var size = 0
            while (t == turn && size + WINDOW <= audio.size) {
                val n = mic.read(buf, 0, WINDOW)
                check(n == WINDOW) { "mic read returned $n" }
                val window = FloatArray(WINDOW) { buf[it] / 32768f }
                window.copyInto(audio, size)
                size += WINDOW
                level = frameLevels(window, WINDOW)[0]
                vad.acceptWaveform(window)
                val text = writeDown(vad, audio, size)
                if (text.isNotEmpty()) return text
                if (size > RATE * WAIT_S && !vad.isSpeechDetected()) return ""
            }
            if (t != turn) return null
            vad.flush() // still talking at the end: take what there is
            return writeDown(vad, audio, size)
        } finally {
            level = 0f
            runCatching { mic.stop() }
            mic.release()
        }
    }

    /** The text of the first finished bit of speech that has words in it; empty if there is none yet. */
    private fun writeDown(vad: Vad, audio: FloatArray, size: Int): String {
        while (!vad.empty()) {
            val speech = vad.front()
            vad.pop()
            // The detector clips the first sound, so take a little more on both sides.
            val start = speech.start.toInt()
            val from = max(0, start - RATE * 3 / 10)
            val to = min(size, start + speech.samples.size + RATE / 5)
            val stream = (model ?: return "").createStream()
            try {
                stream.acceptWaveform(audio.copyOfRange(from, to), RATE)
                model!!.decode(stream)
                val text = model!!.getResult(stream).text.trim()
                if (text.isNotEmpty()) return text // a cough or a knock has no words: keep listening
            } finally {
                stream.release()
            }
        }
        return ""
    }

    fun release() {
        turn++
        worker.execute {
            model?.release()
            model = null
            detector?.release()
            detector = null
        }
        worker.shutdown()
    }

    companion object {
        private const val TAG = "DeskBuddyEars"
        private const val RATE = 16000
        private const val WINDOW = 512 // 32 ms, what the speech detector takes at a time
        private const val WAIT_S = 6 // how long to wait for someone to start talking
        private const val MAX_S = 12
        private const val MODEL = "hi/model.int8.onnx"
        private const val TOKENS = "hi/tokens.txt"
        private const val DETECTOR = "silero_vad.onnx"

        private fun modelDir(context: Context) = File(context.filesDir, "asr")

        /** True when the model files have been put on the phone. */
        fun installed(context: Context) = listOf(MODEL, TOKENS, DETECTOR).all { File(modelDir(context), it).isFile }

        fun allowed(context: Context) =
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
}
