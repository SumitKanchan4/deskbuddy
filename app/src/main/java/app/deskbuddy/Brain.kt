package app.deskbuddy

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import java.io.File
import java.time.LocalDateTime
import java.util.concurrent.Executors
import kotlin.random.Random

/**
 * Kubo's thinking: Gemma, fully on the phone. It only writes words, and has no tools: code decides what Kubo does, and
 * [checkReply] decides what Kubo says. Every question starts afresh, so what you said is forgotten once it's answered.
 * Calls come from the main thread, and the callbacks return there.
 */
class Brain(context: Context, private val language: BuddyLanguage) {

    private val model = modelFile(context)
    private val cache = context.cacheDir
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "KuboBrain") }

    // Both belong to the worker thread.
    private var engine: Engine? = null
    private var start: Conversation? = null // has read the instructions and nothing else; every question gets a copy

    @Volatile private var thinking: Conversation? = null

    /** Goes up with every new question, so an older one knows to give way. Changed only on the main thread. */
    @Volatile private var turn = 0

    init {
        worker.execute(::load)
    }

    private fun load() {
        val t0 = SystemClock.elapsedRealtime()
        try {
            // On the main processor: nearly as fast as the graphics chip on the Pixel 7a, and it left 1.8 GB of memory free
            // instead of 0.5 GB (spike S2).
            val e = Engine(EngineConfig(model.path, Backend.CPU(), maxNumTokens = MAX_TOKENS, cacheDir = cache.path))
            engine = e
            e.initialize()
            start = e.createConversation(ConversationConfig(
                systemInstruction = Contents.of(instructions(language)),
                initialMessages = examples(language).flatMap { (q, a) -> listOf(Message.user(fenced(q)), Message.model(a)) },
                samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.7, seed = Random.nextInt(1, Int.MAX_VALUE)),
                prefillPrefaceOnInit = true, // reading the instructions takes a second, so not while you wait
            ))
            Log.i(TAG, "Gemma ready in ${SystemClock.elapsedRealtime() - t0} ms, instructions take ${start?.getTokenCount()} of $MAX_TOKENS tokens")
        } catch (t: Throwable) {
            Log.e(TAG, "Gemma failed to load", t)
        }
    }

    /** Answers what was [heard]; null if there is no answer, or none fit to say. Not called after [stop] or a newer question. */
    fun ask(heard: String, onReply: (String?) -> Unit) {
        stop()
        val t = turn
        worker.execute {
            // A model error must not take the screen saver down with it.
            val reply = try { think(heard, t) } catch (e: Exception) { if (t == turn) Log.e(TAG, "thinking failed", e); null } // being stopped is an exception too
            main.post { if (t == turn) onReply(reply) }
        }
    }

    private fun think(heard: String, t: Int): String? {
        if (t != turn) return null
        val t0 = SystemClock.elapsedRealtime()
        val story = wantsStory(heard)
        val raw = (start ?: return null).clone().use { chat ->
            thinking = chat
            try {
                if (t != turn) return null
                chat.sendMessage(question(heard, LocalDateTime.now(), language),
                    maxOutputToken = if (story) MAX_STORY_TOKENS else MAX_REPLY_TOKENS).toString()
            } finally { thinking = null }
        }
        return (if (story) checkReply(raw, language, STORY_MAX) else checkReply(raw, language)).also {
            Log.i(TAG, "thought for ${SystemClock.elapsedRealtime() - t0} ms" + if (it == null) ", reply dropped" else "")
            if (BuildConfig.DEBUG) Log.i(TAG, "Gemma said \"$raw\"") // only in debug builds, like your words
        }
    }

    /** Gives up on the question, if there is one. */
    fun stop() {
        turn++
        runCatching { thinking?.cancelProcess() } // it may finish, and close, at this very moment
    }

    fun release() {
        stop()
        worker.execute {
            start?.close()
            start = null
            engine?.close()
            engine = null
        }
        worker.shutdown()
    }

    companion object {
        private const val TAG = "DeskBuddyBrain"
        private const val MAX_TOKENS = 1024 // the instructions, one question and one reply
        private const val MAX_REPLY_TOKENS = 80
        private const val MAX_STORY_TOKENS = 260

        private fun modelFile(context: Context) = File(context.filesDir, "gemma/gemma-4-E2B-it.litertlm")

        /** True when the model file has been put on the phone. */
        fun installed(context: Context) = modelFile(context).isFile
    }
}
