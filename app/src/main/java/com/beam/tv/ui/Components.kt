package com.beam.tv.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.beam.tv.ui.theme.Beam
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/** Slow-moving colour fields behind everything — calm, like the tvOS aerial screens. */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier, intensity: Float = 1f) {
    val t = rememberInfiniteTransition(label = "aurora")
    val phase by t.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(60_000, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    Canvas(modifier.fillMaxSize()) {
        drawRect(Beam.Canvas)
        val w = size.width
        val h = size.height
        fun blob(color: Color, cx: Float, cy: Float, r: Float, alpha: Float) {
            val center = Offset(cx * w, cy * h)
            val radius = r * w
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = alpha * intensity), Color.Transparent),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }
        blob(Color(0xFF2B4FD8), 0.18f + 0.06f * cos(phase), 0.15f + 0.05f * sin(phase), 0.55f, 0.32f)
        blob(Color(0xFF7B3FD0), 0.85f + 0.05f * sin(phase * 2), 0.25f + 0.06f * cos(phase), 0.45f, 0.24f)
        blob(Color(0xFF0E8C9C), 0.62f + 0.07f * cos(phase + 1.3f), 0.95f + 0.04f * sin(phase), 0.6f, 0.20f)
        // Gentle vignette keeps text legible at the edges.
        drawRect(
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.25f),
                0.45f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.55f),
            )
        )
    }
}

@Composable
fun Clock(modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000L - now % 1_000L)
        }
    }
    val date = Date(now)
    Column(modifier, horizontalAlignment = Alignment.End) {
        Text(
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(date),
            style = Beam.Headline.copy(fontWeight = FontWeight.Medium),
        )
        Text(SimpleDateFormat("M月d日 EEEE", Locale.CHINA).format(date), style = Beam.Caption2)
    }
}

@Composable
fun StatusDot(color: Color, pulsing: Boolean = true, size: Dp = 10.dp) {
    val t = rememberInfiniteTransition(label = "dot")
    val pulse by t.animateFloat(
        initialValue = 1f,
        targetValue = if (pulsing) 2.6f else 1f,
        animationSpec = infiniteRepeatable(tween(1_800), RepeatMode.Restart),
        label = "pulse",
    )
    Box(Modifier.size(size * 2.6f), contentAlignment = Alignment.Center) {
        if (pulsing) {
            Box(
                Modifier
                    .size(size)
                    .graphicsLayer {
                        scaleX = pulse
                        scaleY = pulse
                        alpha = (2.6f - pulse) / 1.6f * 0.5f
                    }
                    .background(color, CircleShape)
            )
        }
        Box(Modifier.size(size).background(color, CircleShape))
    }
}

@Composable
fun Spinner(modifier: Modifier = Modifier, size: Dp = 88.dp, color: Color = Beam.Primary) {
    val t = rememberInfiniteTransition(label = "spin")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "angle")
    Canvas(modifier.size(size)) {
        val stroke = size.toPx() / 11f
        drawArc(
            color = color.copy(alpha = 0.18f), startAngle = 0f, sweepAngle = 360f, useCenter = false,
            style = Stroke(stroke),
        )
        drawArc(
            color = color, startAngle = angle, sweepAngle = 90f, useCenter = false,
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

/** tvOS-style thin progress track with elapsed / remaining labels. */
@Composable
fun ProgressBar(
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
) {
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val buffered = if (durationMs > 0) (bufferedMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val trackHeight = 10.dp
    Column(modifier) {
        Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.CenterStart) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.22f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(buffered)
                        .height(trackHeight)
                        .background(Color.White.copy(alpha = 0.18f))
                )
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .height(trackHeight)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.95f))
                )
            }
            if (emphasized) {
                // Playhead, as on the tvOS transport bar.
                Box(Modifier.fillMaxWidth(fraction).height(24.dp), contentAlignment = Alignment.CenterEnd) {
                    Box(
                        Modifier
                            .offset(x = 12.dp)
                            .size(24.dp)
                            .shadow(6.dp, CircleShape)
                            .background(Color.White, CircleShape)
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth()) {
            Text(formatClock(positionMs), style = Beam.Caption1.copy(color = Beam.Secondary))
            Spacer(Modifier.weight(1f))
            Text(
                if (durationMs > 0) "-" + formatClock(durationMs - positionMs) else "--:--",
                style = Beam.Caption1.copy(color = Beam.Secondary),
            )
        }
    }
}

fun formatClock(ms: Long): String {
    val s = (ms.coerceAtLeast(0) / 1000)
    val h = s / 3600
    val m = (s / 60) % 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

@Composable
fun HSpace(width: Dp) = Spacer(Modifier.width(width))

@Composable
fun VSpace(height: Dp) = Spacer(Modifier.height(height))
