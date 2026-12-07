package com.bfl.bflwh.ui.common

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.bfl.bflwh.data.SettingsStore

/**
 * Alert for a wrong scan / scan message: an error tone plus a double vibration.
 * Sound on/off, volume and vibration on/off come from Settings > Scanner.
 */
object ScanAlert {

    private const val TONE_MS = 400

    // Alarm stream: the PDA is usually on silent, which mutes notification / system sounds.
    // One shared generator (creating one per scan can fail when too many are alive); its volume is fixed when
    // created, so it is recreated when the volume setting changes.
    private var tone: ToneGenerator? = null
    private var toneVolume = -1

    fun error(context: Context) {
        val settings = SettingsStore(context)
        if (settings.isAlertSoundEnabled) playTone(settings.alertVolume)
        if (settings.isAlertVibrationEnabled) vibrate(context)
    }

    @Synchronized
    private fun playTone(volume: Int) {
        if (volume <= 0) return
        runCatching {
            if (tone == null || toneVolume != volume) {
                tone?.release()
                tone = ToneGenerator(AudioManager.STREAM_ALARM, volume)
                toneVolume = volume
            }
            tone?.startTone(ToneGenerator.TONE_CDMA_ABBR_ALERT, TONE_MS)
        }.onFailure { tone = null }
    }

    private fun vibrate(context: Context) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Vibrator::class.java)
            }
            // buzz - pause - buzz
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 250, 120, 250), -1))
        }
    }
}
