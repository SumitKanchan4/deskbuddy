package app.deskbuddy

import android.service.dreams.DreamService

/** Kubo as the screen saver. */
class BuddyDream : DreamService() {

    private lateinit var buddy: Buddy

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = true // touches go to Kubo instead of ending the dream
        isFullscreen = true
        buddy = Buddy(this) { faceDown -> isScreenBright = !faceDown }
        setContentView(buddy.view)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        buddy.start(hello = true)
    }

    override fun onDreamingStopped() {
        buddy.stop()
        super.onDreamingStopped()
    }
}
