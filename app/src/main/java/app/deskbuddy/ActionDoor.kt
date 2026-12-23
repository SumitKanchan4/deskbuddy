package app.deskbuddy

import android.app.KeyguardManager
import android.content.Context

/**
 * The only way something Kubo heard becomes an action. It opens for a tap on the card that shows the whole [Proposal],
 * and only on an unlocked phone. A spoken "yes" isn't enough, because anyone in the room can say it. Main thread only.
 */
class ActionDoor(private val locked: () -> Boolean, private val act: (Proposal) -> Unit) {

    private var tapped: Proposal? = null

    /** Only for the card's own button. On a locked phone the tap waits here for your fingerprint or PIN. */
    fun tapped(proposal: Proposal) { tapped = proposal }

    /** Carries out what was tapped, once, and returns it. Null if nothing was tapped or the phone is locked. */
    fun open(): Proposal? {
        val proposal = tapped
        if (proposal == null || locked()) return null
        tapped = null
        act(proposal)
        return proposal
    }

    /** Forgets the tap. */
    fun close() { tapped = null }

    companion object {
        private var door: ActionDoor? = null

        /** One for the whole app, because the tap has to outlive the screen saver, which ends when you unlock the phone. */
        fun of(context: Context): ActionDoor = door ?: context.applicationContext.let { app ->
            ActionDoor({ app.getSystemService(KeyguardManager::class.java).isDeviceLocked }, { KeptItems.keep(app, it) })
        }.also { door = it }
    }
}
