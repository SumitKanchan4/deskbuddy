package app.deskbuddy

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log
import kotlin.math.max

/**
 * Phase 1 test: does the mic deliver real audio while the screen saver runs (locked or not)?
 * Android often feeds background apps silent zeros instead of failing, so this checks levels.
 * Audio stays in memory and is never stored or sent anywhere.
 */
class MicProbe(private val ctx: Context, private val onLevel: (Float, String) -> Unit) {

    @Volatile private var running = false
    private var thread: Thread? = null

    fun start() {
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "no RECORD_AUDIO permission")
            onLevel(0f, "mic: no permission")
            return
        }
        running = true
        thread = Thread(::loop, "DeskBuddyMic").apply { start() }
    }

    fun stop() {
        running = false
        thread?.join(500)
        thread = null
    }

    private fun loop() {
        val km = ctx.getSystemService(KeyguardManager::class.java)
        val minBytes = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, max(minBytes, RATE)) // at least 0.5 s of buffer
        } catch (e: SecurityException) { // permission revoked after start()
            Log.e(TAG, "AudioRecord failed", e)
            onLevel(0f, "mic: no permission")
            return
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "AudioRecord failed", e)
            onLevel(0f, "mic: ${e.javaClass.simpleName}")
            return
        }
        try {
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord not initialized")
                onLevel(0f, "mic: init failed")
                return
            }
            rec.startRecording()
            Log.i(TAG, "start recordingState=${rec.recordingState} locked=${km.isKeyguardLocked}")
            val buf = ShortArray(RATE / 10) // 100 ms
            var peak = 0.0
            var lastLog = SystemClock.uptimeMillis()
            var status = "mic: listening"
            while (running) {
                val n = rec.read(buf, 0, buf.size)
                if (n < 0) {
                    Log.e(TAG, "read error $n")
                    onLevel(0f, "mic: read error $n")
                    return
                }
                val level = rms(buf, n)
                peak = max(peak, level)
                val now = SystemClock.uptimeMillis()
                if (now - lastLog >= 2000) {
                    val locked = km.isKeyguardLocked
                    val silenced = rec.activeRecordingConfiguration?.isClientSilenced
                    val verdict = if (peak == 0.0) "SILENCED (all zeros)" else "ok"
                    Log.i(TAG, "peak=%.4f %s locked=%b clientSilenced=%s".format(peak, verdict, locked, silenced))
                    status = "mic: $verdict" + if (locked) ", locked" else ""
                    peak = 0.0
                    lastLog = now
                }
                onLevel(level.toFloat(), status)
            }
        } finally {
            if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) rec.stop()
            rec.release()
            Log.i(TAG, "stopped")
        }
    }

    private companion object {
        const val TAG = "DeskBuddyMic"
        const val RATE = 16000
    }
}
