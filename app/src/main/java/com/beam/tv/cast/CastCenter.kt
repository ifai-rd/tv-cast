package com.beam.tv.cast

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.beam.tv.dlna.Didl
import com.beam.tv.ui.player.PlayerActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The single source of truth for what is being cast. DLNA requests arrive on worker
 * threads and are marshalled onto the main thread, where the ExoPlayer lives.
 * The UI observes the flows; the renderer reads the volatile snapshot fields.
 */
object CastCenter {
    private const val TAG = "BeamCast"
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 12; TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"

    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())

    private val _media = MutableStateFlow<MediaInfo?>(null)
    val media: StateFlow<MediaInfo?> = _media

    private val _state = MutableStateFlow(TransportState.NO_MEDIA)
    val state: StateFlow<TransportState> = _state

    private val _progress = MutableStateFlow(Progress(0, 0, 0))
    val progress: StateFlow<Progress> = _progress

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _sender = MutableStateFlow<String?>(null)
    val sender: StateFlow<String?> = _sender

    /** Increments whenever a controller (not the remote) seeks, so the UI can show the bar. */
    private val _remoteActivity = MutableStateFlow(0)
    val remoteActivity: StateFlow<Int> = _remoteActivity

    var player: ExoPlayer? = null
        private set

    @Volatile var positionMs: Long = 0
        private set
    @Volatile var durationMs: Long = 0
        private set
    @Volatile var currentState: TransportState = TransportState.NO_MEDIA
        private set
    @Volatile var currentMedia: MediaInfo? = null
        private set

    /** Called (on the main thread) whenever transport state changes. */
    var onStateChanged: (() -> Unit)? = null
    var onVolumeChanged: (() -> Unit)? = null

    /**
     * Called (on the main thread) when an AirPlay item leaves the screen for any reason:
     * the viewer pressed Back, another item replaced it, or it ended.
     */
    var onAirPlayItemEnded: ((MediaInfo) -> Unit)? = null

    /** True while the current item is rendered outside ExoPlayer (AirPlay mirroring or music). */
    private var external = false

    private var playRequested = false

    private val audio: AudioManager by lazy { app.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    fun init(context: Context) {
        app = context.applicationContext
    }

    // ---- Commands (thread-safe) ---------------------------------------------

    fun setUri(uri: String, metadata: String, senderAddress: String?) {
        val info = Didl.parse(uri, metadata)
        Log.i(TAG, "SetAVTransportURI ${info.kind} ${info.title} <- $senderAddress")
        onMain {
            main.removeCallbacks(closeRunnable)
            main.removeCallbacks(autoPlayRunnable)
            _error.value = null
            _sender.value = senderAddress
            external = false
            setMedia(info)
            playRequested = false
            if (info.kind == MediaKind.IMAGE) {
                player?.let { it.stop(); it.clearMediaItems() }
                setState(TransportState.STOPPED)
            } else {
                val p = ensurePlayer()
                val item = MediaItem.Builder()
                    .setUri(uri)
                    .setMediaMetadata(
                        MediaMetadata.Builder().setTitle(info.title).setArtist(info.artist).build()
                    )
                    .build()
                p.playWhenReady = false
                p.setMediaItem(item)
                p.prepare()
                setState(TransportState.STOPPED)
                startTicker()
            }
            // Some controllers never send Play; start on our own after a short grace period.
            main.postDelayed(autoPlayRunnable, 2_500)
            showPlayer()
        }
    }

    fun play(): Unit = onMain {
        main.removeCallbacks(autoPlayRunnable)
        main.removeCallbacks(closeRunnable)
        val m = _media.value ?: return@onMain
        if (external) return@onMain
        playRequested = true
        if (m.kind == MediaKind.IMAGE) {
            setState(TransportState.PLAYING)
        } else {
            val p = player ?: return@onMain
            if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
            if (p.playbackState == Player.STATE_IDLE) p.prepare()
            p.playWhenReady = true
            updateState()
        }
        showPlayer()
    }

    fun pause(): Unit = onMain {
        main.removeCallbacks(autoPlayRunnable)
        val m = _media.value ?: return@onMain
        if (external) return@onMain
        if (m.kind == MediaKind.IMAGE) setState(TransportState.PAUSED)
        else {
            player?.playWhenReady = false
            updateState()
        }
    }

    /** Stop requested by the phone: keep the screen briefly in case another item follows. */
    fun stop(): Unit = onMain {
        main.removeCallbacks(autoPlayRunnable)
        playRequested = false
        player?.stop()
        setState(TransportState.STOPPED)
        main.removeCallbacks(closeRunnable)
        main.postDelayed(closeRunnable, 2_500)
    }

    fun seekTo(ms: Long): Unit = onMain {
        player?.seekTo(ms.coerceAtLeast(0))
        _remoteActivity.value++
    }

    // ---- AirPlay (main thread only) -------------------------------------------

    /** An AirPlay sender handed us a stream URL (usually HLS) to play from [startMs]. */
    fun playStream(info: MediaInfo, startMs: Long, senderName: String?) {
        main.removeCallbacks(closeRunnable)
        main.removeCallbacks(autoPlayRunnable)
        _error.value = null
        _sender.value = senderName
        external = false
        setMedia(info)
        val p = ensurePlayer()
        p.setMediaItem(
            MediaItem.Builder().setUri(info.uri)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(info.title).build())
                .build(),
            startMs.coerceAtLeast(0),
        )
        playRequested = true
        p.playWhenReady = true
        p.prepare()
        setState(TransportState.TRANSITIONING)
        startTicker()
        showPlayer()
    }

    /** Show an item that another engine renders (mirroring surface, AirPlay audio). */
    fun showExternal(info: MediaInfo, state: TransportState, senderName: String?) {
        main.removeCallbacks(closeRunnable)
        main.removeCallbacks(autoPlayRunnable)
        if (!external) {
            player?.let { it.stop(); it.clearMediaItems() }
            playRequested = false
        }
        _error.value = null
        _sender.value = senderName
        external = true
        setMedia(info)
        setState(state)
        showPlayer()
    }

    /** Update metadata of the external item on screen without bringing the player forward. */
    fun updateExternal(info: MediaInfo) {
        val cur = _media.value ?: return
        if (!external || cur.kind != info.kind) return
        setMedia(info)
    }

    fun externalProgress(posMs: Long, durMs: Long) {
        if (!external) return
        positionMs = posMs
        durationMs = durMs
        _progress.value = Progress(posMs, durMs, durMs)
    }

    fun externalState(s: TransportState) {
        if (external) setState(s)
    }

    /** The AirPlay sender ended an item of [kind] (null = anything from AirPlay). */
    fun endAirPlay(kind: MediaKind?) {
        val cur = _media.value ?: return
        if (cur.source != CastSource.AIRPLAY || (kind != null && cur.kind != kind)) return
        main.removeCallbacks(autoPlayRunnable)
        main.removeCallbacks(closeRunnable)
        if (!external) {
            player?.stop()
            player?.clearMediaItems()
        }
        external = false
        playRequested = false
        setMedia(null)
        setState(TransportState.NO_MEDIA)
    }

    // ---- Remote-control actions from the TV UI -------------------------------

    fun togglePlay(): Unit = onMain {
        if (external) return@onMain
        val p = player ?: return@onMain
        if (p.isPlaying || (p.playWhenReady && p.playbackState == Player.STATE_BUFFERING)) pause() else play()
    }

    fun seekBy(deltaMs: Long): Unit = onMain {
        if (external) return@onMain
        val p = player ?: return@onMain
        val dur = p.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        p.seekTo((p.currentPosition + deltaMs).coerceIn(0, dur))
        tick()
    }

    /** The viewer pressed Back: end the session now. */
    fun stopByUser(): Unit = onMain {
        main.removeCallbacks(autoPlayRunnable)
        main.removeCallbacks(closeRunnable)
        if (!external) {
            player?.stop()
            player?.clearMediaItems()
        }
        external = false
        playRequested = false
        setMedia(null)
        setState(TransportState.NO_MEDIA)
    }

    // ---- Volume ---------------------------------------------------------------

    fun volume(): Int {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max
    }

    fun setVolume(percent: Int) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val idx = Math.round(percent.coerceIn(0, 100) * max / 100f)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, idx, AudioManager.FLAG_SHOW_UI)
        main.post { onVolumeChanged?.invoke() }
    }

    fun isMuted(): Boolean =
        if (android.os.Build.VERSION.SDK_INT >= 23) audio.isStreamMute(AudioManager.STREAM_MUSIC) else false

    fun setMuted(muted: Boolean) {
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (muted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE,
                AudioManager.FLAG_SHOW_UI,
            )
        } else {
            @Suppress("DEPRECATION")
            audio.setStreamMute(AudioManager.STREAM_MUSIC, muted)
        }
        main.post { onVolumeChanged?.invoke() }
    }

    // ---- Internals ------------------------------------------------------------

    private val autoPlayRunnable = Runnable {
        if (!playRequested && _media.value != null && currentState == TransportState.STOPPED) play()
    }

    private val closeRunnable = Runnable {
        if (currentState == TransportState.STOPPED && !external) {
            player?.clearMediaItems()
            setMedia(null)
            setState(TransportState.NO_MEDIA)
        }
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            tick()
            if (player != null && _media.value != null) main.postDelayed(this, 500)
        }
    }

    private fun startTicker() {
        main.removeCallbacks(tickRunnable)
        main.post(tickRunnable)
    }

    private fun tick() {
        if (external) return
        val p = player ?: return
        val dur = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0
        positionMs = p.currentPosition.coerceAtLeast(0)
        durationMs = dur
        _progress.value = Progress(positionMs, dur, p.bufferedPosition)
    }

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        val dataSource = DefaultDataSource.Factory(app, http)
        val renderers = DefaultRenderersFactory(app).setEnableDecoderFallback(true)
        val p = ExoPlayer.Builder(app, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true,
            )
            .build()
        p.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                updateState()
                tick()
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w(TAG, "playback error", error)
                _error.value = "无法播放此内容（${error.errorCodeName}）"
                setState(TransportState.STOPPED)
            }
        })
        player = p
        return p
    }

    private fun updateState() {
        if (external) return
        val p = player ?: return
        val m = _media.value ?: return
        if (m.kind == MediaKind.IMAGE) return
        val next = when {
            p.playbackState == Player.STATE_ENDED -> TransportState.STOPPED
            p.playerError != null -> TransportState.STOPPED
            p.isPlaying -> TransportState.PLAYING
            !playRequested -> TransportState.STOPPED
            p.playbackState == Player.STATE_IDLE -> TransportState.STOPPED
            p.playWhenReady -> TransportState.TRANSITIONING
            else -> TransportState.PAUSED
        }
        if (p.playbackState == Player.STATE_ENDED && currentState != TransportState.STOPPED) {
            main.removeCallbacks(closeRunnable)
            main.postDelayed(closeRunnable, 3_000)
        }
        setState(next)
    }

    private fun setMedia(info: MediaInfo?) {
        val prev = currentMedia
        if (prev != null && prev.source == CastSource.AIRPLAY &&
            (info == null || info.source != CastSource.AIRPLAY || info.kind != prev.kind)
        ) {
            onAirPlayItemEnded?.invoke(prev)
        }
        currentMedia = info
        _media.value = info
        if (info == null) {
            positionMs = 0
            durationMs = 0
            _progress.value = Progress(0, 0, 0)
        }
    }

    private fun setState(s: TransportState) {
        if (currentState == s) return
        currentState = s
        _state.value = s
        onStateChanged?.invoke()
    }

    private fun showPlayer() {
        if (PlayerActivity.visible) return
        try {
            app.startActivity(
                Intent(app, PlayerActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        } catch (e: Exception) {
            Log.w(TAG, "cannot open player", e)
        }
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
            return
        }
        val latch = CountDownLatch(1)
        main.post {
            try { block() } finally { latch.countDown() }
        }
        latch.await(3, TimeUnit.SECONDS)
    }
}
