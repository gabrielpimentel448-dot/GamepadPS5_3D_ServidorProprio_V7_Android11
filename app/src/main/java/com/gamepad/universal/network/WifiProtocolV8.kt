package com.gamepad.universal.network

import com.gamepad.universal.model.GamepadState
import java.nio.ByteBuffer

/**
 * Protocolo Binario V8 (20 bytes fixos, baixa latencia 60Hz/120Hz):
 * [MAGIC 0x47 0x50][VER 0x08][SEQ 4B][TYPE 1B][B0][B1][EXTRA][LX][LY][RX][RY][L2][R2][L2_MODE][R2_MODE][CRC]
 */
object WifiProtocolV8 {
    const val PACKET_SIZE = 20
    const val MAGIC1: Byte = 0x47
    const val MAGIC2: Byte = 0x50
    const val VERSION: Byte = 0x08

    const val TYPE_STATE = 0
    const val TYPE_HEARTBEAT = 1
    const val TYPE_ACK = 2

    fun encode(state: GamepadState, seq: Int, type: Int = TYPE_STATE): ByteArray {
        var b0 = 0
        var b1 = 0
        if (state.btnBottom) b0 = b0 or 1
        if (state.btnRight) b0 = b0 or 2
        if (state.btnLeft) b0 = b0 or 4
        if (state.btnTop) b0 = b0 or 8
        if (state.l1) b0 = b0 or 16
        if (state.r1) b0 = b0 or 32
        if (state.l2) b0 = b0 or 64
        if (state.r2) b0 = b0 or 128

        if (state.share) b1 = b1 or 1
        if (state.options) b1 = b1 or 2
        if (state.l3) b1 = b1 or 4
        if (state.r3) b1 = b1 or 8
        if (state.home) b1 = b1 or 16
        if (state.dpadUp) b1 = b1 or 32
        if (state.dpadDown) b1 = b1 or 64
        if (state.dpadLeft) b1 = b1 or 128

        var extra = 0
        if (state.dpadRight) extra = extra or 1
        if (state.touchpad) extra = extra or 2
        if (state.micMuted) extra = extra or 4

        fun conv(v: Int): Byte = ((v + 100) * 255 / 200).coerceIn(0, 255).toByte()

        val buf = ByteBuffer.allocate(PACKET_SIZE)
        buf.put(MAGIC1)
        buf.put(MAGIC2)
        buf.put(VERSION)
        buf.putInt(seq)
        buf.put(type.toByte())
        buf.put(b0.toByte())
        buf.put(b1.toByte())
        buf.put(extra.toByte())
        buf.put(conv(state.lx))
        buf.put(conv(state.ly))
        buf.put(conv(state.rx))
        buf.put(conv(state.ry))
        buf.put(state.l2Value.coerceIn(0, 255).toByte())
        buf.put(state.r2Value.coerceIn(0, 255).toByte())
        buf.put(state.l2Mode.toByte())
        buf.put(state.r2Mode.toByte())
        buf.put(0.toByte())

        val arr = buf.array()
        var crc = 0
        for (i in 0 until PACKET_SIZE - 1) crc = crc xor (arr[i].toInt() and 0xFF)
        arr[PACKET_SIZE - 1] = crc.toByte()
        return arr
    }

    fun decode(data: ByteArray): DecodedPacket? {
        if (data.size < PACKET_SIZE) return null
        if (data[0] != MAGIC1 || data[1] != MAGIC2) return null
        var crc = 0
        for (i in 0 until PACKET_SIZE - 1) crc = crc xor (data[i].toInt() and 0xFF)
        if (crc.toByte() != data[PACKET_SIZE - 1]) return null

        val buf = ByteBuffer.wrap(data)
        buf.position(3)
        val seq = buf.int
        val type = buf.get().toInt()
        val b0 = buf.get().toInt() and 0xFF
        val b1 = buf.get().toInt() and 0xFF
        val extra = buf.get().toInt() and 0xFF

        fun deconv(b: Int): Int = (b * 200 / 255) - 100
        val s = GamepadState()
        s.btnBottom = (b0 and 1) != 0
        s.btnRight = (b0 and 2) != 0
        s.btnLeft = (b0 and 4) != 0
        s.btnTop = (b0 and 8) != 0
        s.l1 = (b0 and 16) != 0
        s.r1 = (b0 and 32) != 0
        s.l2 = (b0 and 64) != 0
        s.r2 = (b0 and 128) != 0

        s.share = (b1 and 1) != 0
        s.options = (b1 and 2) != 0
        s.l3 = (b1 and 4) != 0
        s.r3 = (b1 and 8) != 0
        s.home = (b1 and 16) != 0
        s.dpadUp = (b1 and 32) != 0
        s.dpadDown = (b1 and 64) != 0
        s.dpadLeft = (b1 and 128) != 0

        s.dpadRight = (extra and 1) != 0
        s.touchpad = (extra and 2) != 0
        s.micMuted = (extra and 4) != 0

        s.lx = deconv(buf.get().toInt() and 0xFF)
        s.ly = deconv(buf.get().toInt() and 0xFF)
        s.rx = deconv(buf.get().toInt() and 0xFF)
        s.ry = deconv(buf.get().toInt() and 0xFF)
        s.l2Value = buf.get().toInt() and 0xFF
        s.r2Value = buf.get().toInt() and 0xFF
        s.l2Mode = buf.get().toInt() and 0xFF
        s.r2Mode = buf.get().toInt() and 0xFF
        return DecodedPacket(seq, type, s)
    }

    data class DecodedPacket(val seq: Int, val type: Int, val state: GamepadState)
}
