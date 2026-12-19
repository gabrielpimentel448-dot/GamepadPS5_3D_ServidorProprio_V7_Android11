package com.gamepad.universal

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder

class EmbeddedServerService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val port = intent?.getIntExtra("port", 8080) ?: 8080
        startForegroundNotification(port)
        EmbeddedGamepadServer.start(port)
        return START_STICKY
    }

    private fun startForegroundNotification(port: Int) {
        val channelId = "gamepad_own_server_v7"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                channelId,
                "Servidor Próprio Gamepad PS5",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(ch)
            val ip = EmbeddedGamepadServer.getLocalIpAddress()
            val notif = Notification.Builder(this, channelId)
                .setContentTitle("Servidor Próprio Ativo • PS5 3D")
                .setContentText("http://$ip:$port  |  ws://$ip:$port/ws")
                .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                .build()
            startForeground(1002, notif)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        EmbeddedGamepadServer.stop()
    }
}
