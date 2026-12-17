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

/** Setup screen: mic permission and a shortcut to the screen saver settings. */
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
            addView(Button(context).apply {
                text = "Allow microphone"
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
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        status.text = "$BUDDY_NAME keeps you company as your screen saver while the phone charges.\n\n" +
            "Choose DeskBuddy in screen saver settings and set it to start while charging.\n\n" +
            "Microphone: ${if (mic) "allowed (used only for the on-device mic test)" else "not allowed yet"}\n"
    }
}
