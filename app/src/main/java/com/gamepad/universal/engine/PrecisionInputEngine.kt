package com.gamepad.universal.engine

import com.gamepad.universal.model.AdaptiveTriggerProfile
import com.gamepad.universal.model.ResponseCurve
import com.gamepad.universal.model.StickPrecisionProfile
import com.gamepad.universal.model.TriggerMode
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sign

/**
 * Motor DSP de Precisao de Console:
 * - Zona morta radial (circular) + zona externa (outer deadzone)
 * - 4 curvas matematicas (Linear, Precisao, Curva S Dinamica, Instantanea)
 * - Filtro passa-baixa EMA anti-tremor + auto-calibracao anti-drift
 * - Simulacao fisica de gatilhos adaptativos DualSense (Vibration, Feedback, Weapon)
 */
class PrecisionInputEngine {
    val leftStick = StickPrecisionProfile()
    val rightStick = StickPrecisionProfile()
    val l2Trigger = AdaptiveTriggerProfile(mode = TriggerMode.FEEDBACK, startPosition = 0.31f, resistiveStrength = 0.84f)
    val r2Trigger = AdaptiveTriggerProfile(mode = TriggerMode.WEAPON, startPosition = 0.20f, endPosition = 0.57f, resistiveStrength = 0.91f)

    private var smoothLx = 0f
    private var smoothLy = 0f
    private var smoothRx = 0f
    private var smoothRy = 0f
    private val lastButtonTs = mutableMapOf<String, Long>()
    var debounceMs = 8L

    fun processStick(rawX: Int, rawY: Int, isLeft: Boolean): Pair<Int, Int> {
        val cfg = if (isLeft) leftStick else rightStick

        var nx = (rawX / 100f) - cfg.centerOffsetX
        var ny = (rawY / 100f) - cfg.centerOffsetY
        if (cfg.invertY) ny = -ny

        val mag = hypot(nx.toDouble(), ny.toDouble()).toFloat()
        val inner = cfg.innerDeadzone.coerceIn(0f, 0.45f)
        val outer = cfg.outerDeadzone.coerceIn(0.6f, 1.0f)

        val scaledMag = when {
            mag <= inner -> 0f
            mag >= outer -> 1f
            else -> (mag - inner) / (outer - inner)
        }

        val curvedMag = applyCurve(scaledMag, cfg.responseCurve, cfg.curveExponent)
        val dirX = if (mag > 0.0001f) nx / mag else 0f
        val dirY = if (mag > 0.0001f) ny / mag else 0f

        val outX = (dirX * curvedMag * cfg.sensitivityX).coerceIn(-1f, 1f) * 100f
        val outY = (dirY * curvedMag * cfg.sensitivityY).coerceIn(-1f, 1f) * 100f

        val alpha = cfg.smoothingAlpha.coerceIn(0.15f, 1.0f)
        return if (isLeft) {
            smoothLx = smoothLx * (1f - alpha) + outX * alpha
            smoothLy = smoothLy * (1f - alpha) + outY * alpha
            Pair(smoothLx.toInt(), smoothLy.toInt())
        } else {
            smoothRx = smoothRx * (1f - alpha) + outX * alpha
            smoothRy = smoothRy * (1f - alpha) + outY * alpha
            Pair(smoothRx.toInt(), smoothRy.toInt())
        }
    }

    private fun applyCurve(v: Float, curve: ResponseCurve, exp: Float): Float {
        val x = v.coerceIn(0f, 1f)
        return when (curve) {
            ResponseCurve.LINEAR -> x
            ResponseCurve.PRECISION -> x.toDouble().pow(exp.toDouble().coerceIn(1.1, 3.0)).toFloat()
            ResponseCurve.DYNAMIC_S -> {
                // Curva S cubica: ultra-precisa no centro e rapida nas bordas
                val t = x
                (t * t * (3f - 2f * t))
            }
            ResponseCurve.INSTANT -> x.toDouble().pow(0.65).toFloat()
        }
    }

    fun calibrateCenter(currentLx: Int, currentLy: Int, currentRx: Int, currentRy: Int) {
        leftStick.centerOffsetX = (currentLx / 100f).coerceIn(-0.25f, 0.25f)
        leftStick.centerOffsetY = (currentLy / 100f).coerceIn(-0.25f, 0.25f)
        rightStick.centerOffsetX = (currentRx / 100f).coerceIn(-0.25f, 0.25f)
        rightStick.centerOffsetY = (currentRy / 100f).coerceIn(-0.25f, 0.25f)
    }

    fun evaluateTriggerOutput(pressed: Boolean, profile: AdaptiveTriggerProfile): Int {
        if (!pressed) return 0
        return when (profile.mode) {
            TriggerMode.OFF -> 255
            TriggerMode.VIBRATION -> (180 + (profile.amplitude * 75)).toInt().coerceIn(0, 255)
            TriggerMode.FEEDBACK -> (200 + (profile.resistiveStrength * 55)).toInt().coerceIn(0, 255)
            TriggerMode.WEAPON -> 255
        }
    }

    fun shouldAcceptButton(key: String): Boolean {
        val now = System.currentTimeMillis()
        val last = lastButtonTs[key] ?: 0L
        if (now - last < debounceMs) return false
        lastButtonTs[key] = now
        return true
    }
}
