package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagesTest {

    @Test
    fun tellsABurstOnlyOnce() {
        val burst = Burst()
        assertTrue(burst.isNew(Message("Priya", 1_000_000)))
        assertFalse("the same one, updated", burst.isNew(Message("Priya", 1_000_000)))
        assertFalse(burst.isNew(Message("Priya", 1_060_000)))
        assertTrue("someone else", burst.isNew(Message("Rahul", 1_060_000)))
        assertTrue(burst.isNew(Message("Priya", 1_120_000)))
        assertFalse("an older one", burst.isNew(Message("Priya", 1_060_000)))
    }

    @Test
    fun cleansNames() {
        assertEquals("Priya Sharma", cleanName("  Priya\n Sharma\u202E "))
        assertEquals("माँ", cleanName("माँ"))
        assertEquals("A B", cleanName("${Feeling.ANGRY.mark}A${PAUSE}B"))
        assertEquals(40, cleanName("x".repeat(5000))!!.length)
        for (nothing in listOf(null, "", " \n", PAUSE)) assertNull(cleanName(nothing))
    }

    @Test
    fun saysOnlyWhereAMessageCame() {
        fun said(vararg apps: String?) = BuddyLanguage.entries.map { Lines.of(it).wrote(apps.toList()) }
        assertEquals(listOf("सुनिए! WhatsApp पर एक संदेश आया है।", "सुनिए! WhatsApp पर एक message आया है।", "Hey! You have a message on WhatsApp."), said("WhatsApp"))
        assertEquals("सुनिए! WhatsApp और Gmail पर 3 messages आए हैं।", said("WhatsApp", "Gmail", "WhatsApp")[1])
        assertEquals("Hey! You have 2 messages on WhatsApp.", said("WhatsApp", "WhatsApp")[2])
        assertEquals(listOf("सुनिए! एक संदेश आया है।", "सुनिए! एक message आया है।", "Hey! You have a message."), said(null))
        assertEquals("Hey! You have 2 messages.", said("WhatsApp", null)[2])
    }

    @Test
    fun hearsQuestionsAboutMessages() {
        fun check(ask: MessageAsk?, recent: Boolean, vararg heard: String) { for (t in heard) assertEquals(t, ask, asksMessages(t, recent)) }
        for (recent in listOf(true, false)) {
            check(MessageAsk.WHO, recent, "मैसेज किसका है", "किसका मैसेज आया है", "मेसेज किसने भेजा है", "यह मैसेज किसका है बताओ", "हू सेंट द मैसेज", "संदेश किसका है")
            check(MessageAsk.WHAT, recent, "मैसेज क्या है", "मैसेज पढ़ो", "मैसेज में क्या लिखा है", "मेसिज सुनाओ", "रीड द मैसेज", "वॉट इज़ द मैसेज", "और फिर मैसेज क्या है")
            check(MessageAsk.ANY, recent, "कोई मैसेज आया है क्या", "एनी मैसेजेस")
            check(null, recent, "मम्मी को मैसेज भेज दो", "मैसेज का मतलब क्या है", "आज मौसम कैसा है", "भारत के प्रधानमंत्री कौन हैं", "एक कहानी सुनाओ", "आज की न्यूज़ क्या है")
        }
        check(MessageAsk.WHO, true, "किसका है", "किसने भेजा", "हू सेंट इट")
        check(MessageAsk.WHAT, true, "क्या लिखा है", "पढ़ो", "पढ़ कर सुनाओ", "उसमें क्या है")
        check(null, false, "किसका है", "क्या लिखा है", "पढ़ो")
        check(null, true, "रामायण में राम ने रावण के बारे में क्या कहा था")
    }

    @Test
    fun neverKeepsACode() {
        for (t in listOf("123456 is your OTP", "Your code is 4821", "G-938 271 is your Google verification code", "आपका कोड १२३४ है", "OTP: 9 9 1 2", "Card 4111 1111 1111 1111",
            "CVV 123", null, "", " 📷 ")) assertNull("$t", cleanMessage(t))
    }

    @Test
    fun keepsOrdinaryMessages() {
        assertEquals("शाम को आ रही हूँ 🙂", cleanMessage("शाम को\nआ रही हूँ 🙂"))
        assertEquals("Look (link) at 7:30, 1500 rupees", cleanMessage("Look https://example.com/a?b=123456789 at 7:30, 1500 rupees"))
        assertEquals("A B", cleanMessage("${Feeling.ANGRY.mark}A${PAUSE}B"))
        assertTrue(cleanMessage("word ".repeat(400))!!.length <= 301)
    }

    @Test
    fun answersWhoAndWhat() {
        val messages = listOf(Message("Priya", 1, "WhatsApp", "One"), Message("Rahul", 2, "SMS", null), Message("Priya", 3, "WhatsApp", "Two"))
        val l = Lines.HINGLISH
        assertEquals("Priya का message है।", l.whose(messages.take(1)))
        assertEquals("Priya और Rahul के messages हैं।", l.whose(messages))
        assertEquals("Priya ने लिखा है: One${PAUSE}Rahul का message आप phone पर ही देख लीजिए।${PAUSE}Priya ने लिखा है: Two", l.read(messages))
        for (language in BuddyLanguage.entries) Lines.of(language).let { assertEquals(it.noMessages, it.read(emptyList())); assertEquals(it.noMessages, it.whose(emptyList())) }
    }

    @Test
    fun staysQuietAtNightAndWhenAsked() {
        val day = Signals(hour = 8)
        assertTrue(canAnnounce(day) && canAnnounce(day.copy(hour = 21)) && canAnnounce(day.copy(focus = FocusPhase.FOCUS)))
        for (s in listOf(day.copy(hour = 7), day.copy(hour = 22), day.copy(hour = 3), day.copy(dnd = true), day.copy(hushed = true), day.copy(inCall = true)))
            assertFalse("$s", canAnnounce(s))
    }
}
