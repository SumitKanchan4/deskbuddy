package app.deskbuddy

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * After a tap on Kubo's card on a locked phone: asks for your fingerprint or PIN, then lets the tap through the [ActionDoor].
 * It shows nothing itself. Leaving without unlocking saves nothing.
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
        val saved = ActionDoor.of(this).open()
        Log.i("DeskBuddy", "unlocked, saved ${saved != null}, $tries tries left")
        if (saved != null) {
            // Unlocking ended the screen saver, so Kubo confirms it in the app.
            Buddy.firstWords = Lines.of(buddyLanguage(this)).kept(saved, KeptItems.canNotify(this))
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

    private companion object {
        const val TRIES = 15 // 3 seconds
    }
}
