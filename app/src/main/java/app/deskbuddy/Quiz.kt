package app.deskbuddy

import app.deskbuddy.Feeling.CALM
import app.deskbuddy.Feeling.HAPPY
import app.deskbuddy.Feeling.IMAGINING
import app.deskbuddy.Feeling.SURPRISED
import java.time.LocalDateTime

const val QUIZ_LENGTH = 5
const val QUIZ_ASK = "क्विज खेलो" // what you'd say to start one

/**
 * Something Kubo asks. [known] are the starts of words that make an answer right, as the Hindi model may write them,
 * with "|" between them; for a number it's empty and [answer] is compared as a number.
 */
class Question(val ask: String, val answer: String, val askEnglish: String, val answerEnglish: String, known: String = "") {
    private val right = if (known.isEmpty()) null else Regex("(?:^| )(?:$known)")
    private val number = if (right == null) wholeNumber(plain(answer).split(" ")) else null

    fun isRight(heard: String): Boolean {
        val t = plain(heard)
        if (right != null) return right.containsMatchIn(t)
        // Each run of number words is one number, so "ट्वेंटी सेवन" isn't seven.
        val runs = mutableListOf(mutableListOf<String>())
        for (word in t.split(" ")) if (isNumber(word)) runs.last() += word else runs += mutableListOf<String>()
        return runs.any { it.isNotEmpty() && wholeNumber(it) == number }
    }
}

/** One game of [QUIZ_LENGTH] questions from [next]. Code judges the answers, so Gemma can't get any of it wrong. */
class Quiz(private val language: BuddyLanguage, private val next: () -> Question) {
    var over = false
        private set
    private var question = next()
    private var done = 0
    private var right = 0
    private var waited = false // you said nothing yet, so this question was asked twice

    private val english = language == BuddyLanguage.ENGLISH
    private val ask get() = if (english) question.askEnglish else question.ask
    private val answer get() = if (english) question.answerEnglish else question.answer
    private fun say(hindi: String, inEnglish: String) = if (english) inEnglish else hindi

    fun begin() = staged(SURPRISED to say("चलिए, क्विज़ खेलते हैं! पाँच सवाल।", "Let's play a quiz! Five questions."), CALM to say("पहला सवाल।", "First question."), CALM to ask)

    /** What Kubo says to [heard], or null if that asks for something else, which ends the game. */
    fun reply(heard: String, now: LocalDateTime): String? {
        val t = plain(heard)
        val words = t.split(" ").size
        return when {
            question.isRight(heard) -> {
                right++
                goOn(HAPPY to if (english) listOf("That's right!", "Yes, well done!", "Correct!")[done % 3] else listOf("बिल्कुल सही!", "वाह, सही जवाब!", "शाबाश! एकदम सही!")[done % 3])
            }
            words <= 6 && SKIP.containsMatchIn(t) -> goOn(CALM to say("कोई बात नहीं। जवाब है, $answer।", "No problem. The answer is $answer."))
            surelyForKubo(heard, null, false, now) || asksMeetings(heard, now.toLocalDate()) != null -> null
            words <= 6 && STOP.containsMatchIn(t) -> end(CALM to say("ठीक है, यहीं रोकते हैं।", "Okay, let's stop here."))
            words <= 6 && REPEAT.containsMatchIn(t) -> staged(CALM to ask)
            else -> goOn(CALM to say("यह सही नहीं है। सही जवाब है, $answer।", "Not quite. The answer is $answer."))
        }
    }

    /** You said nothing: asks once more, then ends the game, because maybe nobody is there. */
    fun silence(): String {
        if (waited) return end(CALM to say("जवाब है, $answer। चलिए, बाकी सवाल फिर कभी।", "The answer is $answer. Let's play the rest another time."))
        waited = true
        return staged(IMAGINING to say("आराम से सोचिए। सवाल फिर से सुनिए।", "Take your time. Here's the question again."), CALM to ask)
    }

    private fun goOn(verdict: Pair<Feeling, String>): String {
        done++
        waited = false
        if (done == QUIZ_LENGTH) return end(verdict)
        question = next()
        return staged(verdict, CALM to if (done == QUIZ_LENGTH - 1) say("आख़िरी सवाल।", "Last question.") else say("अगला सवाल।", "Next question."), CALM to ask)
    }

    private fun end(first: Pair<Feeling, String>): String {
        over = true
        if (done == 0) return staged(first)
        val score = if (english) "You got ${ENGLISH_COUNT[right]} out of ${ENGLISH_COUNT[done]}." else
            if (right == 0) "इस बार एक भी सही नहीं।" else "${hindiNumber(done)} में से ${hindiNumber(right)} सही।"
        val cheer = when {
            done < QUIZ_LENGTH -> return staged(first, CALM to score)
            right == done -> say("कमाल हो गया! सारे जवाब सही!", "Amazing! Every single one!")
            right * 2 > done -> say("बहुत बढ़िया! मज़ा आ गया!", "Very good! That was fun!")
            else -> say("कोई बात नहीं, मज़ा तो आया! फिर खेलना हो तो बोलिए, एक और।", "Never mind, it was fun! To play again, say, one more.")
        }
        return staged(first, CALM to score, HAPPY to cheer)
    }
}

