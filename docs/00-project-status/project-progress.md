# Project Progress Tracker — NOVA AIoT

> **Nghiệm thu 2026-12-13. HOLD v1.0.** Java 13/13, AI mock 28 pass và 3 skip, Flutter 23/23, firmware/simulator host 33/33. Web build đạt, Vitest lần đầu 29/30 do timeout, chạy lại 30/30. Learning live qua tài liệu text, citation, isolation, flashcard và analytics với AI mock. Quiz live trả HTTP 400 do lệch hợp đồng Java ↔ Python. COM11 đọc diag thấy Wi-Fi lên và WS ngắt. Xem [hồ sơ nghiệm thu](../audit/final-acceptance/README.md).

> Checkpoint 2026-12-13 — Phase 9, Git HEAD 63cec23. Backend 13/13 Testcontainers, Web 30/30 và build đạt. Edge headless đã tải GLB và render biểu cảm HAPPY với API giả lập. Flutter 3.50.3, Dart 3.14.3, analyze sạch, 23/23 test và APK debug đã build, chữ ký v2 hợp lệ. Đã qua onboarding, xác thực với Java backend, mở Dashboard và kết nối realtime trên AVD Android 35. AI Engine 28 passed, 3 skipped. ESP-IDF build 1.069.552 byte, 33 host tests đạt. Compose production đã build 4 image và qua HTTPS/WSS và MQTT/TLS cục bộ. Người dùng yêu cầu giữ nguyên firmware COM11.

> Kiểm tra bổ sung. Lịch sử telemetry đã có trên Web, 13/13 Testcontainers và 30/30 Vitest đạt. Robot mô phỏng đã qua pairing, heartbeat, sự kiện client, lệnh chỉnh âm lượng và ACK qua WSS trên stack Compose riêng.

> **Cập nhật lần cuối:** 2026-12-14
> Checkpoint 2026-12-14: ESP32-S3 (`COM11`) đạt `wifi=1 provisioned=1 ws=1` (`ONLINE` trên Web) cùng `OV3660` + `esp-who` (`face_scan`, `see describe`, `vision-analyze`); ESP32-WROOM-32 (`192.168.137.166`) kết nối thật Đèn (`GPIO 27`) & Quạt (`GPIO 26`) qua `scripts/esp_http_bridge.py` (`ONLINE`, `ACKNOWLEDGED`). Web & Backend bổ sung rename/delete robot, delete conversation, IoT CRUD, thanh cuộn & lọc (`RobotAndSecurityIntegrationTest` `4/4`, `ConversationAndAiToolIntegrationTest` `4/4`, `vitest` `33/33`, `tsc` `0` lỗi).
> Checkpoint 2026-12-11: Đã flash COM11, boot và chạy loopback. Sau khi lưu địa chỉ backend LAN mới và reset, UART xác nhận wifi=1 và ws=1. Backend 13/13, Web 30/30 (tuần tự). NOVA v1.0 chưa đạt release gate.

---

## Bảng theo dõi Tiến độ Toàn Vòng đời Dự án

