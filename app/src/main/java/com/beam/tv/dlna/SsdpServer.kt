package com.beam.tv.dlna

import android.util.Log
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.concurrent.thread
import kotlin.random.Random

/**
 * SSDP discovery: answers M-SEARCH queries and periodically announces the renderer
 * so phones can find the TV.
 */
class SsdpServer(
    private val uuid: String,
    private val location: String,
    private val bindAddress: InetAddress,
    private val iface: NetworkInterface,
) {
    @Volatile private var running = false
    private var socket: MulticastSocket? = null
    private val group: InetAddress = InetAddress.getByName(Upnp.SSDP_ADDRESS)

    private val notificationTypes: List<String>
        get() = listOf(
            "upnp:rootdevice",
            "uuid:$uuid",
            Upnp.DEVICE_TYPE,
            Upnp.AVT_TYPE,
            Upnp.RC_TYPE,
            Upnp.CM_TYPE,
        )

    fun start() {
        running = true
        val s = MulticastSocket(null as java.net.SocketAddress?)
        s.reuseAddress = true
        s.bind(InetSocketAddress(Upnp.SSDP_PORT))
        try {
            s.networkInterface = iface
        } catch (e: Exception) {
            Log.w(TAG, "setNetworkInterface failed", e)
        }
        s.timeToLive = 4
        try {
            s.joinGroup(InetSocketAddress(group, Upnp.SSDP_PORT), iface)
        } catch (e: Exception) {
            // Some older kernels / emulators reject an explicit interface; fall back to default routing.
            Log.w(TAG, "joinGroup on ${iface.name} failed, retrying on default interface", e)
            @Suppress("DEPRECATION")
            s.joinGroup(group)
        }
        socket = s

        thread(name = "beam-ssdp-rx", isDaemon = true) { receiveLoop(s) }
        thread(name = "beam-ssdp-notify", isDaemon = true) {
            // Announce a few times quickly, then every 30 seconds.
            var round = 0
            while (running) {
                sendNotify("ssdp:alive")
                round++
                val delay = if (round < 3) 1_500L else 30_000L
                try { Thread.sleep(delay) } catch (_: InterruptedException) { break }
            }
        }
    }

    fun stop() {
        if (!running) return
        running = false
        try {
            sendNotify("ssdp:byebye")
        } catch (_: Exception) {}
        try {
            socket?.leaveGroup(InetSocketAddress(group, Upnp.SSDP_PORT), iface)
        } catch (_: Exception) {}
        socket?.close()
        socket = null
    }

    private fun receiveLoop(s: MulticastSocket) {
        val buf = ByteArray(4096)
        while (running && !s.isClosed) {
            val packet = DatagramPacket(buf, buf.size)
            try {
                s.receive(packet)
            } catch (e: Exception) {
                if (running) Log.d(TAG, "receive: ${e.message}")
                continue
            }
            val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
            if (!text.startsWith("M-SEARCH", ignoreCase = true)) continue
            val headers = parseHeaders(text)
            if (headers["man"]?.contains("ssdp:discover", true) != true) continue
            val st = headers["st"] ?: continue
            val mx = headers["mx"]?.toIntOrNull()?.coerceIn(0, 3) ?: 1
            val targets = when {
                st.equals("ssdp:all", true) -> notificationTypes
                notificationTypes.any { it.equals(st, true) } -> listOf(st)
                else -> emptyList()
            }
            if (targets.isEmpty()) continue
            val address = packet.address
            val port = packet.port
            thread(isDaemon = true) {
                try {
                    Thread.sleep(Random.nextLong(0, (mx * 400L).coerceAtLeast(1)))
                    DatagramSocket(null as java.net.SocketAddress?).use { out ->
                        out.reuseAddress = true
                        out.bind(InetSocketAddress(bindAddress, 0))
                        targets.forEach { t ->
                            val msg = searchResponse(t).toByteArray(Charsets.UTF_8)
                            out.send(DatagramPacket(msg, msg.size, address, port))
                        }
                    }
                } catch (e: Exception) {
                    Log.d(TAG, "reply failed: ${e.message}")
                }
            }
        }
    }

    private fun sendNotify(nts: String) {
        val s = socket ?: return
        notificationTypes.forEach { nt ->
            val msg = buildString {
                append("NOTIFY * HTTP/1.1\r\n")
                append("HOST: ${Upnp.SSDP_ADDRESS}:${Upnp.SSDP_PORT}\r\n")
                append("CACHE-CONTROL: max-age=1800\r\n")
                append("LOCATION: $location\r\n")
                append("NT: $nt\r\n")
                append("NTS: $nts\r\n")
                append("SERVER: ${Upnp.SERVER}\r\n")
                append("USN: ${usn(nt)}\r\n")
                append("\r\n")
            }.toByteArray(Charsets.UTF_8)
            try {
                s.send(DatagramPacket(msg, msg.size, group, Upnp.SSDP_PORT))
            } catch (e: Exception) {
                Log.d(TAG, "notify failed: ${e.message}")
            }
        }
    }

    private fun searchResponse(st: String) = buildString {
        append("HTTP/1.1 200 OK\r\n")
        append("CACHE-CONTROL: max-age=1800\r\n")
        append("DATE: ${httpDate()}\r\n")
        append("EXT:\r\n")
        append("LOCATION: $location\r\n")
        append("SERVER: ${Upnp.SERVER}\r\n")
        append("ST: $st\r\n")
        append("USN: ${usn(st)}\r\n")
        append("Content-Length: 0\r\n")
        append("\r\n")
    }

    private fun usn(type: String) =
        if (type.startsWith("uuid:")) type else "uuid:$uuid::$type"

    private fun parseHeaders(text: String): Map<String, String> =
        text.split("\r\n", "\n").drop(1).mapNotNull { line ->
            val i = line.indexOf(':')
            if (i <= 0) null else line.substring(0, i).trim().lowercase() to line.substring(i + 1).trim()
        }.toMap()

    private fun httpDate(): String =
        SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("GMT")
        }.format(Date())

    companion object {
        private const val TAG = "BeamSsdp"
    }
}
