package app.deskbuddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhonemesTest {

    // A few real entries from Kokoro's US English dictionary (spaces removed, as loadLexicon does).
    private val lex = Phonemizer.loadLexicon(
        sequenceOf(
            "minute m ˈ ɪ n ə t", "degree d ə ɡ ɹ ˈ i", "cat k ˈ æ t", "box b ˈ ɑ k s", "walk w ˈ ɔ k",
            "want w ˈ ɑ n t", "play p l ˈ A", "make m ˈ A k", "stop s t ˈ ɑ p", "city s ˈ ɪ ɾ i",
            "mom m ˈ ɑ m", "desk d ˈ ɛ s k", "buddy b ˈ ʌ d i", "wall w ˈ ɔ l", "here h ˈ ɪ ɹ",
            "good ɡ ˈ ʊ d", "morning m ˈ ɔ ɹ n ɪ ŋ", "it's ɪ t s", "quick k w ˈ ɪ k", "nasa n ˈ æ s ə",
            "bad b ˈ æ d", "the ð i", "am ˈ æ m",
        )
    )
    private val p = Phonemizer(lex)

    @Test
    fun numbers() {
        assertEquals("zero", numberToWords(0))
        assertEquals("thirteen", numberToWords(13))
        assertEquals("twenty one", numberToWords(21))
        assertEquals("one hundred", numberToWords(100))
        assertEquals("one hundred five", numberToWords(105))
        assertEquals("two thousand twenty six", numberToWords(2026))
        assertEquals("one million two hundred thousand", numberToWords(1_200_000))
        assertEquals("minus four", numberToWords(-4))
        assertEquals("first", ordinalToWords(1))
        assertEquals("twenty second", ordinalToWords(22))
        assertEquals("fortieth", ordinalToWords(40))
        assertEquals("one hundred eleventh", ordinalToWords(111))
    }

    @Test
    fun normalizeText() {
        assertEquals("It's eighteen degrees Celsius in Pune.", normalizeForSpeech("It's 18°C in Pune."))
        assertEquals("starts in ten minutes", normalizeForSpeech("starts in 10 minutes"))
        assertEquals("at ten thirty AM", normalizeForSpeech("at 10:30 am"))
        assertEquals("at nine oh five PM.", normalizeForSpeech("at 9:05 p.m."))
        assertEquals("at four thirty PM. Then rest.", normalizeForSpeech("at 4:30 pm. Then rest."))
        assertEquals("at nine PM today", normalizeForSpeech("at 9:00 p.m. today"))
        assertEquals("by six o'clock", normalizeForSpeech("by 6:00"))
        assertEquals("fifty percent", normalizeForSpeech("50%"))
        assertEquals("five hundred rupees and one dollar", normalizeForSpeech("₹500 & $1"))
        assertEquals("eight thousand three hundred eighty five crore rupees", normalizeForSpeech("₹8,385 cr"))
        assertEquals("one crore rupees", normalizeForSpeech("₹1 crore"))
        assertEquals("nine hundred fifteen करोड़ rupees के", normalizeForSpeech("₹915 करोड़ के"))
        assertEquals("fifty लाख rupees", normalizeForSpeech("₹50 लाख"))
        assertEquals("five rupees crossed", normalizeForSpeech("₹5 crossed"))
        assertEquals("three point five", normalizeForSpeech("3.5"))
        assertEquals("one thousand two hundred", normalizeForSpeech("1,200"))
        assertEquals("the twenty first", normalizeForSpeech("the 21st"))
        assertEquals("minus three degrees", normalizeForSpeech("-3°"))
    }

    @Test
    fun dictionaryWordsAndEndings() {
        assertEquals("mˈɪnəts", p.word("minutes")) // voiceless t: s
        assertEquals("dəɡɹˈiz", p.word("degrees")) // vowel: z
        assertEquals("bˈɑksᵻz", p.word("boxes")) // sibilant: ᵻz
        assertEquals("sˈɪɾiz", p.word("cities"))
        assertEquals("mˈɑmz", p.word("Mom's"))
        assertEquals("wˈɔkt", p.word("walked"))
        assertEquals("wˈɑntᵻd", p.word("wanted"))
        assertEquals("plˈAd", p.word("played"))
        assertEquals("stˈɑpt", p.word("stopped"))
        assertEquals("mˈAkɪŋ", p.word("making"))
        assertEquals("kwˈɪkli", p.word("quickly"))
        assertEquals("ɪts", p.word("it's"))
    }

    @Test
    fun initialsCompoundsAndNames() {
        assertEquals("ˈA ˈɛm", p.word("AM")) // not the verb "am"
        assertEquals("tˈi vˈi", p.word("TV"))
        assertEquals("nˈæsə", p.word("NASA"))
        assertEquals("dˈɛskbˌʌdi", p.word("DeskBuddy"))
        assertEquals("sˈʊmɪt", p.word("Sumit"))
        assertEquals("kˈɑnʧɑn", p.word("Kanchan"))
        assertEquals("pɹˈiɑ", p.word("Priya"))
        assertTrue(p.word("Xyzzy").isNotEmpty())
    }

    @Test
    fun sentencesSplitAndKeepPunctuation() {
        assertEquals(
            listOf("ɡˈʊd mˈɔɹnɪŋ!", "kˈuːboː hˈɪɹ."),
            p.sentences("Good morning! Kubo here."),
        )
        // Quotes and symbols are dropped, "..." becomes one pause, hyphens become a comma.
        assertEquals(listOf("dˈɛsk, ɡˈʊd…"), p.sentences("\"Desk\" - good..."))
        assertEquals(listOf("tˈɛn mˈɪnəts."), Phonemizer(lex + ("ten" to "tˈɛn")).sentences("10 minutes."))
        assertTrue(p.sentences("  ...  ").isEmpty())
    }

    @Test
    fun buddyNameSoundsTheSameInBothScripts() {
        // The name is in no dictionary, so it carries its own sound.
        assertEquals(listOf("kˈuːboː hˈɪɹ.", "kˈuːboː!"), p.sentences("Kubo here. kubo!"))
        assertEquals(listOf("kˈuːboː."), p.sentences("कूबो।"))
        assertEquals(BUDDY_NAME_SOUND, Hindi.word(BUDDY_NAME_HINDI))
    }

    @Test
    fun shortSentencesAreBundled() {
        assertEquals(listOf("wˈO! ˈizi ðɛɹ!"), bundle(listOf("wˈO!", "ˈizi ðɛɹ!")))
        assertEquals(listOf("aaaa bbbb", "cccc"), bundle(listOf("aaaa", "bbbb", "cccc"), max = 9))
        assertEquals(listOf("aaaaaaaaaaaa", "b"), bundle(listOf("aaaaaaaaaaaa", "b"), max = 9))
        assertTrue(bundle(emptyList()).isEmpty())
    }

    @Test
    fun shortWordsFollowWhatComesNext() {
        val q = Phonemizer(lex + mapOf("a" to "A", "to" to "tu", "i" to "ˈI", "apple" to "ˈæpəl", "go" to "ɡˈO"))
        assertEquals(listOf("ðə kˈæt ænd ði ˈæpəl."), Phonemizer(lex + mapOf("and" to "ænd", "apple" to "ˈæpəl")).sentences("the cat and the apple."))
        assertEquals(listOf("ɐ kˈæt, ɐn ˈæpəl."), q.sentences("A cat, an apple."))
        assertEquals(listOf("ˌI wˈɑnt tə ɡˈO tʊ ˈæpəl, tu."), q.sentences("I want to go to apple, to."))
    }

    @Test
    fun unknownSymbolsAreDropped() {
        val only = "dˈɛskɪɹ ".toSet() // no "h"
        assertEquals(listOf("dˈɛsk ˈɪɹ"), Phonemizer(lex, only).sentences("Desk here"))
    }
}