| Pha | Tên Pha | Trạng thái | Tỷ lệ | Gate Review |
| :---: | :--- | :--- | :---: | :--- |
| **Phase 0** | Architecture, Documentation and Contracts | **Completed (Conditional Approval)** | 100% | Architecture Review Gate *(Approved)* |
| **Phase 1** | Hardware Verification & Development Environment | **Completed (Approved)** | 100% | Hardware & Env Gate *(Passed — Docker, JDK 21, ESP-IDF v5.4.4, Flutter 3.50.3 & ngoại vi `COM11` đã xác minh)* |
| **Phase 2** | Java Backend Foundation & Device Simulator | **Completed (Approved)** | 100% | Core Backend & MQTT Gate *(Approved)* |
| **Phase 3** | Python AI Engine & Voice MVP (Phase A) | **Completed (Mock Integration Verified)** | 100% | Voice MVP Simulator Gate *(Approved)* |
| **Phase 3.1** | Real AI Provider Integration, Hardening & Eval | **Completed (Conditional Approval + M4.0 Closed)** | 100% | Real AI Voice Gate *(Approved)* |
| **Phase 4** | ESP32 Robot Integration | **IN_PROGRESS** *(Audio/WS/LCD/OV3660+ESP-WHO verified trên `COM11`; còn soak test)* | ~85% | Wi-Fi + WSS `ONLINE`, voice, ST7789, OV3660 `face_scan` & `see` đã chạy trên `COM11`; chờ soak test & chốt Gate. |
| **Phase 5** | Web Application (React + Vite + TS) | **DONE (Compile/Test/Build Verified)** | 100% | **Web Dashboard Gate *(Passed — `33/33` Vitest, `0` tsc errors; hoàn thiện Robots/IoT/Chat CRUD & scrollbars)*** |
| **Phase 6** | NOVA Mobile App | IN_PROGRESS | 23/23 Flutter tests | APK debug, chữ ký v2 và tích hợp Auth/Dashboard/WS trên AVD Android 35 đạt |
| **Phase 7** | AIoT Smart Hub & Automation Rules | **DONE (Backend + Web + ESP32-WROOM-32 Bridge Verified)** *(Telemetry Charts & MQTT/TLS production chưa bật)* | 100% *(Phạm vi Phase 7 + cầu nối Đèn/Quạt ESP32 thật)* | **Smart Hub Integration Gate *(Passed: Java `11/11`, Vitest `33/33`, ESP32-WROOM-32 `GPIO 27/26` `ACKNOWLEDGED`)*** |
| **Phase 8** | Learning, RAG, Vision, Memory & Voice Phase B | Nghiệm thu một phần | Xem ma trận audit | Text RAG và Flashcards live với AI mock đạt. Quiz live HTTP 400. Voice Phase B chờ P4-06. |
| **Phase 9** | Digital Twin, OTA và vận hành | IN_PROGRESS | — | [phase-9-progress-report.md](./phase-9-progress-report.md) |

---

## Nhật ký Cột mốc (Milestones)
- **2026-12-01 (Phase 0 & 1):** Hoàn thành bộ thiết kế, sửa 5 lỗi bảo mật/vận hành ở hạ tầng Mosquitto/PostgreSQL/Validator, xác minh Read-Only `ESP32-S3` trên `COM11`.
- **2026-12-01 (Phase 2 — Hoàn thành M2.0–M2.8):**
  - Sử dụng JDK 21 (`JBR-21.0.5`) tích hợp sẵn trong IntelliJ IDEA + tạo Maven Wrapper (`mvnw.cmd`) trên Spring Boot `4.1.0` BOM.
  - Khởi chạy và kiểm chứng bảo mật thực tế `nova-postgres` (`pgvector:pg16`, cổng `5433`) và `nova-mosquitto` (`2.1.4`, cổng `1883`), bao gồm kiểm chứng password chứa dấu nháy đơn `'`, phân tách quyền DB và ACL Mosquitto 2 chiều.
  - Triển khai Java Modular Monolith (`common`, `audit`, `security`, `user`, `auth`, `robot`, `realtime`, `iot`, `integration.mqtt`), Flyway `V1` & `V2`, RFC 9457 `ProblemDetail`, pass **4/4 Testcontainers Integration Tests** (`mvnw test`).
  - Triển khai & kiểm chứng `Robot Simulator` + `IoT Simulator` (**8/8 `pytest`**) và chạy thông suốt kịch bản **E2E 21 bước thực tế** (`tests/e2e_phase2.py`).
