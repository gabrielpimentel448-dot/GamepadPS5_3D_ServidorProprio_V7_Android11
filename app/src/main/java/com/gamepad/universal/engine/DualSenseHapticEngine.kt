package com.gamepad.universal.engine

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import com.gamepad.universal.model.AdaptiveTriggerProfile
import com.gamepad.universal.model.TriggerMode

/**
 * Sintetizador de Vibracao Tatil DualSense (Android 11 / API 30):
 * Simula os 3 modos oficiais dos gatilhos adaptativos (Vibration, Feedback, Weapon)
 * alem de assinatura tatil diferenciada por botao PlayStation.
 */
class DualSenseHapticEngine(ctx: Context) {
    @Suppress("DEPRECATION")
    private val vibrator = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    var enabled: Boolean = true
    var globalIntensity: Float = 0.85f // 0.0..1.0

    fun playAdaptiveTrigger(profile: AdaptiveTriggerProfile) {
        if (!enabled) return
        val v = vibrator ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            v.vibrate(25)
            return
        }

        val effect = when (profile.mode) {
            TriggerMode.OFF -> VibrationEffect.createOneShot(14, scaleAmp(130))
            TriggerMode.VIBRATION -> {
                // Frequencia (0.05..1.0) controla intervalo; Amplitude controla intensidade
                val pulseMs = (42 - (profile.frequency * 30f)).toLong().coerceIn(10L, 45L)
                val gapMs = (36 - (profile.frequency * 26f)).toLong().coerceIn(8L, 40L)
                val amp = scaleAmp((60 + profile.amplitude * 195f).toInt())
                val startDelay = (profile.startPosition * 25f).toLong().coerceIn(0L, 25L)
                VibrationEffect.createWaveform(
                    longArrayOf(startDelay, pulseMs, gapMs, pulseMs, gapMs, pulseMs),
                    intArrayOf(0, amp, 0, amp, 0, (amp * 0.8f).toInt().coerceAtLeast(1)),
                    -1
                )
            }
            TriggerMode.FEEDBACK -> {
                // Resistencia progressiva continua a partir de startPosition
                val startDelay = (profile.startPosition * 22f).toLong().coerceIn(0L, 25L)
                val amp1 = scaleAmp((70 + profile.resistiveStrength * 110f).toInt())
                val amp2 = scaleAmp((90 + profile.resistiveStrength * 165f).toInt())
                VibrationEffect.createWaveform(
                    longArrayOf(startDelay, 22, 10, 32),
                    intArrayOf(0, amp1, 0, amp2),
                    -1
                )
            }
            TriggerMode.WEAPON -> {
                // Pre-tensao de startPosition ate endPosition + estalo seco (gatilho de arma)
                val travelMs = ((profile.endPosition - profile.startPosition).coerceIn(0.05f, 0.8f) * 45f).toLong()
                val preAmp = scaleAmp((50 + profile.resistiveStrength * 90f).toInt())
                val snapAmp = scaleAmp((120 + profile.resistiveStrength * 135f).toInt())
                VibrationEffect.createWaveform(
                    longArrayOf(0, travelMs, 14, 24),
                    intArrayOf(0, preAmp, 0, snapAmp),
                    -1
                )
            }
        }
        v.vibrate(effect)
    }

    fun playButton(key: String) {
        if (!enabled) return
        val v = vibrator ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            v.vibrate(16)
            return
        }
        val effect = when (key) {
            "CROSS", "CIRCLE", "SQUARE", "TRIANGLE" ->
                VibrationEffect.createOneShot(16, scaleAmp(175))
            "UP", "DOWN", "LEFT", "RIGHT" ->
                VibrationEffect.createWaveform(longArrayOf(0, 11, 12, 9), intArrayOf(0, scaleAmp(150), 0, scaleAmp(110)), -1)
            "L1", "R1" ->
                VibrationEffect.createOneShot(22, scaleAmp(200))
            "PS" ->
                VibrationEffect.createWaveform(longArrayOf(0, 26, 30, 26), intArrayOf(0, scaleAmp(220), 0, scaleAmp(220)), -1)
            "L3", "R3", "TOUCHPAD" ->
                VibrationEffect.createOneShot(20, scaleAmp(185))
            else ->
                VibrationEffect.createOneShot(14, scaleAmp(140))
        }
        v.vibrate(effect)
    }

    private fun scaleAmp(raw: Int): Int =
        (raw * globalIntensity).toInt().coerceIn(1, 255)
}
