package app.deskbuddy

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Shows exactly what Kubo is about to keep. Nothing is kept until you tap Save here. */
class CardView(context: Context) : LinearLayout(ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault)) {

    private val heading = TextView(this.context).apply { textSize = 16f; setTextColor(GLOW) }
    private val what = TextView(this.context).apply { textSize = 22f; setTextColor(Color.WHITE) }
    private val cancel = button()
    // No filterTouchesWhenObscured: the Pixel keeps an invisible window over every screen saver, so it drops every tap.
    private val save = button()

    init {
        val pad = (20 * resources.displayMetrics.density).toInt()
        orientation = VERTICAL
        setPadding(pad, pad, pad, pad / 2)
        background = GradientDrawable().apply { setColor(0xFF10282B.toInt()); cornerRadius = pad.toFloat() }
        isClickable = true // a tap beside the buttons isn't for the face behind it
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        addView(heading)
        addView(what)
        addView(LinearLayout(this.context).apply { gravity = Gravity.END; addView(cancel); addView(save) })
        visibility = GONE
    }

    private fun button() = Button(context, null, android.R.attr.borderlessButtonStyle).apply { textSize = 18f; setTextColor(GLOW); isAllCaps = false }

    fun show(proposal: Proposal, language: BuddyLanguage, onSave: () -> Unit) {
        val lines = Lines.of(language)
        heading.text = if (proposal.aboutYou) lines.aboutWord else if (proposal.at == null) lines.noteWord else "${lines.reminderWord}: ${whenText(proposal.at, language, proposal.repeat)}"
        what.text = proposal.text
        what.visibility = if (proposal.text.isEmpty()) View.GONE else View.VISIBLE
        cancel.text = lines.cancelWord
        cancel.setOnClickListener { visibility = GONE }
        save.text = lines.saveWord
        save.setOnClickListener { visibility = GONE; onSave() }
        visibility = VISIBLE
    }

    private companion object {
        const val GLOW = 0xFF5CE1E6.toInt()
    }
}
