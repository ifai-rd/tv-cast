package com.beam.tv.ui.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.beam.tv.BuildConfig
import com.beam.tv.Prefs
import com.beam.tv.airplay.AirPlay
import com.beam.tv.dlna.DlnaRenderer
import com.beam.tv.ui.FocusCard
import com.beam.tv.ui.HSpace
import com.beam.tv.ui.VSpace
import com.beam.tv.ui.theme.Beam

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val name by Prefs.deviceName.collectAsState()
    val autoStart by Prefs.autoStart.collectAsState()
    val status by DlnaRenderer.status.collectAsState()
    val airplay by AirPlay.status.collectAsState()
    var editingName by remember { mutableStateOf(false) }
    var overlayAllowed by remember { mutableStateOf(canDrawOverlays(context)) }
    var overlayHint by remember { mutableStateOf<String?>(null) }
    val first = remember { FocusRequester() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { overlayAllowed = canDrawOverlays(context) }
    LaunchedEffect(editingName) { if (!editingName) runCatching { first.requestFocus() } }

    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxSize()
                .padding(horizontal = Beam.SAFE_H.dp, vertical = Beam.SAFE_V.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: device identity, like the tvOS settings hero.
            Column(Modifier.weight(0.42f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(420.dp)
                        .background(
                            Brush.linearGradient(listOf(Color(0xFF34343E), Color(0xFF121216))),
                            RoundedCornerShape(92.dp),
                        )
                        .border(1.dp, Beam.Hairline, RoundedCornerShape(92.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Tv, contentDescription = null, tint = Beam.Primary, modifier = Modifier.size(210.dp))
                }
                VSpace(52.dp)
                Text(name, style = Beam.Title3)
                VSpace(6.dp)
                Text("Beam 投屏 ${BuildConfig.VERSION_NAME}", style = Beam.Caption1)
            }
            HSpace(80.dp)
            LazyColumn(
                Modifier
                    .weight(0.58f)
                    .focusProperties { canFocus = !editingName },
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(vertical = 24.dp, horizontal = 24.dp),
            ) {
                item { SectionHeader("通用") }
                item {
                    SettingsRow(
                        title = "设备名称",
                        value = name,
                        onClick = { editingName = true },
                        modifier = Modifier.focusRequester(first),
                    )
                }
                item {
                    SettingsRow(
                        title = "开机自动启动",
                        value = if (autoStart) "开" else "关",
                        onClick = { Prefs.setAutoStart(!autoStart) },
                        chevron = false,
                    )
                }
                if (Build.VERSION.SDK_INT >= 23) {
                    item {
                        SettingsRow(
                            title = "投屏时自动打开画面",
                            value = when {
                                overlayAllowed -> "已开启"
                                overlayHint != null -> overlayHint!!
                                else -> "去开启"
                            },
                            onClick = {
                                if (!overlayAllowed && !openOverlaySettings(context)) {
                                    overlayHint = "请在系统设置中允许「显示在其他应用上层」"
                                }
                            },
                            chevron = !overlayAllowed,
                        )
                    }
                }
                item { VSpace(26.dp); SectionHeader("网络") }
                item { SettingsRow(title = "IP 地址", value = status.ip ?: "未连接", onClick = {}, chevron = false) }
                item {
                    SettingsRow(
                        title = "DLNA",
                        value = if (status.running) "已开启" else "未就绪",
                        onClick = {},
                        chevron = false,
                    )
                }
                item {
                    SettingsRow(
                        title = "AirPlay",
                        value = AirPlay.label(airplay),
                        onClick = {},
                        chevron = false,
                    )
                }
                item { VSpace(26.dp); SectionHeader("关于") }
                item {
                    SettingsRow(
                        title = "版本",
                        value = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · 无广告",
                        onClick = {},
                        chevron = false,
                    )
                }
            }
        }

        AnimatedVisibility(visible = editingName, enter = fadeIn(tween(250)), exit = fadeOut(tween(200))) {
            NameEditor(
                current = name,
                onSave = {
                    Prefs.setDeviceName(it)
                    DlnaRenderer.reannounce()
                    AirPlay.restart(context)
                    editingName = false
                },
                onCancel = { editingName = false },
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(text, style = Beam.Caption2.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(start = 34.dp, bottom = 10.dp))
}

@Composable
private fun SettingsRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    chevron: Boolean = true,
    selected: Boolean = false,
) {
    FocusCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(88.dp),
        corner = 18.dp,
        focusedScale = 1.04f,
        restColor = Color.Transparent,
    ) { focused ->
        val fg = if (focused) Beam.OnFocused else Beam.Primary
        val sub = if (focused) Beam.OnFocusedSecondary else Beam.Secondary
        Row(
            Modifier.fillMaxSize().padding(horizontal = 34.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = Beam.Callout.copy(color = fg))
            Spacer(Modifier.weight(1f))
            Text(value, style = Beam.Callout.copy(fontWeight = FontWeight.Normal, color = sub), maxLines = 1)
            if (selected) {
                HSpace(14.dp)
                Icon(Icons.Rounded.Check, contentDescription = null, tint = if (focused) Beam.Accent else Beam.Primary, modifier = Modifier.size(36.dp))
            } else if (chevron) {
                HSpace(10.dp)
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = sub, modifier = Modifier.size(36.dp))
            }
        }
    }
}

private val PRESETS = listOf("客厅电视", "卧室电视", "书房电视", "主卧", "次卧", "儿童房", "影音室", "会议室")

@Composable
private fun NameEditor(current: String, onSave: (String) -> Unit, onCancel: () -> Unit) {
    var custom by remember { mutableStateOf(if (current in PRESETS) "" else current) }
    var focusedIndex by remember { mutableIntStateOf(0) }
    val first = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    BackHandler(onBack = onCancel)

    Box(
        Modifier
            .fillMaxSize()
            .background(Beam.Canvas.copy(alpha = 0.96f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.width(1040.dp)) {
            Text("设备名称", style = Beam.Title2)
            VSpace(10.dp)
            Text("手机上看到的电视名字。选一个，或者输入自定义名称。", style = Beam.Body)
            VSpace(44.dp)
            LazyColumn(
                Modifier.height(700.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 12.dp, horizontal = 24.dp),
            ) {
                items(PRESETS.size) { i ->
                    val preset = PRESETS[i]
                    SettingsRow(
                        title = preset,
                        value = "",
                        onClick = { onSave(preset) },
                        chevron = false,
                        selected = preset == current,
                        modifier = Modifier
                            .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                            .onFocusChanged { if (it.isFocused) focusedIndex = i },
                    )
                }
                item {
                    VSpace(18.dp)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(88.dp)
                            .background(Beam.Glass, RoundedCornerShape(18.dp))
                            .padding(horizontal = 34.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (custom.isEmpty()) {
                            Text("自定义名称…（按确认键输入）", style = Beam.Callout.copy(fontWeight = FontWeight.Normal, color = Beam.Tertiary))
                        }
                        BasicTextField(
                            value = custom,
                            onValueChange = { custom = it.take(32) },
                            singleLine = true,
                            textStyle = Beam.Callout,
                            cursorBrush = SolidColor(Beam.Accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                keyboard?.hide()
                                if (custom.isNotBlank()) onSave(custom)
                            }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

private fun canDrawOverlays(context: Context): Boolean =
    Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(context)

private fun openOverlaySettings(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 23) return true
    val intents = listOf(
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
    )
    for (intent in intents) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        } catch (_: Exception) {
        }
    }
    return false
}
