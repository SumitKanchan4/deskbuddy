package app.deskbuddy

import app.deskbuddy.Feeling.ANGRY
import app.deskbuddy.Feeling.CALM
import app.deskbuddy.Feeling.HAPPY
import app.deskbuddy.Feeling.SAD
import app.deskbuddy.Feeling.SCARED
import app.deskbuddy.Feeling.SURPRISED

/*
 * Old folk tales, retold for Kubo with names, a moral and a feeling for each part. Gemma's own stories had weak plots and
 * wrong feelings, so it only makes one up about something these don't cover.
 */

/** A tale ready to tell. [about] finds it by topic in what was heard, as [plain] spells it. */
class Tale(val about: Regex, vararg val parts: Pair<Feeling, String>) {
    /** For the voice: a pause after each part, and its feeling in front. */
    val staged = staged(*parts)
}

internal fun staged(vararg parts: Pair<Feeling, String>) = parts.joinToString(PAUSE) { (feeling, text) -> feeling.mark + text }

fun tales(language: BuddyLanguage) = if (language == BuddyLanguage.ENGLISH) ENGLISH_TALES else HINDI_TALES

/** Which tale to tell: the one asked for, else number [next]. Null if the topic is one only Gemma can try. */
fun pickTale(heard: String, next: Int): Int? {
    val t = plain(heard)
    val asked = HINDI_TALES.indices.filter { HINDI_TALES[it].about.containsMatchIn(t) }
    return when {
        asked.isNotEmpty() -> asked.minBy { (it - next).mod(HINDI_TALES.size) } // of two about lions, the one not told lately
        TOPIC.containsMatchIn(t) -> null
        else -> next.mod(HINDI_TALES.size)
    }
}

private val TOPIC = Regex("\\S (की|के|वाली) (एक |कोई )?(कहानी|स्टोरी|किस्सा)|अबाउट|के बारे में")

private val LION = Regex("शेर|लायन|खरगोश|रैबिट")
private val ELEPHANT = Regex("हाथी|एलिफ[ेै]ंट|चींटी|चीटी")
private val TORTOISE = Regex("कछुआ|कछुए|टॉर्टो?इ[सज]|खरगोश|रैबिट")
private val CROW = Regex("कौआ|कौवा|कौए|कौवे|क्रो( |$)|चिडिया")
private val MONKEY = Regex("बंदर|मंकी|मगरमच्छ|क्रोकोडाइल")
private val KING = Regex("राजा|किंग")
private val CATS = Regex("बिल्ली|बिल्लियों|कैट( |$)|बंदर|मंकी")
private val WOLF = Regex("भेडिया|भेडिये|वुल्फ|गडरिया|गडरिये")

