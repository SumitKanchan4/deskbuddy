package app.deskbuddy

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.LinearLayout
import android.widget.TextView

/** Setup screen: Wall-E's language, a shortcut to the screen saver settings, and the mic test permission in debug builds. */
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
            addView(TextView(context).apply {
                text = "\n$BUDDY_NAME's language (from the next time the screen saver starts):"
                textSize = 18f
            })
            addView(RadioGroup(context).apply {
                val current = buddyLanguage(context)
                for (language in BuddyLanguage.entries) addView(RadioButton(context).apply {
                    id = View.generateViewId()
                    text = language.label
                    textSize = 18f
                    isChecked = language == current
                    setOnCheckedChangeListener { _, checked -> if (checked) setBuddyLanguage(context, language) }
                })
            })
            if (BuildConfig.DEBUG) addView(Button(context).apply {
                text = "Allow microphone (mic test)"
                setOnClickListener { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1) }
            })
            addView(Button(context).apply {
                text = "Open screen saver settings"
                setOnClickListener { startActivity(Intent(Settings.ACTION_DREAM_SETTINGS)) }
            })
            addView(Button(context).apply {
                text = "Open-source licences"
                setOnClickListener { startActivity(Intent(context, LicensesActivity::class.java)) }
            })
        }
        // The help text can outgrow small screens. fitsSystemWindows keeps content clear of the status bar now that apps draw edge to edge.
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(column) })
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
            "Choose DeskBuddy in screen saver settings and set it to start while charging.\n\n" +
            "Playing with $BUDDY_NAME:\n" +
            "• Tap: a smile\n" +
            "• Double-tap: a surprise\n" +
            "• Drag: $BUDDY_NAME's eyes follow your finger\n" +
            "• Shake the phone: $BUDDY_NAME gets dizzy\n" +
            "• Lay it face down: $BUDDY_NAME hushes\n" +
            "• Two-finger tap: start or stop a 25-minute focus session, then a 5-minute break\n\n" +
            "$BUDDY_NAME stays quiet during calls and Do Not Disturb.\n\n" +
            "Voice: " + if (KokoroVoice.installed(this)) "$BUDDY_NAME's own voice, made on this phone.\n"
            else "Android's voice ($BUDDY_NAME's own voice isn't installed).\n"
        if (BuildConfig.DEBUG) {
            val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            text += "\nMic test (debug builds only): ${if (mic) "allowed" else "not allowed yet"}\n"
        }
        status.text = text
    }
}
