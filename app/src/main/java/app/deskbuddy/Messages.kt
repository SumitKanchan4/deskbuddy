package app.deskbuddy

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Parcelable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/** Who wrote, when, and in which app, if Kubo knows its name. Never what: DeskBuddy doesn't look at the text at all. */
data class Message(val from: String, val at: Long, val app: String? = null)

/**
 * The people whose messages Kubo tells you about, picked by you from the names in your notifications, so it never needs
 * your contacts. Only the picked names are saved. Never logged. Main thread only.
 */
object Messages {
    private const val KEY_PEOPLE = "people"
    private const val SEEN_MAX = 50

    private val seen = LinkedHashSet<String>()
    private val burst = Burst()

    fun component(context: Context) = ComponentName(context, MessageListener::class.java)

    /** Whether you gave DeskBuddy notification access in Android's settings. */
    fun allowed(context: Context) =
        context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component(context))

    fun people(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY_PEOPLE, null).orEmpty().toSet()

    fun setPeople(context: Context, people: Set<String>) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY_PEOPLE, people).apply()

    /** The people you picked, then those who wrote lately. The second kind is only in memory. */
    fun choices(context: Context): List<String> = people(context).sorted().let { it + (seen.toList().asReversed() - it.toSet()) }

    fun saw(message: Message) {
        seen.remove(message.from) // the latest goes last
        seen.add(message.from)
        if (seen.size > SEEN_MAX) seen.remove(seen.first())
    }

    /** Kubo tells you if it's on the screen. If not, Android's own notification has to do. */
    fun arrived(context: Context, message: Message) {
        saw(message)
        val buddy = Buddy.onScreen ?: return
        if (message.from !in people(context) || !burst.isNew(message)) return
        Log.i("DeskBuddy", "someone important wrote")
        buddy.messageOn(message.app)
    }
}

/** Several messages in a row are told once, and so is one whose notification is only updated. */
internal class Burst {
    private val told = HashMap<String, Long>()

    fun isNew(message: Message): Boolean {
        val last = told[message.from]
        if (last != null && message.at - last < BURST_MS) return false
        told[message.from] = message.at
        return true
    }
}

/** Apps go by a name you'd say. Android hides the names of other apps from DeskBuddy, so any other is just "a message". */
private val APPS = mapOf(
    "com.whatsapp" to "WhatsApp", "com.whatsapp.w4b" to "WhatsApp", "com.google.android.gm" to "Gmail", "com.google.android.apps.messaging" to "SMS",
    "org.telegram.messenger" to "Telegram", "com.instagram.android" to "Instagram", "com.facebook.orca" to "Messenger", "org.thoughtcrime.securesms" to "Signal",
)

private const val BURST_MS = 2 * 60_000L

/** A name as an app gives it, fit to show, say and pick from a list; null if nothing is left of it. */
internal fun cleanName(name: CharSequence?): String? = name?.toString()?.take(200)
    ?.let { Feeling.unmarked(it).replace(PAUSE, " ").replace(Regex("[\\p{C}\\s]+"), " ").trim().take(40).trim() }?.ifEmpty { null }

/** Hears about notifications once you allow it in Android's settings. It takes the names out of messages and leaves everything else alone. */
class MessageListener : NotificationListenerService() {

    override fun onListenerConnected() {
        runCatching { activeNotifications.orEmpty() }.getOrDefault(emptyArray()).forEach { messageIn(it)?.let(Messages::saw) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        messageIn(sbn)?.let { Messages.arrived(this, it) }
    }

    /** Null for anything but a message or mail from one person to you. Groups don't count, because they write all day. */
    private fun messageIn(sbn: StatusBarNotification): Message? = runCatching { // another app made it, so anything may be in there
        val n = sbn.notification
        val extras = n.extras
        if (sbn.packageName == packageName || n.flags and Notification.FLAG_GROUP_SUMMARY != 0 ||
            extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)) return null
        val last = Notification.MessagingStyle.Message.getMessagesFromBundleArray(
            extras.getParcelableArray(Notification.EXTRA_MESSAGES, Parcelable::class.java)).lastOrNull()
        val name = when {
            last != null -> last.senderPerson?.name // null when you wrote it yourself
            n.category == Notification.CATEGORY_MESSAGE || n.category == Notification.CATEGORY_EMAIL -> extras.getCharSequence(Notification.EXTRA_TITLE)
            else -> null
        }
        cleanName(name)?.let { Message(it, last?.timestamp ?: if (n.`when` > 0) n.`when` else sbn.postTime, APPS[sbn.packageName]) }
    }.getOrNull()
}
