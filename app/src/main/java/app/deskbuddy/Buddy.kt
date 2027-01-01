package app.deskbuddy

import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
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
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.random.Random

/**
 * Kubo, wherever it's on the screen: the screen saver ([BuddyDream]) and the app ([MainActivity]) both show its [view].
 * Between [start] and [stop] it greets you in its own voice (Kokoro, or Android's voice as a fallback), reacts to the
 * phone's state and motion, runs the focus timer, and answers you after a double-tap or "Suno Kubo".
 * Only listening needs a permission: battery, Do Not Disturb, call state and the accelerometer are open to apps.
 * [dim] is told when the screen should be dark: the phone lies face down, or the room is dark and Kubo is a clock. Main thread only.
 */
class Buddy(private val context: Context, private val dim: (Boolean) -> Unit) : SensorEventListener {

    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val focusStore: SharedPreferences = context.getSharedPreferences("focus", Context.MODE_PRIVATE)

    private val joyStore: SharedPreferences = context.getSharedPreferences("joy", Context.MODE_PRIVATE)

    private var voice: BuddyVoice? = null
    private var ears: Ears? = null
    private var brain: Brain? = null
    private var listening = false
    private var waiting = false // for "Suno Kubo", with the mic open
    private var wakePhrase = false
    private var staysOpen = false // the mic opens for a few seconds after Kubo speaks
    private var invite = Invite.NONE // whether it does once Kubo is done
    private var inARow = 0 // how often it has, since you last called Kubo

