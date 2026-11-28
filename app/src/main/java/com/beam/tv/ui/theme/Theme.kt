package com.beam.tv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/** Palette borrowed from tvOS: near-black canvas, soft whites, a single blue accent. */
object Beam {
    val Canvas = Color(0xFF070709)
    val Elevated = Color(0xFF1C1C21)
    val Glass = Color(0x1AFFFFFF)
    val GlassStrong = Color(0x29FFFFFF)
    val Hairline = Color(0x1FFFFFFF)
    val Primary = Color(0xFFF5F5F7)
    val Secondary = Color(0xA6EBEBF5)
    val Tertiary = Color(0x59EBEBF5)
    val Focused = Color(0xFFF5F5F7)
    val OnFocused = Color(0xFF0B0B0F)
    val Accent = Color(0xFF0A84FF)
    val Green = Color(0xFF30D158)
    val Orange = Color(0xFFFF9F0A)

    val Display = TextStyle(fontSize = 68.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.2).sp, color = Primary)
    val Title = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp, color = Primary)
    val Headline = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Primary)
    val Body = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Normal, lineHeight = 29.sp, color = Secondary)
    val Caption = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp, color = Tertiary)
    val Overline = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp, color = Tertiary)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun BeamTheme(content: @Composable () -> Unit) {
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
