package com.beam.tv.dlna

import android.os.Build

object Upnp {
    const val SSDP_ADDRESS = "239.255.255.250"
    const val SSDP_PORT = 1900
    const val HTTP_PORT = 49152

    const val DEVICE_TYPE = "urn:schemas-upnp-org:device:MediaRenderer:1"
    const val AVT_TYPE = "urn:schemas-upnp-org:service:AVTransport:1"
    const val RC_TYPE = "urn:schemas-upnp-org:service:RenderingControl:1"
    const val CM_TYPE = "urn:schemas-upnp-org:service:ConnectionManager:1"

    val SERVER = "Android/${Build.VERSION.RELEASE} UPnP/1.0 BeamTV/1.0"

    fun escape(s: String): String = buildString(s.length) {
        for (c in s) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&apos;")
            else -> append(c)
        }
    }

    fun formatTime(ms: Long): String {
        val total = (ms.coerceAtLeast(0) / 1000)
        return "%d:%02d:%02d".format(total / 3600, (total / 60) % 60, total % 60)
    }

    /** Parses H:MM:SS(.fff) or plain seconds into milliseconds. */
    fun parseTime(value: String): Long? {
        val v = value.trim()
        if (v.isEmpty()) return null
        val parts = v.split(":")
        return try {
            when (parts.size) {
                3 -> ((parts[0].toLong() * 3600 + parts[1].toLong() * 60) * 1000 + (parts[2].toDouble() * 1000).toLong())
                2 -> (parts[0].toLong() * 60 * 1000 + (parts[1].toDouble() * 1000).toLong())
                else -> (v.toDouble() * 1000).toLong()
            }
        } catch (_: NumberFormatException) {
            null
        }
    }
}
