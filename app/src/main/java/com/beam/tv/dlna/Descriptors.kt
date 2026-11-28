package com.beam.tv.dlna

/** UPnP device description and service SCPD documents for a DLNA Digital Media Renderer. */
object Descriptors {

    fun device(friendlyName: String, uuid: String): String = """<?xml version="1.0" encoding="utf-8"?>
<root xmlns="urn:schemas-upnp-org:device-1-0" xmlns:dlna="urn:schemas-dlna-org:device-1-0">
  <specVersion><major>1</major><minor>0</minor></specVersion>
  <device>
    <deviceType>${Upnp.DEVICE_TYPE}</deviceType>
    <friendlyName>${Upnp.escape(friendlyName)}</friendlyName>
    <manufacturer>Beam</manufacturer>
    <manufacturerURL>https://github.com/ifai-rd/tv-cast</manufacturerURL>
    <modelDescription>Beam TV Media Renderer</modelDescription>
    <modelName>Beam TV</modelName>
    <modelNumber>1.0</modelNumber>
    <modelURL>https://github.com/ifai-rd/tv-cast</modelURL>
    <serialNumber>${uuid.take(8)}</serialNumber>
    <UDN>uuid:$uuid</UDN>
    <dlna:X_DLNADOC>DMR-1.50</dlna:X_DLNADOC>
    <serviceList>
      <service>
        <serviceType>${Upnp.AVT_TYPE}</serviceType>
        <serviceId>urn:upnp-org:serviceId:AVTransport</serviceId>
        <SCPDURL>/AVTransport/scpd.xml</SCPDURL>
        <controlURL>/AVTransport/control</controlURL>
        <eventSubURL>/AVTransport/event</eventSubURL>
      </service>
      <service>
        <serviceType>${Upnp.RC_TYPE}</serviceType>
        <serviceId>urn:upnp-org:serviceId:RenderingControl</serviceId>
        <SCPDURL>/RenderingControl/scpd.xml</SCPDURL>
        <controlURL>/RenderingControl/control</controlURL>
        <eventSubURL>/RenderingControl/event</eventSubURL>
      </service>
      <service>
        <serviceType>${Upnp.CM_TYPE}</serviceType>
        <serviceId>urn:upnp-org:serviceId:ConnectionManager</serviceId>
        <SCPDURL>/ConnectionManager/scpd.xml</SCPDURL>
        <controlURL>/ConnectionManager/control</controlURL>
        <eventSubURL>/ConnectionManager/event</eventSubURL>
      </service>
    </serviceList>
  </device>
</root>"""

    // ---- SCPD builder -------------------------------------------------------

    private class Arg(val name: String, val out: Boolean, val related: String)
    private class Action(val name: String, val args: List<Arg>)
    private class StateVar(val name: String, val type: String, val events: Boolean = false, val allowed: List<String> = emptyList())

    private fun i(name: String, rel: String) = Arg(name, false, rel)
    private fun o(name: String, rel: String) = Arg(name, true, rel)
    private val INSTANCE = i("InstanceID", "A_ARG_TYPE_InstanceID")

    private fun scpd(actions: List<Action>, vars: List<StateVar>): String = buildString {
        append("""<?xml version="1.0" encoding="utf-8"?>""").append('\n')
        append("""<scpd xmlns="urn:schemas-upnp-org:service-1-0"><specVersion><major>1</major><minor>0</minor></specVersion><actionList>""")
        actions.forEach { a ->
            append("<action><name>").append(a.name).append("</name><argumentList>")
            a.args.forEach { arg ->
                append("<argument><name>").append(arg.name).append("</name><direction>")
                append(if (arg.out) "out" else "in")
                append("</direction><relatedStateVariable>").append(arg.related).append("</relatedStateVariable></argument>")
            }
            append("</argumentList></action>")
        }
        append("</actionList><serviceStateTable>")
        vars.forEach { v ->
            append("<stateVariable sendEvents=\"").append(if (v.events) "yes" else "no").append("\"><name>")
            append(v.name).append("</name><dataType>").append(v.type).append("</dataType>")
            if (v.allowed.isNotEmpty()) {
                append("<allowedValueList>")
                v.allowed.forEach { append("<allowedValue>").append(it).append("</allowedValue>") }
                append("</allowedValueList>")
            }
            if (v.name == "Volume") append("<allowedValueRange><minimum>0</minimum><maximum>100</maximum><step>1</step></allowedValueRange>")
            append("</stateVariable>")
        }
        append("</serviceStateTable></scpd>")
    }

