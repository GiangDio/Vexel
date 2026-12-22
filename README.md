# Vexel

**Tiếng Việt** · [English](docs/README.en.md) · [中文](docs/README.zh.md) · [日本語](docs/README.ja.md) · [한국어](docs/README.ko.md) · [Español](docs/README.es.md) · [Русский](docs/README.ru.md)

![License](https://img.shields.io/badge/License-GPL--3.0-blue.svg)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-green.svg)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF.svg)
![Release](https://img.shields.io/github/v/release/GiangDio/Vexel?label=Release)

Vexel là ứng dụng Android mã nguồn mở viết bằng Kotlin và Jetpack Compose, tập trung vào 3 bài toán thực tế trên điện thoại Android:
1. Chỉnh âm loa ngoài và tai nghe theo cấu trúc `DynamicsProcessing` nhiều tầng (JBL, BOSE, Harman Kardon, Cân bằng), chạy ổn định ở cả chế độ thường, Shizuku tích hợp và Root trực tiếp.
2. Tải video, ảnh và âm thanh đa nền tảng (YouTube tới 4K, TikTok, Douyin, Bilibili, Facebook, Instagram).
3. Đóng gói ảnh động Live Photo tương thích trực tiếp thư viện ảnh gốc của Vivo OriginOS và Xiaomi HyperOS/MIUI, kèm trình chỉnh sửa media tích hợp.

- Tải APK chính thức: [GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest)
- Lịch sử phiên bản: [CHANGELOG.md](CHANGELOG.md)
- Minh bạch dữ liệu & bảo mật: [PRIVACY.md](PRIVACY.md) · [SECURITY.md](SECURITY.md)
- Hướng dẫn đóng góp: [CONTRIBUTING.md](CONTRIBUTING.md)

## Mục lục

1. [Tải xuống và cài đặt](#tải-xuống-và-cài-đặt)
2. [So sánh 3 chế độ chạy nền](#so-sánh-3-chế-độ-chạy-nền)
3. [Hệ thống chỉnh âm (DSP & EQ)](#hệ-thống-chỉnh-âm-dsp--eq)
4. [Cộng đồng EQ & Tiện ích âm thanh](#cộng-đồng-eq--tiện-ích-âm-thanh)
5. [Tải media đa nền tảng & Live Photo](#tải-media-đa-nền-tảng--live-photo)
6. [Kiến trúc hệ thống](#kiến-trúc-hệ-thống)
7. [Cấu trúc mã nguồn](#cấu-trúc-mã-nguồn)
8. [Minh bạch quyền ứng dụng](#minh-bạch-quyền-ứng-dụng)
9. [Khắc phục sự cố thường gặp (FAQ)](#khắc-phục-sự-cố-thường-gặp-faq)
10. [Tự build từ mã nguồn](#tự-build-từ-mã-nguồn)
11. [Thư viện mã nguồn mở & Giấy phép](#thư-viện-mã-nguồn-mở--giấy-phép)

## Tải xuống và cài đặt

1. Vào trang [GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest) và tải `Vexel_v1.0.0_newversion_Release_Signed.apk`.
2. Yêu cầu hệ thống: Android 8.0 (API 26) trở lên. Khuyến nghị Android 11+ để sử dụng đầy đủ ghép nối Gỡ lỗi không dây (Wireless ADB) tích hợp.
3. Sau khi cài đặt, mở tab **Chỉnh âm -> Cài đặt chạy nền** để thiết lập quyền chạy nền theo chế độ phù hợp với máy.

## So sánh 3 chế độ chạy nền

| Tiêu chí | Chế độ Cơ bản | Nâng cao (Shizuku tích hợp) | Quyền Root (`uid=0`) |
|---|---|---|---|
| Yêu cầu thiết lập | Quyền thông báo + tắt tối ưu pin | Ghép nối Gỡ lỗi không dây 1 lần trong app | Máy đã Root (Magisk / KernelSU / APatch) |
| Có cần bật Gỡ lỗi USB / Không dây | Không | Chỉ lúc khởi chạy dịch vụ | Không |
| Vuốt tắt Vexel khỏi đa nhiệm | Mất hiệu ứng (cần giữ trong đa nhiệm) | Vẫn hoạt động độc lập (`uid=2000`) | Vẫn hoạt động độc lập (`uid=0`) |
| Hoạt động trên Android 11 (như Mi 10S) | Có (dùng tiến trình in-app) | Tự động chuyển sang in-app nếu `AudioFlinger` chặn `uid=2000` | Gắn trực tiếp `DynamicsProcessing` Tier 1 lên Session 0 |
| Bật/tắt nhanh Nhà phát triển / ADB trong app | Mở trang Cài đặt | Bật/tắt trực tiếp (`WRITE_SECURE_SETTINGS`) | Bật/tắt trực tiếp (`su -c`) |
| Tự khởi chạy lại sau khi khởi động máy | Có (`HarmanBootReceiver`) | Cần kích lại dịch vụ | Tự kích trực tiếp bằng Root |

## Hệ thống chỉnh âm (DSP & EQ)

### 4 chế độ âm thanh cài sẵn

| Chế độ | Định hướng chất âm | Cấu trúc xử lý |
|---|---|---|
| **JBL** | Trống nảy, gọn lực, lời rõ, dải cao sáng (kiểu loa di động Charge/Flip) | Pre-EQ 10 băng tần + MBC 5 băng tần (attack/release nhanh) + Limiter chống rè |
| **BOSE** | Trầm sâu, ấm mượt, giảm nhẹ mid/vocal để nghe lâu không chói (kiểu SoundLink) | Pre-EQ 10 băng tần nhấn sub-bass 80–250 Hz + MBC 5 băng tần ấm + Limiter |
| **Harman Kardon** | Tái lập 3 kịch bản (Thông minh, Nhạc, Video, Giọng nói), tự nhận ứng dụng đang phát | Pre-EQ 10 băng tần quy đổi từ EQ 7 dải + bù âm lượng động (MMS0) + bù tai nghe |
| **Cân bằng** | Nâng nhẹ độ đầy và độ chi tiết, giữ trung tính, ít tác động biên độ | Pre-EQ 10 băng tần biên độ nhỏ + MBC tỉ lệ nén nhẹ + Limiter bảo vệ đỉnh |

### Thông số bộ EQ chi tiết 10 băng tần

| Băng tần | Tần số cắt | Vai trò chính |
|---|---|---|
| Band 1 | 80 Hz | Sub-bass, độ sâu tiếng trống nền |
| Band 2 | 140 Hz | Lực trống chính, độ dày loa ngoài |
| Band 3 | 250 Hz | Upper-bass, độ ấm tổng thể |
| Band 4 | 450 Hz | Low-mid, kiểm soát độ ù/đục |
| Band 5 | 850 Hz | Mid nền, nhạc cụ dây và nền giọng |
| Band 6 | 1.7 kHz | Độ rõ giọng hát và lời thoại |
| Band 7 | 3.4 kHz | Độ sắc nét vocal, độ nổi của âm thanh |
| Band 8 | 6.5 kHz | Chi tiết nhạc cụ, kiểm soát tiếng chói (sibilance) |
| Band 9 | 12 kHz | Độ thoáng và sáng của dải cao |
| Band 10 | 20 kHz | Không gian dải siêu cao (air) |

Ngoài 10 thanh trượt EQ, người dùng có thể chỉnh thêm:
- **Preamp (-4 dB đến +4 dB):** tăng hoặc giảm biên độ đầu vào trước tầng nén.
- **Cân bằng trái/phải (-6 dB đến +6 dB):** bù lệch âm lượng giữa hai loa kép hoặc tai nghe.
- **Dynamic Loudness:** tự động nâng dải trầm và dải cao khi mở âm lượng nhỏ để âm thanh vẫn đầy đặn.
- **Tự lưu theo thiết bị phát:** tự ghi nhớ chế độ riêng cho loa ngoài, tai nghe dây, USB DAC và từng thiết bị Bluetooth.

### Cơ chế xử lý đa tầng (3-Tier Fallback)
- **Tier 1:** `DynamicsProcessing` đầy đủ (Pre-EQ 10 dải + MBC 5 dải hoặc 3 dải + Limiter) gắn trên Global Session 0, cập nhật thông số trực tiếp (in-place) để chuyển chế độ không bị tiếng "tạch".
- **Tier 2:** `DynamicsProcessing` rút gọn (chỉ Pre-EQ 10 dải) cho các ROM giới hạn số lượng MBC.
- **Tier 3:** Hạ bậc an toàn xuống `Equalizer` + `LoudnessEnhancer` nếu HAL thiết bị không mở `libdynproc.so`.

## Cộng đồng EQ & Tiện ích âm thanh

- **Trình nghe thử tích hợp:** có sẵn 5 bản nhạc + bài mẫu, hỗ trợ chọn bài từ danh sách, tua nhanh, chuyển bài và nút gạt **Trước / Sau** để đối chiếu trực tiếp.
- **Tìm gu âm thanh (Blind Sound Test):** phát cùng bộ nhạc nghe thử nhưng ẩn tên chế độ để người dùng nghe mù và tìm ra cấu hình hợp tai nhất.
- **Cộng đồng EQ (`HarmanCommunityHub.kt`):**
  - Chia sẻ cấu hình qua mã rút gọn `VXEQ1-...` (mã hóa Base64 10 băng tần + preamp + balance).
  - Lọc theo hãng máy (Vivo, Xiaomi, OPPO, Samsung, Honor, Sony, Asus...) và theo 4 chế độ.
  - Thả tim đồng bộ nhiều máy bằng khóa KV nguyên tử (`eqvote:<eqId>:<devId>`).
  - Bình luận kèm hiển thị tự động model máy (`Build.MANUFACTURER` + `Build.MODEL`) và cho phép người đăng tự xóa bình luận của mình.
- **Tiện ích đi kèm:**
  - **Sóng nhạc trực tiếp (Visualizer):** đọc phổ tần số thời gian thực.
  - **Speaker Lab:** kiểm tra loa trái/phải, quét dải tần, phát sóng đẩy nước/bụi.
  - **Audio Booster & Hẹn giờ tắt:** tăng âm lượng bổ sung và tự tắt hiệu ứng sau thời gian định sẵn.
  - **Widget màn hình chính & Quick Settings Tile:** đổi chế độ nhanh không cần mở app.

## Tải media đa nền tảng & Live Photo

- **Tải video & âm thanh:**
  - YouTube: hỗ trợ 4K, 1080p, 720p và chỉ âm thanh (MP3/M4A) thông qua `youtubedl-android` (`yt-dlp`) và ghép luồng hình/tiếng bằng `FFmpegKit`.
  - TikTok, Douyin, Bilibili, Facebook, Instagram: phân giải trực tiếp bằng `PureKotlinEngines.kt`, hỗ trợ nhận link ngay từ menu Chia sẻ (Share Sheet) của Android qua `VexelQuickShareActivity`.
- **Đóng gói Live Photo:**
  - **Vivo OriginOS:** nhúng metadata `vivoMediaExtInfo` và đánh dấu tương thích `cameralbum!`.
  - **Xiaomi HyperOS / MIUI:** xuất định dạng `MVIMG_*.jpg` kèm thẻ EXIF/XMP `MotionPhoto` chuẩn.
  - Kèm trình chỉnh sửa ảnh/video (`LivePhotoEditorScreen.kt`) trước khi xuất.

## Kiến trúc hệ thống

```mermaid
flowchart LR
    UI["Vexel Jetpack Compose UI"] --> Engine["HarmanKardonEngine"]
    Engine -->|"Root (uid=0) / Shizuku (uid=2000)"| Socket["Loopback 127.0.0.1:19855"]
    Socket --> Daemon["HarmanDaemonMain (app_process)"]
    Engine -->|"Chế độ Cơ bản / Fallback"| Service["HarmanDspService + KeepAlive"]
    Daemon --> AF["Android AudioFlinger (Session 0)"]
    Service --> AF
    UI --> Hub["HarmanCommunityHubClient"]
    Hub --> Worker["Cloudflare Worker + STATS_KV"]
```

- Tiến trình `HarmanDaemonMain` chỉ lắng nghe trên `127.0.0.1:19855` (loopback nội bộ), không mở cổng ra mạng ngoài.
- `VexelEmbeddedShizuku` quản lý ghép nối Wireless ADB qua mDNS (`_adb-tls-pairing._tcp.` và `_adb-tls-connect._tcp.`), có timeout cứng 4.5 giây trên `execShell()` để không bao giờ gây deadlock khi socket ADB bị ngắt đột ngột.

## Cấu trúc mã nguồn

```text
app/src/main/java/com/douyin/downloader/
├── PureKotlinEngines.kt              # Phân giải link TikTok, Douyin, Bilibili, Facebook, Instagram
└── compose/
    ├── VexelComposeActivity.kt       # Activity chính, khóa Force Dark hệ thống
    ├── VexelQuickShareActivity.kt    # Nhận liên kết từ Android Share Sheet
    ├── VexelComposeApp.kt            # Điều hướng 4 tab, tải xuống, góp ý, OTA
    ├── VexelLibraryScreen.kt         # Quản lý thư viện tệp đã tải
    ├── LivePhotoEditorScreen.kt      # Trình chỉnh sửa media & xuất Live Photo
    ├── EditorNativeCanvases.kt       # Canvas vẽ, cắt, ghép khung hình
    ├── FfmpegAndLivePhoto.kt         # FFmpegKit và đóng gói Live Photo Vivo/Xiaomi
    ├── YtDlpEngine.kt                # Tải YouTube qua youtubedl-android + FFmpegKit
    ├── HarmanKardonDsp.kt            # Động cơ DSP, HarmanDspService, HarmanBootReceiver
    ├── HarmanDaemonMain.kt           # Tiến trình âm thanh độc lập (127.0.0.1:19855)
    ├── HarmanKardonScreen.kt         # Giao diện Chỉnh âm, trình nghe thử & Cài đặt chạy nền
    ├── HarmanEqModel.kt              # Thông số EQ 10 dải và bộ mã hóa VXEQ1
    ├── HarmanEqComponents.kt         # Biểu đồ EQ tương tác và thanh trượt
    ├── Mi10sHarmanSpec.kt            # Thông số 3 kịch bản Harman Kardon và EQ 7 dải
    ├── Mi10sHarmanPanel.kt           # Bảng tùy chỉnh Harman Kardon
    ├── HarmanCommunityHub.kt         # Cộng đồng EQ (đăng, lọc, thả tim, bình luận)
    ├── HarmanBlindTest.kt            # Bài kiểm tra tìm gu âm thanh
    ├── HarmanLiveVisualizer.kt       # Sóng nhạc trực tiếp
    ├── HarmanSpeakerLab.kt           # Phòng kiểm tra loa
    ├── HarmanAudioBooster.kt         # Bộ tăng âm lượng
    ├── HarmanSleepTimer.kt           # Hẹn giờ tắt
    ├── HarmanSystemSurfaces.kt       # Widget màn hình chính & Quick Settings Tile
    ├── VexelEmbeddedShizuku.kt       # Wireless ADB pairing (mDNS + libadb-android) & Root
    ├── VexelAudioKeepAliveService.kt # Dịch vụ giữ tiến trình cho chế độ Cơ bản
    ├── OtaUpdateDialog.kt            # Hộp thoại cập nhật OTA với giao diện minh họa thật
    ├── VexelAutoUpdater.kt           # Kiểm tra và tải bản cập nhật APK
    ├── VexelErrorReporter.kt         # Báo lỗi kỹ thuật, góp ý và hộp thư phản hồi
    ├── SupportAdManager.kt           # Quảng cáo tự nguyện opt-in (Start.io)
    ├── SettingsComposeScreens.kt     # Màn hình cài đặt
    └── ShimmerAndTheme.kt            # Hệ thống bảng màu và hiệu ứng tải
cloudflare_worker/
├── worker.js                         # Cloudflare Worker cho Cộng đồng EQ & bot Telegram
└── wrangler.jsonc.example            # Cấu hình mẫu Cloudflare Wrangler
```

## Minh bạch quyền ứng dụng

| Quyền | Mục đích sử dụng |
|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Tải media từ liên kết người dùng dán, đồng bộ Cộng đồng EQ, kiểm tra cập nhật OTA và gửi góp ý. |
| `POST_NOTIFICATIONS` | Hiển thị tiến trình ghép nối Wireless ADB, dịch vụ chỉnh âm nền và thông báo phản hồi góp ý. |
| `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` (<= API 28) | Lưu tệp tải về / Live Photo và chọn media từ thư viện khi chỉnh sửa hoặc gửi góp ý. |
| `MODIFY_AUDIO_SETTINGS` | Áp dụng `DynamicsProcessing` / `Equalizer` / `LoudnessEnhancer` cho âm thanh đầu ra. |
| `RECORD_AUDIO` | Chỉ yêu cầu khi người dùng chủ động bật Sóng nhạc trực tiếp (Visualizer). |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `FOREGROUND_SERVICE_DATA_SYNC` | Giữ `HarmanDspService` ở chế độ Cơ bản và chạy `VexelPairingService` khi dò cổng ghép nối Wireless ADB. |
| `RECEIVE_BOOT_COMPLETED` | Khôi phục chế độ chỉnh âm sau khi khởi động lại máy. |
| `REQUEST_INSTALL_PACKAGES` | Mở trình cài đặt hệ thống khi người dùng bấm cập nhật OTA. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Hạn chế hệ thống tắt dịch vụ chỉnh âm nền. |
| `WRITE_SECURE_SETTINGS` | Không tự yêu cầu lúc cài đặt; chỉ được cấp qua Shizuku/Root để bật/tắt nhanh Nhà phát triển, Gỡ lỗi USB và Gỡ lỗi không dây. |
| `com.google.android.gms.permission.AD_ID` | Dùng bởi Start.io SDK chỉ khi người dùng chủ động bấm xem quảng cáo ủng hộ. |

## Khắc phục sự cố thường gặp (FAQ)

- **Chuyển bài hát bị mất hiệu ứng âm thanh:** tắt bộ chỉnh âm mặc định của hệ thống (Dolby Atmos / Mi Sound / Audio Super Resolution) nếu nó xung đột quyền chiếm Session 0 với Vexel, hoặc chuyển sang chế độ Nâng cao (Shizuku / Root).
- **Máy Xiaomi Android 11 (như Mi 10S):** nếu máy đã Root, vào **Cài đặt chạy nền -> Các phương thức khởi chạy khác -> Chạy bằng Root** để gắn trực tiếp `DynamicsProcessing` Tier 1 ở `uid=0`. Nếu máy không Root, dùng chế độ Cơ bản (Android 11 chặn `uid=2000` gắn hiệu ứng Session 0).
- **Vuốt đóng app khỏi đa nhiệm bị tắt tiếng chỉnh âm:** chế độ Cơ bản yêu cầu giữ Vexel trong danh sách đa nhiệm; nếu muốn vuốt đóng hoàn toàn mà vẫn giữ chỉnh âm, hãy dùng Shizuku tích hợp hoặc quyền Root.
- **Không cài đè được bản tự build lên bản phát hành chính thức:** Android không cho cài đè hai bản APK khác chữ ký; hãy gỡ bản cũ trước khi cài bản tự build.

## Tự build từ mã nguồn

Yêu cầu: JDK 17+, Android SDK (`compileSdk 36`, `minSdk 26`, `targetSdk 35`), Gradle 9.1+ (hoặc Android Studio).

```bash
git clone https://github.com/GiangDio/Vexel.git
cd Vexel
```

Cấu hình tùy chọn (không bắt buộc, được loại trừ qua `.gitignore`):
- Sao chép `keystore.properties.example` thành `keystore.properties` nếu muốn ký bằng khóa release riêng. Nếu bỏ qua, `./gradlew assembleRelease` tự ký bằng khóa debug để cài thử bình thường.
- Sao chép `secrets.properties.example` thành `secrets.properties` nếu muốn gắn Worker/endpoint riêng. Nếu bỏ qua, các kết nối telemetry và góp ý tự vô hiệu hóa an toàn với giá trị rỗng.

Build APK:

```bash
./gradlew assembleDebug
# hoặc
./gradlew assembleRelease
```

## Thư viện mã nguồn mở & Giấy phép

- [youtubedl-android](https://github.com/yausername/youtubedl-android)
- [ffmpeg-kit-16kb](https://github.com/nicm/ffmpeg-kit-16kb)
- [OkHttp](https://square.github.io/okhttp/)
- [Coil 3](https://coil-kt.github.io/coil/)
- [AndroidX Media3](https://developer.android.com/media/media3)
- [Shizuku API](https://github.com/RikkaApps/Shizuku-API) & `libadb-android`
- Conscrypt Android

Phát hành theo giấy phép **GNU General Public License v3.0 (GPL-3.0)**. Xem chi tiết tại [LICENSE](LICENSE).
