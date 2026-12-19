package com.gamepad.universal.model

enum class TriggerMode(val code: Int) {
    OFF(0),
    VIBRATION(1),
    FEEDBACK(2),
    WEAPON(3);

    companion object {
        fun fromString(raw: String?): TriggerMode = when (raw?.uppercase()) {
            "VIBRATION" -> VIBRATION
            "FEEDBACK" -> FEEDBACK
            "WEAPON" -> WEAPON
            else -> OFF
        }
    }
}

enum class ResponseCurve {
    LINEAR,
    PRECISION,
    DYNAMIC_S,
    INSTANT;

    companion object {
        fun fromString(raw: String?): ResponseCurve = when (raw?.uppercase()) {
            "PRECISION" -> PRECISION
            "DYNAMIC_S" -> DYNAMIC_S
            "INSTANT" -> INSTANT
            else -> LINEAR
        }
    }
}

data class AdaptiveTriggerProfile(
    var mode: TriggerMode = TriggerMode.FEEDBACK,
    var startPosition: Float = 0.23f,
    var endPosition: Float = 0.57f,
    var resistiveStrength: Float = 0.84f,
    var amplitude: Float = 0.36f,
    var frequency: Float = 0.05f
)

data class StickPrecisionProfile(
    var innerDeadzone: Float = 0.08f,
    var outerDeadzone: Float = 0.96f,
    var responseCurve: ResponseCurve = ResponseCurve.PRECISION,
    var curveExponent: Float = 1.45f,
    var sensitivityX: Float = 1.0f,
    var sensitivityY: Float = 1.0f,
    var invertY: Boolean = false,
    var smoothingAlpha: Float = 0.55f,
    var centerOffsetX: Float = 0f,
    var centerOffsetY: Float = 0f
)

data class GamepadState(
    var dpadUp: Boolean = false,
    var dpadDown: Boolean = false,
    var dpadLeft: Boolean = false,
    var dpadRight: Boolean = false,
    var btnTop: Boolean = false,     // Triangle
    var btnRight: Boolean = false,   // Circle
    var btnBottom: Boolean = false,  // Cross
    var btnLeft: Boolean = false,    // Square
    var l1: Boolean = false,
    var r1: Boolean = false,
    var l2: Boolean = false,
    var r2: Boolean = false,
    var l2Value: Int = 0,            // 0..255
    var r2Value: Int = 0,            // 0..255
    var l3: Boolean = false,
    var r3: Boolean = false,
    var share: Boolean = false,
    var options: Boolean = false,
    var home: Boolean = false,
    var touchpad: Boolean = false,
    var micMuted: Boolean = false,
    var lx: Int = 0,                 // -100..100
    var ly: Int = 0,                 // -100..100
    var rx: Int = 0,                 // -100..100
    var ry: Int = 0,                 // -100..100
    var lightColor: String = "#0070D1",
    var controllerType: String = "PS5",
    var l2Mode: Int = TriggerMode.FEEDBACK.code,
    var r2Mode: Int = TriggerMode.WEAPON.code
) {
    fun toHidReport(): ByteArray {
        var b0 = 0
        var b1 = 0
        if (btnBottom) b0 = b0 or 0x01
        if (btnRight) b0 = b0 or 0x02
        if (btnLeft) b0 = b0 or 0x04
        if (btnTop) b0 = b0 or 0x08
        if (l1) b0 = b0 or 0x10
        if (r1) b0 = b0 or 0x20
        if (l2) b0 = b0 or 0x40
        if (r2) b0 = b0 or 0x80

        if (share) b1 = b1 or 0x01
        if (options) b1 = b1 or 0x02
        if (l3) b1 = b1 or 0x04
        if (r3) b1 = b1 or 0x08
        if (home) b1 = b1 or 0x10
        if (dpadUp) b1 = b1 or 0x20
        if (dpadDown) b1 = b1 or 0x40
        if (dpadLeft) b1 = b1 or 0x80

        fun conv(v: Int): Byte = ((v + 100) * 255 / 200).coerceIn(0, 255).toByte()
        return byteArrayOf(
            b0.toByte(),
            b1.toByte(),
            conv(lx),
            conv(ly),
            conv(rx),
            conv(ry),
            l2Value.coerceIn(0, 255).toByte(),
            r2Value.coerceIn(0, 255).toByte()
        )
    }

    fun toJson(): String =
        "{\"type\":\"$controllerType\",\"light\":\"$lightColor\",\"axes\":{\"lx\":$lx,\"ly\":$ly,\"rx\":$rx,\"ry\":$ry},\"triggers\":{\"l2\":$l2Value,\"r2\":$r2Value,\"l2Mode\":$l2Mode,\"r2Mode\":$r2Mode},\"buttons\":{\"CROSS\":$btnBottom,\"CIRCLE\":$btnRight,\"SQUARE\":$btnLeft,\"TRIANGLE\":$btnTop,\"L1\":$l1,\"R1\":$r1,\"L2\":$l2,\"R2\":$r2,\"L3\":$l3,\"R3\":$r3,\"SHARE\":$share,\"OPTIONS\":$options,\"PS\":$home,\"TOUCHPAD\":$touchpad,\"UP\":$dpadUp,\"DOWN\":$dpadDown,\"LEFT\":$dpadLeft,\"RIGHT\":$dpadRight}}"
}
