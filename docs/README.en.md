# Vexel

[Tiếng Việt](../README.md) · **English** · [中文](README.zh.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Русский](README.ru.md)

Open-source Android application (Kotlin + Jetpack Compose) combining an external-speaker audio tuning engine (JBL, BOSE, Harman Kardon, Balanced), multi-platform media downloader, and Live Photo packaging for Vivo OriginOS and Xiaomi HyperOS.

- Latest APK Download: [GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest)
- Changelog: [CHANGELOG.md](../CHANGELOG.md)
- Transparency & Policies: [PRIVACY.md](../PRIVACY.md) · [SECURITY.md](../SECURITY.md) · [CONTRIBUTING.md](../CONTRIBUTING.md)
- License: [GPL-3.0](../LICENSE)

## Download & Installation

1. Open [Releases](https://github.com/GiangDio/Vexel/releases/latest) and download `Vexel_v1.0.0_newversion_Release_Signed.apk`.
2. Install the APK on Android 8.0+ (Android 11+ recommended for full audio tuning features).
3. In **Audio -> Background Setup**, choose the background mode that fits your device:
   - **Basic:** grant Notification Access and disable battery optimization (keep the app in Recents while playing media).
   - **Advanced (Built-in Shizuku):** pair Wireless Debugging directly inside Vexel to run an independent audio daemon (`uid=2000`) that stays active after closing the app.
   - **Root:** for rooted devices (Magisk / KernelSU / APatch), tap **Run with Root** to start the daemon directly at `uid=0` without enabling ADB.

## Key Features

### 1. Speaker & Headphone Audio Tuning
- 4 sound modes: **JBL** (punchy bass, clear vocals), **BOSE** (deep warm bass), **Harman Kardon** (Smart / Music / Video / Voice scenarios, 7-band EQ, volume-adaptive compensation), and **Balanced**.
- Detailed 10-band EQ (80 Hz - 20 kHz), Preamp, Left/Right balance, Dynamic Loudness, and automatic per-device profile switching (speaker, wired, Bluetooth).
- Built-in preview player with 5 tracks + sample track, seekbar, track switcher, Before/After toggle, synced with the Blind Sound Test.
- **EQ Community:** share presets (`VXEQ1-...`), filter by phone brand and mode, multi-device synced likes, and comments showing device model.
- Utilities: Live Visualizer, Sleep Timer, Speaker Lab, Audio Booster, Home Screen Widget, and Quick Settings Tile.

### 2. Multi-Platform Media Downloader
- Supports YouTube (up to 4K, 1080p, 720p, or audio-only via `yt-dlp` + FFmpegKit), TikTok, Douyin, Bilibili, Facebook, and Instagram.
- Direct Android Share Sheet integration via `VexelQuickShareActivity`.

### 3. Live Photo Packaging & Media Editor
- Packages Live Photos compatible with Vivo OriginOS (`vivoMediaExtInfo` + `cameralbum!`) and Xiaomi HyperOS/MIUI (`MVIMG` + EXIF/XMP `MotionPhoto`).
- Built-in photo/video editor before export.

## Build from Source

Requirements: JDK 17+, Android SDK (`compileSdk 36`, `minSdk 26`, `targetSdk 35`), Gradle 9.1+.

```bash
git clone https://github.com/GiangDio/Vexel.git
cd Vexel
./gradlew assembleRelease
```

Optional local files (excluded via `.gitignore`):
- Copy `keystore.properties.example` to `keystore.properties` to sign with your own keystore (otherwise `assembleRelease` signs with the debug key).
- Copy `secrets.properties.example` to `secrets.properties` to attach your own Worker/endpoints (otherwise telemetry and feedback endpoints stay empty and disabled).

## License

Released under the **GNU General Public License v3.0 (GPL-3.0)**. See [LICENSE](../LICENSE).
