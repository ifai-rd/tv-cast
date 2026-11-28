package com.beam.tv

import java.net.Inet4Address
import java.net.NetworkInterface

data class LocalAddress(val iface: NetworkInterface, val address: Inet4Address)

object Net {
    /** Best LAN IPv4 address: prefers Ethernet / Wi-Fi interfaces over anything else. */
    fun localAddress(): LocalAddress? = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { runCatching { it.isUp && !it.isLoopback && !it.isVirtual }.getOrDefault(false) }
            .flatMap { nif ->
                nif.inetAddresses.toList()
                    .filterIsInstance<Inet4Address>()
                    .filter { !it.isLoopbackAddress && !it.isLinkLocalAddress }
                    .map { LocalAddress(nif, it) }
            }
            .sortedBy { rank(it) }
            .firstOrNull()
    } catch (_: Exception) {
        null
    }

    private fun rank(a: LocalAddress): Int {
        val n = a.iface.name.lowercase()
        val prefix = when {
            n.startsWith("eth") -> 0
            n.startsWith("wlan") -> 1
            n.startsWith("ap") || n.startsWith("rmnet") || n.startsWith("tun") || n.startsWith("p2p") -> 5
            else -> 3
        }
        return prefix * 2 + if (a.address.isSiteLocalAddress) 0 else 1
    }
}
