package app.deskbuddy

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout

/** Kubo as an app: the same Kubo as the screen saver, plus a way to the settings. */
class MainActivity : Activity() {

    private lateinit var buddy: Buddy
    private var hello = true
    private var setUp = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buddy = Buddy(this) { faceDown ->
            window.attributes = window.attributes.apply {
                screenBrightness = if (faceDown) 0f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
        val dp = resources.displayMetrics.density
        val gear = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            text = "\u2699\uFE0E" // a gear, drawn as text rather than as an emoji
            textSize = 24f
            setTextColor(Color.GRAY)
            contentDescription = "Settings"
            setOnClickListener { openSettings() }
        }
        val size = (56 * dp).toInt()
        setContentView(FrameLayout(this).apply {
            addView(buddy.face)
            addView(gear, FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.END).apply {
                topMargin = (16 * dp).toInt(); marginEnd = topMargin
            })
        })
        window.insetsController?.apply {
            hide(WindowInsets.Type.systemBars())
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setUp = savedInstanceState == null && !Models.complete(this)
    }

    private fun openSettings() = startActivity(Intent(this, SettingsActivity::class.java))

    // Paused, not stopped: the screen saver starts its own Kubo on top of this one, and the models don't fit twice.
    override fun onResume() {
        super.onResume()
        if (setUp) { // there's a download to start and a microphone to allow; going back from there leads to Kubo
            setUp = false
            return openSettings()
        }
        buddy.start(hello)
        hello = false
    }

    override fun onPause() {
        buddy.stop()
        super.onPause()
    }
}
