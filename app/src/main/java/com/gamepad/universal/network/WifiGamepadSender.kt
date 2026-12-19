package com.gamepad.universal.network

import com.gamepad.universal.model.GamepadState
import kotlinx.coroutines.*
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class WifiGamepadSender {
    private var udp: DatagramSocket? = null
    private var tcp: Socket? = null
    var tvIp = ""
    var tvPort = 5000
    var pollingHz = 60

    var onTelemetry: ((rttMs: Long, lossPct: Int) -> Unit)? = null
    var onStatus: ((String) -> Unit)? = null

    private val seq = AtomicInteger(0)
    private val sendTimestamps = ConcurrentHashMap<Int, Long>()
    private var sentCount = 0
    private var ackCount = 0
    private var sendJob: Job? = null
    private var heartbeatJob: Job? = null
    private var ackJob: Job? = null
    @Volatile
    private var currentState = GamepadState()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    fun setTarget(ip: String, port: Int = 5000, hz: Int = 60) {
        tvIp = ip.trim()
        tvPort = port
        pollingHz = hz.coerceIn(30, 250)
    }

    fun updateState(s: GamepadState) {
        currentState = s.copy()
    }

    fun start() {
        stopJobs()
        sentCount = 0
        ackCount = 0
        sendTimestamps.clear()

        sendJob = scope.launch {
            while (isActive) {
                try {
                    if (tvIp.isEmpty()) {
                        delay(100)
                        continue
                    }
                    val s = seq.incrementAndGet()
                    sendTimestamps[s] = System.currentTimeMillis()
                    if (sendTimestamps.size > 200) sendTimestamps.clear()

                    val pkt = WifiProtocolV8.encode(currentState, s, WifiProtocolV8.TYPE_STATE)
                    if (udp == null || udp!!.isClosed) udp = DatagramSocket()
                    udp?.send(DatagramPacket(pkt, pkt.size, InetAddress.getByName(tvIp), tvPort))
                    sentCount++
                    delay((1000L / pollingHz).coerceAtLeast(4L))
                } catch (_: Exception) {
                    delay(80)
                }
            }
        }

        heartbeatJob = scope.launch {
            while (isActive) {
                try {
                    if (tvIp.isNotEmpty()) {
                        if (udp == null || udp!!.isClosed) udp = DatagramSocket()
                        val hb = WifiProtocolV8.encode(currentState, seq.incrementAndGet(), WifiProtocolV8.TYPE_HEARTBEAT)
                        udp?.send(DatagramPacket(hb, hb.size, InetAddress.getByName(tvIp), tvPort))
                    }
                    delay(500)
                } catch (_: Exception) {
                    delay(500)
                }
            }
        }

        ackJob = scope.launch {
            var ackSock: DatagramSocket? = null
            try {
                ackSock = DatagramSocket(5003)
                ackSock.soTimeout = 2000
                val buf = ByteArray(WifiProtocolV8.PACKET_SIZE)
                while (isActive) {
                    try {
                        val p = DatagramPacket(buf, buf.size)
                        ackSock.receive(p)
                        val dec = WifiProtocolV8.decode(p.data)
                        if (dec?.type == WifiProtocolV8.TYPE_ACK) {
                            ackCount++
                            val sentAt = sendTimestamps.remove(dec.seq)
                            val rtt = if (sentAt != null) (System.currentTimeMillis() - sentAt).coerceAtLeast(1L) else 0L
                            val loss = if (sentCount > 0) ((sentCount - ackCount) * 100 / sentCount).coerceIn(0, 100) else 0
                            onTelemetry?.invoke(rtt, loss)
                            if (sentCount > 40 && loss > 25) {
                                switchToTcp()
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
            } catch (_: Exception) {
            } finally {
                try { ackSock?.close() } catch (_: Exception) {}
            }
        }
    }

    private fun switchToTcp() {
        scope.launch {
            try {
                if (tcp == null || tcp!!.isClosed) {
                    tcp = Socket(tvIp, tvPort + 2)
                }
                onStatus?.invoke("Wi-Fi TCP confiavel ativado ($tvIp)")
            } catch (_: Exception) {
            }
        }
    }

    fun sendTcp(s: GamepadState) {
        scope.launch {
            try {
                if (tcp == null || tcp!!.isClosed) {
                    if (tvIp.isNotEmpty()) tcp = Socket(tvIp, tvPort + 2)
                }
                tcp?.let { sock ->
                    val pkt = WifiProtocolV8.encode(s, seq.incrementAndGet(), WifiProtocolV8.TYPE_STATE)
                    sock.getOutputStream().write(pkt)
                    sock.getOutputStream().flush()
                }
            } catch (_: Exception) {
                try { tcp?.close() } catch (_: Exception) {}
                tcp = null
            }
        }
    }

    fun discover(onFound: (String) -> Unit) {
        scope.launch {
            var s: DatagramSocket? = null
            try {
                s = DatagramSocket()
                s.broadcast = true
                val msg = "DISCOVER_GAMEPAD_V8".toByteArray()
                s.send(DatagramPacket(msg, msg.size, InetAddress.getByName("255.255.255.255"), 5001))
                s.soTimeout = 3000
                val buf = ByteArray(256)
                val r = DatagramPacket(buf, buf.size)
                s.receive(r)
                val hostAddr = r.address?.hostAddress
                if (!hostAddr.isNullOrEmpty()) onFound(hostAddr)
                else onStatus?.invoke("TV Philco nao encontrada na rede Wi-Fi")
            } catch (_: Exception) {
                onStatus?.invoke("TV nao encontrada automaticamente. Digite o IP.")
            } finally {
                try { s?.close() } catch (_: Exception) {}
            }
        }
    }

    private fun stopJobs() {
        sendJob?.cancel()
        heartbeatJob?.cancel()
        ackJob?.cancel()
    }

    fun stop() {
        stopJobs()
        try { udp?.close() } catch (_: Exception) {}
        try { tcp?.close() } catch (_: Exception) {}
        udp = null
        tcp = null
    }
}
