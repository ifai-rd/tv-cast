package com.beam.tv.ui.home

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.beam.tv.cast.CastService
import com.beam.tv.ui.AuroraBackground
import com.beam.tv.ui.theme.BeamTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CastService.start(this)
        setContent { BeamTheme { BeamRoot() } }
    }
}

private enum class Route { Home, Settings }

@Composable
private fun BeamRoot() {
    var route by rememberSaveable { mutableStateOf(Route.Home) }
    var guide by remember { mutableStateOf<Guide?>(null) }
    var lastGuide by remember { mutableStateOf(Guide.IPHONE) }

    Box(Modifier.fillMaxSize()) {
        AuroraBackground()
        AnimatedContent(
            targetState = route,
            transitionSpec = {
                (fadeIn(tween(420)) + scaleIn(tween(420), initialScale = 0.97f)) togetherWith
                    (fadeOut(tween(220)) + scaleOut(tween(220), targetScale = 1.02f))
            },
            label = "route",
        ) { r ->
            when (r) {
                Route.Home -> HomeScreen(
                    onGuide = { lastGuide = it; guide = it },
                    onSettings = { route = Route.Settings },
                    interactive = guide == null,
                )
                Route.Settings -> SettingsScreen()
            }
        }
        AnimatedVisibility(
            visible = guide != null,
            enter = fadeIn(tween(320)) + scaleIn(tween(320), initialScale = 1.03f),
            exit = fadeOut(tween(220)),
        ) {
            GuideOverlay(lastGuide, onClose = { guide = null })
        }
    }

    BackHandler(enabled = guide != null) { guide = null }
    BackHandler(enabled = guide == null && route != Route.Home) { route = Route.Home }
}
