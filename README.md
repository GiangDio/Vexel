# Vexel

Ứng dụng Android mã nguồn mở (Kotlin + Jetpack Compose) hỗ trợ tải video/âm thanh đa nền tảng, đóng gói ảnh động Live Photo cho Vivo OriginOS & Xiaomi HyperOS/MIUI, chỉnh sửa media tích hợp và bộ chỉnh âm Harman Kardon cho loa ngoài.

Giấy phép: [GPL-3.0](LICENSE) · Tài liệu minh bạch: [Quyền riêng tư (PRIVACY.md)](PRIVACY.md) · [Bảo mật (SECURITY.md)](SECURITY.md)

## Tính năng chính

1. **Tải video, ảnh và âm thanh đa nền tảng:**
   - Hỗ trợ YouTube (4K, 1080p, 720p và chỉ âm thanh qua `yt-dlp` + ghép luồng FFmpegKit), TikTok, Douyin, Bilibili, Facebook và Instagram.
   - Hỗ trợ nhận link trực tiếp từ menu Chia sẻ (Share Sheet) thông qua `VexelQuickShareActivity` và `VexelComposeActivity`.
2. **Đóng gói Live Photo chuẩn máy Vivo & Xiaomi:**
   - Tạo ảnh động tương thích OriginOS (`vivoMediaExtInfo` + `cameralbum!`) và HyperOS/MIUI (`MVIMG` + thẻ EXIF/XMP `MotionPhoto`).
   - Hỗ trợ chỉnh sửa ảnh/video trước khi xuất trong `LivePhotoEditorScreen.kt`.
3. **Chỉnh âm Harman Kardon cho loa ngoài:**
   - 4 chế độ (`Bass mạnh`, `Bass Beta`, `Cân bằng`, `Tắt`) chạy trên `DynamicsProcessing` (kèm hạ bậc `Equalizer` + `LoudnessEnhancer` cho thiết bị không hỗ trợ đầy đủ).
   - Tích hợp trình phát nghe thử Trước / Sau ngay trong tab Harman và thanh chỉnh Bass / Vocal riêng cho từng chế độ.
   - Tích hợp sẵn Wireless ADB / Shizuku (`VexelEmbeddedShizuku.kt`) để chạy tiến trình âm thanh độc lập (`HarmanDaemonMain`) qua cổng nội bộ `127.0.0.1:19855` khi đóng ứng dụng.
4. **Cập nhật OTA & Góp ý 2 chiều:**
   - Tự kiểm tra bản cập nhật mới từ `vexel_update.json` (`VexelAutoUpdater.kt`) và hiển thị lịch sử các phiên bản người dùng đã bỏ lỡ.
   - Hộp "Góp ý & Báo lỗi" hỗ trợ gửi mô tả, tối đa 5 ảnh và 1 video dưới 50 MB, kèm nhận phản hồi từ nhà phát triển theo mã hỗ trợ ẩn danh `VX-XXXXXX`.

## Cấu trúc mã nguồn

