package com.beam.tv.dlna

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import com.beam.tv.Net
import com.beam.tv.Prefs
import com.beam.tv.cast.CastCenter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.concurrent.thread

data class RendererStatus(val running: Boolean, val ip: String?)

/** DLNA Digital Media Renderer: SSDP discovery + SOAP control + GENA events. */
object DlnaRenderer {
    private const val TAG = "BeamDlna"

    private val _status = MutableStateFlow(RendererStatus(false, null))
    val status: StateFlow<RendererStatus> = _status

    private var http: MiniHttpServer? = null
    private var ssdp: SsdpServer? = null
    private val events = EventPublisher()
    private var multicastLock: WifiManager.MulticastLock? = null
    @Volatile private var watcher: Thread? = null
    @Volatile private var running = false
    @Volatile private var boundIp: String? = null

    @Synchronized
    fun start(context: Context) {
        if (running) return
        running = true
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        multicastLock = wifi?.createMulticastLock("beam-dlna")?.apply {
            setReferenceCounted(false)
            acquire()
        }
        CastCenter.onStateChanged = { publishTransport() }
        CastCenter.onVolumeChanged = { publishVolume() }

        watcher = thread(name = "beam-net-watch", isDaemon = true) {
            while (running) {
                val addr = Net.localAddress()
                val ip = addr?.address?.hostAddress
                if (ip != boundIp) synchronized(this) {
                    Log.i(TAG, "network changed: $boundIp -> $ip")
                    stopServers()
                    if (addr != null) {
                        try {
                            startServers(addr)
                        } catch (e: Exception) {
                            Log.w(TAG, "failed to start", e)
                            stopServers()
                        }
                    }
                }
                try { Thread.sleep(5_000) } catch (_: InterruptedException) { break }
            }
        }
    }

    @Synchronized
    fun stop() {
        running = false
        val w = watcher
        watcher = null
        w?.interrupt()
        stopServers()
        multicastLock?.let { if (it.isHeld) it.release() }
        multicastLock = null
    }

    /** Re-announce after a rename so phones pick up the new friendly name. */
    fun reannounce() {
        thread(isDaemon = true) {
            val addr = Net.localAddress() ?: return@thread
            synchronized(this) {
                stopServers()
                try { startServers(addr) } catch (e: Exception) { Log.w(TAG, "restart failed", e) }
            }
        }
    }

    private fun startServers(addr: com.beam.tv.LocalAddress) {
        val ip = addr.address.hostAddress ?: return
        val server = MiniHttpServer(::route)
        server.start(Upnp.HTTP_PORT)
        http = server
        val location = "http://$ip:${server.port}/description.xml"
        // HTTP control keeps working even if discovery cannot start on this network stack.
        ssdp = try {
            SsdpServer(Prefs.uuid, location, addr.address, addr.iface).also { it.start() }
        } catch (e: Exception) {
            Log.w(TAG, "SSDP failed to start", e)
            null
        }
        boundIp = ip
        _status.value = RendererStatus(true, ip)
        Log.i(TAG, "renderer up at $location")
    }

    private fun stopServers() {
        ssdp?.stop()
        ssdp = null
        http?.stop()
        http = null
        events.clear()
        boundIp = null
        _status.value = RendererStatus(false, null)
    }

    // ---- HTTP routing ---------------------------------------------------------

    private fun route(req: HttpRequest): HttpResponse {
        val path = req.path
        return when (req.method) {
            "GET", "HEAD" -> when (path) {
                "/", "/description.xml" -> HttpResponse.xml(Descriptors.device(Prefs.deviceName.value, Prefs.uuid))
                "/AVTransport/scpd.xml" -> HttpResponse.xml(Descriptors.avTransport)
                "/RenderingControl/scpd.xml" -> HttpResponse.xml(Descriptors.renderingControl)
                "/ConnectionManager/scpd.xml" -> HttpResponse.xml(Descriptors.connectionManager)
                else -> HttpResponse.empty(404)
            }
            "POST" -> when (path) {
                "/AVTransport/control" -> soap(Upnp.AVT_TYPE, req, ::avTransport)
                "/RenderingControl/control" -> soap(Upnp.RC_TYPE, req, ::renderingControl)
                "/ConnectionManager/control" -> soap(Upnp.CM_TYPE, req, ::connectionManager)
                else -> HttpResponse.empty(404)
            }
            "SUBSCRIBE" -> when (path) {
                "/AVTransport/event" -> events.subscribe(Upnp.AVT_TYPE, req, ::avtLastChange)
                "/RenderingControl/event" -> events.subscribe(Upnp.RC_TYPE, req, ::rcsLastChange)
                "/ConnectionManager/event" -> events.subscribe(Upnp.CM_TYPE, req) { "" }
                else -> HttpResponse.empty(404)
            }
            "UNSUBSCRIBE" -> events.unsubscribe(req)
            else -> HttpResponse.empty(405)
        }
    }

