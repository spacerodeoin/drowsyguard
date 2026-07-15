package com.example.drowsyguard.alert

import android.content.Context
import android.media.AudioAttributes
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Plays an audible + haptic alert while the driver is assessed as drowsy.
 *
 * Uses [ToneGenerator] so the demo needs no bundled audio asset; swap in a looping
 * [android.media.MediaPlayer] over a `res/raw` alarm clip for a louder, richer sound.
 */
class AlarmController(context: Context) {

    private val appContext = context.applicationContext

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = appContext.getSystemService(VibratorManager::class.java)
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        appContext.getSystemService(Vibrator::class.java)
    }

    private var toneGenerator: ToneGenerator? = null
    private var alarming = false

    fun start() {
        if (alarming) return
        alarming = true

        toneGenerator = runCatching {
            ToneGenerator(AudioAttributes.CONTENT_TYPE_SONIFICATION, ALARM_VOLUME)
        }.getOrNull()
        toneGenerator?.startTone(ToneGenerator.TONE_CDMA_ABBR_ALERT, TONE_DURATION_MS)

        vibrator?.let { v ->
            val pattern = longArrayOf(0, 400, 200, 400)
            v.vibrate(VibrationEffect.createWaveform(pattern, 0))
        }
    }

    fun stop() {
        if (!alarming) return
        alarming = false
        toneGenerator?.stopTone()
        toneGenerator?.release()
        toneGenerator = null
        vibrator?.cancel()
    }

    /** Convenience: start or stop based on a boolean drowsy flag. */
    fun setDrowsy(drowsy: Boolean) {
        if (drowsy) start() else stop()
    }

    fun release() {
        stop()
    }

    private companion object {
        const val ALARM_VOLUME = 100
        const val TONE_DURATION_MS = 60_000
    }
}
