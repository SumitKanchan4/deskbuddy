package app.deskbuddy

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Setup screen: a shortcut to the screen saver settings, plus the mic test permission in debug builds. */
class MainActivity : Activity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        status = TextView(this).apply { textSize = 18f }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            addView(status)
            if (BuildConfig.DEBUG) addView(Button(context).apply {
                text = "Allow microphone (mic test)"
                setOnClickListener { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1) }
            })
            addView(Button(context).apply {
                text = "Open screen saver settings"
                setOnClickListener { startActivity(Intent(Settings.ACTION_DREAM_SETTINGS)) }
            })
        }
        // fitsSystemWindows keeps content clear of the status bar now that apps draw edge to edge.
        setContentView(FrameLayout(this).apply { fitsSystemWindows = true; addView(column) })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun refresh() {
        var text = "$BUDDY_NAME keeps you company as your screen saver while the phone charges.\n\n" +
            "Choose DeskBuddy in screen saver settings and set it to start while charging.\n"
        if (BuildConfig.DEBUG) {
            val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            text += "\nMic test (debug builds only): ${if (mic) "allowed" else "not allowed yet"}\n"
        }
        status.text = text
    }
}
