# Vexel

[Tiếng Việt](../README.md) · [English](README.en.md) · **中文** · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Русский](README.ru.md)

开源 Android 应用（Kotlin + Jetpack Compose），集外放调音（JBL、BOSE、Harman Kardon、均衡）、多平台视频/音频下载以及 Vivo OriginOS / 小米 HyperOS 实况照片（Live Photo）封装于一体。

- 最新版 APK 下载：[GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest)
- 更新日志：[CHANGELOG.md](../CHANGELOG.md)
- 隐私与安全：[PRIVACY.md](../PRIVACY.md) · [SECURITY.md](../SECURITY.md) · [CONTRIBUTING.md](../CONTRIBUTING.md)
- 开源协议：[GPL-3.0](../LICENSE)

## 下载与安装

1. 前往 [Releases](https://github.com/GiangDio/Vexel/releases/latest) 下载 `Vexel_v1.0.0_newversion_Release_Signed.apk`。
2. 在 Android 8.0 及以上设备安装（推荐 Android 11+ 以使用完整调音功能）。
3. 在 **调音 -> 后台设置** 中选择合适的运行模式：
   - **基础模式：** 授予通知访问权限并关闭电池优化（听歌/看视频时保留应用在后台任务列表）。
   - **高级模式（内置 Shizuku）：** 在应用内直接通过无线调试配对，启动独立音频守护进程（`uid=2000`），关闭应用后仍可生效。
   - **Root 模式：** 适用于已 Root 设备（Magisk / KernelSU / APatch），直接以 `uid=0` 启动，无需开启 ADB。

## 主要功能

### 1. 外放与耳机调音
- 4 种音效模式：**JBL**（强劲低音、人声清晰）、**BOSE**（深沉温润低频）、**Harman Kardon**（智能/音乐/视频/语音场景、7 段 EQ、音量动态补偿）与 **均衡**。
- 10 段精细 EQ（80 Hz - 20 kHz）、前级增益、左右声道平衡、动态响度（Dynamic Loudness），并支持按输出设备（外放、有线、蓝牙）自动记忆模式。
- 内置 5 首试听曲目与示例音频，支持选曲、拖动进度、切歌及前后对比，并与盲听找音色测试同步。
- **EQ 社区：** 分享配置码（`VXEQ1-...`）、按手机品牌与模式筛选、多设备点赞同步，评论自动显示机型。
- 实用工具：实时音频频谱、定时关闭、扬声器测试实验室、音量增强器、桌面小组件与快捷开关磁贴。

### 2. 多平台媒体下载
- 支持 YouTube（最高 4K/1080p/720p 或纯音频，基于 `yt-dlp` + FFmpegKit）、TikTok、抖音、Bilibili、Facebook 与 Instagram。
- 支持通过系统分享菜单直接调用下载。

### 3. 实况照片（Live Photo）封装与编辑
- 支持导出兼容 Vivo OriginOS（`vivoMediaExtInfo` + `cameralbum!`）与小米 HyperOS/MIUI（`MVIMG` + EXIF/XMP `MotionPhoto`）的实况照片。
- 内置图片/视频编辑器。

## 从源码构建

环境要求：JDK 17+、Android SDK（`compileSdk 36`、`minSdk 26`、`targetSdk 35`）、Gradle 9.1+。

```bash
git clone https://github.com/GiangDio/Vexel.git
cd Vexel
./gradlew assembleRelease
```

## 开源协议

本项目基于 **GNU General Public License v3.0 (GPL-3.0)** 开源，详见 [LICENSE](../LICENSE)。
