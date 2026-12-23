package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        "टाइम क्या हो रहा है", "व्हेटस थे टाइम", "वॉट टाइम विजिट", "टाइम इज़िट", "कितने बजे हैं", "वॉट टाइम इज़ इट", "व्हेट टाइम इस इट", "वॉट्स द टाइम", "टेल मी द टाइम",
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
        "तुम्हारा नाम क्या है", "क्या सुनाई दी आप",
    )

    private fun minutes(expected: Int?, vararg heard: String) {
        for (text in heard) {
            assertEquals(text, expected, parseMinutes(text))
            assertEquals(text, if (expected == null) null else Command.FOCUS_START, parseCommand(text))
        }
    }

    @Test
    fun takesTheLengthOfTheTimer() {
        minutes(25, "स्टार्ट अ फोकस टाइमर", "पच्चीस मिनट का टाइमर लगा डू", "स्टारट तो त्वेंटी फाइव मिनिट फ़ोकस टाइमा")
        minutes(10, "दस मिनट का टाइमर स्टार्ट करो", "दस मिनट का टाइम स्टार्ट करो", "दस मिनट का टािइमर स्टार्ट करो", "स्टार्ट अ टेन मिनिट टाइमा")
        minutes(5, "पाँच मिनट का टाइमर लगाओ", "पाच मिनट का टाइमल लगाओ", "सेट अ टाइमर फॉर फ़ाइव मिनट्स", "सेट अ टाइमर टू फ़ाइव मिनट्स")
        minutes(12, "स्टार्ट अ ट्वेल्व मिनिट टाइमार")
        minutes(15, "पंद्रह मिनट का फ़ोकस शुरू करो", "सेट्स थ टाइमर फॉर फिफ्टीन मिनट्स")
        minutes(20, "फ़ोकस फ़ॉर ट्वेंटी मिनट्स", "बीस मिनट फ़ोकस स्टार्ट करो")
        minutes(45, "सेट अ फ़ोर्टी फ़ाइव मिनिट टाइमर")
        minutes(50, "स्टॉट थे फिफ्टी मिनट् फ़ोकस टाइमा")
        minutes(30, "अधे घंटे का टाइमर लगाओ", "स्टार्ट आ हाफ़ आवर टाइमर", "सेट अ टाइमर फ़ॉर हाफ़ एन आवर", "स्टार्ट अ थर्टी मिनिट टाइमार")
        minutes(60, "एक घंटे का टाइमर लगाओ")
        minutes(90, "सेट अ टाइमर फ़ॉर नाइनटी मिनिट्स", "डेढ़ घंटे का टाइमर लगाओ", "एक घंटा तीस मिनट का टाइमर लगाओ")
    }

    @Test
    fun asksAgainRatherThanGuessingTheLength() = minutes(
        null,
        "पडरा मिनिट का फ़ोकस शुरू करो", "एक सौ बीस मिनट का टाइमर लगाओ", "साढ़े तीन घंटे का टाइमर लगाओ",
        "सेट अ टाइमर फ़ॉर वन एंड अ हाफ़ आवर", "तीस सेकंड का टाइमर लगाओ",
    )

    @Test
    fun leavesTheTimeLeftAlone() = check(null, "टाइमर के दस मिनट बचे हैं क्या", "टाइमर में कितने मिनट बचे हैं")

    @Test
    fun hearsSunoKubo() {
        for (text in listOf("सुनो कुबो", "सुनो कूबो", "सुनोकूबो", "सूनो कूबो", "सुनो गूबो", "सुनो उबो", "सनो खुबो", "सुनो क्यूबो", "अरे सुनो कूबो",
            "सुनो कुबॉय", "सुना कूब", "सनाकूबा", "सुनाक कुब्बो", "सुनोक़ूबोय",
            "सोनोकूबो", "सोनो कुूबो", "सुनो कुको", "सुनो कूपो", "सुन कूबो", "सुन कूबा",
            "सुनो कुभो", "सनोकूबो", "सुनो को वो", "सुनो कुू वो", "सिन  कुबो", "सनोकबो")) {
            assertEquals(text, "", afterWakePhrase(text))
        }
        assertEquals("टाइमर बंद करो", afterWakePhrase("सुनो कुबो टाइमर बंद करो"))
        assertEquals("टाइम क्या हुआ है", afterWakePhrase("अरे यार सुनो कूबो टाइम क्या हुआ है"))
        // Everyday speech, and the old phrase, which opened Google's assistant.
        for (text in listOf("", "सुनो", "सुनो ना", "सुनो कुछ बोलो", "सुनो कब आओगे", "सुनो खूब सुनो", "उसको सुनो को", "सुनो बाबू", "मैंने सुना कुबूल है", "सोना कुबूल है",
            "सुनो गोवा चलते हैं", "सुना कुबूल है", "सुना खूब हँसे", "सुनो कुछ", "सुना को", "सुनो कबूतर", "सुनो काबू रखो", "सुनो खुश हो", "सुनो कूपन लाना", "सुन कब आओगे", "सुन खूब हँसे", "सुन को", "सुनसान कुआँ", "सुनो वो आया", "सुनो को बोलो", "सुनो क्यू वो गया", "सुनो कब हो", "सुनो कभी", "सुनो कोविड है", "सिन कब है", "ओके कूबो", "हे कूबो", "कूबो", "टाइमर बंद करो")) assertEquals(text, null, afterWakePhrase(text))
        for (text in listOf("ओके कूबो", "सुनो को", "कूबो", "सिनोखाबॉर")) assertTrue(text, nearWakePhrase(text))
        for (text in listOf("सुनो कूबो", "टाइमर बंद करो", "आज मौसम कैसा है")) assertFalse(text, nearWakePhrase(text))
    }
}
