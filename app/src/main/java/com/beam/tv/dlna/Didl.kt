package com.beam.tv.dlna

import android.util.Xml
import com.beam.tv.cast.MediaInfo
import com.beam.tv.cast.MediaKind
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

/** Extracts what we need from DIDL-Lite metadata sent alongside SetAVTransportURI. */
object Didl {
    fun parse(uri: String, metadata: String): MediaInfo {
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var art: String? = null
        var upnpClass: String? = null
        var mime: String? = null

        if (metadata.isNotBlank() && metadata.trimStart().startsWith("<")) {
            try {
                val p = Xml.newPullParser()
                p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                p.setInput(StringReader(metadata))
                var event = p.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG) {
                        val local = p.name.substringAfter(':')
                        when (local) {
                            "res" -> {
                                val info = p.getAttributeValue(null, "protocolInfo")
                                if (mime == null && info != null) mime = info.split(":").getOrNull(2)
                            }
                            "title" -> if (title == null) title = p.nextText().trim()
                            "artist", "creator" -> if (artist == null) artist = p.nextText().trim()
                            "album" -> if (album == null) album = p.nextText().trim()
                            "albumArtURI" -> if (art == null) art = p.nextText().trim()
                            "class" -> if (upnpClass == null) upnpClass = p.nextText().trim()
                        }
                    }
                    event = p.next()
                }
            } catch (_: Exception) {
                // Malformed metadata is common; fall back to URL heuristics.
            }
        }

        val kind = kindOf(uri, upnpClass, mime)
        return MediaInfo(
            uri = uri,
            metadata = metadata,
            title = title?.takeIf { it.isNotEmpty() } ?: titleFromUri(uri),
            artist = artist?.takeIf { it.isNotEmpty() && !it.equals("unknown", true) },
            album = album?.takeIf { it.isNotEmpty() },
            artUri = art?.takeIf { it.startsWith("http") },
            kind = kind,
        )
    }

    private fun kindOf(uri: String, upnpClass: String?, mime: String?): MediaKind {
        upnpClass?.lowercase()?.let {
            if ("imageitem" in it) return MediaKind.IMAGE
            if ("audioitem" in it || "musictrack" in it) return MediaKind.AUDIO
            if ("videoitem" in it) return MediaKind.VIDEO
        }
        mime?.lowercase()?.let {
            if (it.startsWith("image/")) return MediaKind.IMAGE
            if (it.startsWith("audio/")) return MediaKind.AUDIO
            if (it.startsWith("video/")) return MediaKind.VIDEO
        }
        val ext = uri.substringBefore('?').substringAfterLast('.', "").lowercase()
        return when (ext) {
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif" -> MediaKind.IMAGE
            "mp3", "flac", "aac", "m4a", "wav", "ogg", "opus", "ape", "wma" -> MediaKind.AUDIO
            else -> MediaKind.VIDEO
        }
    }

    private fun titleFromUri(uri: String): String {
        val name = uri.substringBefore('?').substringAfterLast('/')
        val decoded = try { java.net.URLDecoder.decode(name, "UTF-8") } catch (_: Exception) { name }
        return decoded.substringBeforeLast('.').takeIf { it.isNotBlank() && it.length < 60 } ?: "投屏内容"
    }

    /** Parses SOAP action arguments: direct children of the action element inside Body. */
    fun soapArgs(body: String): Map<String, String> {
        val args = HashMap<String, String>()
        try {
            val p = Xml.newPullParser()
            p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            p.setInput(StringReader(body))
            var inBody = false
            var actionDepth = -1
            var event = p.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    val local = p.name.substringAfter(':')
                    when {
                        local == "Body" -> inBody = true
                        inBody && actionDepth < 0 -> actionDepth = p.depth
                        inBody && p.depth == actionDepth + 1 -> {
                            args[local] = readAllText(p)
                        }
                    }
                }
                event = p.next()
            }
        } catch (_: Exception) {}
        return args
    }

    /** Reads element content, tolerating senders that embed raw (unescaped) XML. */
    private fun readAllText(p: XmlPullParser): String {
        val depth = p.depth
        val sb = StringBuilder()
        var event = p.next()
        while (!(event == XmlPullParser.END_TAG && p.depth == depth)) {
            when (event) {
                XmlPullParser.TEXT -> sb.append(p.text)
                XmlPullParser.START_TAG -> {
                    sb.append('<').append(p.name)
                    for (i in 0 until p.attributeCount) {
                        sb.append(' ').append(p.getAttributeName(i)).append("=\"")
                            .append(Upnp.escape(p.getAttributeValue(i))).append('"')
                    }
                    sb.append('>')
                }
                XmlPullParser.END_TAG -> sb.append("</").append(p.name).append('>')
                XmlPullParser.END_DOCUMENT -> break
            }
            event = p.next()
        }
        return sb.toString()
    }
}