    private class SoapFault(val code: Int, val description: String) : Exception(description)

    private fun soap(
        serviceType: String,
        req: HttpRequest,
        handler: (String, Map<String, String>, HttpRequest) -> List<Pair<String, String>>,
    ): HttpResponse {
        val action = (req.header("soapaction") ?: "").trim().trim('"').substringAfter('#')
        val args = Didl.soapArgs(req.body)
        return try {
            val out = handler(action, args, req)
            val body = buildString {
                append("""<?xml version="1.0" encoding="utf-8"?>""")
                append("""<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>""")
                append("<u:").append(action).append("Response xmlns:u=\"").append(serviceType).append("\">")
                out.forEach { (k, v) -> append('<').append(k).append('>').append(Upnp.escape(v)).append("</").append(k).append('>') }
                append("</u:").append(action).append("Response></s:Body></s:Envelope>")
            }
            HttpResponse.xml(body)
        } catch (f: SoapFault) {
            HttpResponse.xml(fault(f.code, f.description), 500)
        }
    }

    private fun fault(code: Int, desc: String) =
        """<?xml version="1.0" encoding="utf-8"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><s:Fault><faultcode>s:Client</faultcode><faultstring>UPnPError</faultstring><detail><UPnPError xmlns="urn:schemas-upnp-org:control-1-0"><errorCode>$code</errorCode><errorDescription>$desc</errorDescription></UPnPError></detail></s:Fault></s:Body></s:Envelope>"""

    private const val TRANSPORT_ACTIONS = "Play,Pause,Stop,Seek"

    private fun avTransport(action: String, args: Map<String, String>, req: HttpRequest): List<Pair<String, String>> {
        val media = CastCenter.currentMedia
        return when (action) {
            "SetAVTransportURI" -> {
                val uri = args["CurrentURI"]?.trim().orEmpty()
                if (uri.isEmpty()) throw SoapFault(714, "Illegal MIME-type")
                CastCenter.setUri(uri, args["CurrentURIMetaData"].orEmpty(), req.remote.hostAddress)
                emptyList()
            }
            "SetNextAVTransportURI", "SetPlayMode", "Next", "Previous" -> emptyList()
            "Play" -> { CastCenter.play(); emptyList() }
            "Pause" -> { CastCenter.pause(); emptyList() }
            "Stop" -> { CastCenter.stop(); emptyList() }
            "Seek" -> {
                val unit = args["Unit"].orEmpty()
                val target = args["Target"].orEmpty()
                if (unit.equals("REL_TIME", true) || unit.equals("ABS_TIME", true)) {
                    val ms = Upnp.parseTime(target) ?: throw SoapFault(711, "Illegal seek target")
                    CastCenter.seekTo(ms)
                }
                emptyList()
            }
            "GetMediaInfo" -> listOf(
                "NrTracks" to if (media != null) "1" else "0",
                "MediaDuration" to Upnp.formatTime(CastCenter.durationMs),
                "CurrentURI" to (media?.uri ?: ""),
                "CurrentURIMetaData" to (media?.metadata ?: ""),
                "NextURI" to "",
                "NextURIMetaData" to "",
                "PlayMedium" to if (media != null) "NETWORK" else "NONE",
                "RecordMedium" to "NOT_IMPLEMENTED",
                "WriteStatus" to "NOT_IMPLEMENTED",
            )
            "GetTransportInfo" -> listOf(
                "CurrentTransportState" to CastCenter.currentState.upnp,
                "CurrentTransportStatus" to if (CastCenter.error.value == null) "OK" else "ERROR_OCCURRED",
                "CurrentSpeed" to "1",
            )
            "GetPositionInfo" -> listOf(
                "Track" to if (media != null) "1" else "0",
                "TrackDuration" to Upnp.formatTime(CastCenter.durationMs),
                "TrackMetaData" to (media?.metadata ?: ""),
                "TrackURI" to (media?.uri ?: ""),
                "RelTime" to Upnp.formatTime(CastCenter.positionMs),
                "AbsTime" to Upnp.formatTime(CastCenter.positionMs),
                "RelCount" to "2147483647",
                "AbsCount" to "2147483647",
            )
            "GetDeviceCapabilities" -> listOf(
                "PlayMedia" to "NETWORK",
                "RecMedia" to "NOT_IMPLEMENTED",
                "RecQualityModes" to "NOT_IMPLEMENTED",
            )
            "GetTransportSettings" -> listOf("PlayMode" to "NORMAL", "RecQualityMode" to "NOT_IMPLEMENTED")
            "GetCurrentTransportActions" -> listOf("Actions" to TRANSPORT_ACTIONS)
            else -> throw SoapFault(401, "Invalid Action")
        }
    }

