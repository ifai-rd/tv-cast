# Beam 投屏 · 安卓电视投屏接收端

一个**无广告、开源**的安卓电视投屏接收 App。界面参考 Apple TV（tvOS）：深色画布、大留白、遥控器选中时卡片抬起放大。

## 功能（v0.1）

- **DLNA 接收**：腾讯视频、爱奇艺、优酷、芒果 TV、哔哩哔哩等 App 的「TV / 投屏」按钮都能直接投到电视上，iPhone 和安卓手机都可以。
- **视频、音乐、照片**：视频全屏播放；音乐显示封面与模糊背景；照片全屏显示，带缓慢推进的动效。
- **播放控制**：手机端可暂停、拖动进度、调音量；电视遥控器上确认键暂停或继续，左右键快退快进 10 秒，返回键结束投屏。
- **设备名称**：可在设置里改成「客厅电视」「卧室电视」等，手机上的设备列表会同步显示。
- **开机自启**：电视开机后后台自动开始接收投屏，不用先打开 App。
- 格式支持：MP4、MKV、HLS (m3u8)、DASH、FLV、MP3、FLAC、AAC 等（基于 Media3 ExoPlayer）。

## 安装

1. 到 [Releases](../../releases) 下载最新的 `BeamTV-*.apk`。
2. 用 U 盘、当贝助手或 `adb install` 装到电视上。
3. 打开一次 Beam，之后开机就会自动在后台运行。
4. Android 10 及以上的电视：建议在「设置 → 投屏时自动打开画面」里允许「显示在其他应用上层」，这样在其他 App 里也能自动弹出播放画面。

## 技术方案

| 模块 | 实现 |
| --- | --- |
| 投屏协议 | 自研轻量 DLNA/UPnP MediaRenderer（SSDP 发现、AVTransport / RenderingControl / ConnectionManager 控制、GENA 事件），无第三方协议库 |
| 播放器 | AndroidX Media3 ExoPlayer |
| 界面 | Jetpack Compose for TV (`androidx.tv:tv-material`) |
| 图片 | Coil |

代码结构：

```
app/src/main/java/com/beam/tv/
├── dlna/        SSDP、HTTP、SOAP、事件推送、设备描述
├── cast/        播放核心 CastCenter、前台服务、开机广播
└── ui/          首页、设置、播放页、主题与组件
```

## 路线图

- [ ] **AirPlay**：支持 iPhone 控制中心的「屏幕镜像」和系统级投放（计划移植开源的 UxPlay，GPL-3.0）。
- [ ] 安卓手机屏幕镜像：Miracast 需要系统权限，App 无法接收；可行的替代是做一个配套的手机端 App。
- [ ] 投屏历史、画面比例切换、字幕。

> Google Cast 是闭源认证协议，第三方无法实现接收端。

## 构建

推送到 `main` 时 GitHub Actions 会自动编译 APK（在 Actions 页面下载）；推送 `v*` 标签会发布到 Releases。

本地构建需要 JDK 17 和 Android SDK：

```bash
./gradlew assembleRelease
```

`keystore/beam.jks` 是给个人侧载用的签名，提交进仓库是为了每次 CI 编译出的 APK 都能覆盖安装。若要公开发布，请改用 `BEAM_KEYSTORE*` 环境变量指向私有密钥。
