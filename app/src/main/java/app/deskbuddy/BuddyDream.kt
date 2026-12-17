package app.deskbuddy

import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import android.os.Bundle
import android.service.dreams.DreamService
import android.speech.tts.TextToSpeech
import android.util.Log
import java.time.LocalTime

/** The screen saver: shows Pip, greets you once, and runs the mic test in debug builds. */
class BuddyDream : DreamService() {

    private lateinit var face: FaceView
    private var tts: TextToSpeech? = null
    private var mic: MicProbe? = null
    private var boost: LoudnessEnhancer? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = true // touches go to Pip instead of ending the dream
        isFullscreen = true
        face = FaceView(this)
        setContentView(face)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                // TTS plays quieter than other media, so Pip's own audio session gets a boost; system volume is untouched.
                val session = getSystemService(AudioManager::class.java).generateAudioSessionId()
                boost = runCatching { LoudnessEnhancer(session).apply { setTargetGain(VOICE_BOOST_MB); enabled = true } }
                    .onFailure { Log.w("DeskBuddy", "no loudness boost", it) }.getOrNull()
                val params = Bundle().apply { putInt(TextToSpeech.Engine.KEY_PARAM_SESSION_ID, session) }
                tts?.speak(greeting(LocalTime.now().hour), TextToSpeech.QUEUE_FLUSH, params, "greet")
            } else {
                Log.w("DeskBuddy", "TTS init failed: $status")
            }
        }
        // Phase 1 mic test: debug builds only, until Phase 2 adds real listening.
        if (BuildConfig.DEBUG) mic = MicProbe(this) { level, status -> face.post { face.setMic(level, status) } }.also { it.start() }
    }

    override fun onDreamingStopped() {
        mic?.stop()
        mic = null
        tts?.shutdown()
        tts = null
        boost?.release()
        boost = null
        super.onDreamingStopped()
    }

    private companion object {
        const val VOICE_BOOST_MB = 800 // +8 dB, tuned by ear on the Pixel 7a speaker
    }
}