- **2026-12-01 (Phase 3 — Partially Complete, Pending Phase 3 Review Gate):**
  - Đồng bộ OpenAPI 3.1 (`internal-ai-api.v1.yaml` & `public-api.v1.yaml`, pass `openapi-spec-validator`) và tách biệt venv `apps/ai-engine/.venv` (Python 3.13.5).
  - Triển khai Python AI Engine (`FastAPI`, `Mock` + `Gemini`/`OpenAI` + `faster-whisper` CPU INT8 adapters, HS256 `X-Internal-Auth`, RFC 9457, `AudioProcessor`, `TurnOrchestrator`, **8/8 `pytest`**).
  - Triển khai Java `Flyway V3` (`core.conversations`, `core.messages`), `com.nova.integration.ai`, `com.nova.conversation`, và cổng bảo vệ `AiToolExecutionGateway` (**5/5 Testcontainers Suites PASSED**).
  - Chạy thông suốt **E2E 27 bước Phase 3** (`tests/e2e_phase3.py`) + **Hồi quy 21 bước Phase 2** (`tests/e2e_phase2.py`) ở chế độ Mock (`Text p50=59.5ms`, `Voice Phase A p50=95.7ms`). Real Cloud/Local AI Providers giữ trạng thái *Blocked* do chưa có API key / chưa bật tải model.
  - Chi tiết: [phase-3-completion-report.md](./phase-3-completion-report.md).
- **2026-12-01 (Phase 3.1 — Complete, Real Hybrid AI Verified):**
  - Tải & kiểm chứng `Systran/faster-whisper-tiny` (`74.58 MB`, MIT) và `rhasspy/piper-voices` `vi_VN-vais1000-medium` (`63.2 MB`, CC BY 4.0) trên Python `3.13.5`, tắt lại `ALLOW_INFERENCE_MODEL_DOWNLOAD=false`.
  - Kích hoạt thành công `gemini-3.5-flash-lite` (Free Tier + Native Tool Calling; `gemini-2.5-flash` cũ trả `404`), đạt **98.18% Intent Accuracy (`54/55`)**, **100% Tool Selection**, **100% Argument Accuracy**, `0` lỗi bảo mật trên bộ 55 ca tiếng Việt.
  - Chạy thông suốt **Real Hybrid Voice E2E** (`tests/e2e_real_voice_phase3_1.py` + `scripts/run-voice-demo.ps1`) và benchmark thật (`5+5` lượt warm: Text `p50=1591.9ms`, Voice `p50=4448.9ms`, cả cây tiến trình Python `434.23 MB`).
  - Chi tiết: [phase-3.1-completion-report.md](./phase-3.1-completion-report.md).
- **2026-12-01 (Phase 4 — Gate 4A Passed & Phần cứng Audio/Voice API ban đầu):**
  - Đóng điều kiện M4.0: xác minh xoay khóa `GEMINI_API_KEY`, chạy tập đánh giá tiếng Việt độc lập `20/20` (`100%` Intent/Tool/Args/Clarification, `0` lỗi bảo mật) trên `gemini-3.5-flash-lite`.
  - Xác minh Read-Only phần cứng `ESP32-S3` trên `COM11` (`16MB Quad Flash`, `8MB Octal PSRAM`, `Secure Boot=Disabled`, `Flash Encryption=Disabled`, `VDD_SPI_FORCE=1 (3.3V)` đảm bảo `GPIO45` an toàn).
  - Sao lưu 16MB Flash gốc Xiaozhi (`16,777,216 bytes`, SHA-256 `38EB5693DFB8B1422984BA616C8D9EE3097C18D313E5DB4129F23386C8011867`), flash build Phase 4A lên `COM11` (`nova_robot` `eed9e93-dirty`), xác minh thực tế boot, loa MAX98357A (`tone`), micro INMP441 (`mic 2000` thu `32000` mẫu / `31998` nonzero trên `COM11`), và thêm `POST /api/v1/robots/voice-turn` (`X-Device-Token`).