private val HINDI_TALES = listOf(
    Tale(LION,
        CALM to "एक जंगल में शेरू नाम का शेर रहता था, और चीकू नाम का एक छोटा सा खरगोश।",
        ANGRY to "शेरू रोज़ दहाड़ता, \"इस जंगल का राजा मैं हूँ! सब मुझसे डरो!\"",
        SCARED to "एक दिन उसने चीकू को पकड़ लिया। चीकू थर थर काँपने लगा।",
        SURPRISED to "तभी चीकू को एक तरकीब सूझी। वो बोला, \"महाराज, कुएँ में तो आपसे भी बड़ा शेर बैठा है!\"",
        ANGRY to "शेरू गुस्से से गरजा, \"मुझसे बड़ा? अभी दिखाओ मुझे!\"",
        SURPRISED to "उसने कुएँ में झाँका, तो पानी में उसे अपनी ही परछाईं दिखी। वो उसी पर कूद पड़ा! छपाक!",
        HAPPY to "चीकू खुशी से उछल पड़ा, और पूरा जंगल नाचने लगा।",
        CALM to "सीख: अक्ल, ताकत से बड़ी होती है।"),
    Tale(ELEPHANT,
        CALM to "गोलू हाथी बहुत बड़ा था, और चिंकी चींटी बहुत छोटी।",
        HAPPY to "गोलू उसे देखकर हँसता, \"अरे चिंकी, तुम इतनी छोटी हो, तुम किस काम की?\"",
        SAD to "चिंकी चुपचाप सिर झुकाकर चली जाती। उसे बहुत बुरा लगता था।",
        SCARED to "एक दिन गोलू ज़ोर से चिल्लाया, \"बचाओ! मेरे पैर में काँटा चुभ गया!\"",
        SAD to "उसकी मोटी सूँड से काँटा निकला ही नहीं। वो दर्द से रोने लगा।",
        SURPRISED to "तभी चिंकी दौड़ी आई। वो पैर पर चढ़ी, और झट से काँटा खींच लिया!",
        HAPPY to "गोलू बोला, \"माफ़ करना चिंकी, आज से तुम मेरी सबसे अच्छी दोस्त हो।\"",
        CALM to "सीख: कोई भी छोटा या बेकार नहीं होता।"),
    Tale(TORTOISE,
        CALM to "चुन्नू खरगोश बहुत तेज़ दौड़ता था, और धीरू कछुआ बहुत धीरे चलता था।",
        HAPPY to "चुन्नू हँसकर बोला, \"धीरू, मुझसे दौड़ लगाओगे? तुम तो कल पहुँचोगे!\"",
        CALM to "धीरू मुस्कुराया और बोला, \"चलो, लगाते हैं दौड़।\"",
        SURPRISED to "दौड़ शुरू हुई, और चुन्नू हवा की तरह गायब हो गया!",
        CALM to "आधे रास्ते में उसने सोचा, थोड़ा सो लेता हूँ। पर धीरू रुका नहीं, बस चलता रहा।",
        SCARED to "चुन्नू की आँख खुली, तो वो घबरा गया। \"अरे नहीं! धीरू तो आगे निकल गया!\"",
        HAPPY to "वो भागा, पर तब तक धीरू जीत चुका था। सबने ज़ोर से तालियाँ बजाईं।",
        CALM to "सीख: जो रुकता नहीं, वही जीतता है।"),
    Tale(CROW,
        CALM to "गर्मी के दिन थे। कालू कौआ और मिट्ठी चिड़िया पानी ढूँढ रहे थे।",
        SAD to "मिट्ठी थककर बोली, \"कालू, अब मुझसे उड़ा नहीं जाता। बहुत प्यास लगी है।\"",
        SURPRISED to "तभी कालू को एक घड़ा दिखा! पर पानी बहुत नीचे था।",
        SAD to "मिट्ठी की आँखें भर आईं, \"अब क्या होगा?\"",
        CALM to "कालू ने सोचा, फिर एक कंकड़ उठाकर घड़े में डाला। फिर दूसरा, फिर तीसरा।",
        SURPRISED to "\"अरे देखो!\" मिट्ठी चिल्लाई, \"पानी ऊपर आ रहा है!\"",
        HAPPY to "दोनों ने जी भरकर पानी पिया, और खुशी से गाते हुए उड़ गए।",
        CALM to "सीख: हिम्मत और दिमाग से हर मुश्किल हल होती है।"),
    Tale(MONKEY,
        CALM to "मोंटू बंदर जामुन के पेड़ पर रहता था। वो रोज़ अपने दोस्त मगरू मगरमच्छ को जामुन खिलाता।",
        HAPPY to "एक दिन मगरू बोला, \"चलो दोस्त, मेरी पीठ पर बैठो, तुम्हें नदी घुमाता हूँ!\"",
        SCARED to "बीच नदी में मगरू बोला, \"माफ़ करना, मेरी पत्नी को तुम्हारा दिल खाना है।\" मोंटू डर गया!",
        CALM to "पर उसने अपना डर छुपाया और बोला, \"अरे, दिल तो मैं पेड़ पर ही भूल आया। चलो, ले आते हैं।\"",
        SURPRISED to "मगरू वापस मुड़ा, और किनारा आते ही मोंटू कूदकर पेड़ पर चढ़ गया!",
        ANGRY to "वो ऊपर से बोला, \"दिल कोई पेड़ पर रखता है क्या? तुमने दोस्ती तोड़ी है, मगरू!\"",
        SAD to "मगरू सिर झुकाकर लौट गया। उसने अपना सबसे अच्छा दोस्त खो दिया था।",
        CALM to "सीख: मुसीबत में घबराना नहीं चाहिए, और दोस्त को कभी धोखा नहीं देना चाहिए।"),
    Tale(KING,
        CALM to "राजा वीरसेन बूढ़े हो गए थे। उन्होंने सब बच्चों को एक एक बीज दिया।",
        HAPPY to "वो बोले, \"जिसका पौधा सबसे अच्छा होगा, वही अगला राजा बनेगा!\"",
        SAD to "छोटे मोहन ने रोज़ पानी दिया, पर उसके गमले में कुछ नहीं उगा। वो बहुत रोया।",
        SCARED to "एक साल बाद सब बच्चे बड़े बड़े पौधे लाए। मोहन खाली गमला लेकर काँपता हुआ खड़ा था।",
        ANGRY to "राजा ने कड़ककर पूछा, \"तुम्हारा गमला खाली क्यों है?\"",
        SAD to "मोहन बोला, \"महाराज, मैंने बहुत कोशिश की, पर बीज उगा ही नहीं।\"",
        SURPRISED to "राजा मुस्कुराए, \"मैंने सबको उबले हुए बीज दिए थे! वो उग ही नहीं सकते थे!\"",
        HAPPY to "\"सिर्फ मोहन ने सच बोला। यही अगला राजा है!\"",
        CALM to "सीख: सच बोलने वाला ही असली राजा होता है।"),
    Tale(CATS,
        CALM to "रानी और सोना नाम की दो बिल्लियों को एक रोटी मिली।",
        ANGRY to "रानी बोली, \"रोटी मेरी है!\" सोना चिल्लाई, \"नहीं, पहले मैंने देखी थी!\"",
        HAPPY to "तभी नटखट बंदर आया और बोला, \"लड़ो मत, मैं बराबर बराबर बाँट देता हूँ।\"",
        SURPRISED to "उसने रोटी के दो टुकड़े किए। \"अरे, यह तो बड़ा है!\" और उसमें से एक कौर खा गया।",
        SURPRISED to "\"अब दूसरा बड़ा हो गया!\" उसने उसमें से भी खा लिया।",
        SCARED to "दोनों बिल्लियाँ घबराकर बोलीं, \"बस करो, बस करो! रोटी खत्म हो जाएगी!\"",
        SAD to "पर तब तक रोटी खत्म हो चुकी थी। रानी और सोना भूखी रह गईं।",
        CALM to "सीख: आपस में लड़ने से फायदा कोई और ले जाता है।"),
    Tale(WOLF,
        CALM to "राजू नाम का लड़का पहाड़ी पर भेड़ें चराता था। उसके पास भोली नाम की एक प्यारी भेड़ थी।",
        HAPPY to "एक दिन उसे मज़ाक सूझा। वो चिल्लाया, \"भेड़िया आया! भेड़िया आया!\"",
        ANGRY to "गाँव वाले दौड़े आए। रामू काका गुस्से से बोले, \"राजू, यहाँ तो कोई भेड़िया नहीं है!\"",
        HAPPY to "राजू पेट पकड़कर हँसा। अगले दिन उसने फिर वही मज़ाक किया।",
        SCARED to "फिर एक शाम सच में भेड़िया आ गया! राजू काँपते हुए चिल्लाया, \"बचाओ! भेड़िया आया!\"",
        SAD to "पर इस बार कोई नहीं आया। सबको लगा, राजू फिर झूठ बोल रहा है।",
        SAD to "भेड़िया भोली को उठा ले गया, और राजू रोता रह गया।",
        CALM to "सीख: झूठ बोलने वाले के सच पर भी कोई भरोसा नहीं करता।"),
)