private val ENGLISH_COUNT = listOf("zero", "one", "two", "three", "four", "five")

private val SKIP = Regex("पता नहीं|नहीं पता|मालूम नहीं|नहीं मालूम|याद नहीं|नहीं आता|छोड|स्किप|(^| )पास( |$)|(^| )आगे( |$)|अगला|नेक्स्ट|डोंट नो|नो आइडिया|आप (ही )?बता|जवाब बता|हार ?मान")
private val STOP = Regex("(^| )(बंद|बस|स्टॉप|स्टाप|खत्म|रोक|रुक|क्विट)|नहीं खेल|मत पूछ")
private val REPEAT = Regex("फिर से|फिर बोल|दोबारा|दुबारा|रिपीट|अगेन|क्या कहा|क्या बोल|क्या पूछ|सवाल क्या|नहीं सुन|सुनाई नहीं")

private val GAME = Regex("क्[वव]?[िी]ज|क्व[िी]स|कु?[इई]ज|गेम|खेल|सवाल")
private val PLAY = Regex("खेल[ोेनूत]\\S*|प्ले|शुरू|शुरु|स्टार्ट|पूछ[ोिनत]?\\S*|करो|करते|कीजिए")
private val WITH = Regex("एक|कोई|अ|द|वन|और|मोर|अनदर|नया|मुझसे|मेरे|साथ|से|मी|मुझे|आओ|आइए|चलो|चलिए|लेट्स|लेटस|लेट|अस|विद|है|हैं|हूं|चाहत[ाेी]|प्लीज|कुछ|का|की|अच्छा")

/** "क्विज खेलो", "कोई गेम खेलते हैं", "मुझसे सवाल पूछो", or only "क्विज". Every word has to fit, because people talk about games too. */
fun asksQuiz(heard: String): Boolean {
    val words = plain(heard).split(" ")
    if (words.size > 8 || !words.all { GAME.matches(it) || PLAY.matches(it) || WITH.matches(it) }) return false
    val named = words.filter(GAME::matches)
    return if (words.any(PLAY::matches)) named.isNotEmpty() || "साथ" in words else named.any { it.startsWith("क") }
}

