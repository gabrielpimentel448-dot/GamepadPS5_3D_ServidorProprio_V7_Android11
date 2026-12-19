package com.gamepad.universal.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.gamepad.universal.model.GamepadState
import java.util.concurrent.Executor

@SuppressLint("MissingPermission")
class BluetoothHidGamepad(private val ctx: Context, var philcoMode: Boolean = true) {
    private var hid: BluetoothHidDevice? = null
    private var host: BluetoothDevice? = null
    var onStatus: ((String, Boolean) -> Unit)? = null
    var isConnected: Boolean = false
        private set

    private val handler = Handler(Looper.getMainLooper())
    private var autoReconnect = true

    // Descritor HID Gamepad Padrao (16 botoes + 4 eixos + 2 gatilhos = 8 bytes)
    // Compativel com Android TV Philco 40", PC Windows/Linux e Android 11
    private val hidDescriptor: ByteArray = intArrayOf(
        0x05, 0x01, 0x09, 0x05, 0xA1, 0x01,
        0x15, 0x00, 0x25, 0x01, 0x35, 0x00, 0x45, 0x01,
        0x75, 0x01, 0x95, 0x10, 0x05, 0x09, 0x19, 0x01, 0x29, 0x10, 0x81, 0x02,
        0x05, 0x01, 0x26, 0xFF, 0x00, 0x75, 0x08, 0x95, 0x06,
        0x09, 0x30, 0x09, 0x31, 0x09, 0x32, 0x09, 0x35, 0x09, 0x33, 0x09, 0x34, 0x81, 0x02,
        0xC0
    ).map { it.toByte() }.toByteArray()

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            if (state == BluetoothProfile.STATE_CONNECTED) {
                host = device
                isConnected = true
                onStatus?.invoke("Bluetooth conectado: ${device?.name ?: "TV Philco"}", true)
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                isConnected = false
                onStatus?.invoke("Bluetooth desconectado. Reconectando...", false)
                if (autoReconnect) {
                    handler.postDelayed({
                        try { host?.let { hid?.connect(it) } } catch (_: Exception) {}
                    }, 3000)
                }
            }
        }

        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            if (registered) {
                onStatus?.invoke("Bluetooth HID pronto! Pareie na TV Philco / PC", false)
            } else {
                onStatus?.invoke("Falha ao registrar Bluetooth HID. Use Wi-Fi.", false)
            }
        }
    }

    fun start(autoRec: Boolean = true) {
        autoReconnect = autoRec
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            onStatus?.invoke("Bluetooth HID requer Android 9+. Use Wi-Fi.", false)
            return
        }
        val bm = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = bm?.adapter ?: BluetoothAdapter.getDefaultAdapter()
        if (adapter == null) {
            onStatus?.invoke("Dispositivo sem Bluetooth. Use Wi-Fi.", false)
            return
        }
        if (!adapter.isEnabled) {
            onStatus?.invoke("Ative o Bluetooth do celular ou use Wi-Fi.", false)
            return
        }

        val executor = Executor { cmd -> handler.post(cmd) }
        adapter.getProfileProxy(ctx, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
                if (profile == BluetoothProfile.HID_DEVICE) {
                    hid = proxy as BluetoothHidDevice
                    val qos = BluetoothHidDeviceAppQosSettings(
                        BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
                        800, 9, 10, 112, 10
                    )
                    val name = if (philcoMode) "DualSense Wireless (Philco)" else "DualSense Wireless Controller"
                    val sdp = BluetoothHidDeviceAppSdpSettings(
                        name, "Game Universe Pro V8", "GameUniverse",
                        BluetoothHidDevice.SUBCLASS2_GAMEPAD, hidDescriptor
                    )
                    hid?.registerApp(sdp, null, qos, executor, callback)
                }
            }

            override fun onServiceDisconnected(profile: Int) {
                isConnected = false
                hid = null
            }
        }, BluetoothProfile.HID_DEVICE)
    }

    fun sendReport(state: GamepadState) {
        val d = host ?: return
        if (!isConnected) return
        try {
            hid?.sendReport(d, 0, state.toHidReport())
        } catch (_: Exception) {
        }
    }

    fun stop() {
        isConnected = false
        handler.removeCallbacksAndMessages(null)
        try { hid?.unregisterApp() } catch (_: Exception) {}
    }
}