// The same tales in the same order.
private val ENGLISH_TALES = listOf(
    Tale(LION,
        CALM to "In a forest lived Sheru the lion, and a little rabbit called Chiku.",
        ANGRY to "Every day Sheru roared, \"I am the king here! Be afraid of me!\"",
        SCARED to "One day he caught Chiku. The little rabbit shook with fear.",
        SURPRISED to "Then Chiku had an idea. \"Your Majesty, there is an even bigger lion in the well!\"",
        ANGRY to "\"Bigger than me?\" roared Sheru. \"Show me, right now!\"",
        SURPRISED to "He looked into the well, saw his own reflection, and jumped right at it! Splash!",
        HAPPY to "Chiku hopped with joy, and the whole forest danced.",
        CALM to "The moral: a clever mind beats a strong body."),
    Tale(ELEPHANT,
        CALM to "Golu the elephant was very big, and Chinki the ant was very small.",
        HAPPY to "Golu always laughed at her. \"You are so tiny, Chinki! What use are you?\"",
        SAD to "Chinki walked away with her head down. It hurt her every time.",
        SCARED to "One day Golu cried out, \"Help! There is a thorn in my foot!\"",
        SAD to "His big trunk could not pull it out. He began to cry.",
        SURPRISED to "Then Chinki came running, climbed up his foot, and pulled the thorn right out!",
        HAPPY to "\"I'm sorry, Chinki,\" said Golu. \"From today you are my best friend.\"",
        CALM to "The moral: nobody is too small to help."),
    Tale(TORTOISE,
        CALM to "Chunnu the rabbit ran very fast, and Dheeru the tortoise walked very slowly.",
        HAPPY to "Chunnu laughed, \"Want to race me, Dheeru? You will get there tomorrow!\"",
        CALM to "Dheeru only smiled and said, \"All right, let's race.\"",
        SURPRISED to "The race began, and Chunnu was gone like the wind!",
        CALM to "Halfway there he lay down for a nap. But Dheeru did not stop. He just kept walking.",
        SCARED to "Chunnu woke up with a shock. \"Oh no! Dheeru is ahead of me!\"",
        HAPPY to "He ran and ran, but Dheeru had already won. Everybody clapped and cheered.",
        CALM to "The moral: keep going, and you will get there."),
    Tale(CROW,
        CALM to "It was a hot summer. Kalu the crow and Mithi the sparrow were looking for water.",
        SAD to "\"I can't fly any more, Kalu,\" said Mithi. \"I'm so thirsty.\"",
        SURPRISED to "Then Kalu saw a pot! But the water was far down inside.",
        SAD to "Mithi's eyes filled with tears. \"What do we do now?\"",
        CALM to "Kalu thought for a while. He dropped a pebble into the pot, then another, and then one more.",
        SURPRISED to "\"Look!\" cried Mithi. \"The water is coming up!\"",
        HAPPY to "They both drank as much as they liked, and flew away singing.",
        CALM to "The moral: think calmly, and you will find a way."),
    Tale(MONKEY,
        CALM to "Montu the monkey lived in a fruit tree. Every day he shared the fruit with his friend Magru the crocodile.",
        HAPPY to "One day Magru said, \"Sit on my back, my friend, and I'll show you the river!\"",
        SCARED to "In the middle of the river he said, \"I'm sorry, my wife wants to eat your heart.\" Montu was terrified!",
        CALM to "But he hid his fear and said, \"Oh, I left my heart in the tree. Let's go and get it.\"",
        SURPRISED to "Magru turned around, and at the shore Montu jumped straight up into his tree!",
        ANGRY to "\"Who keeps his heart in a tree?\" he shouted. \"You broke our friendship, Magru!\"",
        SAD to "Magru swam away with his head down. He had lost his best friend.",
        CALM to "The moral: stay calm in trouble, and never cheat a friend."),
    Tale(KING,
        CALM to "King Veersen had grown old. He gave every child in the land one seed.",
        HAPPY to "\"Whoever grows the best plant will be the next king!\" he said.",
        SAD to "Little Mohan watered his pot every day, but nothing grew. He cried and cried.",
        SCARED to "After a year the children brought big, beautiful plants. Mohan stood there shaking, with an empty pot.",
        ANGRY to "\"Why is your pot empty?\" asked the king in a loud voice.",
        SAD to "\"Your Majesty, I tried so hard,\" said Mohan, \"but the seed did not grow.\"",
        SURPRISED to "The king smiled. \"I gave everyone boiled seeds! They could never grow!\"",
        HAPPY to "\"Only Mohan told the truth. He is the next king!\"",
        CALM to "The moral: it takes courage to be honest, and it is worth it."),
    Tale(CATS,
        CALM to "Two cats called Rani and Sona found a piece of bread.",
        ANGRY to "\"It's mine!\" said Rani. \"No, I saw it first!\" shouted Sona.",
        HAPPY to "A cheeky monkey came along. \"Don't fight,\" he said. \"I will share it fairly.\"",
        SURPRISED to "He broke the bread in two. \"Oh, this half is bigger!\" And he took a bite of it.",
        SURPRISED to "\"Now the other one is bigger!\" And he took a bite of that one too.",
        SCARED to "\"Stop, stop!\" cried the cats. \"There will be nothing left!\"",
        SAD to "But the bread was already gone, and Rani and Sona stayed hungry.",
        CALM to "The moral: when friends fight, somebody else wins."),
    Tale(WOLF,
        CALM to "A boy called Raju looked after the sheep on a hill. His favourite was a sweet little sheep called Bholi.",
        HAPPY to "One day he wanted some fun. He shouted, \"Wolf! Wolf!\"",
        ANGRY to "The villagers came running. \"Raju, there is no wolf here!\" said old Uncle Ramu angrily.",
        HAPPY to "Raju laughed until his tummy hurt. The next day he did it again.",
        SCARED to "Then one evening a wolf really came! Raju screamed, \"Help! Wolf!\"",
        SAD to "But this time nobody came. Everyone thought he was lying again.",
        SAD to "The wolf carried Bholi away, and Raju sat there and cried.",
        CALM to "The moral: nobody believes a liar, even when he tells the truth."),
)