```text
app/src/main/java/com/douyin/downloader/
├── PureKotlinEngines.kt            # Phân giải link TikTok, Douyin, Bilibili, Facebook, Instagram
└── compose/
    ├── VexelComposeActivity.kt     # Activity chính (Jetpack Compose)
    ├── VexelQuickShareActivity.kt  # Nhận link chia sẻ nhanh từ app khác
    ├── VexelComposeApp.kt          # Giao diện tải xuống, chọn chất lượng, góp ý, OTA
    ├── VexelLibraryScreen.kt       # Thư viện tệp đã tải
    ├── LivePhotoEditorScreen.kt    # Trình chỉnh sửa media & Live Photo
    ├── EditorNativeCanvases.kt     # Canvas vẽ, cắt, ghép khung hình
    ├── FfmpegAndLivePhoto.kt       # Xử lý FFmpegKit và đóng gói Live Photo Vivo/Xiaomi
    ├── YtDlpEngine.kt              # Tải YouTube qua youtubedl-android + FFmpegKit
    ├── HarmanKardonDsp.kt          # Điều khiển DSP, HarmanDspService, HarmanBootReceiver
    ├── HarmanDaemonMain.kt         # Tiến trình âm thanh chạy nền qua shell (127.0.0.1:19855)
    ├── HarmanKardonScreen.kt       # Giao diện tab Harman Kardon & ghép nối Shizuku
    ├── VexelEmbeddedShizuku.kt     # Wireless ADB pairing (mDNS + libadb-android)
    ├── VexelAutoUpdater.kt         # Kiểm tra & tải bản cập nhật APK
    ├── VexelErrorReporter.kt       # Báo lỗi kỹ thuật, góp ý và hộp thư phản hồi
    ├── SupportAdManager.kt         # Quảng cáo tự nguyện hoàn toàn opt-in (Start.io)
    ├── CaptchaAndProfileSheets.kt  # Hỗ trợ xử lý thử thách trang nguồn
    ├── SettingsComposeScreens.kt   # Màn hình cài đặt
    ├── AppExtraPrefs.kt            # Lưu tùy chọn ứng dụng
    ├── LiquidGlassShader.kt        # Hiệu ứng đồ họa giao diện
    └── ShimmerAndTheme.kt          # Bảng màu sáng/tối và hiệu ứng tải
cloudflare_worker/
├── worker.js                       # Mẫu Cloudflare Worker cho bot Telegram & /stats KV
└── wrangler.jsonc.example          # Cấu hình mẫu Cloudflare Wrangler
```

## Minh bạch quyền ứng dụng (`AndroidManifest.xml`)

| Quyền | Mục đích sử dụng |
|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Tải media từ link người dùng dán, kiểm tra cập nhật OTA và gửi góp ý khi người dùng bấm gửi. |
| `POST_NOTIFICATIONS` | Hiển thị tiến trình ghép nối Shizuku, dịch vụ chỉnh âm khi chạy ở chế độ Foreground và thông báo phản hồi từ nhà phát triển. |
| `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` (<= API 28) | Lưu video/ảnh/Live Photo tải về máy và chọn ảnh/video từ thư viện khi người dùng chỉnh sửa hoặc gửi góp ý. |
| `MODIFY_AUDIO_SETTINGS` | Áp dụng bộ lọc `DynamicsProcessing` / `Equalizer` cho loa ngoài trong mục Harman Kardon. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `FOREGROUND_SERVICE_DATA_SYNC` | Giữ `HarmanDspService` hoạt động khi chưa ghép Shizuku và chạy `VexelPairingService` trong lúc dò cổng ghép nối Wireless ADB. |
| `RECEIVE_BOOT_COMPLETED` | Khôi phục chế độ Harman Kardon sau khi khởi động lại máy (nếu người dùng bật tự khởi chạy). |
| `REQUEST_INSTALL_PACKAGES` | Mở trình cài đặt Android khi người dùng bấm cập nhật lên phiên bản mới qua OTA. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Tùy chọn giữ dịch vụ chỉnh âm ổn định hơn trên các máy quản lý pin gắt. |
| `com.google.android.gms.permission.AD_ID` | Dùng bởi thư viện `com.startapp:inapp-sdk` chỉ khi người dùng chủ động bấm xem quảng cáo ủng hộ tự nguyện. |

## Tự build từ mã nguồn

Yêu cầu: JDK 17+, Android SDK (`compileSdk 36`, `minSdk 26`, `targetSdk 35`), Gradle 9.9.1 (hoặc Android Studio).

1. Clone repo:
   ```bash
   git clone https://github.com/GiangDio/Vexel.git
   cd Vexel
   ```
2. (Tùy chọn) Nếu muốn tự cấu hình kênh báo lỗi hoặc khóa ký release riêng:
   - Sao chép `keystore.properties.example` thành `keystore.properties` và điền đường dẫn keystore của bạn. Nếu bỏ qua bước này, `./gradlew assembleRelease` sẽ tự động ký bằng khóa debug để bạn cài thử bình thường.
   - Sao chép `secrets.properties.example` thành `secrets.properties` nếu muốn gắn endpoint báo lỗi/góp ý riêng. Nếu bỏ qua, toàn bộ kết nối telemetry/góp ý đều tự tắt an toàn với giá trị rỗng.
3. Build APK:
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

Phát hành theo giấy phép **GNU General Public License v3.0 (GPL-3.0)**. Xem chi tiết tại [LICENSE](LICENSE).
