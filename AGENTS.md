# Vexel — Project Context & Engineering Guide (for Antigravity / Multi-Machine Sync)

This file summarizes the architecture, conventions, build steps, and hard-won device fixes for **Vexel** so any Antigravity instance on another machine can immediately resume work without needing the original chat database.

> **Security Rule:** Never commit `keystore.properties`, `secrets.properties`, `*.jks`, `*.apk`, Telegram tokens, `ADMIN_KEY`, or private ntfy URLs. All secrets remain local (excluded via `.gitignore`) or in Cloudflare Worker secrets.

---

## 1. Project Overview

- **Repository:** `https://github.com/GiangDio/Vexel` (`main` branch)
- **App ID / Namespace:** `applicationId = "com.vexel.downloader"`, `namespace = "com.douyin.downloader"`
- **Stack:** Kotlin + Jetpack Compose, Android `minSdk = 26`, `targetSdk = 35`, `compileSdk = 36`, Gradle 9.1+
- **Current Release:** `versionName = "1.0.0"`, `versionCode = 138`, release APK filename `Vexel_v1.0.0_Release.apk`
- **Build Command (Signed Release):**
  ```powershell
  ./gradlew assembleRelease --no-daemon
  ```
  Output: `app/build/outputs/apk/release/app-release.apk` (uses `keystore.properties` when present; otherwise falls back to debug signing).

---

## 2. Core Subsystems & Key Files

All Compose UI and audio engine files live under `app/src/main/java/com/douyin/downloader/compose/`:

### A. Audio DSP & Background Execution
- `HarmanKardonDsp.kt` (`HarmanKardonEngine`, `HarmanDspService`, `HarmanBootReceiver`):
  - **4 Sound Modes:** `STRONG_BASS` (JBL), `STRONG_BASS_BETA` (BOSE), `MI10S_HARMAN` (Harman Kardon), `SMOOTH` (Cân bằng), plus `OFF`.
  - **3-Tier Fallback:** Tier 1 full `DynamicsProcessing` (10-band Pre-EQ + 5/3-band MBC + Limiter) -> Tier 2 lite `DynamicsProcessing` (Pre-EQ only) -> Tier 3 `Equalizer` + `LoudnessEnhancer`.
  - **In-Place Updates:** Never call `releaseAll()` and recreate Session 0 `DynamicsProcessing` on mode switch; update parameters in-place to avoid audio pops and mid-track routing drops.
  - **Android 11 Isolation Rule (CRITICAL):** `registerPreviewAudioSession` / `unregisterPreviewAudioSession` (0 dB `LoudnessEnhancer` offload guard) MUST remain gated to `Build.VERSION.SDK_INT <= Build.VERSION_CODES.R`. Removing this guard causes an audible "tạch" pop on track change on Android 12–17 devices (Vivo, Xiaomi HyperOS, etc.).
- `HarmanDaemonMain.kt` (`V1662`):
  - Independent `app_process` audio daemon listening strictly on loopback `127.0.0.1:19855`.
  - `ensureActivityThreadForAudioEffect()` is gated to `SDK <= 30` (Android 11 `libaudioeffect_jni.so` SIGSEGV fix when `ActivityThread.currentOpPackageName()` is null in standalone `app_process`).
  - Returns `ERR:NO_SESSION0_PERM` if `uid=2000` on Android 11 is denied `AUDIO_SESSION_OUTPUT_MIX`, allowing `HarmanKardonEngine` to fall back cleanly to in-app `HarmanDspService`.
  - Appends `:${Process.myUid()}` to `PING` (`OK:<mode>:<pid>:V1662:<scenario>:<pkg>:<uid>`) so the UI recognizes `uid=0` (Root) even after app restart.
- `VexelEmbeddedShizuku.kt`:
  - Built-in Wireless ADB pairing (mDNS `_adb-tls-pairing._tcp.` + `_adb-tls-connect._tcp.`) and direct system toggles (`WRITE_SECURE_SETTINGS`).
  - `execShell()` enforces a strict 4.5s timeout (`Future.get`) and resets stale ADB connections on timeout so `AdbStream.read()` can never deadlock `execLock` or `modeMutex`.
  - **Direct Root (`startWithRoot`):** launches `HarmanDaemonMain` directly via `su -c` (`uid=0`) without touching `adbd` or TCP 5555; UI shows **"Đang chạy quyền Root"**.
- `HarmanEqModel.kt` / `HarmanEqComponents.kt` / `Mi10sHarmanSpec.kt` / `Mi10sHarmanPanel.kt`:
  - 10-band EQ (`80 Hz` – `20 kHz`), Preamp, L/R Balance, Dynamic Loudness, per-device profile memory, and `VXEQ1-...` Base64 share codes.
  - Harman Kardon 3-scenario model (`SMART`, `MUSIC`, `VIDEO`, `VOICE`), 7-band EQ, MMS0 volume-adaptive loudness, ear compensation.

