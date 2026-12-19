package com.gamepad.universal

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import com.gamepad.universal.model.GamepadState
import com.gamepad.universal.network.WifiProtocolV8
import kotlinx.coroutines.*
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.ServerSocket

class WifiReceiverService : Service() {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var udpSocket: DatagramSocket? = null
    private var discSocket: DatagramSocket? = null
    private var tcpServer: ServerSocket? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundNotification()
        val port = intent?.getIntExtra("port", 5000) ?: 5000

        scope.launch {
            launch {
                try {
                    discSocket = DatagramSocket(5001)
                    val b2 = ByteArray(256)
                    while (isActive) {
                        val p = DatagramPacket(b2, b2.size)
                        discSocket?.receive(p)
                        val msg = String(p.data, 0, p.length)
                        if (msg.contains("DISCOVER")) {
                            val r = "PHILCO_TV_V8_PRO_OK".toByteArray()
                            discSocket?.send(DatagramPacket(r, r.size, p.address, p.port))
                        }
                    }
                } catch (_: Exception) {}
            }

            launch {
                try {
                    tcpServer = ServerSocket(port + 2)
                    while (isActive) {
                        val client = tcpServer?.accept() ?: break
                        launch {
                            try {
                                val input = client.getInputStream()
                                val buf = ByteArray(WifiProtocolV8.PACKET_SIZE)
                                while (isActive) {
                                    var read = 0
                                    while (read < buf.size) {
                                        val n = input.read(buf, read, buf.size - read)
                                        if (n <= 0) break
                                        read += n
                                    }
                                    if (read < buf.size) break
                                    val dec = WifiProtocolV8.decode(buf) ?: continue
                                    handlePacket(dec)
                                }
                            } catch (_: Exception) {
                            } finally {
                                try { client.close() } catch (_: Exception) {}
                            }
                        }
                    }
                } catch (_: Exception) {}
            }

            try {
                udpSocket = DatagramSocket(port)
                val ackSock = DatagramSocket()
                val buf = ByteArray(64)
                while (isActive) {
                    val pkt = DatagramPacket(buf, buf.size)
                    udpSocket?.receive(pkt)
                    val dec = WifiProtocolV8.decode(pkt.data.copyOf(pkt.length)) ?: continue
                    if (dec.type == WifiProtocolV8.TYPE_HEARTBEAT) continue
                    try {
                        val ackPkt = WifiProtocolV8.encode(GamepadState(), dec.seq, WifiProtocolV8.TYPE_ACK)
                        ackSock.send(DatagramPacket(ackPkt, ackPkt.size, pkt.address, 5003))
                    } catch (_: Exception) {}
                    handlePacket(dec)
                }
                ackSock.close()
            } catch (_: Exception) {}
        }
        return START_STICKY
    }

    private fun handlePacket(dec: WifiProtocolV8.DecodedPacket) {
        TvGamepadAccessibilityService.instance?.injectState(dec.state)
        val b = Intent("GAMEPAD_STATE").apply {
            setPackage(packageName)
            putExtra("json", dec.state.toJson())
        }
        sendBroadcast(b)
    }

    private fun startForegroundNotification() {
        val channelId = "gamepad_receiver_v8"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(channelId, "Receptor TV V8 Pro", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(ch)
            val notif = Notification.Builder(this, channelId)
                .setContentTitle("Game Universe V8 Pro • Receptor TV")
                .setContentText("Recebendo comandos Wi-Fi UDP/TCP em tempo real")
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .build()
            startForeground(1001, notif)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
        try { udpSocket?.close() } catch (_: Exception) {}
        try { discSocket?.close() } catch (_: Exception) {}
        try { tcpServer?.close() } catch (_: Exception) {}
    }
}