- **2026-12-11 (Phase 4 — Wave 1–4 Software Integration, Non-Destructive Verification, Awaiting Flash Authorization):**
  - Checkpoint Git cục bộ `4b0c0f3` (`main`, chưa push); xác minh `nova-postgres` (:5433) & `nova-mosquitto` (:1883) healthy; kiểm tra health runtime tạm thời `:8000/internal/v1/health` (`200`, `mode:hybrid`, `gemini-3.5-flash-lite`, `faster-whisper:tiny`, `piper:vi_VN-vais1000-medium`) và `:8080/actuator/health` (`200`), sau đó dừng sạch.
  - Đọc manh mối read-only từ bản backup Xiaozhi (`bread-compact-wifi-s3cam`: `ST7789` + `SPI3_HOST`, `OV3660`/`OV2640`/`OV5640`, `iot_button_new_gpio_device`) và `COM11` (`diag`, `mic 2000`, `0` thao tác flash/erase).
  - Triển khai & kiểm chứng biên dịch/host cho các module mới: WebSocket RFC 6455 client (`firmware/robot/components/protocol/`) + test `robotWebSocketAuthHeartbeatAndCommandAckFlow` (`RobotAndSecurityIntegrationTest` `2/2` pass), Engine 9 biểu cảm + RGB565 renderer (`emotion/`), driver ST7789 có cờ bảo vệ (`display/`, `CONFIG_NOVA_LCD_ENABLE_ST7789=n`), driver camera OV3660 single-shot có cờ bảo vệ (`camera/`, `CONFIG_NOVA_CAMERA_VERIFIED=n`), nút PTT chống dội 30ms & bảo vệ `GPIO0` (`input/`, `CONFIG_NOVA_PTT_GPIO_VERIFIED=n`), và tích hợp đầy đủ trong `app_main.c` + `Kconfig.projbuild`.
  - Chạy toàn bộ cổng kiểm tra không phá hủy `scripts/validate-phase4.ps1`: **Exit 0** (`validate_phase0.py` `0` lỗi, OpenAPI 3.1 `OK`, Simulators `9/9`, Java Testcontainers `8/8`, AI Engine `13 passed / 3 skipped`, ESP-IDF v5.4.4 build `nova_robot.bin = 987,712 bytes` / `76%` trống `ota_0`, Firmware host tests `14/14`, Git secret hygiene sạch).
  - **Trạng thái phần cứng:** Bản build mới (`987,712 bytes`) **CHƯA ĐƯỢC FLASH** lên `COM11`. Dừng chờ lệnh cấp phép Flash & nghiệm thu vật lý (`wifi` -> `pair` -> `talk`/`loopback` -> WS -> LCD/Camera/PTT). Chi tiết: [phase-4-completion-report.md](./phase-4-completion-report.md) và [phase-4-master-plan.md](./phase-4-master-plan.md).
- **2026-12-11 (Phase 5 — DONE, Compile/Test/Build Verified — NOVA Studio Web):**
  - **Backend CORS & Hygiene:** Cập nhật [SecurityConfig.java](../../apps/backend/src/main/java/com/nova/security/SecurityConfig.java) (bean `CorsConfigurationSource` cho `http://localhost:5173`, `http://127.0.0.1:5173`, `http://localhost:4173`, `http://127.0.0.1:4173`, `allowCredentials=false`, header `Authorization, Content-Type, X-Idempotency-Key, X-Device-Token, X-Request-Id`), bổ sung test `corsPreflightPermitsViteDevOrigin()` tại [AuthIntegrationTest.java](../../apps/backend/src/test/java/com/nova/auth/AuthIntegrationTest.java), và cập nhật [.gitignore](../../.gitignore). Kết quả `.\mvnw.cmd test` với Testcontainers: **`9/9` PASSED** (`0` failures, `0` errors).
  - **NOVA Studio Web (`apps/web`):** Triển khai đầy đủ pure Vite SPA (React 18 + Vite 6 + TypeScript 5.7 + Tailwind CSS 3.4 + TanStack Query 5 + React Hook Form + Zod) tuân thủ Option B: Auth JWT + single-flight refresh, RFC 9457 `ProblemDetail`, `/ws/client` realtime sync, Landing/Login/Register/Dashboard/Robots/Chat (Text + Push-to-Talk 16 kHz WAV Voice Phase A + guardrail badges)/IoT (`PENDING_ACK` -> ACK)/Settings, và `NovaFace` 9 biểu cảm.
  - **Kiểm chứng Frontend:** `npm run typecheck` (`tsc --noEmit`: **`0` errors**), `npm test` (`vitest run`: **`12/12` Vitest** qua 3 file test, `0` failed, `0` warnings), `npm run build` (`vite build`: `1666` modules, bundle **`432.32 kB`** JS / `127.24 kB` gzip, `24.43 kB` CSS).
  - Chi tiết: [phase-5-completion-report.md](./phase-5-completion-report.md).
