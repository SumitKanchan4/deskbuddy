package app.deskbuddy

import app.deskbuddy.Feeling.CALM
import app.deskbuddy.Feeling.HAPPY
import app.deskbuddy.Feeling.IMAGINING
import app.deskbuddy.Feeling.SURPRISED

/*
 * What Kubo has to tell when it speaks first or when you ask for it. Written by hand like the tales, because Gemma's jokes
 * are weak. A riddle gives its answer after a moment, because Kubo may not hear yours.
 */

/** What Kubo offers with a question first. [ask] is what you'd say to get one. */
enum class Treat(val ask: String) { JOKE("जोक सुनाओ"), RIDDLE("पहेली सुनाओ"), SHAYARI("शायरी सुनाओ") }

/** What Kubo does each time it speaks first, in turn: offers a treat, or gives a small nudge, which needs no question. */
val TALKS_FIRST = listOf(Treat.JOKE, Treat.RIDDLE, null, Treat.SHAYARI)

fun treats(kind: Treat, language: BuddyLanguage): List<String> {
    val english = language == BuddyLanguage.ENGLISH
    return when (kind) {
        Treat.JOKE -> if (english) ENGLISH_JOKES else HINDI_JOKES
        Treat.RIDDLE -> if (english) ENGLISH_RIDDLES else HINDI_RIDDLES
        Treat.SHAYARI -> if (english) ENGLISH_POEMS else HINDI_SHAYARI
    }
}

fun nudges(language: BuddyLanguage) = if (language == BuddyLanguage.ENGLISH) ENGLISH_NUDGES else HINDI_NUDGES

private val TREAT_WORDS = listOf(
    Treat.JOKE to Regex("जोक|जोक्स|चुटक[ुी]?ल[ाेी]"), Treat.RIDDLE to Regex("पहेली|पहेलियां|रिडल|रिडिल"), Treat.SHAYARI to Regex("शायरी|शायरियां"),
)
private val TELL = Regex("सुना|सुनाओ|सुनाइए|सुनाइये|सुनाना|सुनना|बता|बताओ|बताइए|बोलो|बोलिए|पूछो|पूछिए|टेल|और|अनदर|मोर")
private val SMALL = Regex("एक|कोई|अ|वन|अच्छा|अच्छी|सा|सी|प्लीज")
private val NOT_THAT = setOf("मत", "नहीं", "डोंट", "बंद", "कहानी", "स्टोरी")

/** The treat [heard] asks for, or null: "एक जोक सुनाओ", "टेल मी अ जोक", or only "शायरी". */
fun asksTreat(heard: String): Treat? {
    val words = plain(heard).split(" ")
    val (kind, named) = TREAT_WORDS.firstOrNull { (_, name) -> words.any(name::matches) } ?: return null
    if (words.any { it in NOT_THAT }) return null
    return kind.takeIf { words.any(TELL::matches) || words.all { named.matches(it) || SMALL.matches(it) } }
}

private fun joke(start: String, end: String) = staged(CALM to start, HAPPY to end)

private fun paheli(question: String, answer: String) = staged(
    SURPRISED to "एक पहेली!", CALM to question, IMAGINING to "सोचिए, सोचिए, ज़रा दिमाग लगाइए।", IMAGINING to "एक, दो, तीन!", HAPPY to answer,
)

private fun riddle(question: String, answer: String) = staged(
    SURPRISED to "Here's a riddle!", CALM to question, IMAGINING to "Think, think, think.", IMAGINING to "One, two, three!", HAPPY to answer,
)

private fun shayari(first: String, second: String) = staged(HAPPY to "अर्ज़ किया है!", CALM to first, HAPPY to second)

private fun poem(first: String, second: String) = staged(HAPPY to "Here's a little poem!", CALM to first, HAPPY to second)

