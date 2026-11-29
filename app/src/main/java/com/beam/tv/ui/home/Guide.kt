package com.beam.tv.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontWeight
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
        "屏幕镜像、AirPlay",
        listOf(
            "让 iPhone 和电视连接同一个 Wi‑Fi。",
            "镜像整个屏幕：打开控制中心，轻点「屏幕镜像」，选择这台电视。",
            "播放音乐或视频：在播放界面轻点 AirPlay 图标，选择这台电视。国内视频 App 也可以用「TV」投屏按钮。",
        ),
        "AirPlay 需要电视为 Android 7.0 及以上；更老的电视仍可通过 App 内的「TV」投屏按钮使用。",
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
        "App 支持 DLNA 或 AirPlay 投屏即可使用。遥控器：确认键暂停或继续，左右键快退快进 10 秒，返回键结束投屏。",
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
            .padding(horizontal = 160.dp, vertical = Beam.SAFE_V.dp),
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(560.dp)) {
                Box(
                    Modifier
                        .size(200.dp)
                        .background(Beam.GlassStrong, RoundedCornerShape(48.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(guide.icon, contentDescription = null, tint = Beam.Primary, modifier = Modifier.size(104.dp))
                }
                VSpace(48.dp)
                Text(guide.title, style = Beam.Title1)
                VSpace(8.dp)
                Text(guide.subtitle, style = Beam.Body)
            }
            HSpace(120.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(40.dp)) {
                guide.steps.forEachIndexed { i, step ->
                    Row(verticalAlignment = Alignment.Top) {
                        Box(
                            Modifier
                                .size(60.dp)
                                .background(Beam.GlassStrong, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("${i + 1}", style = Beam.Callout, textAlign = TextAlign.Center)
                        }
                        HSpace(30.dp)
                        Text(
                            step,
                            style = Beam.Callout.copy(fontWeight = FontWeight.Normal, lineHeight = 44.sp),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                Box(
                    Modifier
                        .background(Beam.Glass, RoundedCornerShape(22.dp))
                        .padding(horizontal = 32.dp, vertical = 26.dp)
                ) {
                    Text(guide.note, style = Beam.Body.copy(fontSize = 27.sp, lineHeight = 38.sp))
                }
                VSpace(4.dp)
                FocusCard(
                    onClick = onClose,
                    modifier = Modifier.focusRequester(done).width(260.dp).height(86.dp),
                    corner = 18.dp,
                    focusedScale = 1.06f,
                ) { focused ->
                    Text(
                        "好",
                        style = Beam.Headline.copy(fontSize = 34.sp, color = if (focused) Beam.OnFocused else Beam.Primary),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.Center)
                    )
                }
            }
        }
    }
}
