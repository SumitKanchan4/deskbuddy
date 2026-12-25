package app.deskbuddy

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.format.DateFormat
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** The two numbers Kubo has for eyes when it's a clock: the hour and the minute. */
fun clockEyes(now: LocalTime, hours24: Boolean) =
    (if (hours24) "${now.hour}".padStart(2, '0') else "${(now.hour + 11) % 12 + 1}") to "${now.minute}".padStart(2, '0')

/** Kubo's face: two glowing eyes and a small mouth, drawn on black. In the dark the eyes are the time. */
class FaceView(context: Context) : View(context) {

    /** Set by [Buddy] whenever the phone's state changes. */
    var signals = Signals(hour = 12)

    /** Small readout under the face, such as "focus 24:59". Empty hides it. */
    var focusText = ""

    /** True while the mic is open. */
    var listening = false

    /** True while Kubo works out an answer. */
    var thinking = false

    /** True while that answer is a story: Kubo dreams it up in a thought bubble. */
    var imagining = false

    /** Two small pictures beside the head, on a festival or a birthday. */
    var pictures = emptyList<String>()

    /** How loud the room is while listening; read every frame to light up the glow. */
    var hearingLevel: () -> Float = { 0f }

    /** Double-tap, or TalkBack's custom action. */
    var onTalk: (() -> Unit)? = null

    /** Two-finger tap, or TalkBack's custom action. */
    var onFocusToggle: (() -> Unit)? = null

    /** Any touch on the face. */
    var onTouched: (() -> Unit)? = null

    /** How loud Kubo's voice is right now; read every frame to move the mouth. */
    var voiceLevel: () -> Float = { 0f }

    /** What Kubo feels about the words being spoken now; read every frame. */
    var voiceMood: () -> Mood? = { null }

