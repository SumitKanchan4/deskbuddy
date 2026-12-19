package app.deskbuddy

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.audiofx.LoudnessEnhancer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** How Kubo speaks. Calls come from the main thread. */
interface BuddyVoice {
    /** Speaks [text], cutting off anything already playing. The sound is kept for next time unless [keep] is false. */
    fun say(text: String, keep: Boolean = true)

    /** Stops speaking at once. */
    fun stop()

    /** True from [say] until the last sound has been played. */
    fun busy(): Boolean

    /** How loud Kubo is right now, 0 (silent) to about 0.3, for the mouth. */
    fun level(): Float

    /** What Kubo's face should show with the words being spoken now; null for nothing special. */
    fun mood(): Mood? = null

    /** Gets [lines] ready ahead of time, quietly, so they play without delay later. */
    fun prepare(lines: List<String>) = Unit

    fun release()
}

private const val VOICE_BOOST_MB = 800 // +8 dB: both voices play quieter than other media on the Pixel 7a speaker
private const val FRAME = 480 // 20 ms at 24 kHz, one mouth position

/** Loudness (RMS) of each [frame]-sample slice; a partial last slice is dropped. */
fun frameLevels(samples: FloatArray, frame: Int): FloatArray = FloatArray(samples.size / frame) { f ->
    var sum = 0.0
    for (i in f * frame until (f + 1) * frame) sum += samples[i] * samples[i]
    sqrt(sum / frame).toFloat()
}

/** [samples] made to sound [pitch] times higher, which also makes them that much shorter. */
fun raisePitch(samples: FloatArray, pitch: Float): FloatArray = if (pitch == 1f) samples else
    FloatArray((samples.size / pitch).toInt()) { i ->
        val x = i * pitch
        val a = samples[x.toInt()]
        a + (samples.getOrElse(x.toInt() + 1) { a } - a) * (x - x.toInt())
    }

/**
 * Kubo's own voice: Kokoro through sherpa-onnx, fully on the phone. Speaks Hindi and English text alike.
 * The model files live in the app's private storage, under kokoro/.
 */
class KokoroVoice(context: Context, private val onFailed: () -> Unit) : BuddyVoice {

    private val dir = modelDir(context)
    private val cacheDir = File(context.cacheDir, "voice")
    private val main = Handler(Looper.getMainLooper())
    private val speaker = Executors.newSingleThreadExecutor()
    private val loaded = CountDownLatch(1)
    @Volatile private var engine: OfflineTts? = null
    @Volatile private var phonemizer: Phonemizer? = null
    @Volatile private var turn = 0
    @Volatile private var saying = 0 // the turn whose audio is still being made, or 0

    /** Which of Kokoro's 54 voices speaks. */
    @Volatile var voiceId = BUDDY_VOICE
    @Volatile private var released = false

    private val levels = FloatArray(MAX_FRAMES)
    @Volatile private var levelCount = 0
    @Volatile private var moods = emptyList<Pair<Int, Mood?>>() // from which mouth position on

