# NOVA AIoT — Phase 6 Completion Report (Mobile Application)

> **Bổ sung ngày 2026-12-12.** Flutter 3.50.3, Dart 3.14.3, analyze sạch, 23/23 test và APK debug đã build, chữ ký v2 hợp lệ. Đã qua onboarding, xác thực với Java backend, mở Dashboard và kết nối realtime trên AVD Android 35. Xem [checkpoint Phase 9](./phase-9-progress-report.md) cho trạng thái APK. Các kết quả phía dưới là lịch sử.

> **Ngày báo cáo:** 2026-12-10  
> **Phạm vi sở hữu:** `apps/mobile/` (Flutter + Dart + Riverpod + Dio + GoRouter)  
> **Trạng thái mã nguồn:** **Implemented (35 tệp nguồn, cấu hình Android & test suite hoàn chỉnh)**  
> **Trạng thái biên dịch / kiểm thử Flutter & APK:** **`BLOCKED (Flutter & Android SDK not installed on workstation)`**

---

## 1. Tóm tắt Bàn giao Phase 6

Ứng dụng di động **NOVA AIoT** ([apps/mobile/README.md](../../apps/mobile/README.md)) đã được xây dựng đầy đủ theo kiến trúc Option B của dự án:
- Giao tiếp độc quyền với **Java 21 + Spring Boot Business Backend** qua REST `/api/v1/*` và WebSocket `/ws/client`.
- **Không** gọi trực tiếp Python AI Engine và **không** publish trực tiếp tới Mosquitto MQTT Broker (mọi lệnh IoT đều đi qua Java backend kèm `X-Idempotency-Key` và JWT).
- Toàn bộ cấu hình endpoint truyền qua `--dart-define=API_BASE_URL=...` (không hardcode secrets).
- Bảo mật lưu trữ token trên thiết bị bằng `flutter_secure_storage` (EncryptedSharedPreferences / Android Keystore), tự động xoay vòng refresh token khi gặp HTTP `401` và ánh xạ chuẩn **RFC 9457 Problem Details** (`application/problem+json`).

---

## 2. Đối chiếu Hợp đồng với Backend Java Thực tế

Toàn bộ DTO, header và đường dẫn trong [nova_models.dart](../../apps/mobile/lib/core/api/nova_models.dart), [nova_api_client.dart](../../apps/mobile/lib/core/api/nova_api_client.dart) và [ws_client_provider.dart](../../apps/mobile/lib/core/realtime/ws_client_provider.dart) được đối chiếu 100% với [public-api.v1.yaml](../../packages/api-contracts/public-api.v1.yaml) và các controller thực tế của Java Backend:

| Miền nghiệp vụ | Endpoint Backend Java | Trạng thái tích hợp Mobile |
| :--- | :--- | :--- |
| **Auth & Session** | `POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`, `POST /api/v1/auth/logout`, `GET /api/v1/users/me` | Đã nối đầy đủ trong [auth_provider.dart](../../apps/mobile/lib/core/auth/auth_provider.dart) + interceptor tự refresh 401 |
| **Robot Management** | `GET /api/v1/robots`, `GET /api/v1/robots/{id}`, `POST /api/v1/robots/pairing-tokens`, `POST /api/v1/robots/provision`, `PATCH /api/v1/robots/{id}/settings`, `GET /api/v1/robots/{id}/events` | Đã nối đầy đủ trong [robot_screen.dart](../../apps/mobile/lib/features/robot/robot_screen.dart) (kèm QR scanner & BLE adapter readiness) |
| **IoT Devices** | `GET /api/v1/devices`, `POST /api/v1/devices`, `GET /api/v1/devices/{id}`, `POST /api/v1/devices/{id}/commands` (`X-Idempotency-Key`), `GET /api/v1/devices/{id}/commands/{cmdId}` | Đã nối đầy đủ trong [iot_screen.dart](../../apps/mobile/lib/features/iot/iot_screen.dart) |
| **Chat & Voice Phase A** | `GET /api/v1/conversations`, `POST /api/v1/conversations`, `GET /api/v1/conversations/{id}/messages`, `POST /api/v1/conversations/{id}/messages`, `POST /api/v1/conversations/{id}/voice-turn` | Đã nối đầy đủ trong [chat_screen.dart](../../apps/mobile/lib/features/chat/chat_screen.dart) (WAV 16 kHz mono PTT + `just_audio` TTS playback + thẻ kết quả Tool Call) |
| **Realtime Events** | `WS /ws/client` (`Authorization: Bearer <jwt>` trên Android, fallback `?token=` trên web) — đối chiếu [ClientWebSocketHandler.java](../../apps/backend/src/main/java/com/nova/realtime/ClientWebSocketHandler.java) | Đã nối trong [ws_client_provider.dart](../../apps/mobile/lib/core/realtime/ws_client_provider.dart) với exponential backoff `1s -> 30s` và thông báo cục bộ |
| **Learning & Reminders** | Chuẩn bị sẵn theo schema `/api/v1/learning/pomodoros` & `/api/v1/learning/reminders` (Phase 7/8) | Chạy Pomodoro + Reminders cục bộ kèm [local_notification_service.dart](../../apps/mobile/lib/core/notifications/local_notification_service.dart) |

