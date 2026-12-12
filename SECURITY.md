# Chính sách bảo mật (Vexel)

## Kiến trúc an toàn của dịch vụ chỉnh âm ngầm

- Tiến trình `HarmanDaemonMain` chỉ mở socket điều khiển trên địa chỉ loopback nội bộ `127.0.0.1:19855` (`InetAddress.getByName("127.0.0.1")`), không bao giờ lắng nghe trên `0.0.0.0` hay giao diện mạng Wi-Fi/4G bên ngoài.
- Khóa ghép nối Wireless ADB (`VexelEmbeddedShizuku.kt`) được sinh riêng trên từng thiết bị và lưu cục bộ trong bộ nhớ riêng tư của ứng dụng (`filesDir`).
- Không có bất kỳ khóa ký phát hành (`*.jks`), token bot Telegram hay endpoint bí mật nào được lưu trong mã nguồn công khai. Bản phát hành chính thức dùng `keystore.properties` và `secrets.properties` cục bộ được loại trừ qua `.gitignore`.

## Xác minh bản phát hành

Mọi bản APK chính thức do tác giả phát hành đều dùng `applicationId = "com.vexel.downloader"` và được ký bằng chứng chỉ phát hành riêng `vexel_official`. Nếu bạn cài bản tự build từ mã nguồn, Android sẽ từ chối cài đè lên bản chính thức trừ khi gỡ bản cũ trước (bảo vệ chữ ký chuẩn của Android).

## Báo cáo lỗ hổng bảo mật

Nếu phát hiện lỗ hổng bảo mật trong mã nguồn Android hoặc mẫu Cloudflare Worker, vui lòng mở issue hoặc liên hệ trực tiếp qua repository GitHub của dự án để được kiểm tra và vá sớm nhất.
