package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Test

/** Expected sounds are espeak-ng's, which Kokoro's Hindi voices learned from, unless noted. */
class HindiTest {

    @Test
    fun builtInVowelGoesSilentWhereHindiDropsIt() {
        assertEquals("kˈʌməl", Hindi.word("कमल"))
        assertEquals("kˈʌmlaː", Hindi.word("कमला"))
        assertEquals("nəmˈʌsteː", Hindi.word("नमस्ते"))
        assertEquals("bˈʌhən", Hindi.word("बहन"))
        assertEquals("ɾˈʌhənaː", Hindi.word("रहना")) // kept next to h
        assertEquals("dʰənjəʋˈaːd", Hindi.word("धन्यवाद"))
        assertEquals("xˈʌtəm", Hindi.word("ख़त्म")) // said with a short a before the final m, not "xatm"
    }

    @Test
    fun lettersAndMarks() {
        assertEquals("kɪtˈaːb", Hindi.word("किताब"))
        assertEquals("ɟʰˈʌɳɖaː", Hindi.word("झंडा")) // nasal before a stop takes its place
        assertEquals("səŋɡˈiːt", Hindi.word("संगीत"))
        assertEquals("hˈa\u0303", Hindi.word("हाँ")) // nasal vowel
        assertEquals("dˈʊhkʰ", Hindi.word("दुःख"))
        assertEquals("kʃˈʌmaː", Hindi.word("क्षमा"))
        assertEquals("ɡjˈaːn", Hindi.word("ज्ञान"))
        assertEquals("ɾˈɪʂɪ", Hindi.word("ऋषि"))
        assertEquals("pəcːˈiːs", Hindi.word("पच्चीस")) // doubled consonant
        assertEquals("ʋɪdjˈaːlɛj", Hindi.word("विद्यालय"))
        assertEquals("ʌŋɡɾˈeːzi", Hindi.word("अंग्रेज़ी"))
    }

    @Test
    fun nuktaLettersEitherWay() {
        // One character (U+095B) or ज plus the nukta sign (U+091C U+093C).
        assertEquals("zəɾˈuːɾ", Hindi.word("ज़रूर"))
        assertEquals("zəɾˈuːɾ", Hindi.word("ज़रूर"))
        assertEquals("pˈʌɽʰnaː", Hindi.word("पढ़ना")) // a retroflex flap; espeak-ng puts a pause inside
    }

    @Test
    fun shortWordsAreUnstressed() {
        assertEquals("hɛ̃", Hindi.word("हैं"))
        assertEquals("me\u0303ː", Hindi.word("में"))
        assertEquals("ʋˈɔli", Hindi.word("वॉली"))
    }

    @Test
    fun mixedSentences() {
        val p = Phonemizer(mapOf("break" to "bɹˈAk", "time" to "tˈIm"))
        assertEquals(listOf("sʊpɾəbʰˈaːt!", "mɛ̃ kˈuːboː hu\u0303."), p.sentences("सुप्रभात! मैं कूबो हूँ।"))
        assertEquals(listOf("bɹˈAk tˈIm!", "tʰˈoːɽaː pˈaːni pˈiː lˈoː."), p.sentences("Break time! थोड़ा पानी पी लो।"))
    }
}
