package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Test

/** The texts are what the Hindi speech model really wrote: live speech from spike S4, and Indian English PC voices. */
class CommandsTest {

    private fun check(command: Command?, vararg heard: String) {
        for (text in heard) assertEquals(text, command, parseCommand(text))
    }

    @Test
    fun startsFocus() = check(
        Command.FOCUS_START,
        "स्टार्ट अ फोकस टाइमर", "टाइमर शुरू करो", "पे फ़ोकस टाइमर स्टार्ट करो", "स्टार्ट अ फ़ोकस टाइमा", "स्टारट थ फोकस टाइमा",
        "स्टार्ट फ़ोकस", "फ़ोकस टाइमरस शुरू करो", "पच्चीस मिनट का टाइमर लगा डू", "चलो ध्यान लगाते हैं",
    )

    @Test
    fun stopsFocus() = check(
        Command.FOCUS_STOP,
        "स्टॉप द टाइमर", "टाइमर बंद करो", "टाइमर बंद करूो", "टाइमर स्टॉप कर दो", "स्टॉप द फ़ोकस टाइमा", "स्टॉप फ़ोकस", "फ़ोकस बैंड करो",
    )

    @Test
    fun tellsTheTime() = check(
        Command.TIME,
        "वॉट टाइम विजिट", "टाइम इज़िट", "कितने बजे हैं", "वॉट टाइम इज़ इट", "व्हेट टाइम इस इट", "वॉट्स द टाइम", "टेल मी द टाइम",
        "चेल मी द टाइम", "टाइम क्या हुआ है", "कितनी बाज़े है", "क्या समय हुआ है",
    )

    @Test
    fun hushes() = check(
        Command.HUSH,
        "पिप थोड़ा क्वाइट रहो", "थोड़ा क्वाइट रहो", "बी क्वाइट", "बीक्वाइट", "स्टॉप टॉकिंग", "चुप हो जाओ", "शांत रहो", "होश", "मत बोलो",
    )

    @Test
    fun leavesTheRestAlone() = check(
        null,
        "", "हाउ मच टाइम इज लेफ्ट", "कितना समय बचा है", "टाइम कितना बचा है", "आज मौसम कैसा है", "द टाइमर",
        "रिमाइंड मी टू ड्रिंक वॉटर ऐट फ़ाइव", "शाम को पाँच बजे रिमाइंड कराना", "वॉट्स द वेदर टुडे", "सेट इन अलार्म फ़ॉर सेवन",
        "मम्मी को कॉल करो", "शांति को कॉल करो", "टाइमर मत चलाओ", "इस समय क्या कर रहे हो", "ध्यान से सुनो", "मेरे होश उड़ गए",
    )
}
