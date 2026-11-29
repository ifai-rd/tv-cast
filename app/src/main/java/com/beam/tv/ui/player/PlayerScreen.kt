package com.beam.tv.ui.player

import android.os.Build
import android.view.KeyEvent as AndroidKeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.beam.tv.airplay.AirPlay
import com.beam.tv.cast.CastCenter
import com.beam.tv.cast.CastSource
import com.beam.tv.cast.MediaInfo
import com.beam.tv.cast.MediaKind
import com.beam.tv.cast.Progress
import com.beam.tv.cast.TransportState
import com.beam.tv.ui.AuroraBackground
import com.beam.tv.ui.HSpace
import com.beam.tv.ui.ProgressBar
import com.beam.tv.ui.Spinner
import com.beam.tv.ui.VSpace
import com.beam.tv.ui.theme.Beam
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SEEK_STEP_MS = 10_000L

@Composable
fun PlayerScreen(
    onExit: () -> Unit,
    onFinished: () -> Unit,
    registerKeys: (((AndroidKeyEvent) -> Boolean)?) -> Unit,
) {
    val media by CastCenter.media.collectAsState()
    val state by CastCenter.state.collectAsState()
    val progress by CastCenter.progress.collectAsState()
    val error by CastCenter.error.collectAsState()
    val remoteActivity by CastCenter.remoteActivity.collectAsState()
    val sender by CastCenter.sender.collectAsState()

    // Keep the last item on screen while the activity fades out.
    var shown by remember { mutableStateOf(media) }
    if (media != null) shown = media

    LaunchedEffect(media) {
        if (media == null) {
            delay(250)
            onFinished()
        }
    }

    val m = shown
    if (m == null) {
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }

    var interactionAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var chromeVisible by remember { mutableStateOf(true) }
    var flashIcon by remember { mutableStateOf<ImageVector?>(null) }
    var flashKey by remember { mutableIntStateOf(0) }

    fun poke() {
        chromeVisible = true
        interactionAt = System.currentTimeMillis()
    }

    fun flash(icon: ImageVector) {
        flashIcon = icon
        flashKey++
    }

    LaunchedEffect(m.uri) { poke() }
    LaunchedEffect(remoteActivity) { if (remoteActivity > 0) poke() }
    LaunchedEffect(interactionAt, state) {
        if (state == TransportState.PLAYING) {
            delay(4_000)
            chromeVisible = false
        } else {
            chromeVisible = true
        }
    }

    // AirPlay music and mirroring are driven from the phone; the remote only dismisses them.
    val playable = m.kind == MediaKind.VIDEO || (m.kind == MediaKind.AUDIO && m.source == CastSource.DLNA)
    val currentState by rememberUpdatedState(state)
    val currentPlayable by rememberUpdatedState(playable)

    // Keys are taken at the Activity level so they work whatever has focus — including
    // the first press on devices that start in touch mode.
    DisposableEffect(Unit) {
        registerKeys { ev ->
            when (ev.keyCode) {
                AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER, AndroidKeyEvent.KEYCODE_NUMPAD_ENTER,
                AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, AndroidKeyEvent.KEYCODE_SPACE -> {
                    if (currentPlayable) {
                        val willPlay = currentState != TransportState.PLAYING
                        CastCenter.togglePlay()
                        flash(if (willPlay) Icons.Rounded.PlayArrow else Icons.Rounded.Pause)
                    }
                    poke(); true
                }
                AndroidKeyEvent.KEYCODE_MEDIA_PLAY -> { CastCenter.play(); flash(Icons.Rounded.PlayArrow); poke(); true }
                AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> { CastCenter.pause(); flash(Icons.Rounded.Pause); poke(); true }
                AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> {
                    if (currentPlayable) { CastCenter.seekBy(-SEEK_STEP_MS); flash(Icons.Rounded.FastRewind) }
                    poke(); true
                }
                AndroidKeyEvent.KEYCODE_DPAD_RIGHT, AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    if (currentPlayable) { CastCenter.seekBy(SEEK_STEP_MS); flash(Icons.Rounded.FastForward) }
                    poke(); true
                }
                AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_DPAD_DOWN,
                AndroidKeyEvent.KEYCODE_MENU, AndroidKeyEvent.KEYCODE_INFO -> { poke(); true }
                else -> false
            }
        }
        onDispose { registerKeys(null) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        when (m.kind) {
            MediaKind.VIDEO -> VideoSurface(m)
            MediaKind.AUDIO -> AudioStage(m, state, progress)
            MediaKind.IMAGE -> PhotoStage(m, sender)
            MediaKind.MIRROR -> MirrorStage()
        }

        if (m.kind == MediaKind.VIDEO) {
            AnimatedVisibility(
                visible = chromeVisible || state != TransportState.PLAYING,
                enter = fadeIn(tween(300)) + slideInVertically(tween(300)) { it / 6 },
                exit = fadeOut(tween(500)) + slideOutVertically(tween(500)) { it / 6 },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                VideoChrome(m, state, progress)
            }
        }

        val loading = playable && error == null &&
            (state == TransportState.TRANSITIONING || (state == TransportState.STOPPED && progress.durationMs == 0L))
        AnimatedVisibility(
            visible = loading,
            enter = fadeIn(tween(400, delayMillis = 200)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spinner()
                VSpace(44.dp)
                Text("正在打开投屏内容", style = Beam.Title3)
                VSpace(10.dp)
                Text(
                    m.title + (sender?.let { " · 来自 $it" } ?: ""),
                    style = Beam.Body,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 1400.dp),
                )
            }
        }

        Flash(flashIcon, flashKey, Modifier.align(Alignment.Center))

        error?.let { ErrorCard(it, Modifier.align(Alignment.Center)) }
    }

    BackHandler { onExit() }
}