---

## 3. Danh mục Tệp đã Triển khai (`35` tệp trong `apps/mobile/`)

### 3.1. Cấu hình Dự án & Android (`9` tệp)
- [pubspec.yaml](../../apps/mobile/pubspec.yaml) — Dart SDK `>=3.4.0 <4.0.0`, `flutter_riverpod`, `dio`, `go_router`, `flutter_secure_storage`, `web_socket_channel`, `record`, `just_audio`, `flutter_local_notifications`, `flutter_blue_plus`, `mobile_scanner`, `intl`, `path_provider`, `uuid`, `flutter_lints`.
- [analysis_options.yaml](../../apps/mobile/analysis_options.yaml) — strict-casts, strict-inference, strict-raw-types và bộ lint rules nghiêm ngặt.
- [README.md](../../apps/mobile/README.md) — hướng dẫn cấu hình `--dart-define=API_BASE_URL`, bảng quyền Android và lệnh build/test.
- [AndroidManifest.xml](../../apps/mobile/android/app/src/main/AndroidManifest.xml) — khai báo tường minh `INTERNET`, `ACCESS_NETWORK_STATE`, `RECORD_AUDIO`, `CAMERA` (`required="false"`), `BLUETOOTH_SCAN` (`neverForLocation`), `BLUETOOTH_CONNECT`, `POST_NOTIFICATIONS`, và biến `${allowCleartextTraffic}` chỉ mở cho bản `debug` LAN.
- [android/app/build.gradle.kts](../../apps/mobile/android/app/build.gradle.kts), [android/settings.gradle.kts](../../apps/mobile/android/settings.gradle.kts), [android/build.gradle.kts](../../apps/mobile/android/build.gradle.kts), [android/gradle.properties](../../apps/mobile/android/gradle.properties), [MainActivity.kt](../../apps/mobile/android/app/src/main/kotlin/com/nova/mobile/MainActivity.kt).

### 3.2. Entrypoint & Core Layer (`11` tệp)
- [lib/main.dart](../../apps/mobile/lib/main.dart), [lib/app.dart](../../apps/mobile/lib/app.dart)
- [lib/core/config/app_config.dart](../../apps/mobile/lib/core/config/app_config.dart)
- [lib/core/theme/nova_theme.dart](../../apps/mobile/lib/core/theme/nova_theme.dart) (Light & Dark theme khớp bảng màu NOVA Cyan/Indigo của Web Console)
- [lib/core/api/nova_models.dart](../../apps/mobile/lib/core/api/nova_models.dart)
- [lib/core/api/nova_api_client.dart](../../apps/mobile/lib/core/api/nova_api_client.dart)
- [lib/core/auth/token_storage.dart](../../apps/mobile/lib/core/auth/token_storage.dart)
- [lib/core/auth/auth_provider.dart](../../apps/mobile/lib/core/auth/auth_provider.dart)
- [lib/core/realtime/ws_client_provider.dart](../../apps/mobile/lib/core/realtime/ws_client_provider.dart)
- [lib/core/notifications/local_notification_service.dart](../../apps/mobile/lib/core/notifications/local_notification_service.dart)
- [lib/core/router/app_router.dart](../../apps/mobile/lib/core/router/app_router.dart)

