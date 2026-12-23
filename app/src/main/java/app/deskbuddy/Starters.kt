package app.deskbuddy

import app.deskbuddy.Feeling.CALM
import app.deskbuddy.Feeling.HAPPY
import app.deskbuddy.Feeling.IMAGINING
import app.deskbuddy.Feeling.SURPRISED

/*
 * What Kubo says when it speaks first: a joke, a riddle and a small nudge in turn, 21 in each language, so about one day
 * without a repeat. Written by hand like the tales, because Gemma's jokes are weak. None of them needs an
 * answer, because Kubo wouldn't hear one without "Suno Kubo" or a double-tap.
 */

fun starters(language: BuddyLanguage) = if (language == BuddyLanguage.ENGLISH) ENGLISH_STARTERS else HINDI_STARTERS

private fun joke(start: String, end: String) = staged(CALM to start, HAPPY to end)

private fun paheli(question: String, answer: String) = staged(
    SURPRISED to "एक पहेली!", CALM to question, IMAGINING to "सोचिए, सोचिए, ज़रा दिमाग लगाइए।", IMAGINING to "एक, दो, तीन!", HAPPY to answer,
)

private fun riddle(question: String, answer: String) = staged(
    SURPRISED to "Here's a riddle!", CALM to question, IMAGINING to "Think, think, think.", IMAGINING to "One, two, three!", HAPPY to answer,
)

private val HINDI_STARTERS = listOf(
    joke("मच्छर का बच्चा पहली बार उड़कर घर लौटा। मम्मी ने पूछा, \"कैसा रहा?\"", "बच्चा बोला, \"बहुत बढ़िया! सब मुझे देखकर तालियाँ बजा रहे थे!\""),
    paheli("वो क्या है जो दूसरों को सुखाता है, और खुद गीला हो जाता है?", "तौलिया!"),
    staged(CALM to "पानी पिया आपने? चलिए, एक घूँट अभी पी लीजिए।"),
    joke("पता है, कंप्यूटर को ठंड क्यों लगी?", "क्योंकि उसकी विंडो खुली रह गई थी!"),
    paheli("वो क्या है जिसके दाँत तो बहुत हैं, पर वो काटता नहीं?", "कंघा!"),
    staged(CALM to "काफ़ी देर हो गई। चलिए, उठकर एक लंबी अंगड़ाई ले लीजिए।"),
    joke("टीचर ने पूछा, \"पप्पू, सबसे ज़्यादा बर्फ़ कहाँ गिरती है?\"", "पप्पू बोला, \"ज़मीन पर!\""),
    paheli("हरी थी, मन भरी थी, लाख मोती जड़ी थी, राजा जी के बाग में दुशाला ओढ़े खड़ी थी।", "भुट्टा!"),
    staged(CALM to "आँखों को थोड़ा आराम दीजिए। बीस सेकंड तक दूर कहीं देखिए।"),
    joke("मम्मी ने पूछा, \"चिंटू, फ़्रिज खोलकर क्यों खड़े हो?\"", "चिंटू बोला, \"देख रहा हूँ, लाइट सच में बंद होती है या नहीं!\""),
    paheli("वो क्या है जो हमेशा ऊपर जाती है, पर नीचे कभी नहीं आती?", "हमारी उम्र!"),
    staged(CALM to "एक लंबी साँस अंदर।", CALM to "और धीरे धीरे बाहर।", HAPPY to "वाह, मज़ा आ गया!"),
    joke("पता है, मुझे नाश्ते में क्या पसंद है?", "माइक्रो चिप्स!"),
    paheli("वो क्या है जिसके पास सुइयाँ तो हैं, पर वो सिलाई नहीं करती?", "घड़ी!"),
    staged(HAPPY to "आज किसी को थैंक्यू बोला? बोलकर देखिए, अच्छा लगता है।"),
    joke("टीचर ने कहा, \"एक वाक्य बोलो, जिसमें चीनी हो।\" पप्पू बोला, \"मैंने चाय पी।\"", "टीचर ने पूछा, \"इसमें चीनी कहाँ है?\" पप्पू बोला, \"चाय में घुल गई!\""),
    paheli("एक थाल मोती से भरा, सबके सिर पर औंधा धरा।", "तारों भरा आसमान!"),
    staged(CALM to "कंधे ऊपर, कंधे नीचे।", HAPPY to "अब थोड़ा हल्का लगा ना?"),
    joke("डॉक्टर बोले, \"रोज़ सुबह दौड़ा कीजिए।\"", "मरीज़ बोला, \"दौड़ता तो हूँ डॉक्टर साहब, रोज़ मेरी बस छूट जाती है!\""),
    paheli("वो क्या है जो हमारा है, पर दूसरे उसे ज़्यादा इस्तेमाल करते हैं?", "हमारा नाम!"),
    staged(HAPPY to "कुछ नहीं, बस यूँ ही आवाज़ दी। मैं यहीं हूँ, पास में।"),
)

private val ENGLISH_STARTERS = listOf(
    joke("A baby mosquito came home from its first flight. \"How was it?\" asked its mum.", "\"Wonderful! Everyone was clapping for me!\""),
    riddle("What gets wetter the more it dries?", "A towel!"),
    staged(CALM to "Did you drink some water? Take a sip now."),
    joke("Do you know why the computer was cold?", "It left its windows open!"),
    riddle("What has lots of teeth, but never bites?", "A comb!"),
    staged(CALM to "It's been a while. Stand up and have a good long stretch."),
    joke("Why did the bicycle fall over?", "Because it was two tired!"),
    riddle("What can you catch, but never throw?", "A cold!"),
    staged(CALM to "Give your eyes a little rest. Look at something far away for twenty seconds."),
    joke("What do you call a bear with no teeth?", "A gummy bear!"),
    riddle("What goes up, but never comes down?", "Your age!"),
    staged(CALM to "Take a long breath in.", CALM to "And slowly let it out.", HAPPY to "Ah, that was nice!"),
    joke("Do you know what I like for breakfast?", "Microchips!"),
    riddle("What has hands, but can't clap?", "A clock!"),
    staged(HAPPY to "Did you say thank you to anyone today? Try it, it feels good."),
    joke("Why did the maths book look so sad?", "It had too many problems!"),
    riddle("What has a neck, but no head?", "A bottle!"),
    staged(CALM to "Shoulders up, shoulders down.", HAPPY to "That feels a bit lighter, doesn't it?"),
    joke("Why can't your nose be twelve inches long?", "Because then it would be a foot!"),
    riddle("What belongs to you, but other people use it more?", "Your name!"),
    staged(HAPPY to "Oh, nothing. I just wanted to say hi. I'm right here."),
)
