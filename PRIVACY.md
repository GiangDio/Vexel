# Chính sách quyền riêng tư & Minh bạch dữ liệu (Vexel)

Tài liệu này mô tả chính xác mọi kết nối mạng và dữ liệu được xử lý trong mã nguồn Vexel. Bạn có thể đối chiếu trực tiếp từng dòng trong [VexelErrorReporter.kt](app/src/main/java/com/douyin/downloader/compose/VexelErrorReporter.kt), [VexelAutoUpdater.kt](app/src/main/java/com/douyin/downloader/compose/VexelAutoUpdater.kt) và [SupportAdManager.kt](app/src/main/java/com/douyin/downloader/compose/SupportAdManager.kt).

## 1. Dữ liệu KHÔNG bao giờ thu thập

- Không thu thập tài khoản, mật khẩu, cookie hay lịch sử duyệt web cá nhân.
- Không thu thập danh bạ, tin nhắn, vị trí GPS, số điện thoại hay IMEI.
- Không tự động tải lên ảnh, video hay tệp cá nhân từ bộ nhớ máy (chỉ gửi ảnh/video khi chính người dùng chọn và bấm nút gửi trong hộp "Góp ý & Báo lỗi").

## 2. Các kết nối mạng trong bản chính thức

1. **Tải video/âm thanh (`PureKotlinEngines.kt`, `YtDlpEngine.kt`):**
   - Chỉ kết nối tới nền tảng của liên kết bạn dán vào (YouTube, TikTok, Douyin, Bilibili, Facebook, Instagram).
2. **Kiểm tra cập nhật OTA (`VexelAutoUpdater.kt`):**
   - Tải tệp `vexel_update.json` để kiểm tra `versionCode` mới hơn. Không gửi kèm thông tin thiết bị hay định danh.
3. **Báo lỗi kỹ thuật & Thống kê phiên bản (`VexelErrorReporter.kt`):**
   - Mỗi lần cài đặt tự tạo một mã ngẫu nhiên cục bộ dạng `VX-XXXXXX` (UUID rút gọn, lưu trong `SharedPreferences` và xóa sạch khi gỡ ứng dụng).
   - Khi mở app (giới hạn tối đa 1 lần mỗi 30 phút hoặc khi đổi phiên bản), gửi gói tin tối giản gồm `VX-XXXXXX`, phiên bản app và tên dòng máy (`Build.MANUFACTURER` + `Build.MODEL`) để đếm tổng số máy đang hoạt động theo phiên bản.
   - Khi app gặp lỗi nghiêm trọng (`CRASH`, `DOWNLOAD_ERR`, `HARMAN_ERR`, `YTDLP_ERR`), tự động gửi thông tin kỹ thuật gồm thời gian, phiên bản app, tên dòng máy, phiên bản Android và stack trace lỗi để sửa lỗi.
4. **Góp ý & Phản hồi 2 chiều:**
   - Khi bạn chủ động bấm gửi trong hộp "Góp ý & Báo lỗi", nội dung mô tả, mã `VX-XXXXXX`, liên kết đang dán (nếu có) và ảnh/video bạn chọn đính kèm sẽ được gửi tới kênh hỗ trợ của nhà phát triển.
   - App định kỳ kiểm tra hộp thư riêng ứng với mã `VX-XXXXXX` để hiển thị thông báo khi nhà phát triển trả lời góp ý của bạn.
5. **Cộng đồng EQ (`HarmanCommunityHub.kt`):**
   - Khi người dùng đăng cấu hình EQ, thả tim hoặc bình luận, ứng dụng gửi mã thiết bị ẩn danh `VX-XXXXXX` (để đồng bộ tim và cho phép tự xóa bình luận), tên hiển thị tùy chọn, hãng/model máy (`Build.MANUFACTURER` + `Build.MODEL`) và nội dung người dùng nhập.
6. **Quảng cáo ủng hộ tự nguyện (`SupportAdManager.kt`):**
   - Tích hợp Start.io SDK (`com.startapp:inapp-sdk`), tắt hoàn toàn quảng cáo tự bật (`RETURN_ADS_ENABLED = false`, `disableSplash()`). Quảng cáo chỉ tải và hiển thị khi người dùng chủ động bấm nút xem ủng hộ.

## 3. Khi bạn tự build từ mã nguồn

Nếu bạn clone repo và build mà **không** tạo tệp `secrets.properties`, toàn bộ các trường `BuildConfig.VEXEL_*` mặc định là chuỗi rỗng (`""`). Mọi kết nối báo lỗi ngầm, ping thống kê và hộp thư phản hồi đều tự động vô hiệu hóa hoàn toàn.
