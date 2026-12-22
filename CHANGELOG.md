# Lịch sử phiên bản (Changelog)

## 1.0.0 (versionCode 138)

### Đa ngôn ngữ
- Tự động đổi ngôn ngữ toàn bộ giao diện ứng dụng theo ngôn ngữ hệ thống (hỗ trợ 7 ngôn ngữ: Tiếng Việt, English, 简体中文, 日本語, 한국어, Español, Русский; mặc định tiếng Anh với các ngôn ngữ khác).
- Thêm tùy chọn chọn ngôn ngữ thủ công ngay trong **Cài đặt -> Ngôn ngữ**.

### Chỉnh âm & Hệ thống âm thanh
- Bổ sung chế độ **Harman Kardon** với 3 kịch bản (Thông minh, Nhạc, Video, Giọng nói), EQ 7 dải và cơ chế bù âm theo mức âm lượng.
- Cập nhật bộ chế độ thương hiệu **JBL**, **BOSE**, **Harman Kardon**, **Cân bằng** với màu sắc giao diện và biểu đồ đồng bộ theo từng chế độ.
- Bổ sung EQ chi tiết 10 băng tần (80 Hz – 20 kHz), chỉnh Preamp, cân bằng trái/phải, Dynamic Loudness và tự lưu chế độ theo từng thiết bị phát.
- Nâng cấp trình nghe thử tích hợp 5 bản nhạc + bài mẫu, cho phép chọn bài, tua, chuyển bài và đồng bộ với bài test tìm gu âm thanh.
- Thêm các tiện ích: Sóng nhạc trực tiếp, Hẹn giờ tắt, Speaker Lab, Audio Booster, Widget màn hình chính và Quick Settings Tile.

### Cộng đồng EQ
- Ra mắt tab **Cộng đồng** cho phép chia sẻ mã cấu hình (`VXEQ1-...`), lọc theo hãng máy và chế độ.
- Đồng bộ lượt tim chính xác giữa nhiều thiết bị kèm hoạt ảnh thả tim.
- Thêm bình luận kèm hiển thị model máy và cho phép tự xóa bình luận của mình.

### Chạy nền, Shizuku & Root
- Thiết kế lại giao diện Cài đặt chạy nền gọn gàng, hỗ trợ bật/tắt trực tiếp Nhà phát triển, Gỡ lỗi USB, Gỡ lỗi không dây.
- Hỗ trợ **Chạy bằng Root** trực tiếp qua `su -c` (không cần mở cổng ADB TCP) và hiển thị trạng thái **Đang chạy quyền Root**.
- Khắc phục lỗi Android 11 (Xiaomi Mi 10S): tắt MIUI Force Dark gây chữ trắng lẫn nền, vá crash native `libaudioeffect_jni.so` trên `app_process`, tránh treo deadlock `AdbStream.read()`, và ngăn trình nghe thử đi qua luồng `compress-offload-playback2` trên Android 11 mà không làm ảnh hưởng tới các máy Android 12+.

### Cập nhật OTA
- Làm mới hộp thoại thông báo cập nhật OTA với lề gọn và hình minh họa giao diện thật trong ứng dụng.
