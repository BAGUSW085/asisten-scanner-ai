package com.smartscanning.efi.input

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * FR-66 & §8.7: Umpan balik getar (haptic) & bunyi klik halus yang menghormati pengaturan pengguna.
 */
class FeedbackController(private val context: Context) {

    @Volatile var soundEnabled: Boolean = true
    @Volatile var hapticEnabled: Boolean = true

    fun clickFeedback() {
        if (hapticEnabled) vibrateMs(24L, 90)
        if (soundEnabled) playTone(ToneGenerator.TONE_PROP_BEEP, 35)
    }

    fun evidenceCapturedFeedback() {
        if (hapticEnabled) vibrateMs(45L, 140)
        if (soundEnabled) playTone(ToneGenerator.TONE_PROP_ACK, 70)
    }

    fun criticalAlertFeedback() {
        if (hapticEnabled) vibrateMs(90L, 220)
        if (soundEnabled) playTone(ToneGenerator.TONE_PROP_BEEP2, 110)
    }

    private fun vibrateMs(durationMs: Long, amplitude: Int) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
        } catch (_: Exception) {}
    }

    private fun playTone(toneType: Int, durationMs: Int) {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 45)
            tg.startTone(toneType, durationMs)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                try { tg.release() } catch (_: Exception) {}
            }, durationMs + 100L)
        } catch (_: Exception) {}
    }
}