    val avTransport: String by lazy {
        scpd(
            listOf(
                Action("SetAVTransportURI", listOf(INSTANCE, i("CurrentURI", "AVTransportURI"), i("CurrentURIMetaData", "AVTransportURIMetaData"))),
                Action("SetNextAVTransportURI", listOf(INSTANCE, i("NextURI", "NextAVTransportURI"), i("NextURIMetaData", "NextAVTransportURIMetaData"))),
                Action("GetMediaInfo", listOf(INSTANCE, o("NrTracks", "NumberOfTracks"), o("MediaDuration", "CurrentMediaDuration"),
                    o("CurrentURI", "AVTransportURI"), o("CurrentURIMetaData", "AVTransportURIMetaData"),
                    o("NextURI", "NextAVTransportURI"), o("NextURIMetaData", "NextAVTransportURIMetaData"),
                    o("PlayMedium", "PlaybackStorageMedium"), o("RecordMedium", "RecordStorageMedium"), o("WriteStatus", "RecordMediumWriteStatus"))),
                Action("GetTransportInfo", listOf(INSTANCE, o("CurrentTransportState", "TransportState"),
                    o("CurrentTransportStatus", "TransportStatus"), o("CurrentSpeed", "TransportPlaySpeed"))),
                Action("GetPositionInfo", listOf(INSTANCE, o("Track", "CurrentTrack"), o("TrackDuration", "CurrentTrackDuration"),
                    o("TrackMetaData", "CurrentTrackMetaData"), o("TrackURI", "CurrentTrackURI"), o("RelTime", "RelativeTimePosition"),
                    o("AbsTime", "AbsoluteTimePosition"), o("RelCount", "RelativeCounterPosition"), o("AbsCount", "AbsoluteCounterPosition"))),
                Action("GetDeviceCapabilities", listOf(INSTANCE, o("PlayMedia", "PossiblePlaybackStorageMedia"),
                    o("RecMedia", "PossibleRecordStorageMedia"), o("RecQualityModes", "PossibleRecordQualityModes"))),
                Action("GetTransportSettings", listOf(INSTANCE, o("PlayMode", "CurrentPlayMode"), o("RecQualityMode", "CurrentRecordQualityMode"))),
                Action("Stop", listOf(INSTANCE)),
                Action("Play", listOf(INSTANCE, i("Speed", "TransportPlaySpeed"))),
                Action("Pause", listOf(INSTANCE)),
                Action("Seek", listOf(INSTANCE, i("Unit", "A_ARG_TYPE_SeekMode"), i("Target", "A_ARG_TYPE_SeekTarget"))),
                Action("Next", listOf(INSTANCE)),
                Action("Previous", listOf(INSTANCE)),
                Action("SetPlayMode", listOf(INSTANCE, i("NewPlayMode", "CurrentPlayMode"))),
                Action("GetCurrentTransportActions", listOf(INSTANCE, o("Actions", "CurrentTransportActions"))),
            ),
            listOf(
                StateVar("TransportState", "string", false, listOf("STOPPED", "PLAYING", "TRANSITIONING", "PAUSED_PLAYBACK", "NO_MEDIA_PRESENT")),
                StateVar("TransportStatus", "string", false, listOf("OK", "ERROR_OCCURRED")),
                StateVar("PlaybackStorageMedium", "string", false, listOf("NONE", "NETWORK")),
                StateVar("RecordStorageMedium", "string", false, listOf("NOT_IMPLEMENTED")),
                StateVar("PossiblePlaybackStorageMedia", "string"),
                StateVar("PossibleRecordStorageMedia", "string"),
                StateVar("CurrentPlayMode", "string", false, listOf("NORMAL")),
                StateVar("TransportPlaySpeed", "string", false, listOf("1")),
                StateVar("RecordMediumWriteStatus", "string", false, listOf("NOT_IMPLEMENTED")),
                StateVar("CurrentRecordQualityMode", "string", false, listOf("NOT_IMPLEMENTED")),
                StateVar("PossibleRecordQualityModes", "string"),
                StateVar("NumberOfTracks", "ui4"),
                StateVar("CurrentTrack", "ui4"),
                StateVar("CurrentTrackDuration", "string"),
                StateVar("CurrentMediaDuration", "string"),
                StateVar("CurrentTrackMetaData", "string"),
                StateVar("CurrentTrackURI", "string"),
                StateVar("AVTransportURI", "string"),
                StateVar("AVTransportURIMetaData", "string"),
                StateVar("NextAVTransportURI", "string"),
                StateVar("NextAVTransportURIMetaData", "string"),
                StateVar("RelativeTimePosition", "string"),
                StateVar("AbsoluteTimePosition", "string"),
                StateVar("RelativeCounterPosition", "i4"),
                StateVar("AbsoluteCounterPosition", "i4"),
                StateVar("CurrentTransportActions", "string"),
                StateVar("LastChange", "string", true),
                StateVar("A_ARG_TYPE_SeekMode", "string", false, listOf("REL_TIME", "ABS_TIME", "TRACK_NR")),
                StateVar("A_ARG_TYPE_SeekTarget", "string"),
                StateVar("A_ARG_TYPE_InstanceID", "ui4"),
            ),
        )
    }