/** Easy ones whose answers are a word or two, and don't change with time. The kinds are mixed, because they come in this order. */
val QUESTIONS = listOf(
    Question("भारत का राष्ट्रीय पक्षी कौन सा है?", "मोर", "What is the national bird of India?", "the peacock", "मोर|मयूर|प[िी][कख][ॉोाऑ]क"),
    Question("मकड़ी के कितने पैर होते हैं?", "आठ", "How many legs does a spider have?", "eight"),
    Question("ताजमहल किस शहर में है?", "आगरा", "In which city is the Taj Mahal?", "Agra", "आगर|अगरा"),
    Question("कौन सा ग्रह लाल ग्रह कहलाता है?", "मंगल", "Which planet is called the red planet?", "Mars", "मंगल|मार्स|मार्ज"),
    Question("दुनिया का सबसे तेज़ दौड़ने वाला जानवर कौन सा है?", "चीता", "Which animal runs the fastest?", "the cheetah", "च[िी]त|च[िी]टा"),
    Question("क्रिकेट में एक टीम के कितने खिलाड़ी मैदान पर उतरते हैं?", "ग्यारह", "How many players does a cricket team have on the field?", "eleven"),
    Question("दुनिया का सबसे ऊँचा पर्वत कौन सा है?", "माउंट एवरेस्ट", "What is the highest mountain in the world?", "Mount Everest", "[एऐ]व[रे]|सागरमाथा"),
    Question("मधुमक्खी हमारे लिए क्या बनाती है?", "शहद", "What do bees make for us?", "honey", "[शस]ह[दत]|हनी"),
    Question("इंद्रधनुष में कितने रंग होते हैं?", "सात", "How many colours does a rainbow have?", "seven"),
    Question("भारत का राष्ट्रगान किसने लिखा?", "रवींद्रनाथ टैगोर", "Who wrote the national anthem of India?", "Rabindranath Tagore", "ट[ैेाॅ]गोर|ठाकुर|र[वब][िी][ंन]?[दन]"),
    Question("भारत का राष्ट्रीय पशु कौन सा है?", "बाघ", "What is the national animal of India?", "the tiger", "बा[घग]|टा[इय]गर"),
    Question("सूरज किस दिशा से निकलता है?", "पूरब", "In which direction does the sun rise?", "the east", "प[ूु]र[बवभ]|प[ूु]र्व|[ईइ]स्ट"),
    Question("शतरंज के बोर्ड पर कितने खाने होते हैं?", "चौंसठ", "How many squares does a chess board have?", "sixty four"),
    Question("सूरज का सबसे बड़ा ग्रह कौन सा है?", "बृहस्पति", "Which is the biggest planet going around our sun?", "Jupiter", "[बव][ृ्]?र?हस्प|ज[ुू]पि|ज्यूपि|गुरु"),
    Question("जापान की राजधानी क्या है?", "टोक्यो", "What is the capital of Japan?", "Tokyo", "टोक"),
    Question("कौन सा जानवर अपने बच्चे को पेट की थैली में रखता है?", "कंगारू", "Which animal carries its baby in a pouch?", "the kangaroo", "क[ैेा]?ंगा?र"),
    Question("राष्ट्रपिता किसे कहा जाता है?", "महात्मा गांधी", "Who is called the father of the nation in India?", "Mahatma Gandhi", "गा[ंन]?[धद]|महात्मा|बापू"),
    Question("एक घंटे में कितने मिनट होते हैं?", "साठ", "How many minutes are there in an hour?", "sixty"),
    Question("गुलाबी शहर किसे कहते हैं?", "जयपुर", "Which Indian city is called the pink city?", "Jaipur", "ज[ैय]+प[ुू]र"),
    Question("भारत का राष्ट्रीय फूल कौन सा है?", "कमल", "What is the national flower of India?", "the lotus", "कमल|लोटस"),
    Question("चाँद पर सबसे पहले किसने क़दम रखा?", "नील आर्मस्ट्रॉन्ग", "Who was the first person to walk on the moon?", "Neil Armstrong", "नील(?: |$)|आर्म"),
    Question("ओलंपिक के झंडे पर कितने छल्ले होते हैं?", "पाँच", "How many rings are on the Olympic flag?", "five"),
    Question("दुनिया का सबसे बड़ा जानवर कौन सा है?", "नीली व्हेल", "What is the biggest animal in the world?", "the blue whale", "व्?हेल|ह्वेल|वेल|ब्लू"),
    Question("आइफ़िल टावर किस शहर में है?", "पेरिस", "In which city is the Eiffel Tower?", "Paris", "प[ैे]रिस"),
    Question("भारत की राजधानी क्या है?", "नई दिल्ली", "What is the capital of India?", "New Delhi", "दिल्|दिली|द[ेि]ह?ली|ड[ेै]ल"),
    Question("इंसान के दिल में कितने खाने होते हैं?", "चार", "How many chambers does the human heart have?", "four"),
    Question("पौधे अपना खाना बनाने के लिए हवा से कौन सी गैस लेते हैं?", "कार्बन डाइऑक्साइड", "Which gas do plants take from the air to make their food?", "carbon dioxide", "कार्बन|सीओ"),
    Question("गीज़ा के मशहूर पिरामिड किस देश में हैं?", "मिस्र", "In which country are the pyramids of Giza?", "Egypt", "मि[सश]्?र|[ईइ]जि"),
    Question("जंगल का राजा किसे कहते हैं?", "शेर", "Which animal is called the king of the jungle?", "the lion", "शेर|सिंह|ल[ाॉ]यन"),
    Question("एक साल में कितने महीने होते हैं?", "बारह", "How many months are there in a year?", "twelve"),
    Question("कोणार्क का सूर्य मंदिर किस राज्य में है?", "ओडिशा", "In which Indian state is the Konark Sun Temple?", "Odisha", "[ओउ]ड[िी][शस]"),
    Question("दुनिया का सबसे बड़ा महासागर कौन सा है?", "प्रशांत महासागर", "What is the largest ocean in the world?", "the Pacific Ocean", "प्रशा|प[ैे]?स[िे]फ"),
    Question("ऑक्टोपस के कितने दिल होते हैं?", "तीन", "How many hearts does an octopus have?", "three"),
    Question("भारत का राष्ट्रीय फल कौन सा है?", "आम", "What is the national fruit of India?", "the mango", "आम|म[ैें]*ंगो"),
    Question("सेब को गिरते देखकर गुरुत्वाकर्षण के बारे में किसने सोचा?", "न्यूटन", "Who thought about gravity after seeing an apple fall?", "Isaac Newton", "न्यूट|निउट"),
    Question("सूरज के सबसे पास कौन सा ग्रह है?", "बुध", "Which planet is closest to the sun?", "Mercury", "बु[धद]|म[रर][्]?क[्]?[युू]?र"),
    Question("ज़मीन पर रहने वाला सबसे बड़ा जानवर कौन सा है?", "हाथी", "What is the biggest animal on land?", "the elephant", "हा[थत]ी|[एऐ]ल[िीे]फ"),
    Question("गेटवे ऑफ़ इंडिया किस शहर में है?", "मुंबई", "In which city is the Gateway of India?", "Mumbai", "मु[ंम]्?ब|ब[ॉंम]+्?ब"),
    Question("एक सदी में कितने साल होते हैं?", "सौ", "How many years are there in a century?", "one hundred"),
    Question("कितने डिग्री सेल्सियस पर पानी जमकर बर्फ़ बनता है?", "शून्य", "At how many degrees Celsius does water turn to ice?", "zero", "श[ुू]न्य|ज[िी]रो"),
)