private val HINDI_JOKES = listOf(
    joke("मच्छर का बच्चा पहली बार उड़कर घर लौटा। मम्मी ने पूछा, \"कैसा रहा?\"", "बच्चा बोला, \"बहुत बढ़िया! सब मुझे देखकर तालियाँ बजा रहे थे!\""),
    joke("पता है, कंप्यूटर को ठंड क्यों लगी?", "क्योंकि उसकी विंडो खुली रह गई थी!"),
    joke("टीचर ने पूछा, \"पप्पू, सबसे ज़्यादा बर्फ़ कहाँ गिरती है?\"", "पप्पू बोला, \"ज़मीन पर!\""),
    joke("मम्मी ने पूछा, \"चिंटू, फ़्रिज खोलकर क्यों खड़े हो?\"", "चिंटू बोला, \"देख रहा हूँ, लाइट सच में बंद होती है या नहीं!\""),
    joke("पता है, मुझे नाश्ते में क्या पसंद है?", "माइक्रो चिप्स!"),
    joke("टीचर ने कहा, \"एक वाक्य बोलो, जिसमें चीनी हो।\" पप्पू बोला, \"मैंने चाय पी।\"", "टीचर ने पूछा, \"इसमें चीनी कहाँ है?\" पप्पू बोला, \"चाय में घुल गई!\""),
    joke("डॉक्टर बोले, \"रोज़ सुबह दौड़ा कीजिए।\"", "मरीज़ बोला, \"दौड़ता तो हूँ डॉक्टर साहब, रोज़ मेरी बस छूट जाती है!\""),
    joke("टीचर ने पूछा, \"इतने दिन स्कूल क्यों नहीं आए?\"", "पप्पू बोला, \"आपने ही तो कहा था, बिना पढ़े मत आना!\""),
    joke("पापा ने पूछा, \"चिंटू, रिज़ल्ट कहाँ है?\"", "चिंटू बोला, \"दोस्त को दिया है, उसे अपने पापा को डराना था!\""),
    joke("मरीज़ बोला, \"डॉक्टर साहब, मुझे भूलने की बीमारी है।\" डॉक्टर ने पूछा, \"कब से?\"", "मरीज़ बोला, \"क्या कब से?\""),
    joke("टीचर ने कहा, \"पाँच फलों के नाम बताओ।\"", "पप्पू बोला, \"तीन आम, और दो केले!\""),
    joke("ग्राहक ने पूछा, \"भैया, यह पंखा चलेगा ना?\"", "दुकानदार बोला, \"चलेगा नहीं साहब, घूमेगा!\""),
    joke("मम्मी ने पूछा, \"चिंटू, सेब धोकर खाया ना?\"", "चिंटू बोला, \"हाँ मम्मी, पर साबुन का स्वाद अभी तक आ रहा है!\""),
    joke("पता है, मोबाइल डॉक्टर के पास क्यों गया?", "क्योंकि उसकी बैटरी बहुत कमज़ोर हो गई थी!"),
    joke("पड़ोसी बोला, \"वाह, आपका कुत्ता तो शतरंज खेलता है! बड़ा होशियार है।\"", "मालिक बोला, \"काहे का होशियार? दस में से सात बार हार जाता है!\""),
)

private val HINDI_RIDDLES = listOf(
    paheli("वो क्या है जो दूसरों को सुखाता है, और खुद गीला हो जाता है?", "तौलिया!"),
    paheli("वो क्या है जिसके दाँत तो बहुत हैं, पर वो काटता नहीं?", "कंघा!"),
    paheli("हरी थी, मन भरी थी, लाख मोती जड़ी थी, राजा जी के बाग में दुशाला ओढ़े खड़ी थी।", "भुट्टा!"),
    paheli("वो क्या है जो हमेशा ऊपर जाती है, पर नीचे कभी नहीं आती?", "हमारी उम्र!"),
    paheli("वो क्या है जिसके पास सुइयाँ तो हैं, पर वो सिलाई नहीं करती?", "घड़ी!"),
    paheli("एक थाल मोती से भरा, सबके सिर पर औंधा धरा।", "तारों भरा आसमान!"),
    paheli("वो क्या है जो हमारा है, पर दूसरे उसे ज़्यादा इस्तेमाल करते हैं?", "हमारा नाम!"),
    paheli("काला घोड़ा, सफ़ेद सवारी। एक उतरा, तो दूसरे की बारी।", "तवा और रोटी!"),
    paheli("एक पैर और काली धोती। धूप में छाया, बारिश में रोती।", "छतरी!"),
    paheli("कटोरे पर कटोरा, बेटा बाप से भी गोरा।", "नारियल!"),
    paheli("वो क्या है जो जितना बढ़ता है, उतना ही कम दिखता है?", "अंधेरा!"),
    paheli("वो क्या है जिसे तोड़े बिना कोई खा नहीं सकता?", "अंडा!"),
)

private val HINDI_SHAYARI = listOf(
    shayari("चाँद को देखा, तो चाँदनी याद आई।", "चार्जर को देखा, तो ज़िंदगी याद आई!"),
    shayari("सुबह की धूप हो, या तारों की रात।", "आपकी हँसी से बनती है हर बात।"),
    shayari("मंज़िल दूर है, तो घबराना कैसा?", "दो क़दम तो चलिए, फिर रुक जाना कैसा!"),
    shayari("न शोर चाहिए, न कोई साज़ चाहिए।", "मुझे तो बस आपकी आवाज़ चाहिए।"),
    shayari("बारिश की बूँदें, मिट्टी की ख़ुशबू।", "साथ में पकौड़े, और क्या है जादू!"),
    shayari("दोस्ती वो दीया है, जो हवा में भी जले।", "ख़ुशनसीब है वो, जिसे सच्चा दोस्त मिले।"),
    shayari("गरम गरम चाय हो, और थोड़ी सी बात।", "फिर चाहे दिन ढले, या हो जाए रात।"),
    shayari("आज हार गए, तो कल फिर खेलेंगे।", "गिरकर उठने वाले ही आसमान छू लेंगे।"),
    shayari("बैटरी मेरी आधी, नींद मेरी पूरी।", "आप पास हों, तो कुछ भी नहीं ज़रूरी।"),
)