    private val track = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        )
        .setAudioFormat(
            AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        )
        .setBufferSizeInBytes(SAMPLE_RATE * 4 * 30) // 30 s, so writing never holds up generation
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()
        // Start after 50 ms of audio. By default a stream waits for a full buffer, which a short line never fills.
        .apply { setStartThresholdInFrames(SAMPLE_RATE / 20) }

    private val boost = runCatching {
        LoudnessEnhancer(track.audioSessionId).apply { setTargetGain(VOICE_BOOST_MB); enabled = true }
    }.onFailure { Log.w(TAG, "no loudness boost", it) }.getOrNull()

    init {
        thread(name = "KokoroLoad") { load() }
    }

    private fun load() {
        val t0 = SystemClock.elapsedRealtime()
        try {
            val known = File(dir, "tokens.txt").readLines().mapNotNull { it.substringBeforeLast(' ', "").singleOrNull() }.toSet()
            val lexicon = File(dir, LEXICON).bufferedReader().useLines { Phonemizer.loadLexicon(it) }
            phonemizer = Phonemizer(lexicon, known)
            val config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    kokoro = OfflineTtsKokoroModelConfig(
                        model = File(dir, MODEL).path,
                        voices = File(dir, VOICES).path,
                        tokens = File(dir, "tokens.txt").path,
                    ),
                    numThreads = 4, // fastest on the Pixel 7a in spike S1
                ),
                maxNumSentences = 1, // one sentence at a time, so the first is heard sooner
            )
            engine = OfflineTts(config = config)
            Log.i(TAG, "Kokoro ready in ${SystemClock.elapsedRealtime() - t0} ms, ${lexicon.size} words")
        } catch (t: Throwable) {
            Log.e(TAG, "Kokoro failed to load", t)
            if (!released) main.post(onFailed)
        } finally {
            loaded.countDown()
        }
    }

    override fun say(text: String, keep: Boolean) {
        val sid = voiceId
        val t = ++turn
        saying = t
        speaker.execute {
            // An engine error must not take the screen saver down with it.
            try { speak(text, sid, t, keep) } catch (e: Exception) { Log.e(TAG, "speaking failed", e) }
            finally { if (saying == t) saying = 0 }
        }
    }

    override fun stop() {
        turn++
        saying = 0
        silence()
    }

    override fun busy() = saying != 0 || track.playbackHeadPosition / FRAME < levelCount

    // Runs after anything already asked to be said, and gives way as soon as Kubo is asked to say something else.
    override fun prepare(lines: List<String>) {
        val t = turn
        val sid = voiceId
        speaker.execute {
            try {
                for (line in lines) {
                    if (t != turn || released) return@execute
                    if (cacheFile(line, sid).exists()) continue
                    if (!loaded.await(30, TimeUnit.SECONDS)) return@execute
                    val audio = generate(line, sid, t) {} ?: return@execute
                    if (t == turn) saveToCache(line, sid, audio)
                }
                Log.i(TAG, "usual lines ready")
            } catch (e: Exception) {
                Log.e(TAG, "preparing lines failed", e)
            }
        }
    }

    private fun silence() {
        track.pause()
        track.flush()
        levelCount = 0
        moods = emptyList()
    }

    override fun mood(): Mood? {
        val now = track.playbackHeadPosition / FRAME
        return when {
            !busy() -> null
            levelCount == 0 && moods.firstOrNull()?.second != null -> Mood.THINKING // a story that can't be heard yet
            else -> moods.lastOrNull { it.first < now }?.second
        }
    }

    override fun level(): Float {
        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) return 0f
        val i = track.playbackHeadPosition / FRAME
        return if (i < levelCount) levels[i] else 0f
    }

    private fun speak(text: String, sid: Int, t: Int, keep: Boolean) {
        if (t != turn || released) return
        silence()
        track.play()
        val cached = cacheFile(text, sid)
        if (cached.exists()) {
            cached.setLastModified(System.currentTimeMillis()) // recently used lines are the last to be pruned
            runCatching { feed(readPcm(cached), t) }.onFailure { cached.delete() }
            return
        }
        if (!loaded.await(30, TimeUnit.SECONDS)) return
        val t0 = SystemClock.elapsedRealtime()
        val audio = generate(text, sid, t, onPart = { moods = moods + (levelCount to it?.mood) }) { feed(it, t) } ?: return
        Log.i(TAG, "made ${audio.size * 1000L / SAMPLE_RATE} ms of sound in ${SystemClock.elapsedRealtime() - t0} ms")
        if (t == turn && keep) saveToCache(text, sid, audio)
    }

    /**
     * Makes the audio for [text], handing each piece to [onChunk] as it comes; null if there is nothing to say.
     * Each part between [PAUSE] marks is made on its own, with its own [Feeling] and with silence between them.
     */
    private fun generate(
        text: String, sid: Int, t: Int, onPart: (Feeling?) -> Unit = {}, onChunk: (FloatArray) -> Unit,
    ): FloatArray? {
        val e = engine ?: return null
        val parts = text.split(PAUSE).mapNotNull { part ->
            bundle(phonemizer?.sentences(Feeling.unmarked(part)).orEmpty()).takeIf { it.isNotEmpty() }?.let { part to it }
        }
        if (parts.isEmpty() || t != turn) return null
        val gap = FloatArray(SAMPLE_RATE * PAUSE_MS / 1000)
        val pieces = mutableListOf<FloatArray>()
        for ((i, part) in parts.withIndex()) {
            if (t != turn) break
            if (i > 0) { onChunk(gap); pieces += gap }
            val feeling = Feeling.of(part.first)
            val pitch = feeling?.pitch ?: 1f
            onPart(feeling)
            val gen = GenerationConfig(
                speed = (feeling?.speed ?: 1f) / pitch, // raising the pitch speeds it up again
                sid = sid,
                phonemeCodepoints = part.second.map { it.codePoints().toArray() }.toTypedArray(),
            )
            pieces += raisePitch(e.generateWithConfigAndCallback(Feeling.unmarked(part.first), gen) { chunk ->
                if (t != turn) 0 else { onChunk(raisePitch(chunk, pitch)); 1 }
            }.samples, pitch)
        }
        val audio = FloatArray(pieces.sumOf { it.size })
        var off = 0
        for (p in pieces) { p.copyInto(audio, off); off += p.size }
        return audio.takeIf { it.isNotEmpty() }
    }

    private fun saveToCache(text: String, sid: Int, samples: FloatArray) {
        if (text.length > CACHE_MAX_CHARS) return
        runCatching { writePcm(cacheFile(text, sid), samples); prune() }.onFailure { Log.w(TAG, "cache write failed", it) }
    }

    private fun feed(samples: FloatArray, t: Int) {
        val fl = frameLevels(samples, FRAME)
        val start = levelCount
        val n = min(fl.size, MAX_FRAMES - start)
        if (n > 0) {
            fl.copyInto(levels, start, 0, n)
            levelCount = start + n
        }
        var off = 0
        while (off < samples.size && t == turn) {
            val len = min(SAMPLE_RATE / 5, samples.size - off)
            track.write(samples, off, len, AudioTrack.WRITE_BLOCKING)
            off += len
        }
    }

    // Spoken lines are cached on the phone, so a repeated line (most of Kubo's lines) plays at once.
    private fun cacheFile(text: String, sid: Int): File {
        val key = MessageDigest.getInstance("SHA-256").digest("$CACHE_VERSION|$sid|$text".toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(cacheDir, "$key.pcm")
    }

    private fun writePcm(f: File, samples: FloatArray) {
        cacheDir.mkdirs()
        val buf = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) buf.putShort((s.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort())
        val tmp = File(f.path + ".tmp")
        tmp.writeBytes(buf.array())
        tmp.renameTo(f)
    }

    private fun readPcm(f: File): FloatArray {
        val buf = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(buf.remaining()) { buf.get(it) / 32768f }
    }

    private fun prune() {
        val files = cacheDir.listFiles { f -> f.name.endsWith(".pcm") } ?: return
        files.sortedByDescending { it.lastModified() }.drop(CACHE_MAX_FILES).forEach { it.delete() }
    }

    override fun release() {
        released = true
        turn++
        silence()
        speaker.execute {
            loaded.await() // a load still running would otherwise hand over its engine after this release
            engine?.release()
            engine = null
            boost?.release()
            track.release()
        }
        speaker.shutdown()
    }

    companion object {
        private const val TAG = "DeskBuddyVoice"
        private const val SAMPLE_RATE = 24000
        const val SPEAKER_AF_HEART = 3
        const val SPEAKER_HF_ALPHA = 31

        /** Kubo's voice in every language, chosen by ear in spike S6: Hindi, and English with an Indian accent. */
        const val BUDDY_VOICE = SPEAKER_HF_ALPHA
        private const val MAX_FRAMES = 50 * 120 // two minutes of mouth movement
        private const val CACHE_VERSION = 4 // bump when text preparation changes how lines sound
        private const val CACHE_MAX_CHARS = 200
        private const val CACHE_MAX_FILES = 40
        const val MODEL = "model.onnx"
        const val VOICES = "voices.bin"
        const val LEXICON = "lexicon-us-en.txt"

        fun modelDir(context: Context) = File(context.filesDir, "kokoro")

        /** True when the model files have been put on the phone. */
        fun installed(context: Context) = modelDir(context).let { d ->
            listOf(MODEL, VOICES, LEXICON, "tokens.txt").all { File(d, it).isFile }
        }
    }
}

