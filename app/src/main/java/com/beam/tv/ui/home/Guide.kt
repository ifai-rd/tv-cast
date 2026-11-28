package com.beam.tv.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhoneIphone
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.beam.tv.ui.FocusCard
import com.beam.tv.ui.HSpace
import com.beam.tv.ui.VSpace
import com.beam.tv.ui.theme.Beam

enum class Guide(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val steps: List<String>,
    val note: String,
) {
    IPHONE(
        Icons.Rounded.PhoneIphone,
        "iPhone 与 iPad",
        "从 App 内投屏",
        listOf(
            "让 iPhone 和电视连接同一个 Wi‑Fi。",
            "打开腾讯视频、爱奇艺、优酷、哔哩哔哩等 App，开始播放视频。",
            "点击播放画面右上角的「TV」或「投屏」图标，在列表中选择这台电视。",
        ),
        "控制中心里的「屏幕镜像」使用的是 AirPlay 协议，将在后续版本中支持。",
    ),
    ANDROID(
        Icons.Rounded.PhoneAndroid,
        "安卓手机",
        "视频、相册、音乐",
        listOf(
            "让手机和电视连接同一个 Wi‑Fi。",
            "在视频 App 中点击「投屏」图标；在相册或音乐 App 中找到「投屏」或「DLNA」。",
            "在设备列表中选择这台电视，内容会自动开始播放。",
        ),
        "部分手机下拉菜单里的「无线投屏 / 屏幕镜像」使用 Miracast，需要电视系统支持，App 无法接收。请优先使用 App 内的投屏按钮。",
    ),
    APPS(
        Icons.Rounded.VideoLibrary,
        "支持的 App",
        "常见视频与音乐",
        listOf(
            "视频：腾讯视频、爱奇艺、优酷、芒果 TV、哔哩哔哩、西瓜视频等带「TV 投屏」按钮的 App。",
            "音乐：支持投放到 DLNA 设备的音乐 App，以及系统音乐播放器。",
            "照片：支持 DLNA 投屏的相册或文件管理 App，照片会以全屏方式展示。",
        ),
        "只要 App 支持 DLNA 投屏就能使用。遥控器：确认键暂停或继续，左右键快退快进 10 秒，返回键结束投屏。",
    );

    companion object {
        val CAST_ICON: ImageVector get() = Icons.Rounded.Cast
    }
}

@Composable
fun GuideOverlay(guide: Guide, onClose: () -> Unit) {
    val done = remember { FocusRequester() }
    LaunchedEffect(guide) { runCatching { done.requestFocus() } }

    Box(
        Modifier
            .fillMaxSize()
            .background(Beam.Canvas.copy(alpha = 0.94f))
            .padding(horizontal = 120.dp, vertical = 80.dp),
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(0.42f)) {
                Box(
                    Modifier
                        .size(120.dp)
                        .background(Beam.GlassStrong, RoundedCornerShape(30.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(guide.icon, contentDescription = null, tint = Beam.Primary, modifier = Modifier.size(60.dp))
                }
                VSpace(32.dp)
                Text(guide.title, style = Beam.Display.copy(fontSize = 52.sp))
                VSpace(8.dp)
                Text(guide.subtitle, style = Beam.Body)
            }
            HSpace(64.dp)
            Column(Modifier.weight(0.58f), verticalArrangement = Arrangement.spacedBy(28.dp)) {
                guide.steps.forEachIndexed { i, step ->
                    Row(verticalAlignment = Alignment.Top) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .background(Beam.GlassStrong, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("${i + 1}", style = Beam.Headline.copy(fontSize = 19.sp), textAlign = TextAlign.Center)
                        }
                        HSpace(22.dp)
                        Text(
                            step,
                            style = Beam.Body.copy(color = Beam.Primary, fontSize = 21.sp, lineHeight = 32.sp),
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
                Box(
                    Modifier
                        .background(Beam.Glass, RoundedCornerShape(18.dp))
                        .padding(horizontal = 24.dp, vertical = 18.dp)
                ) {
                    Text(guide.note, style = Beam.Body.copy(fontSize = 17.sp, lineHeight = 26.sp))
                }
                VSpace(4.dp)
                FocusCard(
                    onClick = onClose,
                    modifier = Modifier.focusRequester(done).width(180.dp),
                    corner = 14.dp,
                    focusedScale = 1.06f,
                ) { focused ->
                    Text(
                        "好",
                        style = Beam.Headline.copy(color = if (focused) Beam.OnFocused else Beam.Primary),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(vertical = 14.dp)
                            .widthIn(min = 120.dp),
                    )
                }
            }
        }
    }
}
