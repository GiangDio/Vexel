# Vexel

[Tiếng Việt](../README.md) · [English](README.en.md) · **中文** · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Русский](README.ru.md)

![License](https://img.shields.io/badge/License-GPL--3.0-blue.svg)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-green.svg)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF.svg)
![Release](https://img.shields.io/github/v/release/GiangDio/Vexel?label=Release)

Vexel 是一款基于 Kotlin 和 Jetpack Compose 开发的开源 Android 应用，围绕三大实用场景构建：
1. 外放与耳机多级 `DynamicsProcessing` 调音引擎（JBL、BOSE、Harman Kardon、均衡），支持基础后台、内置 Shizuku（无线调试）与直接 Root 三种运行模式。
2. 多平台视频、图片与音频下载（支持 YouTube 最高 4K、TikTok、抖音、Bilibili、Facebook、Instagram）。
3. 兼容 Vivo OriginOS 与小米 HyperOS/MIUI 原生相册的实况照片（Live Photo）封装及内置媒体编辑器。

- 官方 APK 下载：[GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest)
- 更新日志：[CHANGELOG.md](../CHANGELOG.md)
- 隐私与安全：[PRIVACY.md](../PRIVACY.md) · [SECURITY.md](../SECURITY.md)
- 贡献指南：[CONTRIBUTING.md](../CONTRIBUTING.md)

## 三种后台模式对比

| 对比项 | 基础模式 | 高级模式（内置 Shizuku） | Root 模式（`uid=0`） |
|---|---|---|---|
| 所需权限 | 通知使用权 + 取消电池优化 | 应用内无线调试配对一次 | 已 Root 设备（Magisk / KernelSU / APatch） |
| 是否需要开启 ADB | 否 | 仅启动服务时 | 否 |
| 划掉后台卡片后是否继续生效 | 否（需保留在最近任务） | 是（独立 `uid=2000` 进程） | 是（独立 `uid=0` 进程） |
| Android 11 兼容性（如小米 10S） | 支持（应用内进程） | 若系统拒绝 `uid=2000` 自动回退应用内 | 直接以 `uid=0` 挂载 Tier-1 `DynamicsProcessing` |
| 应用内直切开发者选项 / ADB 开关 | 跳转系统设置 | 直接切换（`WRITE_SECURE_SETTINGS`） | 直接切换（`su -c`） |

## 调音引擎与功能说明

### 4 种音效模式
- **JBL：** 强劲低频冲击、清晰人声、明亮高频（10 段 Pre-EQ + 快速 5 段 MBC + 限幅器）。
- **BOSE：** 深沉温润低频、柔和中频、久听不刺耳（侧重 80–250 Hz 频段 + 5 段 MBC + 限幅器）。
- **Harman Kardon：** 智能 / 音乐 / 视频 / 语音场景识别 + 7 段 EQ 映射 + 音量动态补偿（MMS0）+ 听感补偿。
- **均衡：** 轻度提升层次感与清晰度，保持中性自然。

### 10 段精细 EQ 与附加控制
- 支持 80 Hz、140 Hz、250 Hz、450 Hz、850 Hz、1.7 kHz、3.4 kHz、6.5 kHz、12 kHz、20 kHz 独立调节。
- 支持前级增益（Preamp -4 dB 至 +4 dB）、左右声道平衡（-6 dB 至 +6 dB）、低音量动态响度（Dynamic Loudness），以及按输出设备（外放、有线耳机、USB DAC、蓝牙设备）自动记忆模式。
- 三级兼容回退机制：完整 `DynamicsProcessing`（Tier 1） -> 轻量 Pre-EQ `DynamicsProcessing`（Tier 2） -> `Equalizer` + `LoudnessEnhancer`（Tier 3）。

### EQ 社区与实用工具
- **内置试听播放器：** 5 首内置曲目 + 示例音频，支持选曲、拖动进度、切歌及前后对比，与盲听找音色测试同步。
- **EQ 社区：** 支持通过 `VXEQ1-...` 配置码分享参数、按品牌与模式筛选、多设备点赞同步，评论自动显示手机型号并支持作者自删。
- **扩展工具：** 实时频谱（Visualizer）、扬声器测试实验室（左右声道、扫频、排水）、音量增强器、定时关闭、桌面小组件与快捷磁贴。

## 系统架构

```mermaid
flowchart LR
    UI["Vexel Jetpack Compose UI"] --> Engine["HarmanKardonEngine"]
    Engine -->|"Root (uid=0) / Shizuku (uid=2000)"| Socket["Loopback 127.0.0.1:19855"]
    Socket --> Daemon["HarmanDaemonMain (app_process)"]
    Engine -->|"基础模式 / 回退"| Service["HarmanDspService + KeepAlive"]
    Daemon --> AF["Android AudioFlinger (Session 0)"]
    Service --> AF
    UI --> Hub["HarmanCommunityHubClient"]
    Hub --> Worker["Cloudflare Worker + STATS_KV"]
```

## 常见问题（FAQ）

- **切歌后音效失效：** 建议关闭系统自带音效（杜比全景声 / 米音 / 音效增强）避免抢占 Session 0，或切换至 Shizuku / Root 模式。
- **小米 Android 11 设备（如 Mi 10S）：** 已 Root 设备请在 **后台设置 -> 其他启动方式 -> 使用 Root 启动**，直接以 `uid=0` 挂载完整 Tier-1 效果；未 Root 的 Android 11 设备建议使用基础模式。
- **自编译 APK 无法覆盖官方版：** 因签名证书不同，请先卸载原版再安装自编译版本。

## 从源码构建

环境要求：JDK 17+、Android SDK（`compileSdk 36`、`minSdk 26`、`targetSdk 35`）、Gradle 9.1+。

```bash
git clone https://github.com/GiangDio/Vexel.git
cd Vexel
./gradlew assembleRelease
```

## 开源协议

基于 **GNU General Public License v3.0 (GPL-3.0)** 协议开源，详见 [LICENSE](../LICENSE)。
