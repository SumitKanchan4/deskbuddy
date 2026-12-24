package app.deskbuddy

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * After a tap on Kubo's card on a locked phone: asks for your fingerprint or PIN, then lets the tap through the [ActionDoor].
 * Also after you ask what a message says, to read it once the phone is unlocked.
 * It shows nothing itself. Leaving without unlocking saves and reads nothing.
 */
class UnlockActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        getSystemService(KeyguardManager::class.java).requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = letThrough(TRIES)
            override fun onDismissError() = letThrough(1) // also when the phone was unlocked just before; the door checks
            override fun onDismissCancelled() {
                Log.i("DeskBuddy", "unlocking given up")
                finish()
            }
        })
    }

    /** Android can call the phone locked for a moment after you unlock it. */
    private fun letThrough(tries: Int) {
        val lines = Lines.of(buddyLanguage(this))
        val words = if (!intent.getBooleanExtra(READ, false)) ActionDoor.of(this).open()?.let { lines.kept(it, KeptItems.canNotify(this)) }
            else if (getSystemService(KeyguardManager::class.java).isDeviceLocked) null else lines.read(Messages.recent())
        Log.i("DeskBuddy", "unlocked, done ${words != null}, $tries tries left")
        if (words != null) {
            // Unlocking ended the screen saver, so Kubo goes on in the app.
            Buddy.firstWords = words
            startActivity(Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } else if (tries > 1) {
            handler.postDelayed({ letThrough(tries - 1) }, 200)
            return
        }
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        ActionDoor.of(this).close()
        super.onDestroy()
    }

    companion object {
        private const val TRIES = 15 // 3 seconds
        private const val READ = "read"

        /** Unlocks the phone to read the messages. */
        fun toRead(context: Context): Intent =
            Intent(context, UnlockActivity::class.java).putExtra(READ, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
