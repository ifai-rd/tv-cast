package com.beam.tv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/**
 * Design tokens taken from Apple's tvOS Human Interface Guidelines.
 *
 * [BeamTheme] rescales density so the screen is always 1920 units wide: 1 dp == 1 tvOS
 * point. Every size in the UI code can therefore be copied straight from the tvOS spec
 * and from the design mockups (safe area 80 × 60, Body 29, Title 1 76, …).
 */
object Beam {
    val Canvas = Color(0xFF070709)
    val Elevated = Color(0xFF1C1C21)
    val Glass = Color(0x1AFFFFFF)
    val GlassStrong = Color(0x29FFFFFF)
    val Hairline = Color(0x1FFFFFFF)
    val Primary = Color(0xFFF5F5F7)
    val Secondary = Color(0xA3EBEBF5)
    val Tertiary = Color(0x5CEBEBF5)
    val Focused = Color(0xFFF5F5F7)
    val OnFocused = Color(0xFF0B0B0F)
    val OnFocusedSecondary = Color(0x8C0B0B0F)
    val Accent = Color(0xFF0A84FF)
    val Green = Color(0xFF30D158)
    val Orange = Color(0xFFFF9F0A)

    // Safe area (tvOS: 60 pt top/bottom, 80 pt sides).
    const val SAFE_H = 80
    const val SAFE_V = 60

    // tvOS built-in text styles.
    val Hero = TextStyle(fontSize = 96.sp, lineHeight = 116.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.5).sp, color = Primary)
    val Title1 = TextStyle(fontSize = 76.sp, lineHeight = 96.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp, color = Primary)
    val Title2 = TextStyle(fontSize = 57.sp, lineHeight = 66.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp, color = Primary)
    val Title3 = TextStyle(fontSize = 48.sp, lineHeight = 56.sp, fontWeight = FontWeight.SemiBold, color = Primary)
    val Headline = TextStyle(fontSize = 38.sp, lineHeight = 46.sp, fontWeight = FontWeight.SemiBold, color = Primary)
    val Callout = TextStyle(fontSize = 31.sp, lineHeight = 38.sp, fontWeight = FontWeight.Medium, color = Primary)
    val Body = TextStyle(fontSize = 29.sp, lineHeight = 40.sp, fontWeight = FontWeight.Normal, color = Secondary)
    val Caption1 = TextStyle(fontSize = 25.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium, color = Tertiary)
    val Caption2 = TextStyle(fontSize = 23.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium, color = Tertiary)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun BeamTheme(content: @Composable () -> Unit) {
    val metrics = LocalContext.current.resources.displayMetrics
    val density = remember(metrics.widthPixels, metrics.heightPixels) {
        Density(density = maxOf(metrics.widthPixels, metrics.heightPixels) / 1920f, fontScale = 1f)
    }
    CompositionLocalProvider(LocalDensity provides density) {
        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = Beam.Primary,
                onPrimary = Beam.OnFocused,
                background = Beam.Canvas,
                onBackground = Beam.Primary,
                surface = Beam.Elevated,
                onSurface = Beam.Primary,
                border = Beam.Hairline,
            ),
            content = content,
        )
    }
}