/** Android's text-to-speech voice: the fallback when Kokoro isn't installed. */
class SystemVoice(context: Context, language: BuddyLanguage, onReady: () -> Unit) : BuddyVoice {

    private var ready = false
    private var params: Bundle? = null
    private var boost: LoudnessEnhancer? = null
    @Volatile private var speaking = false
    private lateinit var tts: TextToSpeech

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                // TTS plays quieter than other media, so Kubo's own audio session gets a boost; system volume is untouched.
                val session = context.getSystemService(AudioManager::class.java).generateAudioSessionId()
                boost = runCatching { LoudnessEnhancer(session).apply { setTargetGain(VOICE_BOOST_MB); enabled = true } }
                    .onFailure { Log.w("DeskBuddy", "no loudness boost", it) }.getOrNull()
                params = Bundle().apply { putInt(TextToSpeech.Engine.KEY_PARAM_SESSION_ID, session) }
                // Hindi and Hinglish lines need a Hindi voice; it reads the English words in them too.
                if (language != BuddyLanguage.ENGLISH) {
                    val hindi = Locale.forLanguageTag("hi-IN")
                    if (tts.isLanguageAvailable(hindi) >= TextToSpeech.LANG_AVAILABLE) tts.language = hindi
                    else Log.w("DeskBuddy", "no Hindi voice in Android's text-to-speech")
                }
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) { speaking = id != SILENCE_ID } // the mouth rests during a pause
                    override fun onDone(id: String?) { speaking = false }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) { speaking = false }
                    override fun onStop(id: String?, interrupted: Boolean) { speaking = false }
                })
                ready = true
                onReady()
            } else {
                Log.w("DeskBuddy", "TTS init failed: $status")
            }
        }
    }

    override fun say(text: String, keep: Boolean) {
        if (!ready) return
        Feeling.unmarked(text).split(PAUSE).map { it.trim() }.filter { it.isNotEmpty() }.forEachIndexed { i, part ->
            if (i > 0) tts.playSilentUtterance(PAUSE_MS.toLong(), TextToSpeech.QUEUE_ADD, SILENCE_ID)
            tts.speak(part, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, params, part)
        }
    }

    override fun stop() {
        if (ready) tts.stop()
        speaking = false
    }

    override fun busy() = ready && tts.isSpeaking

    // This engine doesn't share its audio, so the mouth just moves while it talks.
    override fun level() = if (speaking) 0.08f + 0.06f * sin(SystemClock.uptimeMillis() / 1000f * 18f) else 0f

    override fun release() {
        tts.shutdown()
        boost?.release()
    }

    private companion object {
        const val SILENCE_ID = "pause"
    }
}