- **2026-12-11 (Phase 6 — IMPLEMENTED / BLOCKED — NOVA Mobile Application):**
  - **Mã nguồn & Cấu hình (`apps/mobile/`):** Triển khai đầy đủ `35` tệp (gồm `9` tệp dự án/Android với Kotlin Gradle + `AndroidManifest.xml`, `11` tệp Core layer với `pubspec.yaml` + Riverpod + Dio Bearer/401 coalesced refresh + RFC 9457 `ProblemDetailsException` + `FlutterSecureStorage` + `/ws/client` + GoRouter 6-tab shell + local notifications, `12` tệp shared widgets & 10 feature screens gồm `NovaFaceWidget` 9 biểu cảm + QR pairing + Chat/WAV 16kHz PTT + IoT commands với `X-Idempotency-Key` + Pomodoro/Reminders cục bộ, và `3` tệp test tự động).
  - **Kiểm chứng & Ghi nhận Blocker:** Static Dart import & `pubspec.yaml` check **PASSED** (`26` `.dart` files, `0` missing local imports, `0` undeclared package imports); `validate_phase0.py` **PASSED** (`0` errors). Các bước `flutter pub get`, `flutter analyze`, `flutter test`, và `flutter build apk` giữ trạng thái **`BLOCKED`** vì **Flutter & Android SDK not installed on workstation** (`flutter`, `dart`, `adb` không có trong `PATH`).
  - Chi tiết: [phase-6-completion-report.md](./phase-6-completion-report.md) và [apps/mobile/README.md](../../apps/mobile/README.md).

- **2026-12-11 (Phase 7 — DONE, Backend + Web Integration Verified — AIoT Smart Hub, Scenes, Automations, Reminders & Pomodoro):**
  - **Backend (`apps/backend`, `apps/ai-engine`):** Flyway `V4` (schema `core`: `rooms`, `scenes`, `automation_rules`, `automation_runs`, `reminders`, `pomodoro_sessions`), REST `/api/v1/rooms|scenes|automations|reminders|pomodoro/*`, cooldown + anti-loop guard, 4 AI tool mới qua `AiToolExecutionGateway`. Kết quả: Java Testcontainers **`11/11`**, AI Engine pytest **`15 passed / 3 skipped`**, OpenAPI 3.1 **`OK`**.
  - **Firmware nodes (`firmware/iot-nodes`):** template `smart-light` + `env-sensor` + `shared/nova_iot_mqtt` (low-voltage), host pytest **`7 passed`** (chưa build ESP-IDF / chưa flash).
  - **Web (`apps/web`):** typed API clients `src/api/smartHubApi.ts`, trang Smart Home Hub (Rooms/Scenes/Automations), Reminders, Study Timer (Pomodoro đồng bộ trạng thái backend); `npm run typecheck` **`0` errors**, `npm test` **`23/23` Vitest** (11 test mới), `npm run build` bundle **`470.16 kB`** JS.
  - **Chưa thực hiện (giữ trung thực):** Telemetry Charts, kích hoạt MQTT/TLS, live Docker E2E, node IoT vật lý. Phase 4 vật lý và Phase 6 Flutter SDK vẫn `BLOCKED`.
  - Chi tiết: [phase-7-completion-report.md](./phase-7-completion-report.md).