### 3.3. Shared Widgets & Feature Screens (`12` tệp)
- [lib/shared/widgets/nova_face_widget.dart](../../apps/mobile/lib/shared/widgets/nova_face_widget.dart) — `CustomPainter` vẽ đủ 9 biểu cảm (`IDLE`, `LISTENING`, `THINKING`, `SPEAKING`, `HAPPY`, `SAD`, `SURPRISED`, `SLEEPING`, `ERROR`) + huy hiệu quyền riêng tư `MIC` / `CAM`.
- [lib/shared/widgets/qr_scanner_sheet.dart](../../apps/mobile/lib/shared/widgets/qr_scanner_sheet.dart) — modal quét mã QR pairing.
- [lib/features/splash/splash_screen.dart](../../apps/mobile/lib/features/splash/splash_screen.dart) & [lib/features/onboarding/onboarding_screen.dart](../../apps/mobile/lib/features/onboarding/onboarding_screen.dart)
- [lib/features/auth/login_screen.dart](../../apps/mobile/lib/features/auth/login_screen.dart) & [lib/features/auth/register_screen.dart](../../apps/mobile/lib/features/auth/register_screen.dart)
- [lib/features/dashboard/dashboard_screen.dart](../../apps/mobile/lib/features/dashboard/dashboard_screen.dart)
- [lib/features/robot/robot_screen.dart](../../apps/mobile/lib/features/robot/robot_screen.dart)
- [lib/features/chat/chat_screen.dart](../../apps/mobile/lib/features/chat/chat_screen.dart)
- [lib/features/iot/iot_screen.dart](../../apps/mobile/lib/features/iot/iot_screen.dart)
- [lib/features/learning/learning_screen.dart](../../apps/mobile/lib/features/learning/learning_screen.dart)
- [lib/features/profile/profile_screen.dart](../../apps/mobile/lib/features/profile/profile_screen.dart)

### 3.4. Automated Test Suite (`3` tệp)
- [test/api_client_test.dart](../../apps/mobile/test/api_client_test.dart) — kiểm thử parser RFC 9457 Problem Details, tiêm header `Authorization`, tự động refresh JWT khi gặp `401`, header `X-Idempotency-Key`, và JSON roundtrip cho toàn bộ DTO chính.
- [test/nova_face_widget_test.dart](../../apps/mobile/test/nova_face_widget_test.dart) — kiểm thử render đủ 9 biểu cảm NOVA, mapping chuỗi backend không phân biệt hoa/thường và hiển thị/ẩn huy hiệu `MIC`/`CAM`.
- [test/auth_and_router_test.dart](../../apps/mobile/test/auth_and_router_test.dart) — kiểm thử route guard `evaluateAuthRedirect` cho trạng thái loading/onboarding/unauthenticated/authenticated và validation form đăng nhập.

---

## 4. Ma trận Kiểm chứng & Ghi nhận Trung thực về Môi trường SDK

| Hạng mục kiểm chứng | Trạng thái | Bằng chứng quan sát thực tế |
| :--- | :--- | :--- |
| **Kiểm tra cấu trúc & đồ thị import Dart** | **PASSED** *(Static Python Check)* | `26` tệp `.dart`, `0` local import thiếu, `0` package import chưa khai báo trong `pubspec.yaml` (`18` dependencies hợp lệ) |
| **Phase 0 Repo Validator** ([validate_phase0.py](../../scripts/validate_phase0.py)) | **PASSED** | `0` lỗi broken link, `0` lỗi secret scan, `apps/mobile/.gitkeep` được bảo toàn |
| **`flutter pub get` & `flutter analyze`** | **`BLOCKED`** | **Flutter & Android SDK not installed on workstation** (`flutter=None`, `dart=None` trên `PATH`) |
| **`flutter test`** | **`BLOCKED`** | **Flutter & Android SDK not installed on workstation** — chưa thể thực thi 3 bộ test Dart tại máy hiện tại |
| **`flutter build apk` (Debug / Release)** | **`BLOCKED`** | **Flutter & Android SDK not installed on workstation** (`adb=None`, không có Android SDK / Gradle Flutter plugin) |

---

## 5. Hướng dẫn Mở khóa Kiểm chứng trên Máy có Flutter & Android SDK

Khi chuyển sang máy trạm hoặc runner CI đã cài đặt Flutter (`>=3.24`) và Android SDK (API 35):

```bash
cd apps/mobile
flutter pub get
flutter analyze
flutter test
flutter build apk --debug --dart-define=API_BASE_URL=http://10.0.2.2:8080/api/v1
```
