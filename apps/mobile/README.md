# NOVA AIoT Mobile Companion (`apps/mobile`)

Ứng dụng di động Flutter (`Android` primary target) đồng hành cùng hệ sinh thái **NOVA AIoT** — giao tiếp độc quyền với **Java 21 + Spring Boot Business Backend** qua REST `/api/v1/*` và WebSocket `/ws/client` (không bao giờ gọi trực tiếp AI Engine hoặc MQTT Broker).

## Kiến trúc & Công nghệ

- **Framework:** Flutter + Dart (`>=3.4.0 <4.0.0`, sound null safety)
- **State Management:** Riverpod (`flutter_riverpod`)
- **Networking:** Dio + Auth Interceptor (auto-refresh JWT on `401`) + RFC 9457 `ProblemDetails`
- **Routing:** GoRouter với Auth Redirect Guard & Bottom Navigation Shell
- **Secure Storage:** `flutter_secure_storage` (Android Keystore / EncryptedSharedPreferences)
- **Realtime:** `web_socket_channel` kết nối `/ws/client` với exponential backoff reconnect
- **Voice Phase A (PTT):** `record` (WAV 16 kHz mono) + `just_audio` playback
- **Notifications:** `flutter_local_notifications` (local notifications, không cần hạ tầng push trả phí)
- **Provisioning Readiness:** `mobile_scanner` (QR pairing) + `flutter_blue_plus` (BLE provisioning readiness)

## Cấu hình Môi trường (Không hardcode secrets)

Truyền `API_BASE_URL` qua `--dart-define` khi chạy hoặc build:

```bash
# Android Emulator trỏ về máy host đang chạy Java Backend trên cổng 8080
flutter run --dart-define=API_BASE_URL=http://10.0.2.2:8080/api/v1

# Thiết bị Android thật trên cùng mạng LAN
flutter run --dart-define=API_BASE_URL=http://192.168.1.102:8080/api/v1

# Môi trường Production (HTTPS + WSS)
flutter build apk --release --dart-define=API_BASE_URL=https://api.nova.example.com/api/v1
```

Mặc định (khi không truyền `--dart-define`): `http://10.0.2.2:8080/api/v1` (chuẩn Android Emulator). URL WebSocket `/ws/client` được suy diễn tự động từ `API_BASE_URL` (`http` -> `ws`, `https` -> `wss`).

## Quyền Android (`AndroidManifest.xml`)

| Quyền | Mục đích | Ghi chú bảo mật |
| :--- | :--- | :--- |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Gọi REST `/api/v1/*` và WebSocket `/ws/client` | `debug` cho phép cleartext LAN; `release` khóa `usesCleartextTraffic="false"` |
| `RECORD_AUDIO` | Thu âm WAV 16 kHz mono cho Phase A Push-to-Talk | Chỉ thu âm khi người dùng chủ động nhấn giữ nút PTT |
| `CAMERA` | Quét mã QR pairing của robot NOVA | Khai báo `required="false"` để emulator không có camera vẫn cài được |
| `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT` | Quét & cấu hình Wi-Fi qua BLE (readiness cho firmware BLE) | Gắn `neverForLocation` cho Android 12+ |
| `POST_NOTIFICATIONS` | Hiển thị thông báo cục bộ cho Pomodoro, nhắc lịch, sự kiện robot/IoT | Yêu cầu runtime permission trên Android 13+ (API 33+) |

## Lệnh Kiểm tra & Build (Cần cài Flutter SDK & Android SDK)

```bash
cd apps/mobile
flutter pub get
flutter analyze
flutter test
flutter build apk --debug --dart-define=API_BASE_URL=http://10.0.2.2:8080/api/v1
```

## Tài liệu Liên quan

- Hợp đồng OpenAPI: [public-api.v1.yaml](../../packages/api-contracts/public-api.v1.yaml)
- Báo cáo Phase 6: [phase-6-completion-report.md](../../docs/00-project-status/phase-6-completion-report.md)
