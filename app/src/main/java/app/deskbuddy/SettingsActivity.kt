package app.deskbuddy

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Settings for Kubo, both as the app and as the screen saver. Also opens from the gear in Android's screen saver settings. */
class SettingsActivity : Activity() {

    private lateinit var modelsCard: View
    private lateinit var models: Row
    private lateinit var language: Row
    private lateinit var voice: Row
    private lateinit var mic: Row
    private lateinit var wake: Row
    private lateinit var stayOpen: Row
    private lateinit var talkFirst: Row
    private lateinit var place: Row
    private lateinit var calendar: Row
    private lateinit var news: Row
    private lateinit var stories: Row
    private lateinit var messages: Row
    private lateinit var people: Row
    private lateinit var notify: Row
    private lateinit var onTime: Row
    private lateinit var thinking: Row
    private lateinit var report: Row

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(40), dp(16), dp(32))
        }
        page.addView(label("$BUDDY_NAME settings", 32f, android.R.color.system_neutral1_50).apply { setPadding(dp(16), 0, dp(16), dp(4)) })
        page.addView(label("For $BUDDY_NAME in the app and as your screen saver", 15f, android.R.color.system_neutral2_200)
            .apply { setPadding(dp(16), 0, dp(16), dp(20)) })

        card(page, android.R.color.system_accent1_700).let {
            modelsCard = it
            models = Row(it, "") { if (Models.busy) Models.pause() else explainDownload() }
        }
        section(page, "Language and voice").let {
            language = Row(it, "Language") { pickLanguage() }
            voice = Row(it, "Voice")
        }
        section(page, "Listening").let {
            mic = Row(it, "Microphone") { if (Ears.allowed(this)) openAppSettings() else explainMic() }
            // Turning these on waits for a yes in their explanation.
            wake = Row(it, "Answer to “Suno $BUDDY_NAME”", "The microphone stays open while $BUDDY_NAME is on the screen", toggle = true) {
                if (Ears.wakePhraseOn(this)) setWakePhrase(false) else explainWakePhrase()
            }
            stayOpen = Row(it, "Keep listening after $BUDDY_NAME speaks", "For about six seconds, so you can go on talking", toggle = true) {
                if (Ears.staysOpen(this)) setStaysOpen(false) else explainStayOpen()
            }
        }
        section(page, "When you leave $BUDDY_NAME alone").let {
            talkFirst = Row(it, "Speaks first") { pickTalkFirst() }
        }
        section(page, "Your day").let {
            place = Row(it, "Weather") { if (Weather.allowed(this)) openAppSettings() else explainPlace() }
            calendar = Row(it, "Calendar") { if (Meetings.allowed(this)) openAppSettings() else explainCalendar() }
            news = Row(it, "News") { askNewsKey() }
            stories = Row(it, "Last news stories", "Open the stories $BUDDY_NAME told you about") { pickStory() }
        }
        section(page, "Messages").let {
            messages = Row(it, "Message alerts") { if (Messages.allowed(this)) openMessageAccess() else explainMessages() }
            people = Row(it, "Important people") { pickPeople() }
        }
        section(page, "Reminders and notes").let {
            Row(it, "Your reminders and notes", "See or delete what you saved. It stays on this phone.") { showKept() }
            notify = Row(it, "Notifications") { if (KeptItems.canNotify(this)) openNotificationSettings() else explainNotifications() }
            onTime = Row(it, "Reminders on time") { if (exactAlarms()) openExactAlarms() else explainExactAlarms() }
        }
        section(page, "Screen saver").let {
            Row(it, "Screen saver settings", "$BUDDY_NAME keeps you company while the phone charges. Choose DeskBuddy there, and set it to start while charging.") {
                startActivity(Intent(Settings.ACTION_DREAM_SETTINGS))
            }
            Row(it, "Night clock", "In a dark room on the charger, $BUDDY_NAME's eyes turn into the time. On a Pixel, Android puts its own clock there instead, " +
                "until you turn off Low light mode at the bottom of the screen saver settings.")
        }
        section(page, "Help and privacy").let {
            Row(it, "How to play with $BUDDY_NAME", "Touches, words and games $BUDDY_NAME understands") { showHowToPlay() }
            thinking = Row(it, "Thinking")
            Row(it, "Internet", "Used only for the weather, the news and the model download.")
            report = Row(it, "Report one of $BUDDY_NAME's replies", "Opens your email app with only that reply") { pickReply() }
            Row(it, "Open-source licences", "The software $BUDDY_NAME is made with") { startActivity(Intent(this, LicensesActivity::class.java)) }
        }
        // fitsSystemWindows keeps content clear of the status bar now that apps draw edge to edge.
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            setBackgroundColor(getColor(android.R.color.system_neutral1_900))
            addView(page)
        })
    }

    override fun onResume() {
        super.onResume()
        followDownload.run()
    }

    override fun onPause() {
        super.onPause()
        modelsCard.removeCallbacks(followDownload)
    }

    private val followDownload = object : Runnable {
        override fun run() {
            refresh()
            if (Models.busy) modelsCard.postDelayed(this, 1_000)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun label(text: String, size: Float, color: Int) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(getColor(color))
    }

    /** A rounded card in the phone's own colours. Its rows are parted by a thin gap. */
    private fun card(page: LinearLayout, color: Int = android.R.color.system_neutral1_800) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setColor(getColor(color)) }
        clipToOutline = true // keeps the rows' ripples inside the round corners
        dividerDrawable = GradientDrawable().apply { setSize(0, dp(2)); setColor(getColor(android.R.color.system_neutral1_900)) }
        showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        page.addView(this)
    }

    private fun section(page: LinearLayout, heading: String): LinearLayout {
        page.addView(label(heading, 14f, android.R.color.system_accent1_200).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(dp(16), dp(28), dp(16), dp(10))
            isAccessibilityHeading = true
        })
        return card(page)
    }

    /** One setting: its name, a line on how it stands, and a switch if it's on or off. Without [onClick] it only informs. */
    private inner class Row(card: LinearLayout, name: String, note: String = "", toggle: Boolean = false, onClick: (() -> Unit)? = null) {
        val title = label(name, 17f, android.R.color.system_neutral1_50)
        val summary = label(note, 14f, android.R.color.system_neutral2_200).apply { setPadding(0, dp(2), 0, 0) }
        val switch = if (!toggle) null else Switch(this@SettingsActivity).apply {
            // The whole row is the switch, so a tap anywhere asks first.
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val view = LinearLayout(this@SettingsActivity).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(64)
            setPadding(dp(20), dp(14), dp(20), dp(14))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(title)
                addView(summary)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            switch?.let {
                addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { marginStart = dp(16) })
                // Its thumb could be dragged over without the row's question, so the row takes its touches.
                it.setOnTouchListener { s, e -> e.offsetLocation(s.left.toFloat(), s.top.toFloat()); onTouchEvent(e) }
                accessibilityDelegate = object : View.AccessibilityDelegate() {
                    override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                        super.onInitializeAccessibilityNodeInfo(host, info)
                        info.className = Switch::class.java.name
                        info.isCheckable = true
                        info.isChecked = it.isChecked
                    }
                }
            }
            if (onClick != null) {
                background = getDrawable(TypedValue().also { theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true) }.resourceId)
                setOnClickListener { onClick() }
            }
            card.addView(this)
        }
    }

    private fun pickLanguage() {
        val all = BuddyLanguage.entries
        AlertDialog.Builder(this)
            .setTitle("$BUDDY_NAME's language")
            .setSingleChoiceItems(all.map { it.label }.toTypedArray(), all.indexOf(buddyLanguage(this))) { dialog, i ->
                setBuddyLanguage(this, all[i])
                refresh()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pickTalkFirst() {
        AlertDialog.Builder(this)
            .setTitle("When should $BUDDY_NAME speak first?")
            .setSingleChoiceItems(TALK_FIRST_CHOICES.map(::waitText).toTypedArray(), TALK_FIRST_CHOICES.indexOf(Buddy.talkFirstMinutes(this))) { dialog, i ->
                Buddy.setTalkFirstMinutes(this, TALK_FIRST_CHOICES[i])
                refresh()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun waitText(minutes: Int) = when (minutes) {
        0 -> "Never"
        60 -> "After an hour alone"
        else -> "After $minutes minutes alone"
    }

    /** Everything Kubo understands, behind one row so the settings stay short. */
    private fun showHowToPlay() {
        AlertDialog.Builder(this)
            .setTitle("Playing with $BUDDY_NAME")
            .setMessage(
                "• Tap: a smile\n" +
                    "• Double-tap: talk to $BUDDY_NAME. Say “start a focus timer”, “start a ten minute timer”, “stop the timer”, “what time is it?” or " +
                    "“be quiet”, in English, Hindi or Hinglish" + (if (Brain.installed(this)) ", or just ask something" else "") + "\n" +
                    "• Weather: ask “how's the weather?” or “will it rain tomorrow?”\n" +
                    "• News: say “aaj ki news sunao” for Hindi news, or “what's the news?” for Indian news in English\n" +
                    "• Meetings: ask “meri agli meeting kab hai?” or “kal koi meeting hai?”\n" +
                    "• Briefs: from 5 in the morning, once the room is lit and you touch, lift or talk to $BUDDY_NAME, it offers the day's weather, meetings, " +
                    "reminders and news. After 8 in the evening it offers tomorrow's. The microphone then opens for about six seconds, so just say “haan” to hear it. It asks only once, or say “aaj ka brief sunao” at any time\n" +
                    "• Fun: say “ek joke sunao”, “paheli sunao” or “shayari sunao”. Left alone by day, $BUDDY_NAME asks if you want one, and the " +
                    "microphone opens for about six seconds. Just say “haan” or “nahin”. How long it waits is under “Speaks first”\n" +
                    "• Quiz: say “quiz khelo” for five questions, and answer each one aloud. “Pata nahin” gets the answer, “phir se” the question again, “band karo” ends it\n" +
                    "• Going on: after the weather or your meetings ask “aur kal?”, after the news, a story or a joke say “ek aur”\n" +
                    "• Reminders and notes: say “remind me at six to call mom”, “remind me in twenty minutes”, “roz raat nau baje dawai yaad dilana” or “note this, buy milk”, then tap Save on the " +
                    "card. On a locked phone that takes your fingerprint or PIN. They stay on this phone\n" +
                    "• About you: say “mera naam Asha hai” or “yaad rakho, mujhe cricket pasand hai”, then tap Save. $BUDDY_NAME uses it when you chat, on this phone only. " +
                    "On a locked phone it uses only your name. Ask “mere baare mein kya yaad hai?”, and delete it with your notes\n" +
                    "• Birthdays and festivals: say “meri behen Asha ka janmdin paanch March ko hai”, then tap Save. $BUDDY_NAME tells you on the day and in the brief the evening before, " +
                    "without the name on a locked phone. It also wishes you on the big festivals\n" +
                    "• Mood: the more you talk and play, the happier $BUDDY_NAME gets, with a wider smile, more tricks, a dance and a warmer hello. After two or three quiet days it's its usual self again\n" +
                    "• Drag: $BUDDY_NAME's eyes follow your finger\n" +
                    "• Shake the phone: $BUDDY_NAME gets dizzy\n" +
                    "• Lay it face down: $BUDDY_NAME hushes\n" +
                    "• Two-finger tap: start or stop a 25-minute focus session, then a 5-minute break\n\n" +
                    "$BUDDY_NAME stays quiet during calls, Do Not Disturb and the meetings in your calendar. Ask it something then, and it answers on the screen. " +
                    "After “be quiet”, talk to $BUDDY_NAME to end the quiet."
            )
            .setPositiveButton("Close", null)
            .show()
    }

    /** 3 GB, so it starts only after a yes. */
    private fun explainDownload() {
        AlertDialog.Builder(this)
            .setTitle("Download $BUDDY_NAME's models")
            .setMessage(
                "$BUDDY_NAME speaks, hears and thinks with AI models that run on this phone. They are downloaded once, from DeskBuddy's " +
                    "page on GitHub: %.1f GB to go.\n\n".format((Models.total - Models.have(this)) / 1e9) +
                    "• Only over Wi-Fi, never mobile data.\n" +
                    "• Keep this screen open until it's done. If it stops, it goes on from the same place.\n" +
                    "• GitHub sees your internet address, as any website does. Nothing about you, and nothing you say, is sent."
            )
            .setPositiveButton("Download") { _, _ -> Models.download(this); followDownload.run() }
            .setNegativeButton("Not now", null)
            .show()
    }

    /** Says what the mic is for before Android asks. Only "Allow" goes on; leaving in any other way is a no. */
    private fun explainMic() {
        AlertDialog.Builder(this)
            .setTitle("$BUDDY_NAME and the microphone")
            .setMessage(
                "DeskBuddy uses the microphone so you can talk to $BUDDY_NAME.\n\n" +
                    "• It opens when you double-tap $BUDDY_NAME's face, and by itself when $BUDDY_NAME asks if you want your brief, or a joke when you've left it alone, and after each question of a quiz you started. It closes when you stop " +
                    "talking, or after about six seconds of silence. “Suno $BUDDY_NAME” and listening on after $BUDDY_NAME speaks are separate, and off until you turn them on.\n" +
                    "• Your words are turned into text on this phone, kept in memory for a few minutes so you can go on from them, and then forgotten, unless you tap Save " +
                    "on a reminder, a note or something about you. No sound is recorded, and nothing is sent anywhere.\n" +
                    "• Android shows a green dot whenever the microphone is on."
            )
            .setPositiveButton("Allow") { _, _ -> requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1) }
            .setNegativeButton("Not now", null)
            .show()
    }

    /** An always-open mic is a bigger step than a double-tap, so it gets its own explanation and its own yes. */
    private fun explainWakePhrase() {
        AlertDialog.Builder(this)
            .setTitle("Answer to “Suno $BUDDY_NAME”")
            .setMessage(
                "“Suno” is Hindi for “listen”. To hear “Suno $BUDDY_NAME”, the microphone stays open the whole time $BUDDY_NAME is on the screen.\n\n" +
                    "• Everything said nearby is turned into text on this phone, only to look for “Suno $BUDDY_NAME”, and " +
                    "forgotten at once. Nothing is recorded, saved or sent anywhere.\n" +
                    "• It closes during calls and the meetings in your calendar, while the phone lies face down, and when $BUDDY_NAME leaves the screen.\n" +
                    "• Android's green dot stays on all that time, and the phone uses more power.\n\n" +
                    "You can turn it off here at any time."
            )
            .setPositiveButton("Turn on") { _, _ -> setWakePhrase(true) }
            .setNegativeButton("Not now", null)
            .show()
    }

    private fun explainStayOpen() {
        AlertDialog.Builder(this)
            .setTitle("Listening on after $BUDDY_NAME speaks")
            .setMessage(
                "The microphone opens by itself for about six seconds, so you can go on talking without a double-tap or “Suno $BUDDY_NAME”.\n\n" +
                    "• After $BUDDY_NAME answers you. If you say nothing, it closes and the talk is over.\n" +
                    "• After $BUDDY_NAME speaks first, to tell you about a message or a joke. It may then hear others in the room, so it answers " +
                    "only what it surely understands, like “kiska hai?”, and forgets the rest at once.\n" +
                    "• After eight times in a row you have to call it again.\n" +
                    "• Speech is understood on this phone. No sound is recorded, and Android's green dot shows whenever the microphone is on.\n\n" +
                    "You can turn it off here at any time."
            )
            .setPositiveButton("Turn on") { _, _ -> setStaysOpen(true) }
            .setNegativeButton("Not now", null)
            .show()
    }

    private fun explainPlace() {
        AlertDialog.Builder(this)
            .setTitle("$BUDDY_NAME and your area")
            .setMessage(
                "To tell you the weather, $BUDDY_NAME needs to know roughly where you are.\n\n" +
                    "• DeskBuddy asks only for your approximate location, never the exact one, and rounds it to about 10 km before it leaves the phone.\n" +
                    "• It's looked up only when you ask about the weather, and DeskBuddy never saves it.\n" +
                    "• The rounded area goes to a weather service, Open-Meteo.com. It sees your internet address, as any website does, and says it " +
                    "deletes its logs after 90 days. Nothing you say, and nothing else about you, is sent."
            )
            .setPositiveButton("Allow") { _, _ -> requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 2) }
            .setNegativeButton("Not now", null)
            .show()
    }

    private fun explainCalendar() {
        AlertDialog.Builder(this)
            .setTitle("$BUDDY_NAME and your calendar")
            .setMessage(
                "With your calendar, $BUDDY_NAME keeps quiet during your meetings and tells you when the next one is.\n\n" +
                    "• $BUDDY_NAME only reads it, and never adds, changes or deletes anything.\n" +
                    "• It looks once a minute while it's on the screen, and at nothing further than eight days ahead. Your meetings stay in memory " +
                    "until $BUDDY_NAME leaves the screen, and are never saved or sent anywhere.\n" +
                    "• Anyone in the room can ask when your next meeting is. $BUDDY_NAME says what it's called only when the phone is unlocked."
            )
            .setPositiveButton("Allow") { _, _ -> requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), 3) }
            .setNegativeButton("Not now", null)
            .show()
    }

    /** Everyone brings their own key: Currents doesn't allow one inside an app. */
    private fun askNewsKey() {
        val pad = dp(24)
        val field = EditText(this).apply {
            hint = "Your Currents key"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("$BUDDY_NAME and the news")
            .setMessage(
                "The news comes from Currents. Make a free account at currentsapi.services, copy the API key from its dashboard, and paste it here.\n\n" +
                    "• The key stays on this phone and goes only to Currents, when you ask for the news.\n" +
                    "• Currents sees your key and your internet address. Nothing you say is sent."
            )
            .setView(LinearLayout(this).apply {
                setPadding(pad, 0, pad, 0)
                addView(field, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            })
            .setPositiveButton("Save") { _, _ ->
                val key = field.text.toString().trim()
                if (validNewsKey(key)) News.setKey(this, key)
                else Toast.makeText(this, "That doesn't look like a key, so nothing was changed.", Toast.LENGTH_LONG).show()
                refresh()
            }
            .setNegativeButton("Not now", null)
            .apply { if (News.key(context) != null) setNeutralButton("Remove the key") { _, _ -> News.setKey(context, null); refresh() } }
            .show()
    }

    private fun pickStory() {
        val stories = News.last
        AlertDialog.Builder(this)
            .setTitle("Powered by Currents News API")
            .setItems(stories.map { "${it.title}\n${it.publisher}\n" }.toTypedArray()) { _, i ->
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(stories[i].address))) }
                catch (e: ActivityNotFoundException) { Toast.makeText(this, "There's no browser on this phone.", Toast.LENGTH_LONG).show() }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun explainMessages() {
        AlertDialog.Builder(this)
            .setTitle("$BUDDY_NAME and your messages")
            .setMessage(
                "$BUDDY_NAME can tell you when someone important writes to you, for example on WhatsApp, by SMS or by mail. For that it needs " +
                    "notification access, which lets an app see every notification on this phone.\n\n" +
                    "• You choose the people. Only their names are saved, on this phone, and nothing is sent anywhere.\n" +
                    "• What they write stays in memory for ten minutes, so you can ask about it. Messages that may hold a code aren't kept at all.\n" +
                    "• $BUDDY_NAME first says only that a message came and in which app. Anyone in the room can then ask whose it is, but it reads the message " +
                    "only when the phone is unlocked.\n\n" +
                    "Turn it on in the page that opens next. If Android calls it a restricted setting, open Settings > Apps > DeskBuddy, tap the " +
                    "three dots and allow restricted settings first. You can turn it off on the same page at any time."
            )
            .setPositiveButton("Continue") { _, _ -> openMessageAccess() }
            .setNegativeButton("Not now", null)
            .show()
    }

    private fun pickPeople() {
        val names = Messages.choices(this)
        val picked = Messages.people(this).toMutableSet()
        val dialog = AlertDialog.Builder(this).setNegativeButton("Cancel", null)
        if (names.isEmpty()) dialog.setTitle("Nobody to choose yet").setMessage(
            "The people who write to you appear here after their next message. Groups don't."
        ) else dialog.setTitle("Whose messages matter?")
            .setMultiChoiceItems(names.toTypedArray(), BooleanArray(names.size) { names[it] in picked }) { _, i, on ->
                if (on) picked += names[i] else picked -= names[i]
            }
            .setPositiveButton("Save") { _, _ -> Messages.setPeople(this, picked); refresh() }
        dialog.show()
    }

    private fun showKept() {
        val all = KeptItems.all(this)
        val language = buddyLanguage(this)
        val dialog = AlertDialog.Builder(this).setNegativeButton("Close", null)
        if (all.isEmpty()) dialog.setTitle("Nothing saved").setMessage(
            "Say “remind me at six to call mom” “note this, buy milk” or “mera naam Asha hai” to $BUDDY_NAME, and tap Save on the card."
        ) else dialog.setTitle("Tap one to delete it").setItems(all.map { item ->
            if (item.aboutYou) "About you\n${item.text}" else item.time?.let { "${whenText(it, language, item.repeat)}\n${item.text}".trim() } ?: item.text
        }.toTypedArray()) { _, i -> confirmDelete(all[i]) }
        dialog.show()
    }

    private fun confirmDelete(item: Kept) {
        AlertDialog.Builder(this)
            .setTitle(if (item.aboutYou) "Forget this about you?" else if (item.at == null) "Delete this note?" else "Delete this reminder?")
            .setMessage(item.text)
            .setPositiveButton("Delete") { _, _ -> KeptItems.delete(this, item.id); showKept() }
            .setNegativeButton("Keep", null)
            .show()
    }

    /** Android's own page rather than its question, because that one stops coming up after two times no. */
    private fun explainNotifications() {
        AlertDialog.Builder(this)
            .setTitle("Reminders when $BUDDY_NAME isn't on the screen")
            .setMessage("$BUDDY_NAME says your reminders aloud while it's on the screen. The rest of the time it can only reach you with a " +
                "notification.\n\nThey are only for reminders you saved, never for anything else. Turn them on in the page that opens next.")
            .setPositiveButton("Continue") { _, _ -> openNotificationSettings() }
            .setNegativeButton("Not now", null)
            .show()
    }

    private fun explainExactAlarms() {
        AlertDialog.Builder(this)
            .setTitle("Reminders on time")
            .setMessage("To save power, Android may hold back a reminder, sometimes by an hour. If you allow " +
                "“Alarms & reminders” in the page that opens next, yours come on time.")
            .setPositiveButton("Continue") { _, _ -> openExactAlarms() }
            .setNegativeButton("Not now", null)
            .show()
    }

    private fun pickReply() {
        val replies = RecentReplies.all
        val dialog = AlertDialog.Builder(this).setNegativeButton("Cancel", null)
        if (replies.isEmpty()) dialog.setTitle("Nothing to report").setMessage(
            "$BUDDY_NAME's last few AI replies can be reported here. They are never saved, so they're gone once Android closes the app."
        ) else dialog.setTitle("Which reply was bad?").setItems(replies.toTypedArray()) { _, i -> confirmReport(replies[i]) }
        dialog.show()
    }

    /** Shows exactly what would be sent. The email app is the second confirmation: nothing goes out until you press send there. */
    private fun confirmReport(reply: String) {
        AlertDialog.Builder(this)
            .setTitle("Report this reply?")
            .setMessage("“$reply”\n\nThis opens your email app with only this reply in the message, not what you said. " +
                "It comes from your email address, and nothing is sent until you press send.")
            .setPositiveButton("Open email") { _, _ ->
                val mail = Uri.parse("mailto:$REPORT_EMAIL?subject=" + Uri.encode("$BUDDY_NAME reply report") + "&body=" + Uri.encode(reply))
                try { startActivity(Intent(Intent.ACTION_SENDTO, mail)) }
                catch (e: ActivityNotFoundException) { Toast.makeText(this, "There's no email app on this phone.", Toast.LENGTH_LONG).show() }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Where permissions that are already given can be taken back. */
    private fun openAppSettings() = startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))

    private fun openMessageAccess() = startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, Messages.component(this).flattenToString()))

    private fun openNotificationSettings() =
        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))

    private fun openExactAlarms() = startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))

    private fun exactAlarms() = getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun setWakePhrase(on: Boolean) {
        Ears.setWakePhrase(this, on)
        refresh()
    }

    private fun setStaysOpen(on: Boolean) {
        Ears.setStaysOpen(this, on)
        refresh()
    }

    private fun refresh() {
        val have = Models.have(this)
        modelsCard.visibility = if (Models.complete(this)) View.GONE else View.VISIBLE
        modelsCard.keepScreenOn = Models.busy
        models.title.text = if (Models.busy) "Pause the download" else if (have > 0) "Go on with the download" else "Download $BUDDY_NAME's models"
        models.summary.text = when {
            Models.busy -> "%.2f of %.2f GB. Keep this screen open.".format(have / 1e9, Models.total / 1e9)
            else -> Models.problem ?: "$BUDDY_NAME needs its models to speak, hear you and think."
        }
        language.summary.text = buddyLanguage(this).label
        voice.summary.text = if (KokoroVoice.installed(this)) "$BUDDY_NAME's own voice, made on this phone"
            else "Android's voice. $BUDDY_NAME's own voice isn't installed."

        val allowed = Ears.allowed(this)
        mic.summary.text = when {
            !Ears.installed(this) -> "The speech model isn't installed."
            !allowed -> "Off. Tap to let $BUDDY_NAME hear you. If Android doesn't ask, allow the microphone in Settings > Apps > DeskBuddy > Permissions."
            Ears.wakePhraseOn(this) -> "On, after a double-tap or “Suno $BUDDY_NAME”. Speech is understood on this phone."
            else -> "On, after a double-tap. Speech is understood on this phone."
        }
        wake.view.visibility = if (allowed && Ears.installed(this)) View.VISIBLE else View.GONE
        wake.switch?.isChecked = Ears.wakePhraseOn(this)
        stayOpen.view.visibility = wake.view.visibility
        stayOpen.switch?.isChecked = Ears.staysOpen(this)

        val wait = Buddy.talkFirstMinutes(this)
        talkFirst.summary.text = if (wait == 0) "Never. $BUDDY_NAME still plays its little tricks."
            else "${waitText(wait)}, from 8 in the morning to 10 at night, $BUDDY_NAME offers a joke, a riddle or a verse."

        place.summary.text = if (Weather.allowed(this)) "For your approximate area, from Open-Meteo.com."
            else "Off. Tap to let $BUDDY_NAME know your area. If Android doesn't ask, allow the location in Settings > Apps > DeskBuddy > Permissions."
        calendar.summary.text = if (Meetings.allowed(this)) "$BUDDY_NAME reads your meetings, and keeps quiet during those shorter than eight hours. " +
                "“Suno $BUDDY_NAME” rests then too, so double-tap instead."
            else "Off. Tap to let $BUDDY_NAME see your calendar. If Android doesn't ask, allow the calendar in Settings > Apps > DeskBuddy > Permissions."
        news.summary.text = if (News.key(this) != null) "Three headlines from Indian publishers through Currents, looked up when you ask. Tap to change or remove your key."
            else "Off. Tap to add your own free key."
        stories.view.visibility = if (News.last.isEmpty()) View.GONE else View.VISIBLE

        val seesMessages = Messages.allowed(this)
        val chosen = Messages.people(this).size
        messages.summary.text = when {
            !seesMessages -> "Off. Tap to let $BUDDY_NAME tell you when someone important writes."
            chosen == 0 -> "On, but you haven't chosen anyone yet."
            else -> "$BUDDY_NAME tells you when one of your important people writes. Ask “message kiska hai?” or “message kya hai?” within ten minutes to hear more. " +
                "Aloud from 8 in the morning to 10 at night, else only on the screen."
        }
        people.view.visibility = if (seesMessages) View.VISIBLE else View.GONE
        people.summary.text = if (chosen == 0) "Nobody chosen yet" else if (chosen == 1) "1 person" else "$chosen people"

        notify.summary.text = if (KeptItems.canNotify(this)) "On, only for reminders you saved"
            else "Off. Tap so reminders reach you when $BUDDY_NAME isn't on the screen."
        onTime.summary.text = if (exactAlarms()) "On. Your reminders come on time."
            else "Off. Android may hold back a reminder, sometimes by an hour."

        val thinks = Brain.installed(this)
        thinking.summary.text = if (thinks) "An AI model on this phone (Gemma). Its answers can be wrong, so check anything important."
            else "The AI model isn't installed, so $BUDDY_NAME knows only its commands."
        report.view.visibility = if (thinks) View.VISIBLE else View.GONE
    }

    private companion object {
        /** Where reports go. Public, so never a personal address. Must be set before any release. */
        const val REPORT_EMAIL = ""

        /** Minutes alone before Kubo speaks first; 0 is never. */
        val TALK_FIRST_CHOICES = listOf(0, 15, 30, 60)
    }
}
