package com.beam.tv.cast

enum class MediaKind { VIDEO, AUDIO, IMAGE, MIRROR }

/** Which protocol delivered the current item. */
enum class CastSource { DLNA, AIRPLAY }

data class MediaInfo(
    val uri: String,
    val metadata: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val artUri: String?,
    val kind: MediaKind,
    val source: CastSource = CastSource.DLNA,
)

enum class TransportState(val upnp: String) {
    NO_MEDIA("NO_MEDIA_PRESENT"),
    STOPPED("STOPPED"),
    PLAYING("PLAYING"),
    PAUSED("PAUSED_PLAYBACK"),
    TRANSITIONING("TRANSITIONING"),
}

data class Progress(val positionMs: Long, val durationMs: Long, val bufferedMs: Long)
