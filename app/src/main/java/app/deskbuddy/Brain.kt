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
 * [checkReply] decides what Kubo says. It remembers the last
 * few exchanges for [FORGET_MS], only in memory, so you can go on from them.
 * Calls come from the main thread, and the callbacks return there.
 */
class Brain(context: Context, private val language: BuddyLanguage) {

    private val model = modelFile(context)
    private val cache = context.cacheDir
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "KuboBrain") }

    // Both belong to the worker thread.
    private var engine: Engine? = null
    private var start: Conversation? = null // has read the instructions and nothing else; every new talk gets a copy
    private var talk: Conversation? = null // the same, plus the last exchanges
    private var lastTwo = emptyList<Pair<String, String>>() // of those, for when it has to start over

    private var told = "" // what the talk already holds about you

    @Volatile private var thinking: Conversation? = null

    /** Goes up with every new question, so an older one knows to give way. Changed only on the main thread. */
    @Volatile private var turn = 0

    private val forget = Runnable { worker.execute(::endTalk) }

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
            start = conversation(e, emptyList())
            Log.i(TAG, "Gemma ready in ${SystemClock.elapsedRealtime() - t0} ms, instructions take ${start?.getTokenCount()} of $MAX_TOKENS tokens")
        } catch (t: Throwable) {
            Log.e(TAG, "Gemma failed to load", t)
        }
    }

    /** One that has read the instructions, the examples and what was [said] before. */
    private fun conversation(e: Engine, said: List<Pair<String, String>>) = e.createConversation(ConversationConfig(
        systemInstruction = Contents.of(instructions(language)),
        initialMessages = (examples(language) + said).flatMap { (q, a) -> listOf(Message.user(fenced(q)), Message.model(a)) },
        samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.7, seed = Random.nextInt(1, Int.MAX_VALUE)),
        prefillPrefaceOnInit = true, // reading the instructions takes a second, so not while you wait
    ))

    /** Answers what was [heard], knowing what's in [about] ([aboutYou]); null if there is no answer, or none fit to say. Not called after [stop] or a newer question. */
    fun ask(heard: String, about: String = "", onReply: (String?) -> Unit) {
        stop()
        main.removeCallbacks(forget)
        val t = turn
        worker.execute {
            // A model error must not take Kubo down with it.
            val reply = try { think(heard, about, t) } catch (e: Exception) { if (t == turn) Log.e(TAG, "thinking failed", e); null } // being stopped is an exception too
            main.post {
                if (t != turn) return@post
                main.postDelayed(forget, FORGET_MS)
                onReply(reply)
            }
            try { makeRoom() } catch (e: Exception) { Log.w(TAG, "couldn't shorten the talk", e); endTalk() }
        }
    }

    private fun think(heard: String, about: String, t: Int): String? {
        if (t != turn) return null
        val t0 = SystemClock.elapsedRealtime()
        val story = wantsStory(heard)
        val maxReply = if (story) MAX_STORY_TOKENS else MAX_REPLY_TOKENS
        fun news() = if (story || about == told) "" else about
        if (!roomFor(maxReply + if (news().isEmpty()) 0 else ABOUT_TOKENS)) endTalk() // the instructions must never fall out
        val goesOn = talk != null
        val chat = (talk ?: start ?: return null).clone() // a copy, so a thought cut off in the middle isn't remembered
        var kept = false
        try {
            thinking = chat
            val raw = try {
                if (t != turn) return null
                chat.sendMessage(question(heard, LocalDateTime.now(), language, news()), maxOutputToken = maxReply).toString()
            } catch (e: Exception) {
                if (!goesOn || t != turn) throw e
                Log.w(TAG, "couldn't go on from the last talk", e)
                endTalk()
                return think(heard, about, t)
            } finally { thinking = null }
            val reply = if (story) stageStory(raw, language) else checkReply(raw, language)
            if (reply != null && !story && t == turn) { // a story is too long to remember
                val said = (lastTwo + (heard to reply)).takeLast(2)
                endTalk()
                talk = chat
                lastTwo = said
                told = about
                kept = true
            }
            Log.i(TAG, "thought for ${SystemClock.elapsedRealtime() - t0} ms, ${if (goesOn) "going on" else "afresh"}, ${chat.getTokenCount()} of $MAX_TOKENS tokens" +
                if (reply == null) ", reply dropped" else "")
            if (BuildConfig.DEBUG) Log.i(TAG, "Gemma said \"$raw\"") // only in debug builds, like your words
            return reply
        } finally { if (!kept) chat.close() }
    }

    private fun roomFor(reply: Int) = (talk?.getTokenCount() ?: 0) + QUESTION_TOKENS + reply <= MAX_TOKENS

    /** Starts a talk that has grown too long over with its end. Takes about five seconds, so it's done while Kubo speaks. */
    private fun makeRoom() {
        if (roomFor(MAX_REPLY_TOKENS)) return
        val said = lastTwo
        endTalk()
        talk = conversation(engine ?: return, said)
        lastTwo = said
        Log.i(TAG, "talk shortened to ${talk?.getTokenCount()} tokens")
    }

    private fun endTalk() {
        talk?.close()
        talk = null
        lastTwo = emptyList()
        told = ""
    }

    /** Gives up on the question, if there is one. */
    fun stop() {
        turn++
        runCatching { thinking?.cancelProcess() } // it may finish, and close, at this very moment
    }

    fun release() {
        stop()
        main.removeCallbacks(forget)
        worker.execute {
            endTalk()
            start?.close()
            start = null
            engine?.close()
            engine = null
        }
        worker.shutdown()
    }

    companion object {
        private const val TAG = "DeskBuddyBrain"
        private const val MAX_TOKENS = 1024 // the instructions and a few questions and replies
        private const val QUESTION_TOKENS = 150 // room for a long question; most take 40
        private const val ABOUT_TOKENS = 150 // room for what Kubo knows about you
        private const val FORGET_MS = 3 * 60_000L
        private const val MAX_REPLY_TOKENS = 80
        private const val MAX_STORY_TOKENS = 320

        private fun modelFile(context: Context) = File(context.filesDir, "gemma/gemma-4-E2B-it.litertlm")

        /** True when the model file has been put on the phone. */
        fun installed(context: Context) = modelFile(context).isFile
    }
}
