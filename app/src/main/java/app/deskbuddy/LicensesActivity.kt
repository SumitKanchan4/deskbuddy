package app.deskbuddy

import android.app.Activity
import android.os.Bundle
import android.text.util.Linkify
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** The open-source parts inside DeskBuddy and their licences, as those licences require. */
class LicensesActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        val notices = TextView(this).apply { textSize = 12f; setTextIsSelectable(true) }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            addView(TextView(context).apply { textSize = 16f; autoLinkMask = Linkify.WEB_URLS; text = SUMMARY })
            addView(Button(context).apply {
                text = "Show licence texts"
                setOnClickListener {
                    isEnabled = false
                    notices.text = listOf("apache-2.0.txt", "onnxruntime.txt", "onnxruntime-third-party.txt",
                        "indicconformer.txt", "silero-vad.txt", "litertlm-third-party.txt")
                        .joinToString("\n\n\n") { assets.open("licenses/$it").bufferedReader().use { r -> r.readText() } }
                }
            })
            addView(notices)
        }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(column) })
    }

    private companion object {
        val SUMMARY = """
            Open-source licences

            $BUDDY_NAME's voice, hearing and thinking run entirely on this phone using:

            • Kokoro-82M voice model and voices, by hexgrad. Apache License 2.0.
              huggingface.co/hexgrad/Kokoro-82M

            • English pronunciation dictionary from misaki, by hexgrad. Apache License 2.0.
              github.com/hexgrad/misaki

            • sherpa-onnx 2.0.4, by the k2-fsa project. Apache License 2.0.
              github.com/k2-fsa/sherpa-onnx

            • ONNX Runtime 1.28.2, by Microsoft. MIT License, with the third-party notices below.
              github.com/microsoft/onnxruntime

            • IndicConformer Hindi speech recognition model, by AI4Bharat. MIT License.
              github.com/AI4Bharat/IndicConformerASR

            • Silero VAD speech detector, by the Silero Team. MIT License.
              github.com/snakers4/silero-vad

            • Gemma 4 E2B language model, by Google. Apache License 2.0.
              huggingface.co/litert-community/gemma-4-E2B-it-litert-lm

            • LiteRT-LM 0.19.1, by Google. Apache License 2.0, with the third-party notices below.
              github.com/google-ai-edge/LiteRT-LM

            • Gson 2.14.0, by Google. Apache License 2.0.
              github.com/google/gson

            • Kotlin libraries 2.4.0 and coroutines 1.11.0, by JetBrains. Apache License 2.0.
              github.com/JetBrains/kotlin, github.com/Kotlin/kotlinx.coroutines

            The weather and the news come from the internet:

            • Weather data by Open-Meteo.com, rounded and put into words. Creative Commons Attribution 4.0.
              https://open-meteo.com, https://creativecommons.org/licenses/by/4.0/

            • News from "In the news" on Wikipedia, by its authors, without the notes about pictures. Creative Commons Attribution-ShareAlike 4.0.
              https://en.wikipedia.org/wiki/Template:In_the_news, https://creativecommons.org/licenses/by-sa/4.0/

        """.trimIndent()
    }
}
