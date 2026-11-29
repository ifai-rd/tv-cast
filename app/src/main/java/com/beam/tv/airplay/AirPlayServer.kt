package com.beam.tv.airplay

import android.content.Context
import android.graphics.Point
import android.media.AudioManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.Surface
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.media3.common.C
import androidx.media3.common.Player
import com.beam.tv.Prefs
import com.beam.tv.cast.CastCenter
import com.beam.tv.cast.CastSource
import com.beam.tv.cast.MediaInfo
import com.beam.tv.cast.MediaKind
import com.beam.tv.cast.TransportState
import io.github.jqssun.airplay.audio.DmapParser
import io.github.jqssun.airplay.audio.TrackInfo
import io.github.jqssun.airplay.bridge.LogListener
import io.github.jqssun.airplay.bridge.NativeBridge
import io.github.jqssun.airplay.bridge.RaopCallbackHandler
import io.github.jqssun.airplay.discovery.MdnsService
import io.github.jqssun.airplay.discovery.NsdServiceManager
import io.github.jqssun.airplay.renderer.AudioRenderer
import io.github.jqssun.airplay.renderer.VideoRenderer
import java.io.File
import java.net.NetworkInterface
import java.security.SecureRandom
import java.util.Locale
import kotlin.math.pow

/**
 * AirPlay receiver built on UxPlay (via the JNI layer of jqssun/android-airplay-server).
 *
 * - Screen mirroring: H.264/H.265 frames -> [VideoRenderer] -> the player's SurfaceView.
 * - Music (RAOP): decoded and played natively; metadata, artwork and progress go to [CastCenter].
 * - Video (HLS URL handed over by the sender): played by CastCenter's ExoPlayer, with the
 *   position reported back so the sender's scrubber stays in sync.
 *
 * Native callbacks arrive on native threads; everything that touches CastCenter is posted to
 * the main thread. Start/stop run on a private worker thread.
 */
@RequiresApi(24)
internal object AirPlayServer : RaopCallbackHandler, LogListener {
    private const val TAG = "BeamAirPlay"
    private const val PORT = 7000
    private const val MAX_FPS = 60
    private const val REPORT_INTERVAL_MS = 250L
    private const val SENDER = "AirPlay"

    private val main = Handler(Looper.getMainLooper())
    private val worker: Handler by lazy {
        Handler(HandlerThread("beam-airplay").apply { start() }.looper)
    }

    private lateinit var app: Context
    private var handle = 0L
    private var nsd: NsdServiceManager? = null
    private val audioRenderer = AudioRenderer()
    private var videoRenderer: VideoRenderer? = null

    // ---- session state (main thread) ----
    private var connections = 0
    private var musicMode = false
    private var musicHidden = false
    private var track = TrackInfo()
    private var artFile: File? = null
    private var artSeq = 0
    private var videoActive = false
    private var clientGain = 1f

    // ---- lifecycle ------------------------------------------------------------

    fun start(context: Context) {
        app = context
        worker.post { startInternal() }
    }

    fun stop() {
        worker.post { stopInternal() }
    }

    fun restart(context: Context) {
        app = context
        worker.post {
            stopInternal()
            startInternal()
        }
    }

