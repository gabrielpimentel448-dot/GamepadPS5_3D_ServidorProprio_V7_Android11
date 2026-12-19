package com.gamepad.universal

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.gamepad.universal.bluetooth.BluetoothHidGamepad
import com.gamepad.universal.model.GamepadState
import com.gamepad.universal.network.WifiGamepadSender

class ConnectionManager(ctx: Context, var philcoMode: Boolean = true) {
    val hid = BluetoothHidGamepad(ctx, philcoMode)
    val wifi = WifiGamepadSender()
    var mode = "AUTO" // AUTO, BLUETOOTH, WIFI_UDP, WIFI_TCP
    var wifiPort = 5000
    var pollingHz = 60
    var onStatus: ((String, String) -> Unit)? = null
    private val handler = Handler(Looper.getMainLooper())

    fun connect(tvIp: String, autoFallback: Boolean = true) {
        handler.removeCallbacksAndMessages(null)
        if (mode == "BLUETOOTH" || mode == "AUTO") {
            hid.philcoMode = philcoMode
            hid.onStatus = { msg, connected ->
                onStatus?.invoke(msg, if (connected) "bt" else "")
                if (msg.contains("Falha", true) && autoFallback && tvIp.isNotEmpty()) {
                    switchToWifi(tvIp)
                }
            }
            hid.start(true)
            if (autoFallback && mode == "AUTO" && tvIp.isNotEmpty()) {
                handler.postDelayed({
                    if (!hid.isConnected) switchToWifi(tvIp)
                }, 6000)
            }
        } else {
            switchToWifi(tvIp)
        }
    }

    fun switchToWifi(tvIp: String) {
        if (mode != "WIFI_TCP") mode = "WIFI_UDP"
        wifi.setTarget(tvIp, wifiPort, pollingHz)
        wifi.start()
        onStatus?.invoke("Conectado Wi-Fi ($mode ${pollingHz}Hz): $tvIp:$wifiPort", "wifi")
    }

    fun send(state: GamepadState) {
        wifi.updateState(state)
        if (mode == "BLUETOOTH" || mode == "AUTO") hid.sendReport(state)
        if (mode == "WIFI_TCP") wifi.sendTcp(state)
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        hid.stop()
        wifi.stop()
    }
}
