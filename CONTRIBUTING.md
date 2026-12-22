# Hướng dẫn đóng góp (Contributing)

Cảm ơn bạn đã quan tâm và muốn đóng góp cho Vexel.

## Báo lỗi (Bug Report)

Khi mở Issue báo lỗi, vui lòng cung cấp đầy đủ:
1. Phiên bản Vexel đang dùng (xem trong Cài đặt -> Phiên bản).
2. Tên máy, hãng và phiên bản Android (ví dụ: Vivo X200, Android 16; Xiaomi Mi 10S, Android 11).
3. Chế độ chạy nền đang dùng (Cơ bản / Shizuku / Root).
4. Các bước tái hiện lỗi và ảnh chụp màn hình (nếu có).

## Gửi Pull Request

1. Fork repository và tạo nhánh mới từ `main`.
2. Giữ thay đổi gọn gàng, tập trung vào một lỗi hoặc một tính năng cụ thể.
3. Không commit bất kỳ tệp bí mật nào (`keystore.properties`, `secrets.properties`, `*.jks`, token API).
4. Kiểm tra build thành công bằng `./gradlew assembleDebug` trước khi mở Pull Request.