    private fun startInternal() {
        if (handle != 0L) return
        AirPlay._status.value = AirPlay.Status.STARTING
        try {
            val vr = videoRenderer ?: VideoRenderer(app).also { videoRenderer = it }
            nsd = NsdServiceManager(app).apply { acquireMulticastLock() }

            val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            NativeBridge.nativeSetDefaultStreamValues(
                audio.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 0,
                audio.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull() ?: 0,
            )
            val name = Prefs.deviceName.value
            val keyFile = File(app.filesDir, "airplay.pem").absolutePath
            handle = NativeBridge.nativeInit(this, hwAddr(), name, keyFile, true, false)
            if (handle == 0L) error("native init failed")
            audioRenderer.attachEngine(handle)
            audioRenderer.setClientGain(clientGain)

            val (dw, dh) = displaySize()
            val h265 = vr.selectDecoders(dw, dh, MAX_FPS, null)
            val (maxW, maxH) = vr.maxResolution()
            val w = dw.coerceAtMost(maxW)
            val h = dh.coerceAtMost(maxH)
            vr.setResolution(w, h)

            NativeBridge.nativeSetH265Enabled(handle, h265)
            NativeBridge.nativeSetCodecs(handle, false, true)
            NativeBridge.nativeSetHlsEnabled(handle, true)
            NativeBridge.nativeSetLang(handle, Locale.getDefault().toLanguageTag())
            NativeBridge.nativeSetFeature(handle, NativeBridge.FT_MIRROR, true)
            NativeBridge.nativeSetFeature(handle, NativeBridge.FT_AUDIO, true)
            NativeBridge.nativeSetPlist(handle, "maxFPS", MAX_FPS)
            NativeBridge.nativeSetPlist(handle, "overscanned", 0)
            NativeBridge.nativeSetDisplaySize(handle, w, h, MAX_FPS)

            val port = NativeBridge.nativeStart(handle, PORT)
            if (port < 0) error("cannot listen on $PORT")

            val raopTxt = NativeBridge.nativeGetRaopTxtRecords(handle) ?: emptyMap()
            val airplayTxt = NativeBridge.nativeGetAirplayTxtRecords(handle) ?: emptyMap()
            val raopName = NativeBridge.nativeGetRaopServiceName(handle) ?: name
            val serverName = NativeBridge.nativeGetServerName(handle) ?: name
            nsd?.register(
                listOf(
                    MdnsService(raopName, "_raop._tcp", port, raopTxt),
                    MdnsService(serverName, "_airplay._tcp", port, airplayTxt),
                )
            )
            AirPlay._status.value = AirPlay.Status.RUNNING
            Log.i(TAG, "AirPlay receiver \"$serverName\" on port $port (${w}x$h, h265=$h265)")
        } catch (t: Throwable) {
            Log.e(TAG, "AirPlay start failed", t)
            stopInternal()
            AirPlay._status.value = AirPlay.Status.FAILED
        }
    }

    private fun stopInternal() {
        nsd?.release()
        nsd = null
        if (handle != 0L) {
            val h = handle
            handle = 0L
            audioRenderer.detachEngine()
            runCatching { NativeBridge.nativeStop(h) }
            runCatching { NativeBridge.nativeDestroy(h) }
        }
        main.post {
            stopReporting(sendStopped = false)
            connections = 0
            CastCenter.endAirPlay(null)
        }
        if (AirPlay._status.value == AirPlay.Status.RUNNING) AirPlay._status.value = AirPlay.Status.STARTING
    }

    fun setSurface(surface: Surface) {
        videoRenderer?.setSurface(surface)
    }

    fun clearSurface(surface: Surface) {
        videoRenderer?.clearSurface(surface)
    }

    // ---- CastCenter glue -------------------------------------------------------

    init {
        main.post {
            CastCenter.onAirPlayItemEnded = { item ->
                when (item.kind) {
                    // The viewer left, or something replaced it: tell the sender the video is over.
                    MediaKind.VIDEO -> stopReporting(sendStopped = true)
                    MediaKind.AUDIO -> musicHidden = true
                    else -> Unit
                }
            }
        }
    }

    private fun musicInfo(): MediaInfo = MediaInfo(
        uri = "airplay:music",
        metadata = "",
        title = track.title.ifBlank { "AirPlay 音乐" },
        artist = track.artist.ifBlank { null },
        album = track.album.ifBlank { null },
        artUri = artFile?.let { android.net.Uri.fromFile(it).toString() },
        kind = MediaKind.AUDIO,
        source = CastSource.AIRPLAY,
    )

    private val mirrorInfo = MediaInfo(
        uri = "airplay:mirror",
        metadata = "",
        title = "屏幕镜像",
        artist = null,
        album = null,
        artUri = null,
        kind = MediaKind.MIRROR,
        source = CastSource.AIRPLAY,
    )

    private val reportTick = object : Runnable {
        override fun run() {
            reportPlayback()
            main.postDelayed(this, REPORT_INTERVAL_MS)
        }
    }

