# Vexel

**Tiếng Việt** · [English](docs/README.en.md) · [中文](docs/README.zh.md) · [日本語](docs/README.ja.md) · [한국어](docs/README.ko.md) · [Español](docs/README.es.md) · [Русский](docs/README.ru.md)

Ứng dụng Android mã nguồn mở (Kotlin + Jetpack Compose) gồm 3 nhóm công cụ chính: chỉnh âm loa ngoài (JBL, BOSE, Harman Kardon, Cân bằng), tải video/âm thanh đa nền tảng và đóng gói ảnh động Live Photo cho Vivo OriginOS / Xiaomi HyperOS.

- Tải bản cài đặt mới nhất (APK): [GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest)
- Lịch sử thay đổi: [CHANGELOG.md](CHANGELOG.md)
- Quyền riêng tư & minh bạch: [PRIVACY.md](PRIVACY.md) · [SECURITY.md](SECURITY.md) · [CONTRIBUTING.md](CONTRIBUTING.md)
- Giấy phép: [GPL-3.0](LICENSE)

## Tải xuống và cài đặt

1. Vào mục [Releases](https://github.com/GiangDio/Vexel/releases/latest) và tải tệp `Vexel_v1.0.0_newversion_Release_Signed.apk`.
2. Mở tệp APK trên điện thoại Android (Android 8.0 trở lên, khuyến nghị Android 11+ cho đầy đủ tính năng chỉnh âm) và cho phép cài đặt từ nguồn này.
3. Trong mục **Chỉnh âm -> Cài đặt chạy nền**, chọn một trong 3 cách chạy nền phù hợp với máy:
   - **Cơ bản:** cấp quyền truy cập thông báo và tắt tối ưu pin, không cần Gỡ lỗi không dây (giữ app trong đa nhiệm khi nghe nhạc/xem phim).
   - **Nâng cao (Shizuku tích hợp):** ghép nối Gỡ lỗi không dây trực tiếp trong Vexel để chạy tiến trình âm thanh độc lập (`uid=2000`), có thể đóng app khỏi đa nhiệm.
   - **Quyền Root:** dành cho máy đã Root (Magisk / KernelSU / APatch), bấm **Chạy bằng Root** để khởi chạy trực tiếp ở `uid=0` không cần bật ADB.

## Tính năng chính

### 1. Chỉnh âm loa ngoài và tai nghe
- 4 chế độ âm thanh: **JBL** (trống nảy, lời rõ), **BOSE** (trầm sâu, ấm mượt), **Harman Kardon** (tái lập cấu trúc 3 kịch bản Thông minh / Nhạc / Video / Giọng nói + EQ 7 dải + bù âm theo mức âm lượng) và **Cân bằng**.
- Bộ EQ chi tiết 10 băng tần (80 Hz – 20 kHz), chỉnh Preamp, cân bằng loa trái/phải, tự động bù âm lượng thấp (Dynamic Loudness) và tự nhớ chế độ theo từng thiết bị phát (loa ngoài, tai nghe dây, Bluetooth).
- Trình nghe thử tích hợp sẵn 5 bản nhạc + bài mẫu, hỗ trợ chọn bài, tua nhanh, chuyển bài và so sánh trực tiếp Trước / Sau; đồng bộ với bài kiểm tra tìm gu âm thanh (Blind Sound Test).
- **Cộng đồng EQ:** chia sẻ mã cấu hình (`VXEQ1-...`), lọc theo hãng máy và chế độ, thả tim đồng bộ nhiều máy và bình luận kèm model máy.
- Tiện ích đi kèm: sóng nhạc trực tiếp (Visualizer), hẹn giờ tắt, phòng thử loa (Speaker Lab), tăng âm lượng (Audio Booster), Widget màn hình chính và ô Bật/Tắt nhanh (Quick Settings Tile).

### 2. Tải video, ảnh và âm thanh đa nền tảng
- Hỗ trợ YouTube (tối đa 4K, 1080p, 720p hoặc chỉ âm thanh qua `yt-dlp` + ghép luồng FFmpegKit), TikTok, Douyin, Bilibili, Facebook và Instagram.
- Nhận liên kết trực tiếp từ menu Chia sẻ (Share Sheet) của hệ thống qua `VexelQuickShareActivity`.

### 3. Đóng gói Live Photo & chỉnh sửa media
- Đóng gói ảnh động tương thích OriginOS (`vivoMediaExtInfo` + `cameralbum!`) và HyperOS/MIUI (`MVIMG` + thẻ EXIF/XMP `MotionPhoto`).
- Trình chỉnh sửa ảnh/video tích hợp trước khi xuất trong `LivePhotoEditorScreen.kt`.

### 4. Cập nhật OTA & Góp ý 2 chiều
- Tự kiểm tra phiên bản mới từ `vexel_update.json` (`VexelAutoUpdater.kt`), hiển thị các thay đổi nổi bật bằng giao diện thật của ứng dụng.
- Hộp "Góp ý & Báo lỗi" hỗ trợ gửi mô tả, ảnh/video đính kèm và nhận phản hồi từ nhà phát triển theo mã thiết bị ẩn danh `VX-XXXXXX`.

## Cấu trúc mã nguồn

```text
app/src/main/java/com/douyin/downloader/
├── PureKotlinEngines.kt            # Phân giải link TikTok, Douyin, Bilibili, Facebook, Instagram
└── compose/
    ├── VexelComposeActivity.kt     # Activity chính (Jetpack Compose)
    ├── VexelQuickShareActivity.kt  # Nhận link chia sẻ nhanh từ ứng dụng khác
    ├── VexelComposeApp.kt          # Điều hướng chính, tải xuống, góp ý, OTA
    ├── VexelLibraryScreen.kt       # Thư viện tệp đã tải
    ├── LivePhotoEditorScreen.kt    # Trình chỉnh sửa media & Live Photo
    ├── EditorNativeCanvases.kt     # Canvas vẽ, cắt, ghép khung hình
    ├── FfmpegAndLivePhoto.kt       # Xử lý FFmpegKit và đóng gói Live Photo Vivo/Xiaomi
    ├── YtDlpEngine.kt              # Tải YouTube qua youtubedl-android + FFmpegKit
    ├── HarmanKardonDsp.kt          # Động cơ DSP, HarmanDspService, HarmanBootReceiver
    ├── HarmanDaemonMain.kt         # Tiến trình âm thanh độc lập (127.0.0.1:19855)
    ├── HarmanKardonScreen.kt       # Giao diện Chỉnh âm, trình nghe thử & cài đặt chạy nền
    ├── HarmanEqModel.kt            # Thông số EQ 10 dải, mã hóa/giải mã mã chia sẻ VXEQ1
    ├── HarmanEqComponents.kt       # Biểu đồ EQ tương tác và thanh trượt chi tiết
    ├── Mi10sHarmanSpec.kt          # Thông số 3 kịch bản Harman Kardon và EQ 7 dải
    ├── Mi10sHarmanPanel.kt         # Giao diện tùy chỉnh Harman Kardon
    ├── HarmanCommunityHub.kt       # Cộng đồng EQ: đăng cấu hình, lọc, thả tim, bình luận
    ├── HarmanBlindTest.kt          # Bài test tìm gu âm thanh
    ├── HarmanLiveVisualizer.kt     # Sóng nhạc thời gian thực
    ├── HarmanSpeakerLab.kt         # Kiểm tra loa trái/phải, dải tần, đẩy nước
    ├── HarmanAudioBooster.kt       # Bộ tăng âm lượng
    ├── HarmanSleepTimer.kt         # Hẹn giờ tắt chỉnh âm
    ├── HarmanSystemSurfaces.kt     # Widget màn hình chính & Quick Settings Tile
    ├── VexelEmbeddedShizuku.kt     # Wireless ADB pairing (mDNS + libadb-android) & Root
    ├── VexelAudioKeepAliveService.kt # Dịch vụ giữ chạy nền chế độ Cơ bản
    ├── OtaUpdateDialog.kt          # Hộp thoại cập nhật OTA
    ├── VexelAutoUpdater.kt         # Kiểm tra & tải bản cập nhật APK
    ├── VexelErrorReporter.kt       # Báo lỗi kỹ thuật, góp ý và hộp thư phản hồi
    ├── SupportAdManager.kt         # Quảng cáo tự nguyện opt-in (Start.io)
    ├── SettingsComposeScreens.kt   # Màn hình cài đặt
    └── ShimmerAndTheme.kt          # Hệ thống bảng màu và thành phần UI
cloudflare_worker/
├── worker.js                       # Cloudflare Worker cho Cộng đồng EQ & bot Telegram
└── wrangler.jsonc.example          # Cấu hình mẫu Cloudflare Wrangler
```

## Minh bạch quyền ứng dụng (`AndroidManifest.xml`)

| Quyền | Mục đích sử dụng |
|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Tải media từ liên kết người dùng dán, đồng bộ Cộng đồng EQ, kiểm tra cập nhật OTA và gửi góp ý. |
| `POST_NOTIFICATIONS` | Hiển thị tiến trình ghép nối Wireless ADB, dịch vụ chỉnh âm nền và thông báo phản hồi góp ý. |
| `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` (<= API 28) | Lưu video/ảnh/Live Photo và chọn tệp từ thư viện khi chỉnh sửa hoặc gửi góp ý. |
| `MODIFY_AUDIO_SETTINGS` | Áp dụng `DynamicsProcessing` / `Equalizer` / `LoudnessEnhancer` cho âm thanh đầu ra. |
| `RECORD_AUDIO` | Chỉ xin khi người dùng bật tính năng Sóng nhạc (Visualizer) để đọc phổ âm thanh hệ thống. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `FOREGROUND_SERVICE_DATA_SYNC` | Giữ `HarmanDspService` ở chế độ Cơ bản và chạy `VexelPairingService` khi dò cổng ghép nối Wireless ADB. |
| `RECEIVE_BOOT_COMPLETED` | Khôi phục chế độ chỉnh âm sau khi khởi động lại máy (khi người dùng bật tự khởi chạy). |
| `REQUEST_INSTALL_PACKAGES` | Mở trình cài đặt Android khi người dùng bấm cập nhật OTA. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Hạn chế hệ thống tắt dịch vụ chỉnh âm trên các máy quản lý pin chặt. |
| `WRITE_SECURE_SETTINGS` | Không tự yêu cầu khi cài đặt; chỉ được cấp qua Shizuku/Root để bật/tắt nhanh Nhà phát triển, Gỡ lỗi USB và Gỡ lỗi không dây ngay trong app. |
| `com.google.android.gms.permission.AD_ID` | Dùng bởi `com.startapp:inapp-sdk` chỉ khi người dùng chủ động bấm xem quảng cáo ủng hộ tự nguyện. |

## Tự build từ mã nguồn

Yêu cầu: JDK 17+, Android SDK (`compileSdk 36`, `minSdk 26`, `targetSdk 35`), Gradle 9.1+ (hoặc Android Studio).

```bash
git clone https://github.com/GiangDio/Vexel.git
cd Vexel
```

Cấu hình tùy chọn:
- Sao chép `keystore.properties.example` thành `keystore.properties` nếu muốn ký bản release bằng khóa riêng. Nếu bỏ qua, `./gradlew assembleRelease` tự ký bằng khóa debug để cài thử.
- Sao chép `secrets.properties.example` thành `secrets.properties` nếu muốn gắn Worker/endpoint riêng. Nếu bỏ qua, toàn bộ kết nối telemetry/góp ý tự tắt an toàn với giá trị rỗng.

Lệnh build:

```bash
./gradlew assembleDebug
# hoặc
./gradlew assembleRelease
```

## Thư viện mã nguồn mở sử dụng

- [youtubedl-android](https://github.com/yausername/youtubedl-android)
- [ffmpeg-kit-16kb](https://github.com/nicm/ffmpeg-kit-16kb)
- [OkHttp](https://square.github.io/okhttp/)
- [Coil 3](https://coil-kt.github.io/coil/)
- [AndroidX Media3](https://developer.android.com/media/media3)
- [Shizuku API](https://github.com/RikkaApps/Shizuku-API) & `libadb-android`
- Conscrypt Android

## Giấy phép

Phát hành theo giấy phép **GNU General Public License v3.0 (GPL-3.0)**. Xem đầy đủ tại [LICENSE](LICENSE).
