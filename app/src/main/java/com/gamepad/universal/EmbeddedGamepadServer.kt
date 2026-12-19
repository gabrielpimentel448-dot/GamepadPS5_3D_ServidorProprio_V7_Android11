package com.gamepad.universal

import android.util.Base64
import kotlinx.coroutines.*
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList

object EmbeddedGamepadServer {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var startTimeMs: Long = 0L

    @Volatile
    var isRunning: Boolean = false
        private set

    @Volatile
    var currentPort: Int = 8080
        private set

    @Volatile
    var lastStateJson: String = "{\"profile\":\"PS5\",\"axes\":{\"lx\":0,\"ly\":0,\"rx\":0,\"ry\":0},\"triggers\":{\"l2\":0,\"r2\":0},\"buttons\":{},\"mask\":0}"

    var onStatusChange: ((Boolean, String, Int, Int) -> Unit)? = null

    private data class WsClient(val socket: Socket, val out: OutputStream)
    private val wsClients = CopyOnWriteArrayList<WsClient>()

    fun getLocalIpAddress(): String {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val intf = interfaces.nextElement()
                if (!intf.isUp || intf.isLoopback) continue
                val addrs = intf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        val ip = addr.hostAddress ?: continue
                        if (!ip.startsWith("127.")) return ip
                    }
                }
            }
        } catch (_: Exception) {
        }
        return "0.0.0.0"
    }

    fun getClientCount(): Int = wsClients.size

    fun start(port: Int = 8080) {
        if (isRunning && currentPort == port) {
            notifyStatus()
            return
        }
        stop()
        currentPort = port
        startTimeMs = System.currentTimeMillis()

        acceptJob = scope.launch {
            try {
                val ss = ServerSocket(port)
                serverSocket = ss
                isRunning = true
                notifyStatus()

                while (isActive && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch { handleClient(client) }
                }
            } catch (_: Exception) {
                isRunning = false
                notifyStatus()
            }
        }
    }

    fun stop() {
        isRunning = false
        acceptJob?.cancel()
        acceptJob = null
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
        wsClients.forEach {
            try { it.socket.close() } catch (_: Exception) {}
        }
        wsClients.clear()
        notifyStatus()
    }

    fun broadcastState(json: String) {
        lastStateJson = json
        if (!isRunning || wsClients.isEmpty()) return
        val frame = buildWsTextFrame(json)
        scope.launch {
            val dead = mutableListOf<WsClient>()
            for (c in wsClients) {
                try {
                    synchronized(c.out) {
                        c.out.write(frame)
                        c.out.flush()
                    }
                } catch (_: Exception) {
                    dead.add(c)
                }
            }
            if (dead.isNotEmpty()) {
                dead.forEach {
                    try { it.socket.close() } catch (_: Exception) {}
                    wsClients.remove(it)
                }
                notifyStatus()
            }
        }
    }

    private fun notifyStatus() {
        onStatusChange?.invoke(isRunning, getLocalIpAddress(), currentPort, wsClients.size)
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 15000
            val input = BufferedInputStream(socket.getInputStream())
            val out = socket.getOutputStream()

            val headerBytes = readHttpHeaders(input)
            if (headerBytes.isEmpty()) {
                socket.close()
                return
            }

            val headerText = String(headerBytes, Charsets.UTF_8)
            val lines = headerText.split("\r\n")
            if (lines.isEmpty()) {
                socket.close()
                return
            }
            val reqParts = lines[0].split(" ")
            val method = reqParts.getOrElse(0) { "GET" }
            val path = reqParts.getOrElse(1) { "/" }

            val headers = mutableMapOf<String, String>()
            for (i in 1 until lines.size) {
                val idx = lines[i].indexOf(':')
                if (idx > 0) {
                    headers[lines[i].substring(0, idx).trim().lowercase()] =
                        lines[i].substring(idx + 1).trim()
                }
            }

            val upgrade = headers["upgrade"]?.lowercase()
            val wsKey = headers["sec-websocket-key"]

            if (upgrade == "websocket" && !wsKey.isNullOrEmpty()) {
                handleWebSocket(socket, input, out, wsKey)
                return
            }

            when {
                method == "OPTIONS" -> {
                    sendHttpResponse(out, 204, "text/plain", "")
                }
                path.startsWith("/api/state") -> {
                    sendHttpResponse(out, 200, "application/json; charset=utf-8", lastStateJson)
                }
                path.startsWith("/api/health") -> {
                    val uptime = (System.currentTimeMillis() - startTimeMs) / 1000L
                    val healthJson = "{\"status\":\"online\",\"server\":\"GameUniverse-V8-Pro\",\"ip\":\"${getLocalIpAddress()}\",\"port\":$currentPort,\"wsClients\":${wsClients.size},\"uptimeSec\":$uptime}"
                    sendHttpResponse(out, 200, "application/json; charset=utf-8", healthJson)
                }
                else -> {
                    sendHttpResponse(out, 200, "text/html; charset=utf-8", buildDashboardHtml())
                }
            }
            socket.close()
        } catch (_: Exception) {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun handleWebSocket(socket: Socket, input: BufferedInputStream, out: OutputStream, wsKey: String) {
        val acceptSeed = wsKey + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        val sha1 = MessageDigest.getInstance("SHA-1").digest(acceptSeed.toByteArray(Charsets.UTF_8))
        val acceptKey = Base64.encodeToString(sha1, Base64.NO_WRAP)

        val handshake = "HTTP/1.1 101 Switching Protocols\r\n" +
            "Upgrade: websocket\r\n" +
            "Connection: Upgrade\r\n" +
            "Sec-WebSocket-Accept: $acceptKey\r\n\r\n"
        out.write(handshake.toByteArray(Charsets.UTF_8))
        out.flush()

        socket.soTimeout = 0
        val client = WsClient(socket, out)
        wsClients.add(client)
        notifyStatus()

        try {
            synchronized(out) {
                out.write(buildWsTextFrame(lastStateJson))
                out.flush()
            }
            while (!socket.isClosed && isRunning) {
                val b0 = input.read()
                if (b0 == -1) break
                val opcode = b0 and 0x0F
                if (opcode == 0x08) break // Close frame
                val b1 = input.read()
                if (b1 == -1) break
                val masked = (b1 and 0x80) != 0
                var len = (b1 and 0x7F).toLong()
                if (len == 126L) {
                    len = ((input.read() shl 8) or input.read()).toLong()
                } else if (len == 127L) {
                    var l = 0L
                    for (i in 0 until 8) l = (l shl 8) or (input.read().toLong() and 0xFF)
                    len = l
                }
                val maskKey = if (masked) ByteArray(4) { input.read().toByte() } else null
                val payload = ByteArray(len.coerceAtMost(65536).toInt())
                var read = 0
                while (read < payload.size) {
                    val n = input.read(payload, read, payload.size - read)
                    if (n <= 0) break
                    read += n
                }
                if (maskKey != null) {
                    for (i in payload.indices) payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                }
                if (opcode == 0x09) {
                    // Ping -> Pong
                    synchronized(out) {
                        out.write(byteArrayOf(0x8A.toByte(), payload.size.toByte()))
                        out.write(payload)
                        out.flush()
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            wsClients.remove(client)
            try { socket.close() } catch (_: Exception) {}
            notifyStatus()
        }
    }

    private fun buildWsTextFrame(text: String): ByteArray {
        val data = text.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream(data.size + 4)
        out.write(0x81) // FIN + Text frame
        when {
            data.size < 126 -> out.write(data.size)
            data.size <= 65535 -> {
                out.write(126)
                out.write((data.size ushr 8) and 0xFF)
                out.write(data.size and 0xFF)
            }
            else -> {
                out.write(127)
                for (i in 7 downTo 0) out.write(((data.size.toLong() ushr (i * 8)) and 0xFF).toInt())
            }
        }
        out.write(data)
        return out.toByteArray()
    }

    private fun readHttpHeaders(input: BufferedInputStream): ByteArray {
        val buf = ByteArrayOutputStream()
        var matched = 0
        val seq = byteArrayOf(13, 10, 13, 10)
        while (buf.size() < 8192) {
            val b = input.read()
            if (b == -1) break
            buf.write(b)
            if (b.toByte() == seq[matched]) {
                matched++
                if (matched == 4) break
            } else {
                matched = if (b == 13) 1 else 0
            }
        }
        return buf.toByteArray()
    }

    private fun sendHttpResponse(out: OutputStream, status: Int, contentType: String, body: String) {
        val statusText = when (status) {
            200 -> "OK"
            204 -> "No Content"
            else -> "OK"
        }
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val resp = "HTTP/1.1 $status $statusText\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${bodyBytes.size}\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n" +
            "Access-Control-Allow-Headers: Content-Type\r\n" +
            "Connection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.UTF_8))
        if (bodyBytes.isNotEmpty()) out.write(bodyBytes)
        out.flush()
    }

    private fun buildDashboardHtml(): String {
        val ip = getLocalIpAddress()
        return """<!DOCTYPE html>
<html lang="pt-BR"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Servidor Próprio • Gamepad PS5 3D</title>
<style>
body{margin:0;background:#070c18;color:#fff;font-family:system-ui,sans-serif;padding:20px}
.card{max-width:680px;margin:0 auto;background:#111a30;border:1px solid #2563eb;border-radius:18px;padding:20px;box-shadow:0 12px 30px rgba(0,0,0,.6)}
h1{margin:0 0 8px;color:#38bdf8;font-size:20px}
.badge{display:inline-block;padding:4px 10px;border-radius:999px;background:#10b981;color:#000;font-weight:800;font-size:12px}
pre{background:#060a14;border:1px solid #1e293b;border-radius:12px;padding:14px;overflow:auto;color:#7dd3fc;font-size:13px}
.grid{display:grid;grid-template-columns:1fr 1fr;gap:12px;margin:14px 0}
.box{background:#0b1224;border:1px solid #1e293b;border-radius:12px;padding:12px}
</style></head><body>
<div class="card">
<h1>🎮 Servidor Próprio • Gamepad PS5 3D</h1>
<span class="badge" id="st">CONECTANDO...</span>
<p style="color:#94a3b8;font-size:13px">Endereço HTTP: <b>http://$ip:$currentPort</b> • WebSocket: <b>ws://$ip:$currentPort/ws</b> • API JSON: <b>/api/state</b></p>
<div class="grid">
  <div class="box"><b>Analógico Esquerdo (Mover)</b><div id="lxy" style="font-size:22px;color:#38bdf8;margin-top:6px">0, 0</div></div>
  <div class="box"><b>Analógico Direito (Mira)</b><div id="rxy" style="font-size:22px;color:#38bdf8;margin-top:6px">0, 0</div></div>
</div>
<div class="box"><b>Botões Ativos</b><div id="btns" style="font-size:16px;color:#4ade80;margin-top:6px">Nenhum</div></div>
<pre id="raw">Aguardando comandos do celular...</pre>
</div>
<script>
const ws = new WebSocket((location.protocol==='https:'?'wss://':'ws://')+location.host+'/ws');
ws.onopen = ()=>{ document.getElementById('st').textContent='ONLINE • 60 FPS'; };
ws.onclose = ()=>{ document.getElementById('st').textContent='DESCONECTADO'; document.getElementById('st').style.background='#ef4444'; };
ws.onmessage = (e)=>{
  document.getElementById('raw').textContent = e.data;
  try{
    const d = JSON.parse(e.data);
    document.getElementById('lxy').textContent = (d.axes?.lx||0) + ', ' + (d.axes?.ly||0);
    document.getElementById('rxy').textContent = (d.axes?.rx||0) + ', ' + (d.axes?.ry||0);
    const active = Object.entries(d.buttons||{}).filter(([,v])=>v).map(([k])=>k);
    document.getElementById('btns').textContent = active.length ? active.join(' + ') : 'Nenhum';
  }catch(_){}
};
</script></body></html>"""
    }
}
