# Vexel

[Tiếng Việt](../README.md) · **English** · [中文](README.zh.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Русский](README.ru.md)

![License](https://img.shields.io/badge/License-GPL--3.0-blue.svg)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-green.svg)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF.svg)
![Release](https://img.shields.io/github/v/release/GiangDio/Vexel?label=Release)

Vexel is an open-source Android application built with Kotlin and Jetpack Compose, designed around three practical workflows on Android devices:
1. Multi-stage `DynamicsProcessing` audio tuning for phone speakers and headphones (JBL, BOSE, Harman Kardon, Balanced), supporting Basic background mode, Built-in Shizuku (Wireless ADB), and direct Root execution.
2. Multi-platform video, image, and audio downloading (YouTube up to 4K, TikTok, Douyin, Bilibili, Facebook, Instagram).
3. Native-compatible Live Photo packaging for Vivo OriginOS and Xiaomi HyperOS/MIUI, paired with an integrated media editor.

- Official APK Download: [GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest)
- Changelog: [CHANGELOG.md](../CHANGELOG.md)
- Privacy & Security: [PRIVACY.md](../PRIVACY.md) · [SECURITY.md](../SECURITY.md)
- Contributing Guide: [CONTRIBUTING.md](../CONTRIBUTING.md)

## Table of Contents

1. [Download & Installation](#download--installation)
2. [Background Mode Comparison](#background-mode-comparison)
3. [Audio Tuning Engine (DSP & EQ)](#audio-tuning-engine-dsp--eq)
4. [EQ Community & Audio Utilities](#eq-community--audio-utilities)
5. [Multi-Platform Downloader & Live Photo](#multi-platform-downloader--live-photo)
6. [System Architecture](#system-architecture)
7. [Source Structure](#source-structure)
8. [Permission Transparency](#permission-transparency)
9. [Troubleshooting (FAQ)](#troubleshooting-faq)
10. [Build from Source](#build-from-source)
11. [Open-Source Libraries & License](#open-source-libraries--license)

## Download & Installation

1. Visit [GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest) and download `Vexel_v1.0.0_newversion_Release_Signed.apk`.
2. Minimum requirement: Android 8.0 (API 26). Android 11+ is recommended for built-in Wireless Debugging pairing.
3. Open **Audio -> Background Setup** inside Vexel and pick the background mode that matches your device.

## Background Mode Comparison

| Aspect | Basic Mode | Advanced (Built-in Shizuku) | Root Mode (`uid=0`) |
|---|---|---|---|
| Required Setup | Notification Access + unrestricted battery | One-time Wireless Debugging pairing in-app | Rooted device (Magisk / KernelSU / APatch) |
| Requires USB / Wireless Debugging | No | Only when starting the daemon | No |
| Survives swiping Vexel from Recents | No (keep app in Recents) | Yes (independent `uid=2000` daemon) | Yes (independent `uid=0` daemon) |
| Android 11 Compatibility (e.g. Mi 10S) | Yes (in-app process) | Auto-falls back to in-app if `AudioFlinger` denies `uid=2000` | Attaches Tier-1 `DynamicsProcessing` directly to Session 0 |
| Direct Developer / ADB toggles in-app | Opens Android Settings | Direct toggle (`WRITE_SECURE_SETTINGS`) | Direct toggle (`su -c`) |
| Auto-start after reboot | Yes (`HarmanBootReceiver`) | Needs daemon restart | Direct Root launch |

## Audio Tuning Engine (DSP & EQ)

### 4 Sound Modes

| Mode | Sound Signature | DSP Pipeline |
|---|---|---|
| **JBL** | Punchy bass, clear vocals, crisp treble (Charge/Flip style) | 10-band Pre-EQ + fast 5-band MBC + output Limiter |
| **BOSE** | Deep warm sub-bass, smooth recessed mid/vocal (SoundLink style) | 10-band Pre-EQ (80–250 Hz emphasis) + warm 5-band MBC + Limiter |
| **Harman Kardon** | 3 scenarios (Smart, Music, Video, Voice) with automatic active-app detection | 10-band Pre-EQ mapped from 7-band EQ + volume-adaptive loudness (MMS0) + ear compensation |
| **Balanced** | Subtle fullness and clarity while staying neutral | Gentle 10-band Pre-EQ + low-ratio MBC + peak protection Limiter |

### Detailed 10-Band Equalizer

| Band | Cutoff Frequency | Primary Role |
|---|---|---|
| Band 1 | 80 Hz | Sub-bass depth |
| Band 2 | 140 Hz | Main kick punch and speaker body |
| Band 3 | 250 Hz | Upper-bass warmth |
| Band 4 | 450 Hz | Low-mid muddiness control |
| Band 5 | 850 Hz | Midrange body and instruments |
| Band 6 | 1.7 kHz | Vocal and dialogue intelligibility |
| Band 7 | 3.4 kHz | Presence and clarity |
| Band 8 | 6.5 kHz | Detail and sibilance control |
| Band 9 | 12 kHz | Treble sparkle and openness |
| Band 10 | 20 kHz | High-frequency air |

Additional controls:
- **Preamp (-4 dB to +4 dB):** input gain trim before dynamics processing.
- **Left/Right Balance (-6 dB to +6 dB):** compensate uneven stereo speakers or earbuds.
- **Dynamic Loudness:** boosts bass and treble automatically at low listening volumes.
- **Auto Device Profile:** remembers a separate mode for phone speakers, wired headphones, USB DACs, and each Bluetooth device.

### 3-Tier DSP Fallback Architecture
- **Tier 1:** Full `DynamicsProcessing` (10-band Pre-EQ + 5-band or 3-band MBC + Limiter) on Global Session 0, updated in-place to eliminate audio pops when switching modes.
- **Tier 2:** Lite `DynamicsProcessing` (10-band Pre-EQ only) for ROMs with restricted MBC support.
- **Tier 3:** Legacy `Equalizer` + `LoudnessEnhancer` fallback when `libdynproc.so` is unavailable on the device HAL.

## EQ Community & Audio Utilities

- **Built-in Preview Player:** 5 curated tracks + sample track with dropdown selector, seekbar, track switching, and instant **Before / After** toggle.
- **Blind Sound Test:** plays the same preview tracks without showing mode names so you can pick the signature your ears prefer.
- **EQ Community (`HarmanCommunityHub.kt`):**
  - Share presets via compact `VXEQ1-...` codes (Base64-encoded 10-band EQ + preamp + balance).
  - Filter by phone brand (Vivo, Xiaomi, OPPO, Samsung, Honor, Sony, Asus, etc.) and by sound mode.
  - Race-free multi-device likes backed by atomic KV keys (`eqvote:<eqId>:<devId>`).
  - Comments displaying each commenter's phone model (`Build.MANUFACTURER` + `Build.MODEL`) with self-delete support.
- **Utilities:**
  - **Live Visualizer:** real-time frequency spectrum display.
  - **Speaker Lab:** Left/Right channel check, frequency sweep, and water-ejection tone generator.
  - **Audio Booster & Sleep Timer:** extra loudness boost and automatic shutoff timer.
  - **Home Screen Widget & Quick Settings Tile:** switch modes without opening the app.

## Multi-Platform Downloader & Live Photo

- **Media Downloader:**
  - YouTube: up to 4K, 1080p, 720p, or audio-only via `youtubedl-android` (`yt-dlp`) and `FFmpegKit` muxing.
  - TikTok, Douyin, Bilibili, Facebook, Instagram: parsed natively in `PureKotlinEngines.kt` with Android Share Sheet integration (`VexelQuickShareActivity`).
- **Live Photo Packaging:**
  - **Vivo OriginOS:** injects `vivoMediaExtInfo` metadata compatible with `cameralbum!`.
  - **Xiaomi HyperOS / MIUI:** outputs `MVIMG_*.jpg` with standard EXIF/XMP `MotionPhoto` tags.
  - Includes a built-in photo/video editor (`LivePhotoEditorScreen.kt`) before export.

## System Architecture

```mermaid
flowchart LR
    UI["Vexel Jetpack Compose UI"] --> Engine["HarmanKardonEngine"]
    Engine -->|"Root (uid=0) / Shizuku (uid=2000)"| Socket["Loopback 127.0.0.1:19855"]
    Socket --> Daemon["HarmanDaemonMain (app_process)"]
    Engine -->|"Basic Mode / Fallback"| Service["HarmanDspService + KeepAlive"]
    Daemon --> AF["Android AudioFlinger (Session 0)"]
    Service --> AF
    UI --> Hub["HarmanCommunityHubClient"]
    Hub --> Worker["Cloudflare Worker + STATS_KV"]
```

- `HarmanDaemonMain` binds strictly to `127.0.0.1:19855` (loopback only) and never listens on external network interfaces.
- `VexelEmbeddedShizuku` handles Wireless ADB pairing via mDNS (`_adb-tls-pairing._tcp.` and `_adb-tls-connect._tcp.`) with a strict 4.5-second `execShell()` timeout so stale ADB sockets can never deadlock the UI or audio engine.

## Source Structure

```text
app/src/main/java/com/douyin/downloader/
├── PureKotlinEngines.kt              # TikTok, Douyin, Bilibili, Facebook, Instagram resolvers
└── compose/
    ├── VexelComposeActivity.kt       # Main Compose Activity (disables OEM Force Dark)
    ├── VexelQuickShareActivity.kt    # Android Share Sheet receiver
    ├── VexelComposeApp.kt            # 4-tab navigation, downloader, feedback, OTA
    ├── VexelLibraryScreen.kt         # Local media library
    ├── LivePhotoEditorScreen.kt      # Media editor & Live Photo export
    ├── EditorNativeCanvases.kt       # Drawing, cropping, and frame composition canvases
    ├── FfmpegAndLivePhoto.kt         # FFmpegKit wrapper & Vivo/Xiaomi Live Photo packager
    ├── YtDlpEngine.kt                # YouTube downloader via youtubedl-android + FFmpegKit
    ├── HarmanKardonDsp.kt            # DSP controller, HarmanDspService, HarmanBootReceiver
    ├── HarmanDaemonMain.kt           # Independent audio daemon (127.0.0.1:19855)
    ├── HarmanKardonScreen.kt         # Audio Studio UI, preview player & background setup
    ├── HarmanEqModel.kt              # 10-band EQ spec & VXEQ1 share code encoder/decoder
    ├── HarmanEqComponents.kt         # Interactive EQ curve & detailed sliders
    ├── Mi10sHarmanSpec.kt            # Harman Kardon 3-scenario & 7-band EQ model
    ├── Mi10sHarmanPanel.kt           # Harman Kardon configuration panel
    ├── HarmanCommunityHub.kt         # Community EQ Hub (submit, filter, likes, comments)
    ├── HarmanBlindTest.kt            # Blind sound preference test
    ├── HarmanLiveVisualizer.kt       # Real-time audio spectrum visualizer
    ├── HarmanSpeakerLab.kt           # Speaker diagnostic & water-eject lab
    ├── HarmanAudioBooster.kt         # Volume booster
    ├── HarmanSleepTimer.kt           # Auto-off sleep timer
    ├── HarmanSystemSurfaces.kt       # Home Screen Widget & Quick Settings Tile
    ├── VexelEmbeddedShizuku.kt       # Wireless ADB pairing (mDNS + libadb-android) & Root
    ├── VexelAudioKeepAliveService.kt # NotificationListener keep-alive for Basic mode
    ├── OtaUpdateDialog.kt            # OTA dialog with real in-app Compose UI previews
    ├── VexelAutoUpdater.kt           # OTA manifest checker & APK downloader
    ├── VexelErrorReporter.kt         # Crash reporting, feedback & two-way reply inbox
    ├── SupportAdManager.kt           # Strictly opt-in support ads (Start.io)
    ├── SettingsComposeScreens.kt     # Settings screen
    └── ShimmerAndTheme.kt            # Light/dark palette & shimmer components
cloudflare_worker/
├── worker.js                         # Cloudflare Worker for Community EQ & Telegram bot
└── wrangler.jsonc.example            # Wrangler configuration template
```

## Permission Transparency

| Permission | Purpose |
|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Download pasted media links, sync Community EQ, check OTA updates, and send user-initiated feedback. |
| `POST_NOTIFICATIONS` | Show Wireless ADB pairing status, foreground audio service notification, and developer reply alerts. |
| `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` (<= API 28) | Save downloaded media / Live Photos and pick local files in the editor or feedback form. |
| `MODIFY_AUDIO_SETTINGS` | Attach `DynamicsProcessing` / `Equalizer` / `LoudnessEnhancer` to audio output. |
| `RECORD_AUDIO` | Requested only when the user explicitly enables the Live Visualizer. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `FOREGROUND_SERVICE_DATA_SYNC` | Keep `HarmanDspService` alive in Basic mode and run `VexelPairingService` during Wireless ADB pairing. |
| `RECEIVE_BOOT_COMPLETED` | Restore the saved audio mode after device reboot. |
| `REQUEST_INSTALL_PACKAGES` | Launch Android's package installer when the user accepts an OTA update. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Prevent aggressive OEM battery managers from killing the audio service. |
| `WRITE_SECURE_SETTINGS` | Never requested at install time; granted optionally via Shizuku/Root to toggle Developer Options, USB Debugging, and Wireless Debugging in-place. |
| `com.google.android.gms.permission.AD_ID` | Used by Start.io SDK only when the user explicitly chooses to watch an opt-in support ad. |

## Troubleshooting (FAQ)

- **Audio effect drops when skipping tracks:** disable built-in OEM sound enhancers (Dolby Atmos / Mi Sound / Audio Super Resolution) if they hijack Session 0 control, or switch to Advanced mode (Shizuku / Root).
- **Xiaomi Android 11 devices (e.g. Mi 10S):** if rooted, use **Background Setup -> Other start methods -> Run with Root** to attach Tier-1 `DynamicsProcessing` directly at `uid=0`. If unrooted on Android 11, use Basic mode (Android 11 denies `AUDIO_SESSION_OUTPUT_MIX` to `uid=2000` shell).
- **Swiping the app away stops audio tuning:** Basic mode requires keeping Vexel in Recents. Use Built-in Shizuku or Root mode if you want audio processing to persist after closing the app.
- **Cannot install a self-built APK over the official release:** Android blocks signature mismatches; uninstall the existing release first before installing your own build.

## Build from Source

Requirements: JDK 17+, Android SDK (`compileSdk 36`, `minSdk 26`, `targetSdk 35`), Gradle 9.1+ (or Android Studio).

```bash
git clone https://github.com/GiangDio/Vexel.git
cd Vexel
```

Optional local configuration (excluded via `.gitignore`):
- Copy `keystore.properties.example` to `keystore.properties` to sign with your own release keystore (otherwise `./gradlew assembleRelease` signs with the debug key).
- Copy `secrets.properties.example` to `secrets.properties` to connect your own Cloudflare Worker/endpoints (otherwise telemetry and feedback endpoints default to empty strings and stay disabled).

Build commands:

```bash
./gradlew assembleDebug
# or
./gradlew assembleRelease
```

## Open-Source Libraries & License

- [youtubedl-android](https://github.com/yausername/youtubedl-android)
- [ffmpeg-kit-16kb](https://github.com/nicm/ffmpeg-kit-16kb)
- [OkHttp](https://square.github.io/okhttp/)
- [Coil 3](https://coil-kt.github.io/coil/)
- [AndroidX Media3](https://developer.android.com/media/media3)
- [Shizuku API](https://github.com/RikkaApps/Shizuku-API) & `libadb-android`
- Conscrypt Android

Released under the **GNU General Public License v3.0 (GPL-3.0)**. See [LICENSE](../LICENSE) for details.
