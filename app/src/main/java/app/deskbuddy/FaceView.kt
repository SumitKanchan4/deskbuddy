package app.deskbuddy

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.TypedValue
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Pip's face: two glowing eyes and a small mouth, drawn on black. */
class FaceView(context: Context) : View(context) {

    enum class Mood { NEUTRAL, HAPPY, SURPRISED, SLEEPY }

    private val glow = 0xFF5CE1E6.toInt()
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = glow }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = glow; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val mouthPaint = Paint(linePaint).apply { alpha = 170 }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF666666.toInt()
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, resources.displayMetrics)
    }
    private val zPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = glow }
    private val rect = RectF()

    private var mood = Mood.NEUTRAL
    private var moodUntil = 0L
    private var lastTouch = SystemClock.uptimeMillis()
    private var touching = false
    private var lookX = 0f
    private var lookY = 0f
    private var targetX = 0f
    private var targetY = 0f
    private var open = 1f
    private var nextGlance = 0L
    private var nextBlink = SystemClock.uptimeMillis() + 2000
    private var blinkStart = -1L
    private var lastFrame = 0L

    private var micLevel = 0f
    private var micStatus = ""

    init {
        contentDescription = "$BUDDY_NAME, your desk buddy. Tap to make $BUDDY_NAME happy."
    }

    fun setMic(level: Float, status: String) {
        micLevel = level
        micStatus = status
    }

    private fun react(m: Mood, ms: Long) {
        mood = m
        moodUntil = SystemClock.uptimeMillis() + ms
    }

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean = performClick()
        // Not long-press: on Android 17 the system screen-saver overlay takes long-press ("Go to DeskBuddy").
        override fun onDoubleTap(e: MotionEvent): Boolean {
            react(Mood.SURPRISED, 1500)
            return true
        }
    })

    // Tap and TalkBack's double-tap both land here.
    override fun performClick(): Boolean {
        super.performClick()
        lastTouch = SystemClock.uptimeMillis()
        react(Mood.HAPPY, 1500)
        return true
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        lastTouch = SystemClock.uptimeMillis()
        if (mood == Mood.SLEEPY) react(Mood.SURPRISED, 800)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                touching = true
                targetX = ((e.x - width / 2f) / (width / 2f)).coerceIn(-1f, 1f)
                targetY = ((e.y - height / 2f) / (height / 2f)).coerceIn(-1f, 1f)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touching = false
        }
        gestures.onTouchEvent(e)
        return true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val r = min(w, h) * 0.3f
        zPaint.textSize = min(w, h) * 0.08f
        glowPaint.shader = RadialGradient(
            0f, 0f, r,
            intArrayOf(Color.argb(110, 92, 225, 230), Color.argb(35, 92, 225, 230), Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
    }

    private fun update(now: Long, dt: Float) {
        if (now - lastTouch > SLEEP_AFTER_MS) mood = Mood.SLEEPY
        else if (now > moodUntil) mood = Mood.NEUTRAL

        if (!touching && now > nextGlance) {
            nextGlance = now + Random.nextLong(2500, 7000)
            val center = Random.nextFloat() < 0.35f
            targetX = if (center) 0f else Random.nextFloat() - 0.5f
            targetY = if (center) 0f else (Random.nextFloat() - 0.5f) * 0.6f
        }
        val k = 1f - exp(-dt * 8f)
        lookX += (targetX - lookX) * k
        lookY += (targetY - lookY) * k
        val wantOpen = when (mood) { Mood.SLEEPY -> 0.2f; Mood.SURPRISED -> 1.2f; else -> 1f }
        open += (wantOpen - open) * k

        if (blinkStart < 0 && now > nextBlink && mood != Mood.HAPPY) blinkStart = now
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
        val t = now / 1000f
        // Slow drift (periods of about 2-3 minutes) so the OLED doesn't burn in.
        val cx = width / 2f + sin(t / 23f) * s * 0.04f + lookX * s * 0.06f
        val cy = height / 2f + sin(t / 31f) * s * 0.03f + lookY * s * 0.04f

        val ew = s * 0.2f * (if (mood == Mood.SURPRISED) 1.1f else 1f)
        val eh = max(s * 0.28f * open * blinkFactor(now), s * 0.02f)
        glowPaint.alpha = (205 + 50 * sin(t * 1.6f)).toInt()

        for (side in floatArrayOf(-1f, 1f)) {
            val ex = cx + side * s * 0.22f
            val ey = cy - s * 0.06f
            c.save()
            c.translate(ex, ey)
            c.drawCircle(0f, 0f, s * 0.3f, glowPaint)
            c.restore()
            if (mood == Mood.HAPPY) {
                linePaint.strokeWidth = s * 0.05f
                rect.set(ex - ew / 2, ey - ew * 0.3f, ex + ew / 2, ey + ew * 0.7f)
                c.drawArc(rect, 200f, 140f, false, linePaint)
            } else {
                rect.set(ex - ew / 2, ey - eh / 2, ex + ew / 2, ey + eh / 2)
                val r = min(ew, eh) * 0.45f
                c.drawRoundRect(rect, r, r, eyePaint)
            }
        }

        val my = cy + s * 0.2f
        mouthPaint.strokeWidth = s * 0.02f
        when (mood) {
            Mood.HAPPY -> {
                rect.set(cx - s * 0.07f, my - s * 0.07f, cx + s * 0.07f, my + s * 0.03f)
                c.drawArc(rect, 20f, 140f, false, mouthPaint)
            }
            Mood.SURPRISED -> c.drawCircle(cx, my, s * 0.03f, mouthPaint)
            Mood.SLEEPY -> {
                c.drawLine(cx - s * 0.025f, my, cx + s * 0.025f, my, mouthPaint)
                c.drawText("z", cx + s * 0.4f, cy - s * 0.2f - (t % 2f) * s * 0.04f, zPaint)
            }
            Mood.NEUTRAL -> c.drawLine(cx - s * 0.045f, my, cx + s * 0.045f, my, mouthPaint)
        }

        // Mic test readout; it drifts with the face too.
        if (micStatus.isNotEmpty()) {
            val x = cx - s * 0.15f
            val y = cy + s * 0.38f
            c.drawText(micStatus, x, y, textPaint)
            c.drawRect(x, y + s * 0.015f, x + s * 0.3f * (micLevel * 10f).coerceIn(0f, 1f), y + s * 0.022f, textPaint)
        }

        postInvalidateOnAnimation()
    }

    private companion object {
        const val SLEEP_AFTER_MS = 2 * 60 * 1000L
        const val BLINK_MS = 180L
    }
}
