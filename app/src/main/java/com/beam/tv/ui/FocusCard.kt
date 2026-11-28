package com.beam.tv.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Surface
import com.beam.tv.ui.theme.Beam

/**
 * The basic tvOS focus treatment: at rest a translucent glass tile; when focused it
 * lifts (scale + soft shadow) and turns bright so it reads from across the room.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FocusCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    corner: Dp = 22.dp,
    focusedScale: Float = 1.08f,
    restColor: Color = Beam.Glass,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Surface(
        onClick = onClick,
        modifier = modifier,
        interactionSource = interaction,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(corner)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = restColor,
            contentColor = Beam.Primary,
            focusedContainerColor = Beam.Focused,
            focusedContentColor = Beam.OnFocused,
            pressedContainerColor = Color(0xFFDADADF),
            pressedContentColor = Beam.OnFocused,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusedScale, pressedScale = focusedScale - 0.04f),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(elevationColor = Color.Black.copy(alpha = 0.6f), elevation = 24.dp),
        ),
    ) {
        content(focused)
    }
}