    val renderingControl: String by lazy {
        scpd(
            listOf(
                Action("ListPresets", listOf(INSTANCE, o("CurrentPresetNameList", "PresetNameList"))),
                Action("SelectPreset", listOf(INSTANCE, i("PresetName", "A_ARG_TYPE_PresetName"))),
                Action("GetMute", listOf(INSTANCE, i("Channel", "A_ARG_TYPE_Channel"), o("CurrentMute", "Mute"))),
                Action("SetMute", listOf(INSTANCE, i("Channel", "A_ARG_TYPE_Channel"), i("DesiredMute", "Mute"))),
                Action("GetVolume", listOf(INSTANCE, i("Channel", "A_ARG_TYPE_Channel"), o("CurrentVolume", "Volume"))),
                Action("SetVolume", listOf(INSTANCE, i("Channel", "A_ARG_TYPE_Channel"), i("DesiredVolume", "Volume"))),
            ),
            listOf(
                StateVar("PresetNameList", "string"),
                StateVar("Mute", "boolean"),
                StateVar("Volume", "ui2"),
                StateVar("LastChange", "string", true),
                StateVar("A_ARG_TYPE_Channel", "string", false, listOf("Master")),
                StateVar("A_ARG_TYPE_InstanceID", "ui4"),
                StateVar("A_ARG_TYPE_PresetName", "string", false, listOf("FactoryDefaults")),
            ),
        )
    }

    val connectionManager: String by lazy {
        scpd(
            listOf(
                Action("GetProtocolInfo", listOf(o("Source", "SourceProtocolInfo"), o("Sink", "SinkProtocolInfo"))),
                Action("GetCurrentConnectionIDs", listOf(o("ConnectionIDs", "CurrentConnectionIDs"))),
                Action("GetCurrentConnectionInfo", listOf(i("ConnectionID", "A_ARG_TYPE_ConnectionID"),
                    o("RcsID", "A_ARG_TYPE_RcsID"), o("AVTransportID", "A_ARG_TYPE_AVTransportID"),
                    o("ProtocolInfo", "A_ARG_TYPE_ProtocolInfo"), o("PeerConnectionManager", "A_ARG_TYPE_ConnectionManager"),
                    o("PeerConnectionID", "A_ARG_TYPE_ConnectionID"), o("Direction", "A_ARG_TYPE_Direction"),
                    o("Status", "A_ARG_TYPE_ConnectionStatus"))),
            ),
            listOf(
                StateVar("SourceProtocolInfo", "string", true),
                StateVar("SinkProtocolInfo", "string", true),
                StateVar("CurrentConnectionIDs", "string", true),
                StateVar("A_ARG_TYPE_ConnectionStatus", "string", false, listOf("OK", "ContentFormatMismatch", "InsufficientBandwidth", "UnreliableChannel", "Unknown")),
                StateVar("A_ARG_TYPE_ConnectionManager", "string"),
                StateVar("A_ARG_TYPE_Direction", "string", false, listOf("Input", "Output")),
                StateVar("A_ARG_TYPE_ProtocolInfo", "string"),
                StateVar("A_ARG_TYPE_ConnectionID", "i4"),
                StateVar("A_ARG_TYPE_AVTransportID", "i4"),
                StateVar("A_ARG_TYPE_RcsID", "i4"),
            ),
        )
    }

    val sinkProtocols: String = listOf(
        "video/mp4", "video/x-matroska", "video/mpeg", "video/quicktime", "video/x-flv", "video/webm", "video/avi",
        "video/x-msvideo", "video/3gpp", "video/mp2t", "video/MP2T", "application/vnd.apple.mpegurl", "application/x-mpegURL",
        "application/dash+xml", "audio/mpeg", "audio/mp3", "audio/mp4", "audio/aac", "audio/x-m4a", "audio/flac",
        "audio/x-flac", "audio/wav", "audio/x-wav", "audio/ogg", "image/jpeg", "image/png", "image/gif", "image/webp",
        "image/bmp", "image/heic",
    ).joinToString(",") { "http-get:*:$it:*" }
}
