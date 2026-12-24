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
 * The mic is open only from [listen] to the end of the phrase. Audio stays in memory and is dropped at once, and so
 * is everything said before "Suno Kubo".
 * Calls come from the main thread, and the callbacks return there.
 */
class Ears(context: Context) {

    private val dir = modelDir(context)
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "KuboEars") }

    // Both belong to the worker thread.
    private var model: OfflineRecognizer? = null
    private var detector: Vad? = null

    /** Goes up with every new request, so an older one knows to give way. Changed only on the main thread. */
    @Volatile private var turn = 0

    /** How loud the room is while Kubo listens to you, 0 (silent) to 1. */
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
                    maxSpeechDuration = 10f,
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
     * Listens for one phrase, at once or, with [wakeFirst], after someone says "Suno Kubo", however long that takes.
     * [onOpen] runs once Kubo is really listening to you. [onHeard] gets the text, which is empty if nobody spoke, or
     * null if listening failed. Neither runs after [stop], [release] or a newer call.
     */
    fun listen(wakeFirst: Boolean, onOpen: () -> Unit, onHeard: (String?) -> Unit) {
        val t = ++turn
        worker.execute {
            // A mic or model error must not take Kubo down with it.
            val text = try { hear(t, wakeFirst, onOpen) } catch (e: Exception) { Log.e(TAG, "listening failed", e); null }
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

    @SuppressLint("MissingPermission") // Buddy makes Ears only with the permission; if it goes away, opening fails
    private fun hear(t: Int, wakeFirst: Boolean, onOpen: () -> Unit): String? {
        val vad = detector ?: return null
        if (t != turn) return null
        val minBytes = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, max(minBytes, RATE * 2 * 5)) // 5 s of buffer, so writing down loses nothing
        try {
            check(mic.state == AudioRecord.STATE_INITIALIZED) { "mic not available" }
            mic.startRecording()
            check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "mic did not start" }
            vad.reset()
            val recent = FloatArray(WINDOW * 480) // the last 15 s, in a ring
            val buf = ShortArray(WINDOW)
            val gate = QuietGate()
            val held = ArrayDeque<FloatArray>() // not passed on yet
            var read = 0
            var skipped = 0
            var total = 0L // samples passed on, which is how the detector counts
            var awake = !wakeFirst
            var awakeSince = 0L
            if (awake) post(t, onOpen)
            while (t == turn) {
                val n = mic.read(buf, 0, WINDOW)
                check(n == WINDOW) { "mic read returned $n" }
                val window = FloatArray(WINDOW) { buf[it] / 32768f }
                val loudness = frameLevels(window, WINDOW)[0]
                held.addLast(window)
                if (BuildConfig.DEBUG && ++read % A_MINUTE == 0) {
                    Log.i(TAG, "quiet ${skipped * 100 / A_MINUTE}% of the last minute, room level ${gate.floor}")
                    skipped = 0
                }
                if (!awake && !gate.open(loudness) && !vad.isSpeechDetected()) {
                    skipped++
                    if (held.size > HELD) held.removeFirst()
                    continue // nothing to hear, so the detector can rest
                }
                while (held.isNotEmpty()) {
                    val w = held.removeFirst()
                    w.copyInto(recent, (total % recent.size).toInt())
                    total += WINDOW
                    vad.acceptWaveform(w)
                }
                val text = writeDown(vad, recent, total)
                if (awake) {
                    level = loudness
                    if (text.isNotEmpty()) {
                        val request = afterWakePhrase(text) ?: text
                        if (request.isNotEmpty()) return request
                        awakeSince = total // only "Suno Kubo" again: keep listening
                    }
                    val waited = total - awakeSince
                    if (waited > RATE * WAIT_S && !vad.isSpeechDetected()) return ""
                    if (waited > RATE * MAX_S) {
                        vad.flush() // still talking at the end: take what there is
                        return writeDown(vad, recent, total)
                    }
                } else {
                    if (BuildConfig.DEBUG && nearWakePhrase(text)) Log.i(TAG, "nearly the wake phrase: \"$text\"")
                    val request = afterWakePhrase(text)
                    if (request == null) {
                        if (BuildConfig.DEBUG && text.isNotEmpty()) Log.i(TAG, "other speech, ${text.split(" ").size} words") // never which ones
                        continue
                    }
                    if (BuildConfig.DEBUG) Log.i(TAG, "wake phrase in \"$text\"")
                    awake = true
                    awakeSince = total
                    post(t, onOpen)
                    if (request.isNotEmpty()) return request // "Suno Kubo, start a timer" in one breath
                }
            }
            return null
        } finally {
            level = 0f
            runCatching { mic.stop() }
            mic.release()
        }
    }

    /** The text of the first finished bit of speech that has words in it; empty if there is none yet. */
    private fun writeDown(vad: Vad, recent: FloatArray, total: Long): String {
        while (!vad.empty()) {
            val speech = vad.front()
            vad.pop()
            // The detector clips the first sound, so take a little more on both sides.
            val from = maxOf(0L, speech.start - RATE * 3 / 10, total - recent.size)
            val to = min(total, speech.start + speech.samples.size + RATE / 5)
            val audio = FloatArray((to - from).toInt()) { recent[((from + it) % recent.size).toInt()] }
            val stream = (model ?: return "").createStream()
            try {
                stream.acceptWaveform(audio, RATE)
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
        private const val HELD = 16 // half a second, so a word's soft start isn't lost
        private const val A_MINUTE = 60 * RATE / WINDOW
        private const val WAIT_S = 6 // how long to wait for someone to start talking
        private const val MAX_S = 12
        private const val MODEL = "hi/model.int8.onnx"
        private const val TOKENS = "hi/tokens.txt"
        private const val DETECTOR = "silero_vad.onnx"

        private fun modelDir(context: Context) = File(context.filesDir, "asr")

        /** True when the model files have been put on the phone. */
        fun installed(context: Context) = listOf(MODEL, TOKENS, DETECTOR).all { File(modelDir(context), it).isFile }

        private const val KEY_WAKE_PHRASE = "wake_phrase"

        /** Whether Kubo waits for "Suno Kubo", which keeps the mic open. Off until it's turned on in the settings. */
        fun wakePhraseOn(context: Context) =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_WAKE_PHRASE, false)

        fun setWakePhrase(context: Context, on: Boolean) =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_WAKE_PHRASE, on).apply()

        private const val KEY_STAY_OPEN = "stay_open"

        /** Whether the mic opens for a few seconds after Kubo speaks. Off until it's turned on in the settings. */
        fun staysOpen(context: Context) =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_STAY_OPEN, false)

        fun setStaysOpen(context: Context, on: Boolean) =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_STAY_OPEN, on).apply()

        fun allowed(context: Context) =
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
}

/**
 * Tells when a quiet room stops being quiet, which costs far less than running the speech detector all the time. It
 * learns how loud the room is at rest and opens at twice that, for at least a second, so the detector also hears the
 * speech end. In a room louder than [CAP] it stays open.
 */
class QuietGate {
    /** How loud the room is at rest. */
    var floor = MIN
        private set
    private var openFor = 0

    /** Takes the loudness of the next 32 ms; true if it should be listened to. */
    fun open(level: Float): Boolean {
        floor = if (level < floor) max(MIN, floor + (level - floor) * 0.1f) else min(CAP, floor * 1.002f)
        if (level > floor * 2) openFor = 31 else if (openFor > 0) openFor--
        return openFor > 0
    }

    private companion object {
        const val MIN = 0.0001f
        const val CAP = 0.004f
    }
}