    private val handler = Handler(Looper.getMainLooper())
    private val motion = MotionDetector()
    private var signals = Signals(hour = LocalTime.now().hour)
    private var lastPhase = FocusPhase.IDLE
    private var started = false
    private var lastShake: String? = null
    private var language = BuddyLanguage.HINGLISH
    private var lines = Lines.HINGLISH
    private var opening: String? = null // the first thing to say
    private var lookup = 0 // goes up when Kubo looks something up or gives up on it, so a late answer stays unsaid
    private var aloneSince = 0L // when you last touched or talked to Kubo, or it said something
    private var serious = false // you told Kubo about something bad, so no jokes until you talk to it again
    private var lastAntic: Antic? = null
    private var lastSaid: LastSaid? = null // what you can go on from without saying it all again
    private var lastSaidAt = 0L
    private var quiz: Quiz? = null // goes on while it's also what Kubo last talked about
    private var nextAntic = 0L
    private var meetings = emptyList<Meeting>()
    private var dressedAt = 0L // when Kubo last looked what day it is, 0 for never
    private var meetingsAt = 0L // when they were last read, 0 for never
    private var lux: Float? = null // how bright the room is, if the phone can tell
    private val darkness = Darkness()
    private var hereAt: Long? = null // when you last touched, lifted or talked to Kubo
    private val wrote = ArrayList<String?>() // the apps of important messages Kubo hasn't told you about yet

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> update { copy(batteryPct = batteryPct(intent), charging = isCharging(intent)) }
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> update { copy(dnd = isDnd()) }
            }
        }
    }

    private val modeListener = AudioManager.OnModeChangedListener { mode -> update { copy(inCall = isCallMode(mode)) } }

    private val tick = object : Runnable {
        override fun run() {
            watchMeetings()
            dressUp()
            update { copy(joy = Joy.of(joyPoints())) }
            update { copy(dark = darkness.check(lux, SystemClock.uptimeMillis())) }
            refreshFocus(announce = true)
            remindIfDue()
            listenOn()
            waitForWakePhrase()
            val busy = listening || face.thinking || voice?.busy() == true || card.visibility == View.VISIBLE
            if (busy) lastSaidAt = SystemClock.uptimeMillis() // the time to go on starts when Kubo has finished
            // In the app the screen may go dark when you leave Kubo alone, but not in the middle of something.
            if (!busy) tellOfMessages()
            if (!busy) celebrate()
            if (!busy) offerBrief()
            face.keepScreenOn = busy || signals.focus != FocusPhase.IDLE
            if (busy || serious || !canPlay(signals)) touched() else keepCompany()
            // Short answers come fast, so the mic mustn't open late.
            handler.postDelayed(this, if (invite == Invite.ASKED) 200 else 1000)
        }
    }

    private val face = FaceView(context).apply {
        onFocusToggle = ::toggleFocus
        onTalk = ::toggleTalk
        onTouched = { touched(); here() }
        hearingLevel = { ears?.level ?: 0f }
        voiceLevel = { voice?.level() ?: 0f }
        voiceMood = { voice?.mood() }
    }

    private val card = CardView(context)
    private val hideCard = Runnable { card.visibility = View.GONE }

    /** The face, and the card in front of it when there's something to save. */
    val view = FrameLayout(context).apply {
        addView(face)
        addView(card)
    }

    /** Kubo says hello only if [hello] is true: not every time you come back from the settings. [firstWords] go before that. */
    fun start(hello: Boolean) {
        if (started) return
        started = true
        onScreen = this
        KeptItems.catchUp(context) // sets the alarm again if Android dropped it

        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        }
        val battery = context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        audio.addOnModeChangedListener(context.mainExecutor, modeListener)
        sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        sensors.getDefaultSensor(Sensor.TYPE_LIGHT)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }

        val startedAt = focusStartedAt()
        lastPhase = focusPhase(startedAt, System.currentTimeMillis(), focusMs())
        if (lastPhase == FocusPhase.IDLE && startedAt > 0) focusStore.edit().clear().apply()
        update {
            copy(batteryPct = batteryPct(battery), charging = isCharging(battery), inCall = isCallMode(audio.mode), dnd = isDnd(), focus = lastPhase)
        }
        touched()
        if (context is Activity) here() // you opened the app; the screen saver also starts when nobody is there
        handler.post(tick)

        // Settings apply from the next start.
        language = buddyLanguage(context)
        lines = Lines.of(language)

        // Kokoro queues the greeting until it has loaded (a repeated greeting plays from cache at once);
        // Android's voice greets once its engine is ready.
        val news = firstWords
        firstWords = null
        // No hello in the middle of a focus session.
        opening = news ?: if (hello && lastPhase != FocusPhase.FOCUS) lines.greeting(LocalTime.now().hour, KeptItems.yourName(context), Joy.of(joyPoints())) else null
        if (news != null) {
            face.react(Mood.HAPPY, 1500)
            face.post { face.show(news) } // once the face has its size
        }
        if (KokoroVoice.installed(context)) {
            voice = KokoroVoice(context, onFailed = ::useSystemVoice)
            greet()
            voice?.prepare(lines.usual(LocalTime.now().hour))
        } else {
            Log.i(TAG, "Kokoro voice not installed, using Android's voice")
            voice = SystemVoice(context, language, ::greet)
        }

        // Loads the speech models now, so the first double-tap doesn't wait for them.
        if (Ears.allowed(context) && Ears.installed(context)) ears = Ears(context)
        wakePhrase = Ears.wakePhraseOn(context)
        staysOpen = Ears.staysOpen(context)
        if (ears != null && Brain.installed(context)) brain = Brain(context, language)
    }

    /** Closes the mic, goes quiet and frees the models. */
    fun stop() {
        if (!started) return
        started = false
        wrote.clear()
        lastSaid = null
        meetings = emptyList()
        meetingsAt = 0
        dressedAt = 0
        invite = Invite.NONE
        if (onScreen === this) onScreen = null
        handler.removeCallbacks(tick)
        handler.removeCallbacks(hideCard)
        hideCard.run()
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
        if (event.sensor.type == Sensor.TYPE_LIGHT) {
            lux = v[0]
            return
        }
        when (motion.onSample(v[0], v[1], v[2], event.timestamp / 1_000_000)) {
            MotionDetector.Event.SHAKE -> {
                Log.i(TAG, "shake")
                here()
                face.react(Mood.DIZZY, 2500)
                lastShake = lines.shake(lastShake) { Random.nextInt(it) }.also(::say)
            }
            MotionDetector.Event.FACE_DOWN -> update { copy(faceDown = true) }
            MotionDetector.Event.FACE_UP -> update { copy(faceDown = false) }
            MotionDetector.Event.LIFTED -> here()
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
        if (waiting && !canWait(new)) stopListening()
        val dark = new.faceDown || new.asClock
        if (dark != (old.faceDown || old.asClock)) dim(dark)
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
        invite = Invite.NONE
        inARow = 0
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

    /** Opens the mic for a few seconds once Kubo has finished, so you can go on without calling it. Called every second. */
    private fun listenOn() {
        val invited = invite
        if (invited == Invite.NONE || face.thinking || voice?.busy() == true) return
        invite = Invite.NONE
        val ears = ears ?: return
        // A television could keep Kubo talking all day, so after a while you have to call it again.
        if (invited != Invite.ASKED && (!staysOpen || inARow >= IN_A_ROW_MAX)) return
        if (listening || !canSpeak(signals) || !canListen(signals) || card.visibility == View.VISIBLE) return
        inARow++
        waiting = false
        listening = true
        Log.i(TAG, "listens on, $inARow in a row")
        ears.listen(wakeFirst = false, onOpen = { face.listening = true }) { text ->
            stopListening()
            if (text == null || text.isEmpty() && playing() == null) return@listen // nobody spoke, so the talk is over
            if (invited != Invite.ANSWERED && playing() == null && !surelyForKubo(text, lastSaid, Messages.recent().isNotEmpty(), LocalDateTime.now()))
                return@listen Unit.also { Log.i(TAG, "heard something, but not for Kubo") }
            onHeard(text)
        }
    }

    /** Opens the mic for "Suno Kubo" if that's turned on. Called every second, so it goes on after anything that stopped it. */
    private fun waitForWakePhrase() {
        val ears = ears ?: return
        if (!wakePhrase || listening || waiting || face.thinking || !canWait(signals) || voice?.busy() == true) return
        waiting = true
        ears.listen(wakeFirst = true, onOpen = {
            Log.i(TAG, "heard the wake phrase")
            here()
            waiting = false
            listening = true
            inARow = 0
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

    internal fun onHeard(text: String?) {
        if (text == null) return answer(lines.cannotHear)
        val quiz = playing()
        if (text.isEmpty()) return if (quiz != null) goOnWith(quiz, quiz.silence()) else face.react(Mood.HAPPY, 1500) // nobody spoke: just smile
        invite = Invite.ANSWERED // unless what follows ends the talk
        val before = lastSaid?.takeIf { SystemClock.uptimeMillis() - lastSaidAt < GO_ON_MS }
        lastSaid = null
        val danger = dangerIn(text)
        serious = danger != null
        if (danger != null) invite = Invite.NONE else addJoy()
        danger?.let { return answer(if (it == Danger.EMERGENCY) lines.emergency else lines.selfHarm) }
        if (before?.topic == Topic.OFFER && saysNo(text)) {
            invite = Invite.NONE
            return face.react(Mood.HAPPY, 1500)
        }
        if (quiz != null) {
            if (BuildConfig.DEBUG) Log.i(TAG, "quiz answer \"$text\"") // to learn how answers get written
            quiz.reply(text, LocalDateTime.now())?.let { return goOnWith(quiz, it) }
        }
        val meant = before?.let { followUp(text, it, LocalDateTime.now()) }
        if (meant != null) Log.i(TAG, "goes on from ${before.topic}")
        act(meant?.words ?: text, meant?.more == true)
    }

    private fun goOnFrom(topic: Topic, words: String) {
        lastSaid = LastSaid(topic, words)
        lastSaidAt = SystemClock.uptimeMillis()
    }

    /** Does or answers what [text] asks; [more] means the next headlines. */
    private fun act(text: String, more: Boolean) {
        asksAboutYou(text)?.let { return tellAboutYou(it) }
        val asked = parseReminder(text, LocalDateTime.now())
        // A whole reminder comes first, but "remind me of Priya's birthday on 5 March" has no time and is a birthday to remember.
        if (asked !is Asked.Keep) factTold(text)?.let { return remember(Asked.Keep(Proposal(it, null, aboutYou = true)), text) }
        asked?.let { return remember(it, text) }
        asksMessages(text, Messages.recent().isNotEmpty())?.let { return tellMore(it) }
        asksBrief(text, LocalDateTime.now())?.let { return tellBrief(it) }
        asksMeetings(text, LocalDate.now())?.let { return tellMeetings(it, text) }
        val command = parseCommand(text)
        Log.i(TAG, "command $command" + if (BuildConfig.DEBUG) " from \"$text\"" else "") // your words only in debug builds
        if (command in setOf(Command.FOCUS_START, Command.FOCUS_STOP, Command.HUSH)) invite = Invite.NONE
        when (command) {
            Command.TIME -> answer(lines.time(LocalTime.now()))
            Command.FOCUS_START -> if (signals.focus == FocusPhase.FOCUS) answer(lines.focusAlready)
                else startFocus(parseMinutes(text) ?: FOCUS_MIN)
            Command.FOCUS_STOP -> stopFocus()
            Command.WEATHER -> {
                goOnFrom(Topic.WEATHER, text)
                lookUp({ Weather.ask(context, it) }) {
                    answer(weatherLine(it, asksTomorrow(text), language, asksFog(text)), keep = false)
                }
            }
            Command.NEWS -> {
                goOnFrom(Topic.NEWS, text)
                val newsLanguage = newsLanguage(text, language)
                lookUp({ News.ask(context, newsLanguage == BuddyLanguage.ENGLISH, more, it) }) {
                    if (it.isEmpty()) return@lookUp answer(lines.noMoreNews)
                    val news = newsText(it, newsLanguage)
                    face.show(news)
                    say(news, keep = false)
                }
            }
            Command.HUSH -> {
                face.react(Mood.QUIET, 3000)
                update { copy(hushed = true) }
            }
            null -> {
                val treat = asksTreat(text)
                if (treat != null) tellTreat(treat) else if (asksQuiz(text)) startQuiz() else chat(text)
            }
        }
    }

    /** Thinks while [ask] looks something up, then does [onFound] or says what's missing. */
    private fun <T> lookUp(ask: ((Result<T>) -> Unit) -> Unit, onFound: (T) -> Unit) {
        val mine = ++lookup
        face.imagining = false
        face.thinking = true
        ask { result ->
            if (mine != lookup) return@ask
            face.thinking = false
            result.onSuccess(onFound)
                .onFailure {
                    answer(when (it) { is Weather.NoPlace -> lines.whereAmI; is News.NoKey -> lines.noNewsKey; is Meetings.CannotSee -> lines.noCalendar; else -> lines.noInternet })
                }
        }
    }

    /** Shows what was asked for on a card, which only a tap can save, or asks for what's missing. */
    private fun remember(asked: Asked, text: String) = when (asked) {
        Asked.NoTime -> { goOnFrom(Topic.WHEN_TO_REMIND, text); answer(lines.whatTime) }
        Asked.TooOften -> answer(lines.tooOften)
        Asked.NoText -> { goOnFrom(Topic.WHAT_TO_NOTE, text); answer(lines.whatNote) }
        Asked.Look -> answer(lines.inSettings)
        is Asked.Keep -> {
            Log.i(TAG, "card shown")
            invite = Invite.NONE
            val dp = context.resources.displayMetrics.density
            val beside = view.width > view.height // under the face, or next to it in landscape
            card.layoutParams = FrameLayout.LayoutParams((300 * dp).toInt(), FrameLayout.LayoutParams.WRAP_CONTENT,
                if (beside) Gravity.END or Gravity.CENTER_VERTICAL else Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                .apply { bottomMargin = if (beside) 0 else (32 * dp).toInt(); marginEnd = if (beside) (16 * dp).toInt() else 0 }
            card.show(asked.proposal, language) { save(asked.proposal) }
            handler.removeCallbacks(hideCard)
            handler.postDelayed(hideCard, CARD_MS)
            answer(lines.checkCard)
        }
    }

    /** Tells you what you asked Kubo to remember about you. On a locked phone only your name, because anyone may be asking. */
    private fun tellAboutYou(ask: AboutAsk) {
        Log.i(TAG, "asked what it knows: $ask")
        when {
            ask == AboutAsk.FORGET -> answer(lines.inSettings)
            ask == AboutAsk.NAME -> answer(KeptItems.yourName(context)?.let(lines.yourName) ?: lines.noName, keep = false)
            isLocked() -> answer(lines.aboutYouLocked)
            else -> {
                val text = lines.aboutYou(usable(KeptItems.aboutYou(context), unlocked = true))
                face.show(text)
                answer(text, keep = false)
            }
        }
    }

    private fun isLocked() = context.getSystemService(KeyguardManager::class.java).isDeviceLocked

    private fun save(proposal: Proposal) {
        val door = ActionDoor.of(context)
        door.tapped(proposal)
        val saved = door.open()
        Log.i(TAG, if (saved != null) "saved" else "locked, asking to unlock")
        if (saved == null) {
            context.startActivity(Intent(context, UnlockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        dressedAt = 0 // it may be a birthday today
        face.react(Mood.HAPPY, 1500)
        answer(lines.kept(saved, KeptItems.canNotify(context)))
    }

    /** Says and shows every reminder whose time has come, and leaves a notification in case nobody was near. */
    private fun remindIfDue() {
        val due = KeptItems.due(context)
        if (due.isEmpty()) return
        for (reminder in due) {
            KeptItems.notify(context, reminder, silent = canSpeak(signals))
            KeptItems.done(context, reminder)
        }
        stopThinking() // its answer would cut the reminder off
        val text = due.joinToString(PAUSE) { lines.reminder(it.text) }
        face.react(Mood.SURPRISED, 1500)
        face.show(text)
        say(text, keep = false) // your words aren't stored as sound
    }

    /** One of the people you picked wrote in [app]. Kubo tells you once it's done with what it's doing. */
    internal fun messageOn(app: String?) {
        wrote += app
    }

    /** Says and shows that a message came, neither from whom nor what. Waits while nobody would see it, and only shows it when Kubo has to stay quiet. */
    private fun tellOfMessages() {
        if (wrote.isEmpty() || signals.inCall || signals.faceDown) return
        val text = lines.wrote(wrote.toList())
        wrote.clear()
        touched()
        face.react(Mood.ALERT, 5000)
        face.show(text)
        if (!canAnnounce(signals)) return
        if (!audio.isMusicActive) invite = Invite.SPOKE_FIRST
        say(text)
    }

    /** Answers a question about the messages, from memory and in code, so no name or word can be made up. */
    private fun tellMore(ask: MessageAsk) {
        val messages = Messages.recent()
        wrote.clear() // you know already
        Log.i(TAG, "asked about messages: $ask")
        when {
            messages.isEmpty() -> answer(lines.noMessages)
            ask == MessageAsk.ANY -> answer(lines.wrote(messages.map { it.app }))
            ask == MessageAsk.WHO -> answer(lines.whose(messages), keep = false)
            context.getSystemService(KeyguardManager::class.java).isDeviceLocked -> { // anyone in the room may be asking
                invite = Invite.NONE
                answer(lines.unlockFirst)
                context.startActivity(UnlockActivity.toRead(context))
            }
            else -> {
                val text = lines.read(messages)
                face.show(text)
                say(text, keep = false)
            }
        }
    }

    /** Looks into the calendar once a minute, and keeps quiet while a meeting is on. */
    private fun watchMeetings() {
        val now = SystemClock.uptimeMillis()
        if (Meetings.allowed(context) && (meetingsAt == 0L || now - meetingsAt >= 60_000)) {
            meetingsAt = now
            Meetings.ask(context) { if (started) meetings = it.getOrDefault(emptyList()) }
        }
        update { copy(meeting = inMeeting(meetings, LocalDateTime.now())) }
    }

    /** Someone is with Kubo now. */
    private fun here() {
        hereAt = SystemClock.uptimeMillis()
        Log.i(TAG, "someone's here, the room has $lux lux")
    }

    /** Puts on the pictures of a festival or a birthday. Looks once a minute. */
    private fun dressUp() {
        val now = SystemClock.uptimeMillis()
        if (dressedAt != 0L && now - dressedAt < 60_000) return
        dressedAt = now
        val today = LocalDate.now()
        val birthday = KeptItems.aboutYou(context).any { birthdayIn(it)?.isOn(today) == true }
        face.pictures = (if (birthday) BIRTHDAY_PICTURES else Festival.on(today)?.pictures)?.split(" ").orEmpty()
    }

    /** Wishes you a happy festival or tells you of a birthday, once a day while you're there. Called every second. */
    private fun celebrate() {
        val at = hereAt ?: return
        if (SystemClock.uptimeMillis() - at > HERE_MS || face.pictures.isEmpty()) return
        if (!canAnnounce(signals) || serious || signals.focus != FocusPhase.IDLE || audio.isMusicActive || invite != Invite.NONE || voice == null || voice?.busy() == true) return
        val today = LocalDate.now()
        val locked = isLocked()
        val birthday = birthdayLine(KeptItems.aboutYou(context), today, names = !locked, today, language)
        val text = listOfNotNull(birthday, Festival.on(today)?.wish(language)).joinToString(PAUSE).ifEmpty { return }
        val store = context.getSharedPreferences("briefs", Context.MODE_PRIVATE)
        val done = today.toEpochDay()
        if (store.getLong(KEY_WISHED, 0) == done || locked && store.getLong(KEY_WISHED_LOCKED, 0) == done) return
        // On a locked phone Kubo doesn't say whose birthday it is, so it says so again once the phone is unlocked.
        store.edit().putLong(if (locked && birthday != null) KEY_WISHED_LOCKED else KEY_WISHED, done).apply()
        Log.i(TAG, "wishes you")
        face.react(Mood.HAPPY, 4000)
        face.show(text)
        say(text, keep = false)
    }

    /** Asks once in the morning and once in the evening whether you'd like your brief, while you're there. Called every second. */
    private fun offerBrief() {
        val at = hereAt ?: return
        if (SystemClock.uptimeMillis() - at > HERE_MS) return
        val brief = briefToOffer(signals.hour, lux) ?: return
        val store = context.getSharedPreferences("briefs", Context.MODE_PRIVATE)
        val today = LocalDate.now().toEpochDay()
        if (store.getLong(brief.name, 0) == today || serious || !canSpeak(signals) || signals.focus != FocusPhase.IDLE || audio.isMusicActive ||
            invite != Invite.NONE || voice == null || voice?.busy() == true) return
        store.edit().putLong(brief.name, today).apply()
        Log.i(TAG, "offers the $brief brief")
        goOnFrom(Topic.OFFER, if (brief == Brief.MORNING) "आज का ब्रीफ" else "कल का ब्रीफ")
        val text = lines.offerBrief(brief)
        invite = Invite.ASKED
        face.react(Mood.HAPPY, 3000)
        face.show(text)
        say(text)
    }

    /** What a brief is made of. Anything you haven't turned on fails, and is left out. */
    private class Found(var weather: Result<Forecast>? = null, var meetings: Result<List<Meeting>>? = null, var news: Result<List<Story>>? = null)

    /** The weather, meetings and reminders of [day], and for today the news. Put together in code, so Gemma can't get any of it wrong. */
    private fun tellBrief(day: LocalDate) {
        val tomorrow = day != LocalDate.now()
        Log.i(TAG, "tells a brief")
        briefToOffer(signals.hour, null)?.let { // no need to offer it any more
            context.getSharedPreferences("briefs", Context.MODE_PRIVATE).edit().putLong(it.name, LocalDate.now().toEpochDay()).apply()
        }
        lookUp<Found>({ done ->
            val found = Found()
            var left = if (tomorrow) 2 else 3
            fun one() { if (--left == 0) done(Result.success(found)) }
            Weather.ask(context) { found.weather = it; one() }
            Meetings.ask(context) { found.meetings = it; one() }
            if (!tomorrow) News.ask(context, language == BuddyLanguage.ENGLISH, more = false) { found.news = it; one() }
        }) { found ->
            val now = LocalDateTime.now()
            val unlocked = !context.getSystemService(KeyguardManager::class.java).isDeviceLocked
            val reminders = KeptItems.all(context).mapNotNull { kept -> kept.time?.let { comesOn(day, it, kept.repeat) }?.let { it to kept.text } }
            val stories = found.news?.getOrNull().orEmpty()
            val offline = found.weather?.exceptionOrNull().let { it != null && it !is Weather.NoPlace } || found.news?.exceptionOrNull().let { it != null && it !is News.NoKey }
            val parts = listOfNotNull(
                found.weather?.getOrNull()?.let { weatherLine(it, tomorrow, language) },
                found.meetings?.getOrNull()?.let { meetingLine(it, MeetingAsk(day, name = false), unlocked, now, language) },
                birthdayLine(KeptItems.aboutYou(context), day, unlocked, now.toLocalDate(), language),
                remindersLine(reminders, day, unlocked, now, language),
                if (offline) lines.noInternet else null,
                if (stories.isEmpty()) null else newsText(stories, language),
            )
            if (parts.isEmpty()) return@lookUp answer(lines.emptyBrief)
            if (stories.isNotEmpty()) goOnFrom(Topic.NEWS, "न्यूज") // "और सुनाओ" goes on with the headlines
            val text = parts.joinToString(PAUSE)
            face.show(text)
            answer(text, keep = false)
        }
    }

    private fun tellMeetings(ask: MeetingAsk, text: String) {
        Log.i(TAG, "asked about meetings")
        goOnFrom(Topic.MEETINGS, text)
        lookUp({ Meetings.ask(context, it) }) {
            val unlocked = !context.getSystemService(KeyguardManager::class.java).isDeviceLocked
            val line = meetingLine(it, ask, names = unlocked, LocalDateTime.now(), language)
            face.show(line)
            answer(line, keep = false)
        }
    }

    /** Kubo isn't alone, so it waits a while before it starts something by itself. */
    private fun touched() {
        aloneSince = SystemClock.uptimeMillis()
        nextAntic = aloneSince + rest()
    }

    private fun rest() = signals.joy.restMs.let { Random.nextLong(it, it * 2) }

    private fun joyPoints(): Float = joyStore.run { joyLeft(getFloat(KEY_JOY, 0f), System.currentTimeMillis() - getLong(KEY_JOY_AT, 0)) }

    /** You talked to Kubo, which makes it happier for a day or two. Only a number and a time are kept, on this phone. */
    private fun addJoy() = joyStore.edit().putFloat(KEY_JOY, moreJoy(joyPoints())).putLong(KEY_JOY_AT, System.currentTimeMillis()).apply()

    /** Left alone, Kubo does something small every minute or two, or more often when it's happy, and speaks first after the wait chosen in the settings. */
    private fun keepCompany() {
        val now = SystemClock.uptimeMillis()
        val wait = talkFirstMinutes(context) * 60_000L
        if (wait > 0 && now - aloneSince >= wait) {
            touched()
            if (!canTalkFirst(signals) || audio.isMusicActive) { // maybe after another wait
                Log.i(TAG, "doesn't talk first: too early, or something is playing")
                return
            }
            talkFirst()
        } else if (now >= nextAntic) {
            nextAntic = now + rest()
            val antic = anticsFor(signals.joy).filter { it != lastAntic }.random()
            Log.i(TAG, "plays $antic")
            face.play(antic)
            lastAntic = antic
        }
    }

    /** Asks if you'd like a joke, a riddle or a verse, or gives a small nudge, in turn. */
    private fun talkFirst() {
        val kind = nextOf(TALKS_FIRST, KEY_NEXT_STARTER)
        Log.i(TAG, "talks first: ${kind ?: "a nudge"}")
        if (kind == null) {
            invite = Invite.SPOKE_FIRST
            return say(nextOf(nudges(language), "next_nudge"), keep = false) // a stored sound would play without its feelings
        }
        if (ears == null) return tellTreat(kind) // it couldn't hear a yes
        goOnFrom(Topic.OFFER, kind.ask)
        val text = lines.offerTreat(kind)
        invite = Invite.ASKED
        face.react(Mood.HAPPY, 3000)
        face.show(text)
        say(text)
    }

    /** A joke, a riddle or a verse. "एक और" gets another. */
    private fun tellTreat(kind: Treat) {
        Log.i(TAG, "tells a $kind")
        goOnFrom(Topic.TREAT, kind.ask)
        face.imagining = false // a riddle isn't a story
        answer(nextOf(treats(kind, language), "next_$kind"), keep = false)
    }

    private fun startQuiz() {
        Log.i(TAG, "starts a quiz")
        val game = Quiz(language) { nextOf(QUESTIONS, "next_question") }
        quiz = game
        goOnWith(game, game.begin())
    }

    /** The quiz you're in the middle of, if any. */
    private fun playing() = quiz?.takeIf { lastSaid?.topic == Topic.QUIZ && SystemClock.uptimeMillis() - lastSaidAt < GO_ON_MS }

    /** Says and shows what comes next in [game], and opens the mic for your answer whatever the setting, or there'd be no game. */
    private fun goOnWith(game: Quiz, text: String) {
        if (game.over) quiz = null
        goOnFrom(if (game.over) Topic.TREAT else Topic.QUIZ, QUIZ_ASK) // "एक और" plays another
        invite = if (game.over) Invite.ANSWERED else Invite.ASKED
        face.imagining = false
        face.show(text)
        answer(text, keep = false)
    }

    /** The next of [all], every one once before any comes again. [key] is where the count is kept. */
    private fun <T> nextOf(all: List<T>, key: String): T {
        val store = context.getSharedPreferences("stories", Context.MODE_PRIVATE)
        val next = store.getInt(key, 0)
        store.edit().putInt(key, next + 1).apply()
        return all[next % all.size]
    }

    /** Pretends that [ms] have passed since anyone was here. For tests. */
    internal fun leaveAlone(ms: Long) {
        aloneSince -= ms
        nextAntic -= ms
    }

    /** Does [antic] now. For tests. */
    internal fun play(antic: Antic) = face.play(antic)

    /** Anything that isn't a command. */
    private fun chat(text: String) {
        answerFromCode(text, lines)?.let { return answer(it) }
        face.imagining = wantsStory(text)
        if (face.imagining) {
            goOnFrom(Topic.STORY, text)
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
        brain.ask(text, aboutYou(usable(KeptItems.aboutYou(context), !isLocked()), language)) { reply ->
            face.thinking = false
            if (reply == null) return@ask answer(lines.noAnswer)
            RecentReplies.add(reply)
            answer(reply, keep = false) // what Kubo says to you isn't stored
        }
    }

    private fun stopThinking() {
        lookup++
        face.thinking = false
        brain?.stop()
    }

    private fun greet() {
        opening?.let(::say)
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

    private fun isCharging(intent: Intent?) = (intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0

    private fun batteryPct(intent: Intent?): Int {
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) level * 100 / scale else 100
    }

    /**
     * Whether the mic opens when Kubo has finished speaking: not, after an answer to you, after it spoke first, or after it
     * asked if you want your brief or a joke, or a quiz question. That last one opens it even with the setting off, or your yes would go unheard.
     */
    private enum class Invite { NONE, ANSWERED, SPOKE_FIRST, ASKED }

    companion object {
        /** The Kubo you can see now, if any: it says reminders itself. */
        @SuppressLint("StaticFieldLeak") // only from start to stop
        var onScreen: Buddy? = null
            private set

        /** Said and shown instead of hello when Kubo next appears. */
        var firstWords: String? = null

        /** How long Kubo waits alone before it speaks first, in minutes, or 0 for never. */
        fun talkFirstMinutes(context: Context) = context.getSharedPreferences("company", Context.MODE_PRIVATE).getInt(KEY_TALK_FIRST, 30)

        fun setTalkFirstMinutes(context: Context, minutes: Int) =
            context.getSharedPreferences("company", Context.MODE_PRIVATE).edit().putInt(KEY_TALK_FIRST, minutes).apply()

        private const val TAG = "DeskBuddy"
        private const val KEY_FOCUS_STARTED = "started_at"
        private const val KEY_FOCUS_LENGTH = "length_ms"
        private const val KEY_NEXT_TALE = "next"
        private const val KEY_WISHED = "wished"
        private const val KEY_WISHED_LOCKED = "wished_locked"
        private const val KEY_NEXT_STARTER = "next_starter"
        private const val KEY_JOY = "points"
        private const val KEY_JOY_AT = "at"
        private const val KEY_TALK_FIRST = "talk_first_min"
        private const val IN_A_ROW_MAX = 8
        private const val GO_ON_MS = 2 * 60_000L
        private const val HERE_MS = 60_000L
        private const val CARD_MS = 60_000L // an unsaved card doesn't stay up all night
        private val CALL_MODES = setOf(
            AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION,
            AudioManager.MODE_CALL_SCREENING, AudioManager.MODE_CALL_REDIRECT, AudioManager.MODE_COMMUNICATION_REDIRECT,
        )
    }
}
