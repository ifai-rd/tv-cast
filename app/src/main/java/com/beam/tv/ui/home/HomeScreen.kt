package com.beam.tv.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.beam.tv.Prefs
import com.beam.tv.dlna.DlnaRenderer
import com.beam.tv.ui.Clock
import com.beam.tv.ui.FocusCard
import com.beam.tv.ui.HSpace
import com.beam.tv.ui.StatusDot
import com.beam.tv.ui.VSpace
import com.beam.tv.ui.theme.Beam
import com.beam.tv.airplay.AirPlay

@Composable
fun HomeScreen(onGuide: (Guide) -> Unit, onSettings: () -> Unit, interactive: Boolean) {
    val name by Prefs.deviceName.collectAsState()
    val status by DlnaRenderer.status.collectAsState()
    val airplay by AirPlay.status.collectAsState()
    val requesters = remember { List(Guide.entries.size + 1) { FocusRequester() } }
    var lastFocused by remember { mutableIntStateOf(0) }

    LaunchedEffect(interactive) {
        if (interactive) runCatching { requesters[lastFocused].requestFocus() }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = Beam.SAFE_H.dp, vertical = Beam.SAFE_V.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppMark()
            Spacer(Modifier.weight(1f))
            Clock()
        }

        Spacer(Modifier.weight(1f))

        Row(verticalAlignment = Alignment.CenterVertically) {
            val ready = status.running
            StatusDot(if (ready) Beam.Green else Beam.Orange, pulsing = true, size = 14.dp)
            HSpace(4.dp)
            Text(
                if (ready) "准备就绪 · 可以接收投屏" else "正在等待网络连接…",
                style = Beam.Caption1.copy(color = Beam.Secondary),
            )
        }
        VSpace(18.dp)
        Text(name, style = Beam.Hero, maxLines = 1)
        VSpace(14.dp)
        Text(
            "在手机上打开视频、音乐或相册 App，点击「投屏」或「TV」图标，选择「$name」即可。",
            style = Beam.Body,
            modifier = Modifier.widthIn(max = 1300.dp),
        )
        VSpace(22.dp)
        Text(
            buildString {
                append(
                    when {
                        !status.running -> "DLNA 未就绪"
                        airplay == AirPlay.Status.RUNNING -> "AirPlay 与 DLNA 已开启"
                        else -> "DLNA 已开启"
                    }
                )
                status.ip?.let { append(" · ").append(it) }
                append(" · 无广告")
            },
            style = Beam.Caption2,
        )

        Spacer(Modifier.weight(1.2f))

        // Inset by 20 so the 1.1× focus scale stays inside the safe area.
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(40.dp),
        ) {
            Guide.entries.forEachIndexed { index, g ->
                HomeTile(
                    icon = g.icon,
                    title = g.title,
                    subtitle = g.subtitle,
                    onClick = { onGuide(g) },
                    modifier = Modifier
                        .focusRequester(requesters[index])
                        .focusProperties { canFocus = interactive }
                        .onFocusChanged { if (it.isFocused) lastFocused = index },
                )
            }
            HomeTile(
                icon = Icons.Rounded.Settings,
                title = "设置",
                subtitle = "名称、开机启动",
                onClick = onSettings,
                modifier = Modifier
                    .focusRequester(requesters.last())
                    .focusProperties { canFocus = interactive }
                    .onFocusChanged { if (it.isFocused) lastFocused = requesters.lastIndex },
            )
        }
    }
}

@Composable
private fun AppMark() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(64.dp)
                .background(
                    Brush.linearGradient(listOf(Color(0xFF3A3A44), Color(0xFF141418))),
                    RoundedCornerShape(16.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Guide.CAST_ICON, contentDescription = null, tint = Beam.Primary, modifier = Modifier.size(38.dp))
        }
        HSpace(18.dp)
        Text("Beam", style = Beam.Headline.copy(fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun HomeTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FocusCard(onClick = onClick, modifier = modifier.size(width = 400.dp, height = 230.dp)) { focused ->
        val iconTint by animateColorAsState(if (focused) Beam.Accent else Beam.Primary, label = "tint")
        Column(Modifier.fillMaxSize().padding(36.dp)) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(56.dp))
            Spacer(Modifier.weight(1f))
            Text(
                title,
                style = Beam.Headline.copy(fontSize = 36.sp, color = if (focused) Beam.OnFocused else Beam.Primary),
                maxLines = 1,
            )
            VSpace(4.dp)
            Text(
                subtitle,
                style = Beam.Caption2.copy(color = if (focused) Beam.OnFocusedSecondary else Beam.Tertiary),
                maxLines = 1,
            )
        }
    }
}
