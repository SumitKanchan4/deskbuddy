package app.deskbuddy

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Lets Kubo "hear" a line without anyone speaking, while it's on the screen. Debug builds only, and only over adb.
 * adb shell am broadcast -n app.deskbuddy/.HearCheck --es text "'दो मिनट में चाय की याद दिलाना'"
 */
class HearCheck : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        resultData = if (Buddy.onScreen?.onHeard(intent.getStringExtra("text")) == null) "Kubo isn't on the screen" else "heard"
    }
}
