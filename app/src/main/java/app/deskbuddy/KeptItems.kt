package app.deskbuddy

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/** A reminder for [at] (wall clock ms), the next time if it [repeat]s, or a note if that's null. */
data class Kept(val id: String, val text: String, val at: Long?, val repeat: Repeat? = null) {
    /** Something about you rather than a note. The id says so, and also when it was kept. */
    val aboutYou get() = id.startsWith(ABOUT_YOU)

    val time get() = at?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()) }
}

private const val ABOUT_YOU = "me" // no UUID starts with an m

/** How a reminder or note is stored under its id: "1766147400000|दवाई", "1766147400000D|दवाई" every day, or "|दूध लाना है" for a note. */
internal fun stored(text: String, at: Long?, repeat: Repeat? = null) = "${at ?: ""}${repeat?.name?.first() ?: ""}|$text"
internal fun kept(id: String, stored: String): Kept {
    val head = stored.substringBefore('|')
    val repeat = Repeat.entries.find { head.endsWith(it.name.first()) }
    return Kept(id, stored.substringAfter('|'), (if (repeat == null) head else head.dropLast(1)).toLongOrNull(), repeat)
}

/** "Sat 19 Dec, 6:00 PM", with the day always there, so a wrong one is seen on the card. "Every day, 6:00 PM" if it [repeat]s. */
fun whenText(at: LocalDateTime, language: BuddyLanguage, repeat: Repeat? = null): String =
    DateTimeFormatter.ofPattern(when (repeat) {
        null -> "EEE d MMM"
        Repeat.DAILY -> if (language == BuddyLanguage.HINDI) "'हर रोज़'" else "'Every day'"
        Repeat.WEEKLY -> if (language == BuddyLanguage.HINDI) "'हर' EEEE" else "'Every' EEEE"
    } + ", h:mm a", if (language == BuddyLanguage.HINDI) Locale.forLanguageTag("hi-IN") else Locale.ENGLISH).format(at)

/**
 * Your notes and reminders, in the app's private storage: a reminder until it's due, a note until you delete it.
 * What Kubo hears gets in only through the [ActionDoor]. Never logged. Main thread only.
 */
object KeptItems {
    private const val CHANNEL = "reminders"

    private fun store(context: Context) = context.getSharedPreferences("kept", Context.MODE_PRIVATE)

    /** Reminders first, the next one on top. */
    fun all(context: Context): List<Kept> =
        store(context).all.map { (id, value) -> kept(id, value as String) }.sortedBy { it.at ?: Long.MAX_VALUE }

    /** What you told Kubo about yourself, the newest first. */
    fun aboutYou(context: Context) = all(context).filter { it.aboutYou }.sortedByDescending { it.id }.map { it.text }

    /** The first word of your name, if you told Kubo. */
    fun yourName(context: Context) = aboutYou(context).firstNotNullOfOrNull(::nameIn)?.substringBefore(' ')

    /** Reminders whose time has come. */
    fun due(context: Context) = System.currentTimeMillis().let { now -> all(context).filter { it.at != null && it.at <= now } }

    fun keep(context: Context, proposal: Proposal) {
        val at = proposal.at?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
        val id = if (proposal.aboutYou) "$ABOUT_YOU${System.currentTimeMillis()}" else UUID.randomUUID().toString()
        val edit = store(context).edit()
        if (proposal.aboutYou && nameIn(proposal.text) != null) all(context).filter { it.aboutYou && nameIn(it.text) != null }.forEach { edit.remove(it.id) } // you have one name
        edit.putString(id, stored(proposal.text, at, proposal.repeat)).apply()
        catchUp(context)
    }

    fun delete(context: Context, id: String) {
        store(context).edit().remove(id).apply()
        setAlarm(context)
    }

    /** You've been told of [reminder]: it goes, or waits for its next time. */
    fun done(context: Context, reminder: Kept) {
        val next = nextAfter(LocalDateTime.now(), reminder.time ?: return, reminder.repeat ?: return delete(context, reminder.id))
        store(context).edit().putString(reminder.id, stored(reminder.text, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), reminder.repeat)).apply()
        setAlarm(context)
    }

    /**
     * Notifies you of everything that's due, unless Kubo is on the screen to say it, and sets the alarm for the next one.
     * A reminder that can't be shown stays, and Kubo says it when it's next on the screen.
     */
    fun catchUp(context: Context) {
        if (Buddy.onScreen == null) for (reminder in due(context)) if (notify(context, reminder, silent = false)) done(context, reminder)
        setAlarm(context)
    }

    /** One alarm, for the next reminder. Without the exact-alarm permission Android may hold it back by up to an hour. */
    private fun setAlarm(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val ring = PendingIntent.getBroadcast(context, 0, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
        val now = System.currentTimeMillis()
        val next = all(context).mapNotNull { it.at }.filter { it > now }.minOrNull() ?: return alarms.cancel(ring)
        if (alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, ring)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, ring)
    }

    private fun channel(context: Context): NotificationManager = context.getSystemService(NotificationManager::class.java).apply {
        createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH))
    }

    fun canNotify(context: Context) = channel(context).run {
        areNotificationsEnabled() && getNotificationChannel(CHANNEL).importance != NotificationManager.IMPORTANCE_NONE
    }

    /** Shows [reminder] as a notification, without a sound if [silent]. False if you haven't allowed notifications. */
    fun notify(context: Context, reminder: Kept, silent: Boolean): Boolean {
        if (!canNotify(context)) return false
        val lines = Lines.of(buddyLanguage(context))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(reminder.text.ifEmpty { lines.reminderWord })
            .setStyle(Notification.BigTextStyle())
            .setCategory(Notification.CATEGORY_REMINDER)
            .setWhen(reminder.at ?: 0).setShowWhen(true)
            .setContentIntent(open).setAutoCancel(true)
        // Only the summary of a group makes a sound, and this group has none.
        if (silent) notification.setGroup("said aloud").setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)
        channel(context).notify(reminder.id, 0, notification.build())
        return true
    }
}

/** Wakes up for the next reminder, and sets its alarm again after a restart, an update or a change of the alarm permission. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.i("DeskBuddy", "reminders: ${intent.action ?: "alarm"}")
        KeptItems.catchUp(context)
    }
}
