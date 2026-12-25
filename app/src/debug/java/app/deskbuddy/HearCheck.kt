package app.deskbuddy

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Lets Kubo "hear" a line without anyone speaking, while it's on the screen. Debug builds only, and only over adb.
 * adb shell am broadcast -n app.deskbuddy/.HearCheck --es text "'दो मिनट में चाय की याद दिलाना'"
 * Or lets that many minutes pass without anyone there: --ei alone 30
 * Or shows a trick: --es antic WINK
 * Or pretends that someone important wrote: --es wrote WhatsApp
 */
class HearCheck : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val buddy = Buddy.onScreen
        val alone = intent.getIntExtra("alone", 0)
        val app = intent.getStringExtra("wrote")
        val antic = intent.getStringExtra("antic")
        if (antic != null) buddy?.play(Antic.valueOf(antic)) else if (app != null) buddy?.messageOn(app) else if (alone > 0) buddy?.leaveAlone(alone * 60_000L) else buddy?.onHeard(intent.getStringExtra("text"))
        resultData = if (buddy == null) "Kubo isn't on the screen" else "done"
    }
}
