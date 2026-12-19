package app.deskbuddy

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import java.time.LocalTime
import kotlin.random.Random

/**
 * Kubo, wherever it's on the screen: the screen saver ([BuddyDream]) and the app ([MainActivity]) both show its [face].
 * Between [start] and [stop] it greets you in its own voice (Kokoro, or Android's voice as a fallback), reacts to the
 * phone's state and motion, runs the focus timer, and answers you after a double-tap or "Suno Kubo".
 * Only listening needs a permission: battery, Do Not Disturb, call state and the accelerometer are open to apps.
 * [dim] is told when nobody can see the screen, because the phone lies face down. Main thread only.
 */
class Buddy(private val context: Context, private val dim: (Boolean) -> Unit) : SensorEventListener {

    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val focusStore: SharedPreferences = context.getSharedPreferences("focus", Context.MODE_PRIVATE)

    private var voice: BuddyVoice? = null
    private var ears: Ears? = null
    private var brain: Brain? = null
    private var listening = false
    private var waiting = false // for "Suno Kubo", with the mic open
    private var wakePhrase = false

    private val handler = Handler(Looper.getMainLooper())
    private val motion = MotionDetector()
    private var signals = Signals(hour = LocalTime.now().hour)
    private var lastPhase = FocusPhase.IDLE
    private var started = false
    private var lastShake: String? = null
    private var language = BuddyLanguage.HINGLISH
    private var lines = Lines.HINGLISH

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> update { copy(batteryPct = batteryPct(intent)) }
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> update { copy(dnd = isDnd()) }
            }
        }
    }

    private val modeListener = AudioManager.OnModeChangedListener { mode -> update { copy(inCall = isCallMode(mode)) } }

    private val tick = object : Runnable {
        override fun run() {
            refreshFocus(announce = true)
            waitForWakePhrase()
            // In the app the screen may go dark when you leave Kubo alone, but not in the middle of something.
            face.keepScreenOn = listening || face.thinking || voice?.busy() == true || signals.focus != FocusPhase.IDLE
            handler.postDelayed(this, 1000)
        }
    }

    val face = FaceView(context).apply {
        onFocusToggle = ::toggleFocus
        onTalk = ::toggleTalk
        hearingLevel = { ears?.level ?: 0f }
        voiceLevel = { voice?.level() ?: 0f }
        voiceMood = { voice?.mood() }
    }

    /** Kubo says hello only if [hello] is true: not every time you come back from the settings. */
    fun start(hello: Boolean) {
        if (started) return
        started = true

        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        }
        val battery = context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        audio.addOnModeChangedListener(context.mainExecutor, modeListener)
        sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }

        val startedAt = focusStartedAt()
        lastPhase = focusPhase(startedAt, System.currentTimeMillis(), focusMs())
        if (lastPhase == FocusPhase.IDLE && startedAt > 0) focusStore.edit().clear().apply()
        update {
            copy(batteryPct = batteryPct(battery), inCall = isCallMode(audio.mode), dnd = isDnd(), focus = lastPhase)
        }
        handler.post(tick)

        // Settings apply from the next start.
        language = buddyLanguage(context)
        lines = Lines.of(language)

        // Kokoro queues the greeting until it has loaded (a repeated greeting plays from cache at once);
        // Android's voice greets once its engine is ready.
        if (KokoroVoice.installed(context)) {
            voice = KokoroVoice(context, onFailed = ::useSystemVoice)
            if (hello) greet()
            voice?.prepare(lines.usual(LocalTime.now().hour))
        } else {
            Log.i(TAG, "Kokoro voice not installed, using Android's voice")
            voice = SystemVoice(context, language) { if (hello) greet() }
        }

        // Loads the speech models now, so the first double-tap doesn't wait for them.
        if (Ears.allowed(context) && Ears.installed(context)) ears = Ears(context)
        wakePhrase = Ears.wakePhraseOn(context)
        if (ears != null && Brain.installed(context)) brain = Brain(context, language)
    }

    /** Closes the mic, goes quiet and frees the models. */
    fun stop() {
        if (!started) return
        started = false
        handler.removeCallbacks(tick)
        sensors.unregisterListener(this)
        audio.removeOnModeChangedListener(modeListener)
        context.unregisterReceiver(receiver)
        face.keepScreenOn = false
        stopListening()
        ears?.release()
        ears = null
        stopThinking()
        brain?.release()
        brain = null
        voice?.release()
        voice = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        when (motion.onSample(v[0], v[1], v[2], event.timestamp / 1_000_000)) {
            MotionDetector.Event.SHAKE -> {
                Log.i(TAG, "shake")
                face.react(Mood.DIZZY, 2500)
                lastShake = lines.shake(lastShake) { Random.nextInt(it) }.also(::say)
            }
            MotionDetector.Event.FACE_DOWN -> update { copy(faceDown = true) }
            MotionDetector.Event.FACE_UP -> update { copy(faceDown = false) }
            null -> Unit
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

    /** Applies a change to what Kubo knows, and acts on what it means. */
    private fun update(change: Signals.() -> Signals) {
        val old = signals
        val new = old.change()
        if (new == old) return
        signals = new
        face.signals = new
        Log.i(TAG, "signals $new")
        if (canSpeak(old) && !canSpeak(new)) voice?.stop()
        if (!canListen(new)) {
            stopListening()
            stopThinking()
        }
        if (old.faceDown != new.faceDown) dim(new.faceDown)
    }

    private fun say(text: String, keep: Boolean = true) {
        if (!canSpeak(signals)) return
        stopListening() // Kubo must not hear its own voice
        voice?.say(text, keep)
    }

    /** Answers you out loud, or in writing when Kubo has to stay quiet. */
    private fun answer(text: String, keep: Boolean = true) {
        if (canSpeak(signals)) say(text, keep) else face.show(text)
    }

    /** A double-tap opens the mic for one phrase; another one while it's open closes it. */
    private fun toggleTalk() {
        if (listening) return stopListening()
        if (!canListen(signals)) return
        update { copy(hushed = false) } // talking to Kubo ends the hush
        val ears = ears ?: return answer(lines.cannotHear)
        voice?.stop()
        stopThinking()
        waiting = false
        listening = true
        ears.listen(wakeFirst = false, onOpen = { face.listening = true }) { text ->
            stopListening()
            onHeard(text)
        }
    }

    /** Opens the mic for "Suno Kubo" if that's turned on. Called every second, so it goes on after anything that stopped it. */
    private fun waitForWakePhrase() {
        val ears = ears ?: return
        if (!wakePhrase || listening || waiting || face.thinking || !canListen(signals) || voice?.busy() == true) return
        waiting = true
        ears.listen(wakeFirst = true, onOpen = {
            Log.i(TAG, "heard the wake phrase")
            waiting = false
            listening = true
            face.listening = true
            update { copy(hushed = false) }
        }) { text ->
            val called = listening
            stopListening()
            if (called) onHeard(text) // a mic error while waiting stays silent
        }
    }

    private fun stopListening() {
        if (!listening && !waiting) return
        listening = false
        waiting = false
        face.listening = false
        ears?.stop()
    }

    private fun onHeard(text: String?) {
        if (text == null) return answer(lines.cannotHear)
        if (text.isEmpty()) return face.react(Mood.HAPPY, 1500) // nobody spoke: just smile
        dangerIn(text)?.let { return answer(if (it == Danger.EMERGENCY) lines.emergency else lines.selfHarm) }
        val command = parseCommand(text)
        Log.i(TAG, "command $command" + if (BuildConfig.DEBUG) " from \"$text\"" else "") // your words only in debug builds
        when (command) {
            Command.TIME -> answer(lines.time(LocalTime.now()))
            Command.FOCUS_START -> if (signals.focus == FocusPhase.FOCUS) answer(lines.focusAlready)
                else startFocus(parseMinutes(text) ?: FOCUS_MIN)
            Command.FOCUS_STOP -> stopFocus()
            Command.HUSH -> {
                face.react(Mood.QUIET, 3000)
                update { copy(hushed = true) }
            }
            null -> chat(text)
        }
    }

    /** Anything that isn't a command. */
    private fun chat(text: String) {
        answerFromCode(text, lines)?.let { return answer(it) }
        face.imagining = wantsStory(text)
        if (face.imagining) {
            val stories = context.getSharedPreferences("stories", Context.MODE_PRIVATE)
            pickTale(text, stories.getInt(KEY_NEXT_TALE, 0))?.let { i ->
                stories.edit().putInt(KEY_NEXT_TALE, i + 1).apply() // every tale once before any comes again
                return answer(Feeling.IMAGINING.mark + lines.storyComing + PAUSE + tales(language)[i].staged, keep = false)
            }
        }
        val brain = brain ?: return answer(lines.notUnderstood)
        if (context.getSystemService(PowerManager::class.java).currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE) return answer(lines.tooHot)
        if (face.imagining) answer(lines.storyComing)
        face.thinking = true
        brain.ask(text) { reply ->
            face.thinking = false
            if (reply == null) return@ask answer(lines.noAnswer)
            RecentReplies.add(reply)
            answer(reply, keep = false) // what Kubo says to you isn't stored
        }
    }

    private fun stopThinking() {
        face.thinking = false
        brain?.stop()
    }

    // No hello in the middle of a focus session.
    private fun greet() {
        if (signals.focus != FocusPhase.FOCUS) say(lines.greeting(LocalTime.now().hour))
    }

    private fun useSystemVoice() {
        if (!started) return
        Log.w(TAG, "Kokoro failed, falling back to Android's voice")
        voice?.release()
        voice = SystemVoice(context, language, ::greet) // Kokoro never got to say hello
    }

    private fun focusStartedAt() = focusStore.getLong(KEY_FOCUS_STARTED, 0)

    private fun focusMs() = focusStore.getLong(KEY_FOCUS_LENGTH, FOCUS_MS)

    private fun toggleFocus() {
        val phase = focusPhase(focusStartedAt(), System.currentTimeMillis(), focusMs())
        if (phase == FocusPhase.IDLE) startFocus(FOCUS_MIN) else stopFocus()
    }

    private fun startFocus(minutes: Int) {
        focusStore.edit().putLong(KEY_FOCUS_STARTED, System.currentTimeMillis())
            .putLong(KEY_FOCUS_LENGTH, minutes * 60_000L).apply()
        Log.i(TAG, "focus started, $minutes min")
        face.react(Mood.HAPPY, 1200)
        say(lines.focusStart(minutes))
        refreshFocus(announce = false)
    }

    private fun stopFocus() {
        focusStore.edit().clear().apply()
        Log.i(TAG, "focus stopped")
        say(lines.focusStop)
        refreshFocus(announce = false)
    }

    /** Updates the hour, the focus phase and the timer readout; speaks at the end of focus and of the break. */
    private fun refreshFocus(announce: Boolean) {
        val now = System.currentTimeMillis()
        val startedAt = focusStartedAt()
        val phase = focusPhase(startedAt, now, focusMs())
        update { copy(hour = LocalTime.now().hour, focus = phase) }
        val left = clockText(focusRemainingMs(startedAt, now, focusMs()))
        face.focusText = when (phase) {
            FocusPhase.FOCUS -> "focus $left"
            FocusPhase.BREAK -> "break $left"
            FocusPhase.IDLE -> ""
        }
        if (announce && phase != lastPhase) {
            Log.i(TAG, "focus $lastPhase -> $phase")
            if (phase == FocusPhase.BREAK) {
                face.react(Mood.HAPPY, 2500)
                say(lines.breakStart)
            } else if (phase == FocusPhase.IDLE) {
                focusStore.edit().clear().apply()
                say(lines.breakEnd)
            }
        }
        lastPhase = phase
    }

    private fun isDnd() = notifications.currentInterruptionFilter.let {
        it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    private fun isCallMode(mode: Int) = mode in CALL_MODES

    private fun batteryPct(intent: Intent?): Int {
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) level * 100 / scale else 100
    }

    private companion object {
        const val TAG = "DeskBuddy"
        const val KEY_FOCUS_STARTED = "started_at"
        const val KEY_FOCUS_LENGTH = "length_ms"
        const val KEY_NEXT_TALE = "next"
        val CALL_MODES = setOf(
            AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION,
            AudioManager.MODE_CALL_SCREENING, AudioManager.MODE_CALL_REDIRECT, AudioManager.MODE_COMMUNICATION_REDIRECT,
        )
    }
}