- **2026-12-11 (Phase 8 — IN_PROGRESS, Backend + AI Engine Integration Verified — RAG, Consented Memory, Vision/OCR & AI Learning):**
  - **Python AI Engine (`apps/ai-engine`):** Triển khai 7 endpoint `/internal/v1/{rag,vision,learning}/*` (cách ly `tenantId`, phòng thủ prompt injection, kiểm tra magic-byte/4 MB ảnh, Tutor/Quiz strict Pydantic validation/Flashcards) cùng Alembic migration `0001_phase8_ai_rag_chunks.py` cho schema `ai` (`ai.document_chunks` `vector(64)`). Kết quả: **`28 passed, 3 skipped, 0 failed`** và `internal-ai-api.v1.yaml` **`OK`**.
  - **Java Backend (`apps/backend`):** Triển khai Flyway `V5__phase8_knowledge_memory_learning.sql` (schema `core`), `KnowledgeController`, `MemoryController` (ép buộc `consentGranted=true`), `VisionController`, `LearningPhase8Controller` (Tutor, Quizzes + server grading, Flashcards SM-2, Learning Analytics), mở rộng `AiEngineClient` & `public-api.v1.yaml`. Kết quả: Java Testcontainers **`12 run, 0 failures, 0 errors, 0 skipped`** (`BUILD SUCCESS`) và `public-api.v1.yaml` **`OK`**.
  - **Web UI (`apps/web`):** Bổ sung `learningApi.ts`, `/app/knowledge` (`KnowledgePage`: RAG Q&A kèm trích dẫn, Consented Memory + checkbox đồng thuận, Vision/OCR upload), và `/app/learning` (`LearningHubPage`: Analytics số liệu DB thật, AI Tutor, Quiz chấm điểm server, Flashcards SM-2). Kết quả: `tsc --noEmit` **`0` errors**, Vitest **`28/28`**, Vite bundle **`497.30 kB`**.
  - **Giữ trung thực:** Voice Phase B (`P8-03`) giữ `BLOCKED` do chờ benchmark vật lý `P4-06`.
  - Chi tiết: [phase-8-completion-report.md](./phase-8-completion-report.md).

- **2026-12-11:** Phase 9 đang triển khai. Đã flash COM11, boot và chạy loopback. Sau khi lưu địa chỉ backend LAN mới và reset, UART xác nhận wifi=1 và ws=1. Backend 13/13, Web 30/30 (tuần tự). NOVA v1.0 chưa đạt release gate. [phase-9-progress-report.md](./phase-9-progress-report.md)
- **2026-12-14 (Cập nhật thực tế Phase 4, 5, 7):**
  - **Robot ESP32-S3 (`COM11`):** Tích hợp `espressif/esp-who` (`esp32-camera`, `esp-dl`, `human_face_detect`), kiểm chứng `OV3660` (`face_scan`, `see describe`, `POST /api/v1/robots/vision-analyze`), ghép nối và duy trì `wifi=1 provisioned=1 ws=1` (`ONLINE` trên Web).
  - **IoT ESP32-WROOM-32 (`192.168.137.166`):** Triển khai [esp_http_bridge.py](../../scripts/esp_http_bridge.py) & [run-esp-http-bridge.ps1](../../scripts/run-esp-http-bridge.ps1) nối Đèn (`GPIO 27`) và Quạt (`GPIO 26`) vào Mosquitto (`127.0.0.1:1883`), xác nhận bật/tắt thật (`ONLINE`, `ACKNOWLEDGED`).
  - **Java Backend & NOVA Studio Web:** Bổ sung dọn trạng thái `ONLINE` cũ khi khởi động + watchdog 90s (`RobotService`), API `PATCH/DELETE /api/v1/robots/{robotId}`, `PATCH/DELETE /api/v1/devices/{deviceId}`, `DELETE /api/v1/conversations/{conversationId}`; nâng cấp trang Robots, IoT và Chat (thanh kéo độc lập, tìm kiếm, preset, xóa hội thoại). Kiểm chứng `RobotAndSecurityIntegrationTest` `4/4`, `ConversationAndAiToolIntegrationTest` `4/4`, `tsc` `0` lỗi, `vitest` `33/33` passed.