// ---- Video -----------------------------------------------------------------------

@Composable
private fun VideoSurface(m: MediaInfo) {
    key(m.uri) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    useController = false
                    isFocusable = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    setKeepContentOnPlayerReset(true)
                    player = CastCenter.player
                }
            },
            update = { it.player = CastCenter.player },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun VideoChrome(m: MediaInfo, state: TransportState, progress: Progress) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.35f to Color.Black.copy(alpha = 0.35f),
                    1f to Color.Black.copy(alpha = 0.85f),
                )
            )
            .padding(start = Beam.SAFE_H.dp, end = Beam.SAFE_H.dp, top = 160.dp, bottom = Beam.SAFE_V.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("正在投屏", style = Beam.Caption1.copy(color = Beam.Secondary))
                if (state == TransportState.PAUSED) {
                    HSpace(18.dp)
                    Box(
                        Modifier
                            .background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                            .padding(horizontal = 18.dp, vertical = 4.dp)
                    ) {
                        Text("已暂停", style = Beam.Caption2.copy(color = Beam.Primary))
                    }
                }
            }
            VSpace(6.dp)
            Text(
                m.title,
                style = Beam.Title2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            VSpace(36.dp)
            ProgressBar(progress.positionMs, progress.durationMs, progress.bufferedMs, emphasized = true)
        }
    }
}

// ---- Audio -----------------------------------------------------------------------

@Composable
private fun AudioStage(m: MediaInfo, state: TransportState, progress: Progress) {
    val context = LocalContext.current
    Box(Modifier.fillMaxSize()) {
        AuroraBackground(intensity = 1.3f)
        if (m.artUri != null) {
            AsyncImage(
                model = m.artUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { scaleX = 1.3f; scaleY = 1.3f; alpha = if (Build.VERSION.SDK_INT >= 31) 0.55f else 0.22f }
                    .blur(90.dp),
            )
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.40f)))

        val artScale by animateFloatAsState(
            targetValue = if (state == TransportState.PAUSED) 0.9f else 1f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow),
            label = "art",
        )

        Row(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 160.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(620.dp)
                    .graphicsLayer { scaleX = artScale; scaleY = artScale }
                    .shadow(60.dp, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF3B3B46), Color(0xFF17171C)))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Beam.Tertiary, modifier = Modifier.size(200.dp))
                if (m.artUri != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(context).data(m.artUri).crossfade(true).build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            HSpace(110.dp)
            Column(Modifier.widthIn(max = 980.dp)) {
                Text("正在播放", style = Beam.Caption1.copy(color = Beam.Secondary))
                VSpace(14.dp)
                Text(m.title, style = Beam.Title2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                m.artist?.let {
                    VSpace(12.dp)
                    Text(it, style = Beam.Headline.copy(fontWeight = FontWeight.Medium, color = Beam.Secondary), maxLines = 1)
                }
                m.album?.let {
                    VSpace(6.dp)
                    Text(it, style = Beam.Callout.copy(fontWeight = FontWeight.Normal, color = Beam.Tertiary), maxLines = 1)
                }
                VSpace(70.dp)
                ProgressBar(
                    progress.positionMs, progress.durationMs, progress.bufferedMs,
                    modifier = Modifier.width(780.dp),
                )
                VSpace(46.dp)
                Text(
                    if (m.source == CastSource.AIRPLAY) "在 iPhone 上控制播放 · 返回键 收起画面"
                    else "确认键 暂停 · 左右键 快退 / 快进 10 秒 · 返回键 结束投屏",
                    style = Beam.Caption2,
                )
            }
        }
    }
}