    private fun renderingControl(action: String, args: Map<String, String>, req: HttpRequest): List<Pair<String, String>> =
        when (action) {
            "GetVolume" -> listOf("CurrentVolume" to CastCenter.volume().toString())
            "SetVolume" -> {
                val v = args["DesiredVolume"]?.trim()?.toIntOrNull() ?: throw SoapFault(402, "Invalid Args")
                CastCenter.setVolume(v)
                emptyList()
            }
            "GetMute" -> listOf("CurrentMute" to if (CastCenter.isMuted()) "1" else "0")
            "SetMute" -> {
                val m = args["DesiredMute"]?.trim()?.lowercase()
                CastCenter.setMuted(m == "1" || m == "true" || m == "yes")
                emptyList()
            }
            "ListPresets" -> listOf("CurrentPresetNameList" to "FactoryDefaults")
            "SelectPreset" -> emptyList()
            else -> throw SoapFault(401, "Invalid Action")
        }

    private fun connectionManager(action: String, args: Map<String, String>, req: HttpRequest): List<Pair<String, String>> =
        when (action) {
            "GetProtocolInfo" -> listOf("Source" to "", "Sink" to Descriptors.sinkProtocols)
            "GetCurrentConnectionIDs" -> listOf("ConnectionIDs" to "0")
            "GetCurrentConnectionInfo" -> listOf(
                "RcsID" to "0",
                "AVTransportID" to "0",
                "ProtocolInfo" to "",
                "PeerConnectionManager" to "",
                "PeerConnectionID" to "-1",
                "Direction" to "Input",
                "Status" to "OK",
            )
            else -> throw SoapFault(401, "Invalid Action")
        }

    // ---- Events -----------------------------------------------------------------

    private fun avtLastChange(): String {
        val m = CastCenter.currentMedia
        return buildString {
            append("""<Event xmlns="urn:schemas-upnp-org:metadata-1-0/AVT/"><InstanceID val="0">""")
            append("""<TransportState val="${CastCenter.currentState.upnp}"/>""")
            append("""<TransportStatus val="OK"/>""")
            append("""<CurrentTransportActions val="$TRANSPORT_ACTIONS"/>""")
            append("""<NumberOfTracks val="${if (m != null) 1 else 0}"/>""")
            append("""<CurrentTrackURI val="${Upnp.escape(m?.uri ?: "")}"/>""")
            append("""<AVTransportURI val="${Upnp.escape(m?.uri ?: "")}"/>""")
            append("""<CurrentTrackDuration val="${Upnp.formatTime(CastCenter.durationMs)}"/>""")
            append("""<CurrentMediaDuration val="${Upnp.formatTime(CastCenter.durationMs)}"/>""")
            append("</InstanceID></Event>")
        }
    }

    private fun rcsLastChange(): String =
        """<Event xmlns="urn:schemas-upnp-org:metadata-1-0/RCS/"><InstanceID val="0"><Volume channel="Master" val="${CastCenter.volume()}"/><Mute channel="Master" val="${if (CastCenter.isMuted()) 1 else 0}"/></InstanceID></Event>"""

    private fun publishTransport() {
        if (http == null) return
        val lc = avtLastChange()
        events.publish(Upnp.AVT_TYPE, lc)
    }

    private fun publishVolume() {
        if (http == null) return
        thread(isDaemon = true) { events.publish(Upnp.RC_TYPE, rcsLastChange()) }
    }
}