    private fun reportPlayback() {
        val p = CastCenter.player ?: return
        if (handle == 0L) return
        val durMs = p.duration
        val position = p.currentPosition / 1000f
        val duration = if (durMs == C.TIME_UNSET) 0f else durMs / 1000f
        val rate = if (p.playWhenReady && p.playbackState == Player.STATE_READY) p.playbackParameters.speed else 0f
        // the sender holds its timeline until the duration is known (VOD) or the stream plays (live)
        val ready = if (p.isCurrentMediaItemLive) p.playbackState == Player.STATE_READY else durMs != C.TIME_UNSET
        NativeBridge.nativeUpdatePlaybackInfo(handle, position, duration, rate, ready)
        if (p.playbackState == Player.STATE_ENDED) CastCenter.endAirPlay(MediaKind.VIDEO)
    }

    private fun stopReporting(sendStopped: Boolean) {
        main.removeCallbacks(reportTick)
        if (videoActive && sendStopped && handle != 0L) {
            // duration = -1 tells the sender the video has finished
            NativeBridge.nativeUpdatePlaybackInfo(handle, 0f, -1f, 0f, false)
        }
        videoActive = false
    }

    // ---- RaopCallbackHandler (native threads) -----------------------------------

    override fun onVideoData(data: ByteArray, ntpTimeNs: Long, isH265: Boolean) {
        videoRenderer?.feedFrame(data, ntpTimeNs, isH265)
    }

    override fun onMirrorRunning(running: Boolean) {
        val vr = videoRenderer
        if (running) vr?.startSession() else vr?.stopSession()
        main.post {
            if (running) {
                musicMode = false
                CastCenter.showExternal(mirrorInfo, TransportState.PLAYING, SENDER)
            } else {
                CastCenter.endAirPlay(MediaKind.MIRROR)
            }
        }
    }

    override fun onVideoSize(srcW: Float, srcH: Float, w: Float, h: Float) {
        if (w > 0 && h > 0) {
            AirPlay._mirrorAspect.value = w / h
            videoRenderer?.setResolution(w.toInt(), h.toInt())
        }
        Log.i(TAG, "mirror size ${srcW}x$srcH -> ${w}x$h")
    }

    override fun onAudioFormat(ct: Int, spf: Int, usingScreen: Boolean) {
        audioRenderer.start()
        audioRenderer.setFormat(ct, spf)
        if (usingScreen) return
        main.post {
            musicMode = true
            musicHidden = false
            CastCenter.showExternal(musicInfo(), TransportState.PLAYING, SENDER)
        }
    }

    override fun onAudioTeardown() {
        main.post { if (musicMode) CastCenter.externalState(TransportState.PAUSED) }
    }

    override fun onMetadata(data: ByteArray) {
        val info = TrackInfo.fromDmap(DmapParser.parse(data))
        main.post {
            val changed = info.title != track.title || info.artist != track.artist
            track = info
            if (!musicMode) return@post
            if (changed && musicHidden && CastCenter.currentMedia == null) {
                // a new song after the viewer dismissed the screen: show it again
                musicHidden = false
                CastCenter.showExternal(musicInfo(), TransportState.PLAYING, SENDER)
            } else {
                CastCenter.updateExternal(musicInfo())
            }
        }
    }

    override fun onCoverArt(data: ByteArray) {
        val file = File(app.cacheDir, "airplay-art-${++artSeq}.jpg")
        runCatching { file.writeBytes(data) }.onFailure { return }
        main.post {
            artFile?.delete()
            artFile = file
            if (musicMode) CastCenter.updateExternal(musicInfo())
        }
    }

    override fun onProgress(start: Long, curr: Long, end: Long) {
        val rate = 44_100.0
        val pos = ((curr - start) / rate * 1000).toLong().coerceAtLeast(0)
        val dur = ((end - start) / rate * 1000).toLong().coerceAtLeast(0)
        if (dur <= 0) return
        main.post {
            if (!musicMode) return@post
            CastCenter.externalProgress(pos, dur)
            CastCenter.externalState(TransportState.PLAYING)
        }
    }