    private val glow = 0xFF5CE1E6.toInt()
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = glow }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = glow; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val mouthPaint = Paint(linePaint).apply { alpha = 170 }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val timerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = glow; alpha = 120; textAlign = Paint.Align.CENTER
    }
    private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = glow; textAlign = Paint.Align.CENTER }
    private var busyAt = 0L // when Kubo last had a use for its face
    private var clock = 0f // 0 for the face, 1 for the clock, in between while one fades into the other
    private val zPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = glow }
    private val talkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = glow }
    private val tonguePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF7A9A.toInt() }
    private var talk = 0f
    private var hearing = 0f
    private var tilt = 0f
    private val captionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = glow; alpha = 200 }
    private var caption: StaticLayout? = null
    private val captions = ArrayDeque<String>() // still to be shown
    private val picturePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val bubble = Path()
    private val lid = Path()
    private var captionUntil = 0L
    private val rect = RectF()
    private val spiral = Path()
    private val wave = Path()

    private var mood = Mood.NEUTRAL
    private var reaction: Mood? = null
    private var reactionUntil = 0L
    private var touching = false
    private var antic: Antic? = null
    private var anticStart = 0L
    private var anticPart = 0f // how much of it is over, 0 to 1
    private var firstSide = 1f // where the antic goes first
    private var skew = 0f // -1 to 1: one eye big, the other small
    private var slide = 0f // how far the face has left the middle, in pixels
    private var twoFingerStart = -1L
    private var lookX = 0f
    private var lookY = 0f
    private var targetX = 0f
    private var targetY = 0f
    private var open = 1f
    private var dim = 1f
    private var nextGlance = 0L
    private var nextBlink = SystemClock.uptimeMillis() + 2000
    private var blinkStart = -1L
    private var lastFrame = 0L
    private val born = SystemClock.uptimeMillis()

    init {
        contentDescription = "$BUDDY_NAME, your desk buddy. Tap to make $BUDDY_NAME happy. " +
            "Double-tap to talk. Tap with two fingers to start or stop a focus session."
    }

    /** Shows [text] under the face for a few seconds, a part at a time: an answer, when Kubo has to stay quiet. */
    fun show(text: String) {
        captions.clear()
        captions += Feeling.unmarked(text).split(PAUSE)
        showNext()
    }

    private fun showNext() {
        val text = captions.removeFirst()
        caption = StaticLayout.Builder.obtain(text, 0, text.length, captionPaint, (min(width, height) * 0.8f).toInt())
            .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
        captionUntil = SystemClock.uptimeMillis() + max(5000, text.length * 80) // time to read it
    }

    /** A short expression that overrides the resting mood for [ms]. */
    fun react(m: Mood, ms: Long) {
        reaction = m
        reactionUntil = SystemClock.uptimeMillis() + ms
    }

    /** Does [a] once. Anything else the face has to show ends it. */
    fun play(a: Antic) {
        antic = a
        anticStart = SystemClock.uptimeMillis()
        firstSide = if (Random.nextBoolean()) 1f else -1f
    }

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean = performClick()
        // Not long-press: on Android 17 the system screen-saver overlay takes long-press ("Go to DeskBuddy").
        override fun onDoubleTap(e: MotionEvent): Boolean {
            onTalk?.invoke()
            return true
        }
    })

    // Tap and TalkBack's double-tap both land here.
    override fun performClick(): Boolean {
        super.performClick()
        onTouched?.invoke()
        react(Mood.HAPPY, 1500)
        return true
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        onTouched?.invoke()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (mood == Mood.SLEEPY) react(Mood.SURPRISED, 800)
                twoFingerStart = -1
                look(e)
            }
            MotionEvent.ACTION_MOVE -> look(e)
            MotionEvent.ACTION_POINTER_DOWN -> twoFingerStart = if (e.pointerCount == 2) e.eventTime else -1
            MotionEvent.ACTION_UP -> {
                touching = false
                if (twoFingerStart >= 0 && e.eventTime - twoFingerStart < TWO_FINGER_TAP_MS) onFocusToggle?.invoke()
                twoFingerStart = -1
            }
            MotionEvent.ACTION_CANCEL -> {
                touching = false
                twoFingerStart = -1
            }
        }
        gestures.onTouchEvent(e)
        return true
    }

    private fun look(e: MotionEvent) {
        touching = true
        targetX = ((e.x - width / 2f) / (width / 2f)).coerceIn(-1f, 1f)
        targetY = ((e.y - height / 2f) / (height / 2f)).coerceIn(-1f, 1f)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.action_talk, "Talk to $BUDDY_NAME"))
        info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.action_focus, "Start or stop a focus session"))
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        when (action) {
            R.id.action_talk -> onTalk?.invoke()
            R.id.action_focus -> onFocusToggle?.invoke()
            else -> return super.performAccessibilityAction(action, arguments)
        }
        return true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val s = min(w, h).toFloat()
        zPaint.textSize = s * 0.08f
        clockPaint.textSize = s * 0.36f
        timerPaint.textSize = s * 0.05f
        captionPaint.textSize = s * 0.05f
        glowPaint.shader = RadialGradient(
            0f, 0f, s * 0.3f,
            intArrayOf(Color.argb(110, 92, 225, 230), Color.argb(35, 92, 225, 230), Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        picturePaint.textSize = s * 0.15f
        // Thought bubble around (0, 0): puffs melted into one cloud.
        bubble.reset()
        for (i in 0 until 8) {
            val b = i * PI.toFloat() / 4
            bubble.op(Path().apply { addCircle(cos(b) * s * 0.11f, sin(b) * s * 0.08f, s * 0.065f, Path.Direction.CW) }, Path.Op.UNION)
        }
        bubble.op(Path().apply { addCircle(0f, 0f, s * 0.09f, Path.Direction.CW) }, Path.Op.UNION)
        // Dizzy eyes: a 2.5-turn spiral around (0, 0).
        spiral.reset()
        val turns = 5 * PI.toFloat()
        var a = 0f
        while (a <= turns) {
            val r = s * 0.085f * a / turns
            if (a == 0f) spiral.moveTo(0f, 0f) else spiral.lineTo(r * cos(a), r * sin(a))
            a += 0.15f
        }
        // Dizzy mouth: one wobbly wave around (0, 0).
        wave.reset()
        val half = s * 0.06f
        var x = -half
        wave.moveTo(x, 0f)
        while (x <= half) {
            wave.lineTo(x, sin(x / half * 2 * PI.toFloat()) * s * 0.012f)
            x += s * 0.004f
        }
    }

    private fun update(now: Long, dt: Float) {
        val r = reaction
        mood = if (listening) Mood.LISTENING else if (thinking) Mood.THINKING else if (r != null && now < reactionUntil) r else {
            reaction = null
            voiceMood() ?: baseMood(signals)
        }
        antic?.let {
            anticPart = (now - anticStart) / it.ms.toFloat()
            if (anticPart >= 1f || touching || talk > 0.04f || mood != Mood.NEUTRAL && mood != Mood.CHEERFUL) antic = null
        }

        if (mood == Mood.LISTENING) {
            targetX = 0f // eyes on you
            targetY = 0f
        } else if (mood == Mood.THINKING) {
            targetX = 0.5f // eyes up and away
            targetY = if (imagining && width > height) -0.4f else -0.9f // on the bubble, which is beside the face in landscape
        } else if (antic != null) {
            targetX = if (antic == Antic.BALL) 1.5f * ballX() else if (antic != Antic.LOOK_AROUND || anticPart > 0.8f) 0f else if (anticPart < 0.4f) 2f * firstSide else -2f * firstSide
            targetY = when (antic) { Antic.YAWN -> -0.8f; Antic.BALL -> 0.6f; else -> 0f }
        } else if (!touching && now > nextGlance) {
            nextGlance = now + Random.nextLong(2500, 7000)
            if (mood == Mood.FOCUSED) {
                // Eyes down on the work, with a small sideways glance now and then.
                targetX = (Random.nextFloat() - 0.5f) * 0.3f
                targetY = 0.45f
            } else {
                val center = Random.nextFloat() < 0.35f
                targetX = if (center) 0f else Random.nextFloat() - 0.5f
                targetY = if (center) 0f else (Random.nextFloat() - 0.5f) * 0.6f
            }
        }
        val k = 1f - exp(-dt * 8f)
        // Anything going on brings the face back, and it stays through the pauses while Kubo speaks.
        if (!signals.asClock || signals.focus != FocusPhase.IDLE || touching || listening || thinking || reaction != null ||
            voiceMood() != null || voiceLevel() > 0f) busyAt = now
        val wantClock = now - busyAt > CLOCK_AFTER_MS
        clock += ((if (wantClock) 1f else 0f) - clock) * (1f - exp(-dt * (if (wantClock) 2f else 8f)))
        if (wantClock) {
            targetX = 0f
            targetY = 0f
        }
        lookX += (targetX - lookX) * k
        lookY += (targetY - lookY) * k
        val wantOpen = if (antic == Antic.YAWN && anticPart in 0.15f..0.8f) 0.12f
        else if (antic == Antic.SNEEZE) (if (anticPart < SNEEZE_AT) 0.45f else if (anticPart < SNEEZE_OVER) 0.05f else 1.2f)
        else when (mood) {
            Mood.SLEEPY -> 0.2f
            Mood.SURPRISED, Mood.ALERT -> 1.2f
            Mood.QUIET -> 0.55f
            Mood.FOCUSED -> 0.7f
            Mood.CHEERFUL -> 1.05f
            Mood.LISTENING, Mood.SCARED -> 1.15f
            Mood.SAD -> 0.8f
            Mood.ANGRY -> 0.85f
            else -> 1f
        }
        open += (wantOpen - open) * k
        val wantSkew = if (antic != Antic.FUNNY_FACE) 0f else if (anticPart < 0.5f) firstSide else -firstSide
        skew += (wantSkew - skew) * k
        val wantTilt = if (antic == Antic.DANCE) 14f * firstSide * sin(anticPart * 8 * PI.toFloat()) else if (mood == Mood.LISTENING) 7f else 10f * wantSkew
        tilt += (wantTilt - tilt) * k
        val s = min(width, height)
        val wantSlide = firstSide * when {
            antic != Antic.PEEK || anticPart > 0.8f -> 0f
            anticPart < 0.35f -> width / 2f + s * 0.55f // gone
            else -> width / 2f + s * 0.08f // one eye looks in from the edge
        }
        slide += (wantSlide - slide) * (1f - exp(-dt * 6f))
        hearing += ((hearingLevel() * 12f).coerceIn(0f, 1f) - hearing) * k
        // Mouth opening follows the voice: opens fast, closes a little slower, like a real mouth.
        val wantTalk = (voiceLevel() * 7f).coerceIn(0f, 1f)
        talk += (wantTalk - talk) * (1f - exp(-dt * (if (wantTalk > talk) 30f else 15f)))
        val wantDim = if (mood == Mood.QUIET) 0.4f else 1f
        dim += (wantDim - dim) * (1f - exp(-dt * 3f))

        if (blinkStart < 0 && now > nextBlink && clock < 0.5f && mood != Mood.HAPPY && mood != Mood.DIZZY) blinkStart = now
    }

    private fun blinkFactor(now: Long): Float {
        if (blinkStart < 0) return 1f
        val p = (now - blinkStart) / BLINK_MS.toFloat()
        if (p >= 1f) {
            blinkStart = -1L
            nextBlink = now + Random.nextLong(2000, 6000)
            return 1f
        }
        return abs(1f - 2f * p)
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1000f).coerceAtMost(0.1f)
        lastFrame = now
        update(now, dt)

        c.drawColor(Color.BLACK)
        val s = min(width, height).toFloat()
        val t = (now - born) / 1000f // seconds since Kubo appeared; small, so float stays precise
        // Slow drift (periods of about 2-3 minutes) so the OLED doesn't burn in.
        var cx = width / 2f + sin(t / 23f) * s * 0.04f + lookX * s * 0.06f + slide
        var cy = height / 2f + sin(t / 31f) * s * 0.03f + lookY * s * 0.04f
        if (mood == Mood.CHEERFUL) cy += sin(t * 2.2f) * s * 0.012f // a gentle bounce
        if (antic == Antic.DANCE) cy -= abs(sin(anticPart * 8 * PI.toFloat())) * s * 0.03f
        if (antic == Antic.SNEEZE) cy += s * when { // slowly back, then a jolt forward
            anticPart < SNEEZE_AT -> -0.05f * anticPart / SNEEZE_AT
            anticPart < SNEEZE_OVER -> 0.06f
            else -> 0f
        }
        if (mood == Mood.DIZZY) cx += sin(t * 9f) * s * 0.015f // a wobble
        if (mood == Mood.ALERT) cy -= abs(sin(t * 6f)) * s * 0.025f // little hops
        if (mood == Mood.SCARED) cx += sin(t * 45f) * s * 0.006f // a shiver

        if (clock > 0.01f) drawClock(c, cx, cy + sin(t / 31f) * s * 0.06f, s) // wanders further, because it's there all night
        if (antic == Antic.BALL) c.drawCircle(width / 2f + ballX() * s * 0.42f, height / 2f + s * (0.45f - 0.13f * abs(sin(anticPart * 7 * PI.toFloat()))), s * 0.025f, talkPaint.apply { alpha = 200 })
        if (!isClock()) drawFace(c, cx, cy, s, t, now, dim * (1f - clock))
        if (mood == Mood.THINKING && imagining) drawBubble(c, cx, cy, s, t)
        else if (!isClock() && mood !in PLAIN_FACED) drawPictures(c, cx, cy, s, t, dim * (1f - clock))

        if (now >= captionUntil && captions.isNotEmpty()) showNext()
        val written = caption?.takeIf { now < captionUntil }
        if (written != null) {
            c.save()
            c.translate(cx - written.width / 2f, cy + s * 0.29f)
            written.draw(c)
            c.restore()
        } else if (focusText.isNotEmpty()) c.drawText(focusText, cx, cy + s * 0.34f, timerPaint)

        // Drawing 90 times a second cost four times as much power as listening, so a resting face gets fewer frames.
        if (!resting()) postInvalidateOnAnimation() else postInvalidateDelayed(if (isClock()) CLOCK_FRAME_MS else RESTING_FRAME_MS)
    }

    /** Where the ball is that Kubo watches: from one side to the other, back and out again. */
    private fun ballX() = -firstSide * cos(anticPart * 3 * PI.toFloat())

    private fun isClock() = clock > 0.99f

    /** The hour and the minute where the eyes were, and a small sleeping mouth, so it's still Kubo. */
    private fun drawClock(c: Canvas, cx: Float, cy: Float, s: Float) {
        val (hour, minute) = clockEyes(LocalTime.now(), DateFormat.is24HourFormat(context))
        clockPaint.alpha = (200 * clock).toInt()
        val base = cy - s * 0.06f - (clockPaint.ascent() + clockPaint.descent()) / 2
        c.drawText(hour, cx - s * 0.23f, base, clockPaint)
        c.drawText(minute, cx + s * 0.23f, base, clockPaint)
        mouthPaint.alpha = (130 * clock).toInt()
        mouthPaint.strokeWidth = s * 0.02f
        c.drawLine(cx - s * 0.025f, cy + s * 0.2f, cx + s * 0.025f, cy + s * 0.2f, mouthPaint)
    }

    private fun drawFace(c: Canvas, cx: Float, cy: Float, s: Float, t: Float, now: Long, dim: Float) {
        val ew = s * 0.2f * (if (mood == Mood.SURPRISED) 1.1f else 1f)
        val lids = blinkFactor(now)
        val pulse = if (mood == Mood.FOCUSED) sin(t * 0.8f) else sin(t * 1.6f)
        glowPaint.alpha = ((205 + 50 * pulse) * dim).toInt()
        val eyeAlpha = (255 * dim).toInt()
        eyePaint.alpha = eyeAlpha
        linePaint.alpha = eyeAlpha
        zPaint.alpha = eyeAlpha
        mouthPaint.alpha = (170 * dim).toInt()

        c.save()
        c.rotate(tilt, cx, cy) // the head leans over to listen
        for (side in floatArrayOf(-1f, 1f)) {
            val ex = cx + side * s * 0.22f
            val ey = cy - s * 0.06f
            val eh = max(s * 0.28f * open * lids * (1f + side * skew * 0.45f), s * 0.02f)
            c.save()
            c.translate(ex, ey)
            c.scale(1f + 0.35f * hearing, 1f + 0.35f * hearing) // the glow grows with your voice
            c.drawCircle(0f, 0f, s * 0.3f, glowPaint)
            c.restore()
            when (if (antic == Antic.WINK && side == firstSide && anticPart in 0.25f..0.7f) Mood.HAPPY else mood) {
                Mood.HAPPY -> {
                    linePaint.strokeWidth = s * 0.05f
                    rect.set(ex - ew / 2, ey - ew * 0.3f, ex + ew / 2, ey + ew * 0.7f)
                    c.drawArc(rect, 200f, 140f, false, linePaint)
                }
                Mood.DIZZY -> {
                    linePaint.strokeWidth = s * 0.025f
                    c.save()
                    c.translate(ex, ey)
                    c.rotate(side * (t * 400f % 360f))
                    c.drawPath(spiral, linePaint)
                    c.restore()
                }
                else -> {
                    rect.set(ex - ew / 2, ey - eh / 2, ex + ew / 2, ey + eh / 2)
                    val r = min(ew, eh) * 0.45f
                    c.save()
                    // Slanted eyelids: down at the outside when sad or scared, down at the nose when angry.
                    val slant = when (mood) { Mood.SAD -> 0.5f; Mood.SCARED -> 0.25f; Mood.ANGRY -> -0.5f; else -> 0f }
                    if (slant != 0f) {
                        val top = ey - eh / 2
                        lid.rewind()
                        lid.moveTo(ex - ew, top - s * 0.01f)
                        lid.lineTo(ex + ew, top - s * 0.01f)
                        lid.lineTo(if (side * slant > 0) ex + ew else ex - ew, top + eh * abs(slant) * 1.4f)
                        lid.close()
                        c.clipOutPath(lid)
                    }
                    c.drawRoundRect(rect, r, r, eyePaint)
                    c.restore()
                }
            }
        }

        val my = cy + s * 0.2f
        mouthPaint.strokeWidth = s * 0.02f
        if (talk > 0.04f && mood != Mood.DIZZY) {
            // Speaking: an open mouth whose height follows the voice.
            val w = s * 0.075f
            val h = s * (0.014f + 0.07f * talk)
            talkPaint.alpha = (170 * dim).toInt()
            rect.set(cx - w / 2, my - h / 2, cx + w / 2, my + h / 2)
            c.drawRoundRect(rect, min(w, h) / 2, min(w, h) / 2, talkPaint)
        } else if (antic == Antic.YAWN) {
            val gape = sin(PI.toFloat() * anticPart) // slowly wide open and shut again
            talkPaint.alpha = 170
            rect.set(cx - s * (0.025f + 0.02f * gape), my - s * (0.01f + 0.05f * gape), cx + s * (0.025f + 0.02f * gape), my + s * (0.01f + 0.08f * gape))
            c.drawOval(rect, talkPaint)
        } else if (antic == Antic.SNEEZE && anticPart < SNEEZE_AT) { // "ah, aah..."
            val gape = anticPart / SNEEZE_AT
            talkPaint.alpha = 170
            rect.set(cx - s * 0.03f, my - s * 0.04f * gape, cx + s * 0.03f, my + s * (0.01f + 0.05f * gape))
            c.drawOval(rect, talkPaint)
        } else if (antic == Antic.FUNNY_FACE) { // sticks its tongue out
            rect.set(cx - s * 0.03f, my - s * 0.02f, cx + s * 0.03f, my + s * 0.07f)
            c.drawRoundRect(rect, s * 0.03f, s * 0.03f, tonguePaint)
            c.drawLine(cx - s * 0.07f, my, cx + s * 0.07f, my, mouthPaint)
        } else when (if (antic == Antic.WINK) Mood.HAPPY else mood) {
            Mood.HAPPY -> {
                rect.set(cx - s * 0.07f, my - s * 0.07f, cx + s * 0.07f, my + s * 0.03f)
                c.drawArc(rect, 20f, 140f, false, mouthPaint)
            }
            Mood.CHEERFUL -> {
                val w = s * (0.045f + 0.012f * signals.joy.ordinal) // the happier, the wider
                rect.set(cx - w, my - w, cx + w, my + w / 3)
                c.drawArc(rect, 30f, 120f, false, mouthPaint)
            }
            Mood.SURPRISED -> c.drawCircle(cx, my, s * 0.03f, mouthPaint)
            Mood.ALERT -> {
                c.drawCircle(cx, my, s * 0.02f, mouthPaint)
                c.drawText("!", cx + s * 0.4f, cy - s * 0.2f, zPaint)
            }
            Mood.SAD -> {
                rect.set(cx - s * 0.045f, my, cx + s * 0.045f, my + s * 0.06f)
                c.drawArc(rect, 210f, 120f, false, mouthPaint)
            }
            Mood.ANGRY -> c.drawLine(cx - s * 0.04f, my, cx + s * 0.04f, my, mouthPaint)
            Mood.THINKING -> if (imagining) { // a dreamy little smile
                rect.set(cx - s * 0.045f, my - s * 0.045f, cx + s * 0.045f, my + s * 0.015f)
                c.drawArc(rect, 30f, 120f, false, mouthPaint)
            } else { // three dots, one after the other
                mouthPaint.strokeWidth = s * 0.025f
                for (i in 0..(t * 2f % 3f).toInt()) c.drawPoint(cx + (i - 1) * s * 0.045f, my, mouthPaint)
            }
            Mood.LISTENING -> c.drawCircle(cx, my, s * 0.015f, mouthPaint)
            Mood.SLEEPY -> {
                c.drawLine(cx - s * 0.025f, my, cx + s * 0.025f, my, mouthPaint)
                c.drawText("z", cx + s * 0.4f, cy - s * 0.2f - (t % 2f) * s * 0.04f, zPaint)
            }
            Mood.QUIET -> {
                mouthPaint.strokeWidth = s * 0.025f
                c.drawPoint(cx, my, mouthPaint)
            }
            Mood.FOCUSED -> c.drawLine(cx - s * 0.035f, my, cx + s * 0.035f, my, mouthPaint)
            Mood.DIZZY, Mood.SCARED -> {
                c.save()
                c.translate(cx, my)
                c.drawPath(wave, mouthPaint)
                c.restore()
            }
            Mood.NEUTRAL -> c.drawLine(cx - s * 0.045f, my, cx + s * 0.045f, my, mouthPaint)
        }
        c.restore()
    }

    /** The [pictures] of the day over the outer corners of the eyes, swaying a little, and hopping while Kubo is happy. */
    private fun drawPictures(c: Canvas, cx: Float, cy: Float, s: Float, t: Float, dim: Float) {
        picturePaint.textSize = s * 0.09f
        picturePaint.alpha = (220 * dim).toInt()
        val hop = if (mood == Mood.HAPPY) abs(sin(t * 6f)) * s * 0.03f else 0f
        pictures.forEachIndexed { i, picture ->
            c.save()
            // Kept on the screen when Kubo looks aside, unless the whole face slides away.
            val x = (cx - slide + (if (i % 2 == 0) -1 else 1) * s * 0.38f).coerceIn(s * 0.07f, width - s * 0.07f) + slide
            c.translate(x, cy - s * 0.27f - hop)
            c.rotate(sin(t * 1.3f + i) * 8f)
            c.drawText(picture, 0f, 0f, picturePaint)
            c.restore()
        }
        picturePaint.textSize = s * 0.15f // as the bubble needs it
        picturePaint.alpha = 255
    }

    /** A thought bubble with one picture after another: above the face, or beside it in landscape. */
    private fun drawBubble(c: Canvas, cx: Float, cy: Float, s: Float, t: Float) {
        val beside = width > height
        val bx = cx + s * (if (beside) 0.66f else 0.2f)
        val by = cy - s * (if (beside) 0.2f else 0.5f) + sin(t * 1.5f) * s * 0.008f
        mouthPaint.strokeWidth = s * 0.012f
        c.save()
        c.translate(bx, by)
        c.drawPath(bubble, mouthPaint)
        val step = t / PICTURE_S
        val pop = min(1f, (step % 1f) * 5f) // each picture pops up
        c.scale(pop, pop)
        c.drawText(PICTURES[step.toInt() % PICTURES.size], 0f, s * 0.055f, picturePaint)
        c.restore()
        // Two puffs lead from the head to the bubble.
        val px = if (beside) 0.40f else 0.13f
        val py = if (beside) -0.12f else -0.25f
        c.drawCircle(cx + s * px, cy + s * py, s * 0.013f, mouthPaint)
        c.drawCircle(cx + s * (px + if (beside) 0.055f else 0.02f), cy + s * (py - if (beside) 0.03f else 0.055f), s * 0.02f, mouthPaint)
    }

    /** Nothing quick is going on: only the slow drift and the glow move. */
    private fun resting() = !touching && !listening && reaction == null && antic == null && blinkStart < 0 && talk < 0.01f &&
        abs(slide) < 1f && abs(skew) < 0.01f &&
        abs(targetX - lookX) + abs(targetY - lookY) < 0.01f

    private companion object {
        val PLAIN_FACED = setOf(Mood.SLEEPY, Mood.QUIET, Mood.FOCUSED, Mood.ALERT, Mood.SAD) // no party then; the "!" and "z" need the room too
        const val BLINK_MS = 180L
        const val SNEEZE_AT = 0.5f
        const val SNEEZE_OVER = 0.65f
        const val PICTURE_S = 1.3f
        val PICTURES = listOf("🐰", "👑", "🐯", "🌙", "🐘", "🏰", "🐒", "⭐")
        const val RESTING_FRAME_MS = 33L // about 30 a second
        const val CLOCK_FRAME_MS = 250L
        const val CLOCK_AFTER_MS = 3000L
        const val TWO_FINGER_TAP_MS = 400L
    }
}