### B. Audio Studio UI, Preview Player, Community Hub & Utilities
- `HarmanKardonScreen.kt`:
  - Vertical order on Studio tab: **Modes (JBL / BOSE / Harman Kardon / Cân bằng / Tắt)** -> **Preview Music Player** -> **EQ Chart** -> **Sound Effects / Detailed EQ**.
  - Entire tab accent color syncs dynamically to the active mode (`JBL` orange `#FF5500`, `BOSE` dark `#18181B`, `Harman Kardon` `#2B8CEE`, `Cân bằng` `#0D9488`).
  - Header title `"Chỉnh âm"` with real Hi-Res Audio & Dolby Atmos drawables (`ic_hires_audio_logo.png`, `ic_dolby_atmos_logo.png`). Hidden 5-tap on `"Chỉnh âm"` opens Admin unlock dialog.
  - Preview player uses 5 bundled raw tracks + sample track (`BUILTIN_PREVIEW_TRACKS`), synced with `HarmanBlindTest.kt`.
- `HarmanCommunityHub.kt` + `cloudflare_worker/worker.js`:
  - Cloudflare Worker (`vexel-tg-bot`, KV binding `STATS_KV`).
  - Brand-only profile filtering (`vivo`, `xiaomi`, `oppo`, `samsung`, etc.) + 4-mode classification (`prev`, `beta`, `mi10s`, `smooth`).
  - Atomic multi-device likes (`eqvote:<eqId>:<devId>`), comments (`eqcmt:<eqId>:<cid>`) storing and displaying commenter phone `model` (`Build.MANUFACTURER` + `Build.MODEL`) with owner self-delete.
  - Server-verified Admin actions (`/eq/admin/verify`, `/delete`, `/pin`, `/set-votes`) validated against Cloudflare Worker secret `ADMIN_KEY` (never stored in APK).
- Utilities: `HarmanLiveVisualizer.kt`, `HarmanSpeakerLab.kt`, `HarmanAudioBooster.kt`, `HarmanSleepTimer.kt`, `HarmanSystemSurfaces.kt` (Widget + Quick Settings Tile).

### C. Multi-Language Localization (7 Languages)
- `VexelI18n.kt` + `app/src/main/assets/i18n/{en,zh,ja,ko,es,ru}.json`:
  - Automatically follows device system language (`vi`, `en`, `zh`, `ja`, `ko`, `es`, `ru`; defaults to `en` for all other locales).
  - Manual override in **Settings -> Language** (`SettingsComposeScreens.kt`), reactive via `LocalVexelLang` in `VexelComposeActivity.kt`.
  - All 17 Compose screens use `import com.douyin.downloader.compose.VexelText as Text` for automatic O(1) dictionary + regex pattern translation while keeping proper nouns, brand names, and song titles untouched.
- Multi-language GitHub docs: `README.md` (VI) + `docs/README.{en,zh,ja,ko,es,ru}.md`.

### D. Downloader, Live Photo, OTA & Theme Rules
- `PureKotlinEngines.kt`, `YtDlpEngine.kt`, `FfmpegAndLivePhoto.kt`, `LivePhotoEditorScreen.kt`, `VexelLibraryScreen.kt`, `VexelQuickShareActivity.kt`.
- `VexelAutoUpdater.kt` + `OtaUpdateDialog.kt`: slim-margin OTA popup with real Compose UI previews (no AI-generated images). Never mention user-counting or analytics in OTA changelogs.
- `themes.xml` + `VexelComposeActivity.kt`: uses `Theme.Material.Light.NoActionBar` + `android:forceDarkAllowed="false"` + `window.decorView.isForceDarkAllowed = false` to prevent MIUI Force Dark white-on-white text bugs.

---

## 3. Setup Checklist on a New Machine

1. Clone the repository:
   ```powershell
   git clone git@github.com:GiangDio/Vexel.git
   ```
2. Copy your private local files from the primary machine (never via Git):
   - `keystore.properties` + `vexel_release.jks` (for official release signing)
   - `secrets.properties` (for private feedback/OTA/Worker endpoints)
3. Connect plugins in Antigravity on the new machine if you want automated publishing:
   - **GitHub plugin** (`GiangDio`) for `gh release create/upload`
   - **Google Drive plugin** (`hoangyiang989a@gmail.com`) for OTA APK & `vexel_update.json` updates
   - **Cloudflare MCP** (`kirito989a@gmail.com`) for `vexel-tg-bot` Worker deployments
4. Open the cloned `Vexel` folder as the active workspace in Antigravity; this `AGENTS.md` will automatically give the agent full project context.