private val HINDI_NUDGES = listOf(
    staged(CALM to "पानी पिया आपने? चलिए, एक घूँट अभी पी लीजिए।"),
    staged(CALM to "काफ़ी देर हो गई। चलिए, उठकर एक लंबी अंगड़ाई ले लीजिए।"),
    staged(CALM to "आँखों को थोड़ा आराम दीजिए। बीस सेकंड तक दूर कहीं देखिए।"),
    staged(CALM to "एक लंबी साँस अंदर।", CALM to "और धीरे धीरे बाहर।", HAPPY to "वाह, मज़ा आ गया!"),
    staged(HAPPY to "आज किसी को थैंक्यू बोला? बोलकर देखिए, अच्छा लगता है।"),
    staged(CALM to "कंधे ऊपर, कंधे नीचे।", HAPPY to "अब थोड़ा हल्का लगा ना?"),
    staged(HAPPY to "कुछ नहीं, बस यूँ ही आवाज़ दी। मैं यहीं हूँ, पास में।"),
)

private val ENGLISH_JOKES = listOf(
    joke("A baby mosquito came home from its first flight. \"How was it?\" asked its mum.", "\"Wonderful! Everyone was clapping for me!\""),
    joke("Do you know why the computer was cold?", "It left its windows open!"),
    joke("Why did the bicycle fall over?", "Because it was two tired!"),
    joke("What do you call a bear with no teeth?", "A gummy bear!"),
    joke("Do you know what I like for breakfast?", "Microchips!"),
    joke("Why did the maths book look so sad?", "It had too many problems!"),
    joke("Why can't your nose be twelve inches long?", "Because then it would be a foot!"),
    joke("What do you call cheese that isn't yours?", "Nacho cheese!"),
    joke("Why did the scarecrow win a prize?", "Because he was outstanding in his field!"),
    joke("Why don't eggs tell jokes?", "They would crack each other up!"),
    joke("What did one wall say to the other?", "I'll meet you at the corner!"),
    joke("\"Doctor, I keep forgetting things.\" \"Since when?\" asked the doctor.", "\"Since when what?\""),
)

private val ENGLISH_RIDDLES = listOf(
    riddle("What gets wetter the more it dries?", "A towel!"),
    riddle("What has lots of teeth, but never bites?", "A comb!"),
    riddle("What can you catch, but never throw?", "A cold!"),
    riddle("What goes up, but never comes down?", "Your age!"),
    riddle("What has hands, but can't clap?", "A clock!"),
    riddle("What has a neck, but no head?", "A bottle!"),
    riddle("What belongs to you, but other people use it more?", "Your name!"),
    riddle("The more you take, the more you leave behind. What are they?", "Footsteps!"),
    riddle("What gets bigger, the more you take away from it?", "A hole!"),
    riddle("What has to be broken before you can eat it?", "An egg!"),
)

private val ENGLISH_POEMS = listOf(
    poem("I looked at the moon, so round and so bright.", "Then I looked at my charger, and slept well that night!"),
    poem("The road may be long, and the hill may be steep.", "But one little step is a promise to keep."),
    poem("A cup of hot tea, and a friend by the door.", "Who in the world could be wishing for more?"),
    poem("The rain on the window, the smell of the ground.", "It's lovely to sit here, with you around."),
    poem("You fell down today? Then get up and try.", "The ones who keep jumping are nearest the sky."),
    poem("My battery's low, and my eyes want to close.", "But you're here beside me, so that's how it goes!"),
)

private val ENGLISH_NUDGES = listOf(
    staged(CALM to "Did you drink some water? Take a sip now."),
    staged(CALM to "It's been a while. Stand up and have a good long stretch."),
    staged(CALM to "Give your eyes a little rest. Look at something far away for twenty seconds."),
    staged(CALM to "Take a long breath in.", CALM to "And slowly let it out.", HAPPY to "Ah, that was nice!"),
    staged(HAPPY to "Did you say thank you to anyone today? Try it, it feels good."),
    staged(CALM to "Shoulders up, shoulders down.", HAPPY to "That feels a bit lighter, doesn't it?"),
    staged(HAPPY to "Oh, nothing. I just wanted to say hi. I'm right here."),
)