    override fun onClientVolume(db: Float) {
        // -30..0 dB from the sender's slider, -144 = mute
        clientGain = if (db <= -144f) 0f else 10f.pow(db.coerceIn(-30f, 0f) / 20f)
        audioRenderer.setClientGain(clientGain)
        main.post { CastCenter.player?.volume = clientGain }
    }

    override fun onClientVolumeQuery(): Float = 0f

    override fun onConnectionInit() {
        main.post { connections++ }
    }

    override fun onConnectionDestroy() {
        main.post {
            connections = (connections - 1).coerceAtLeast(0)
            if (connections == 0) {
                audioRenderer.stop()
                musicMode = false
                track = TrackInfo()
                artFile?.delete()
                artFile = null
                CastCenter.endAirPlay(null)
                clientGain = 1f
                audioRenderer.setClientGain(1f)
            }
        }
    }

    override fun onConnectionReset(reason: Int) {
        Log.i(TAG, "connection reset: $reason")
    }

    override fun onDisplayPin(pin: String) = Unit

    override fun onDacpId(dacpId: String, activeRemote: String) = Unit

    override fun onVideoPlay(location: String, startPositionSeconds: Float) {
        main.post {
            musicMode = false
            val info = MediaInfo(
                uri = location,
                metadata = "",
                title = "AirPlay 视频",
                artist = null,
                album = null,
                artUri = null,
                kind = MediaKind.VIDEO,
                source = CastSource.AIRPLAY,
            )
            CastCenter.playStream(info, (startPositionSeconds * 1000).toLong(), SENDER)
            CastCenter.player?.volume = clientGain
            videoActive = true
            main.removeCallbacks(reportTick)
            main.post(reportTick)
        }
    }

    override fun onVideoScrub(positionSeconds: Float) {
        main.post { if (videoActive) CastCenter.seekTo((positionSeconds * 1000).toLong()) }
    }

    override fun onVideoRate(rate: Float) {
        main.post {
            if (!videoActive) return@post
            if (rate <= 0f) CastCenter.pause() else CastCenter.play()
        }
    }

    override fun onVideoStop() {
        main.post {
            stopReporting(sendStopped = false)
            CastCenter.endAirPlay(MediaKind.VIDEO)
        }
    }

    override fun onVideoSessionPoll() = Unit

    override fun onLog(msg: String) {
        Log.d(TAG, msg)
    }

    // ---- helpers ----------------------------------------------------------------

    private fun displaySize(): Pair<Int, Int> {
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val pt = Point()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealSize(pt)
        val w = maxOf(pt.x, pt.y).takeIf { it > 0 } ?: 1920
        val h = minOf(pt.x, pt.y).takeIf { it > 0 } ?: 1080
        // TVs often render the UI at 1080p even on 4K panels; 1080p keeps decoding light.
        return if (w > 1920) 1920 to 1080 else w to h
    }

    private fun hwAddr(): ByteArray {
        runCatching {
            for (iface in NetworkInterface.getNetworkInterfaces()) {
                if (iface.name.startsWith("wlan") || iface.name.startsWith("eth")) {
                    val mac = iface.hardwareAddress
                    if (usableMac(mac)) return mac!!
                }
            }
        }
        // Android 6+ hides the real MAC: keep a stable random one per install.
        val sp = app.getSharedPreferences("airplay", Context.MODE_PRIVATE)
        sp.getString("mac", null)?.let { s ->
            runCatching { s.split(":").map { it.toInt(16).toByte() }.toByteArray() }
                .getOrNull()?.takeIf { usableMac(it) }?.let { return it }
        }
        val mac = ByteArray(6).also { SecureRandom().nextBytes(it) }
        mac[0] = ((mac[0].toInt() and 0xF0) or 0x0A).toByte() // locally administered, unicast
        sp.edit().putString("mac", mac.joinToString(":") { "%02x".format(it) }).apply()
        return mac
    }

    private fun usableMac(mac: ByteArray?): Boolean =
        mac != null && mac.size == 6 && mac.any { it != 0.toByte() } &&
            !(mac[0] == 0x02.toByte() && mac.drop(1).all { it == 0.toByte() })
}