// ---- AirPlay screen mirroring ------------------------------------------------------

@Composable
private fun MirrorStage() {
    val aspect by AirPlay.mirrorAspect.collectAsState()
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    isFocusable = false
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) = AirPlay.setMirrorSurface(holder.surface)
                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) =
                            AirPlay.setMirrorSurface(holder.surface)
                        override fun surfaceDestroyed(holder: SurfaceHolder) = AirPlay.clearMirrorSurface(holder.surface)
                    })
                }
            },
            modifier = Modifier.aspectRatio(aspect.coerceIn(0.3f, 4f), matchHeightConstraintsFirst = aspect < 16f / 9f),
        )
    }
    var labelVisible by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(4_000)
        labelVisible = false
    }
    Box(Modifier.fillMaxSize().padding(horizontal = Beam.SAFE_H.dp, vertical = Beam.SAFE_V.dp)) {
        AnimatedVisibility(visible = labelVisible, enter = fadeIn(), exit = fadeOut(tween(800))) {
            Row(
                Modifier
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(50))
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("屏幕镜像", style = Beam.Caption2.copy(color = Color.White))
                HSpace(14.dp)
                Text("在 iPhone 上停止镜像即可结束", style = Beam.Caption2.copy(color = Color.White.copy(alpha = 0.75f)))
            }
        }
    }
}

// ---- Photos ----------------------------------------------------------------------

@Composable
private fun PhotoStage(m: MediaInfo, sender: String?) {
    val context = LocalContext.current
    Crossfade(targetState = m.uri, animationSpec = tween(700), label = "photo") { uri ->
        var loading by remember { mutableStateOf(true) }
        var failed by remember { mutableStateOf(false) }
        val zoom = remember { Animatable(1f) }
        LaunchedEffect(loading) {
            if (!loading) zoom.animateTo(1.06f, tween(24_000, easing = LinearEasing))
        }
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            AsyncImage(
                model = ImageRequest.Builder(context).data(uri).crossfade(400).build(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onState = {
                    loading = it is AsyncImagePainter.State.Loading
                    failed = it is AsyncImagePainter.State.Error
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { scaleX = zoom.value; scaleY = zoom.value },
            )
            if (loading) Spinner()
            if (failed) ErrorCard("无法显示这张照片")
        }
    }
    // Source label: shows briefly, then gets out of the way.
    var labelVisible by remember(m.uri) { mutableStateOf(true) }
    LaunchedEffect(m.uri) {
        delay(4_000)
        labelVisible = false
    }
    Box(Modifier.fillMaxSize().padding(horizontal = Beam.SAFE_H.dp, vertical = Beam.SAFE_V.dp)) {
        AnimatedVisibility(visible = labelVisible, enter = fadeIn(), exit = fadeOut(tween(800))) {
            Row(
                Modifier
                    .background(Color.Black.copy(alpha = 0.32f), RoundedCornerShape(50))
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("照片", style = Beam.Caption2.copy(color = Color.White))
                if (sender != null) {
                    HSpace(14.dp)
                    Text("来自 $sender", style = Beam.Caption2.copy(color = Color.White.copy(alpha = 0.75f)))
                }
            }
        }
    }
}

// ---- Shared overlays -------------------------------------------------------------

@Composable
private fun Flash(icon: ImageVector?, key: Int, modifier: Modifier) {
    if (icon == null || key == 0) return
    val alpha = remember(key) { Animatable(0f) }
    val scale = remember(key) { Animatable(0.85f) }
    LaunchedEffect(key) {
        launch { scale.animateTo(1.1f, tween(700)) }
        alpha.animateTo(1f, tween(120))
        delay(250)
        alpha.animateTo(0f, tween(450))
    }
    Box(
        modifier
            .size(200.dp)
            .graphicsLayer {
                this.alpha = alpha.value
                scaleX = scale.value
                scaleY = scale.value
            }
            .background(Color.Black.copy(alpha = 0.45f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(96.dp))
    }
}

@Composable
private fun ErrorCard(message: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(Beam.Elevated.copy(alpha = 0.92f), RoundedCornerShape(36.dp))
            .padding(horizontal = 72.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = Beam.Orange, modifier = Modifier.size(80.dp))
        VSpace(24.dp)
        Text(message, style = Beam.Headline)
        VSpace(10.dp)
        Text("请在手机上重新投屏，或按返回键退出。", style = Beam.Body)
    }
}
