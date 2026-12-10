# NOVA AIoT — Master Execution Plan & Persistent Task Ledger (Phase 4 -> Phase 9 -> v1.0)

> **Cập nhật lần cuối:** 2026-12-11  
> **Phạm vi:** Điều phối triển khai liên pha từ **Phase 4 (Pre-Flash Checkpoint)** tới **Phase 9 & NOVA v1.0 Release**, bảo toàn tuyệt đối kiến trúc **Option B** quy định tại [AGENTS.md](../../AGENTS.md).  
> **Trạng thái hiện tại:** Phase 4 ở trạng thái **`PARTIALLY_COMPLETE / BLOCKED (Pre-Flash Gate — Physical Acceptance Pending)`** với toàn bộ phần mềm/build/host C tests đạt **`COMPILE_VERIFIED`** & **`HOST_TEST_VERIFIED`** và đã sẵn sàng checkpoint push; **Phase 5 (NOVA Studio Web)** là pha triển khai kế tiếp.

---

## 1. Kiến trúc Bất biến (Option B Guardrails)

Mọi hạng mục trong lộ trình Phase 4 -> Phase 9 bắt buộc tuân thủ các ranh giới sau:

| Lớp / Thành phần | Công nghệ Chuẩn (Option B) | Quyền sở hữu & Ràng buộc Bắt buộc |
| :--- | :--- | :--- |
| **Business Backend (`apps/backend`)** | Java 21 LTS + Spring Boot 4.1.x Modular Monolith (Maven Wrapper + BOM) | Độc quyền schema `core` (Flyway, `nova_core_app` / `nova_core_migrator`), Auth JWT+RBAC, MQTT publish/ACK, 5-step AI Tool Guardrails, Audit Logs, RFC 9457 `ProblemDetail`, REST `/api/v1/...` & WSS. |
| **AI Engine (`apps/ai-engine`)** | Python + FastAPI + SQLAlchemy + Alembic | Độc quyền schema `ai` (`pgvector`, `nova_ai_app` / `nova_ai_migrator`), STT/TTS/LLM/Vision/OCR/RAG/Memory, `/internal/v1/...`, `AIProvider` abstraction (`Cloud` / `Local` / `Mock`). **Cấm** trực tiếp publish MQTT tới IoT hoặc ghi chéo schema `core`. |
| **Web Frontend (`apps/web`)** | React + Vite + TypeScript + Tailwind CSS + shadcn/ui (+ Three.js/WebGL ở Phase 9) | SPA/Dashboard kết nối duy nhất tới Java Backend (`/api/v1` & WSS). Không gọi trực tiếp AI Engine hoặc MQTT broker. |
| **Mobile App (`apps/mobile`)** | Flutter + Dart + Riverpod | Ứng dụng đồng hành đa nền tảng, kết nối Java Backend (`/api/v1` & WSS) và hỗ trợ quy trình pairing/provisioning cho Robot. |
| **Embedded Firmware (`firmware/robot`, `firmware/iot-nodes`)** | ESP32-S3-WROOM-1-N16R8-CAM + ESP-IDF v5.4.4 + C/C++ + FreeRTOS | Ngoại vi chưa đo kiểm thực tế phải giữ sau cờ `Kconfig` (`n` mặc định) và đánh dấu `TBD / Verification Required`. Không flash/erase `COM11` nếu chưa có xác nhận tường minh từ người dùng. |
| **Data & Messaging (`infrastructure/`)** | PostgreSQL + `pgvector`, Mosquitto MQTT/TLS, WebSocket (WSS) | Không đưa Kafka hoặc Kubernetes vào phạm vi MVP/v1.0. Không chạy superuser ở runtime; không commit `.env`, `.models/`, `backups/`, `firmware/robot/build/`, `node_modules/`. |

---

## 2. Quy ước Trạng thái Chuẩn hóa (Standardized Status Taxonomy)

Mọi dòng trong Sổ theo dõi Tác vụ (Persistent Task Ledger) chỉ sử dụng các mã trạng thái chuẩn hóa sau:

- **`TODO`**: Chưa bắt đầu triển khai.
- **`IN_PROGRESS`**: Đang thực hiện.
- **`IMPLEMENTED`**: Đã viết mã nguồn/tài liệu nhưng chưa qua biên dịch hoặc test xác minh.
- **`COMPILE_VERIFIED`**: Đã xác minh biên dịch / build / type-check sạch lỗi.
- **`HOST_TEST_VERIFIED`**: Đã xác minh vượt qua unit/host/C tests trên máy chủ phát triển.
- **`INTEGRATION_VERIFIED`**: Đã xác minh kiểm thử tích hợp liên module/liên dịch vụ (Testcontainers / E2E / Playwright).
- **`PHYSICAL_VERIFIED`**: Đã xác minh thực tế trên phần cứng thật (`ESP32-S3` trên `COM11` hoặc thiết bị vật lý thật).
- **`BLOCKED`**: Bị chặn bởi cổng phê duyệt phần cứng, thiếu SDK/toolchain hoặc phụ thuộc ngoài.
- **`FAILED`**: Kiểm thử hoặc build thất bại, cần sửa lỗi.
- **`DONE`**: Hoàn tất cả triển khai và mức kiểm chứng yêu cầu của hạng mục.

---

## 3. Tổng quan Phạm vi & Cổng Kiểm soát (Phase 4 -> Phase 9 -> NOVA v1.0)

| Pha | Tên Pha | Trạng thái Tổng thể | Điều kiện Môi trường Hiện tại | Cổng Review (Gate) |
| :---: | :--- | :--- | :--- | :--- |
| **Phase 4** | ESP32-S3 Physical Robot Integration | **PARTIALLY_COMPLETE / BLOCKED** *(Pre-Flash Gate — Physical Acceptance Pending)* | ESP-IDF v5.4.4 sẵn sàng; bản build `nova_robot.bin` (`987,696 bytes`) đạt `COMPILE_VERIFIED` & `HOST_TEST_VERIFIED`; chưa flash `COM11` | Gate 4A *(Passed)*; Wave 1–4 Software Gate *(Passed)*; Physical Acceptance Gate *(Blocked on Flash Auth)* |
| **Phase 5** | NOVA Studio Web (`apps/web`) | **TODO** *(Next Active Phase)* | **Node `v22.17.0` sẵn sàng**; Java Backend (`:8080`) & AI Engine (`:8000`) đã kiểm chứng E2E | Web Dashboard & Realtime WSS Gate |
| **Phase 6** | NOVA Mobile App (`apps/mobile`) | **TODO** *(SDK Blocker Noted)* | **Flutter SDK chưa cài đặt trên máy hiện tại** -> triển khai mã nguồn & test code đầy đủ (`IMPLEMENTED`), giữ trung thực trạng thái `BLOCKED` cho bước `flutter analyze`/`flutter test`/APK build tới khi cài SDK | Mobile MVP & Toolchain Gate |
| **Phase 7** | AIoT Smart Hub & Automation Rules | **TODO** | Mosquitto (`:1883`), PostgreSQL (`:5433`), Java `iot` + `iot-simulator` sẵn sàng | Smart Hub & Automation E2E Gate |
| **Phase 8** | Advanced AI: Learning, `pgvector` RAG, Vision/OCR, Memory & Voice Phase B | **TODO** | PostgreSQL `pgvector:pg16` + Python AI Engine (`faster-whisper`, `piper`, `gemini-3.5-flash-lite`) sẵn sàng | Advanced AI & RAG Recall Gate |
| **Phase 9** | 3D Enclosure (Blender 5.2), Three.js Digital Twin, OTA, CI/CD & NOVA v1.0 | **TODO** | Phụ thuộc hoàn thiện Web (Phase 5), Firmware OTA (Phase 4), AI/Learning (Phase 8) | Final Defense & NOVA v1.0 Release Gate |

---

## 4. Persistent Task Ledger (Phase 4 -> Phase 9 -> NOVA v1.0)

| Task ID | Phase | Module | Description | Priority | Dependencies | Implementation Status | Verification Status | Evidence | Blocker | Next Action |
| :--- | :---: | :--- | :--- | :---: | :--- | :--- | :--- | :--- | :--- | :--- |
| `P4-01` | Phase 4 | `firmware/robot`, `hardware` | M4.0 closure (`GEMINI_API_KEY` rotated, `20/20` held-out Vietnamese eval), `COM11` read-only chip/eFuse check (`VDD_SPI_FORCE=1`), 16MB Xiaozhi backup (`SHA-256`), Phase 4A boot + MAX98357A speaker + INMP441 mic (`32000` samples) | P0 | Phase 3.1 | `DONE` | `PHYSICAL_VERIFIED` | [phase-4-completion-report.md](./phase-4-completion-report.md); backup `16,777,216 bytes` ngoài Git; `eed9e93-dirty` trên `COM11` | None | Giữ nguyên bản backup an toàn ngoài Git |
| `P4-02` | Phase 4 | `firmware/robot/components/protocol`, `apps/backend` | RFC 6455 WebSocket client (`X-Device-Token`, `HEARTBEAT` 15s, backoff `1s->16s`, `SET_VOLUME`/`SET_BRIGHTNESS` ACK) & Backend WS Integration Test | P0 | `P4-01` | `IMPLEMENTED` | `INTEGRATION_VERIFIED` | [nova_ws_client.c](../../firmware/robot/components/protocol/nova_ws_client.c); [RobotAndSecurityIntegrationTest.java](../../apps/backend/src/test/java/com/nova/robot/RobotAndSecurityIntegrationTest.java) (`2/2`, Java suite `8/8`); strict GCC `0` warnings | Chưa xác minh runtime trên `COM11` (chờ lệnh Flash) | Nghiệm thu WS runtime sau khi được cấp phép Flash (`P4-06`) |
| `P4-03` | Phase 4 | `firmware/robot/components/emotion`, `display` | 9-emotion state engine tách rời 10-state FSM, RGB565 vector renderer + privacy badges (`mic_active`/`cam_active`), guarded ST7789 `SPI3_HOST` driver (`CONFIG_NOVA_LCD_ENABLE_ST7789=n`) | P1 | `P4-01` | `IMPLEMENTED` | `HOST_TEST_VERIFIED` | [nova_emotion.h](../../firmware/robot/components/emotion/include/nova_emotion.h); [nova_display.c](../../firmware/robot/components/display/nova_display.c); `15/15` pytest + `8` C tests (`3,882` assertions, 40-line strip parity cho 9 biểu cảm) | Chưa bật `CONFIG_NOVA_LCD_ENABLE_ST7789=y` trên phần cứng thật | Xác minh pinout/hiển thị LCD thật trên `COM11` sau khi Flash |
| `P4-04` | Phase 4 | `firmware/robot/components/camera`, `input` | Guarded OV3660 single-shot DVP PSRAM DMA driver (`CONFIG_NOVA_CAMERA_VERIFIED=n`) & debounced 30ms PTT input + `GPIO0` guard (`CONFIG_NOVA_PTT_GPIO_VERIFIED=n`) | P1 | `P4-01` | `IMPLEMENTED` | `HOST_TEST_VERIFIED` | [nova_camera.c](../../firmware/robot/components/camera/nova_camera.c); [nova_input.c](../../firmware/robot/components/input/nova_input.c); strict GCC `0` warnings; guarded build `[1073/1073]` pass trong `%TEMP%` | Chưa xác minh phần cứng thật cho OV3660 & nút PTT `GPIO0` | Bật lần lượt từng cờ `Kconfig` và đo kiểm trên `COM11` sau Flash |
| `P4-05` | Phase 4 | `firmware/robot/main`, `scripts`, `docs` | Tích hợp `app_main.c` + `Kconfig.projbuild`, ESP-IDF v5.4.4 build (`nova_robot.bin = 987,696 bytes` / `76%` free `ota_0`), cổng `validate-phase4.ps1`, Master Ledger & Checkpoint Push `origin/main` | P0 | `P4-02`, `P4-03`, `P4-04` | `DONE` | `HOST_TEST_VERIFIED` | [validate-phase4.ps1](../../scripts/validate-phase4.ps1) Exit 0; `validate_phase0.py` `0` errors; `15/15` firmware host+C tests; E2E Mock `21/21` + `27/27`; secret hygiene sạch | None (Pre-flash software gate closed) | Chuyển sang Phase 5 trong khi chờ lệnh Flash vật lý |
| `P4-06` | Phase 4 | `firmware/robot` (`COM11`) | **Pre-Flash Gate & Physical Acceptance:** Flash build mới (`0xf1230`) lên `COM11`, Wi-Fi STA + `pair`, nghe thật `talk`/`loopback`, WS runtime, thử nghiệm LCD/Camera/PTT vật lý, Physical AIoT E2E & Soak Test 2h/8–24h | P0 | `P4-05` | `TODO` | `BLOCKED` | Chưa flash `COM11` (thiết bị vẫn giữ build Phase 4A `eed9e93-dirty`) | **BLOCKED:** Chờ xác nhận cấp phép Flash từ người dùng + thông số Wi-Fi LAN + kiểm thử vật lý trực tiếp | Xin phê duyệt Flash `scripts/firmware-flash.ps1` khi người dùng sẵn sàng nghiệm thu phần cứng |
| `P5-01` | Phase 5 | `apps/web` (Scaffold) | Khởi tạo **NOVA Studio Web** bằng React + Vite + TypeScript + Tailwind CSS + shadcn/ui, cấu hình API client (`/api/v1`), RFC 9457 error handler, thiết kế token giao diện (`packages/design-tokens`) | P0 | Phase 2, Phase 3, `P4-05` | `TODO` | `TODO` | Môi trường Node `v22.17.0` đã xác nhận sẵn sàng | None | Khởi tạo workspace `apps/web` và xác minh `npm run build` |
| `P5-02` | Phase 5 | `apps/web` (Auth & Layout) | Luồng đăng nhập / đăng ký / làm mới JWT, lưu phiên an toàn, Protected Routes, App Shell (Sidebar, Topbar, Tenant/User context, Health indicator) | P0 | `P5-01` | `TODO` | `TODO` | Hợp đồng [public-api.v1.yaml](../../packages/api-contracts/public-api.v1.yaml) | None | Triển khai Auth store + Login/Register pages + unit tests |
| `P5-03` | Phase 5 | `apps/web` (IoT & Realtime WSS) | Dashboard tổng quan, CRUD thiết bị IoT, bảng điều khiển lệnh (`TURN_ON`/`TURN_OFF`/`SET_BRIGHTNESS`) kèm trạng thái ACK, kết nối WSS đồng bộ trạng thái thiết bị & Robot tức thì | P0 | `P5-02` | `TODO` | `TODO` | Hợp đồng [websocket-mqtt-protocol.md](../03-contracts/websocket-mqtt-protocol.md) | None | Triển khai WSS client + IoT Dashboard + realtime state store |
| `P5-04` | Phase 5 | `apps/web` (Chat, Voice, Robot & Pomodoro) | Giao diện Hội thoại/Chat AI (Text + Push-to-Talk Voice Phase A), quản lý Robot & sinh mã Pairing, màn hình Pomodoro Timer cơ bản, Audit Log viewer | P1 | `P5-02` | `TODO` | `TODO` | Backend `/api/v1/conversations/*`, `/api/v1/robots/*`, `/api/v1/audit-logs` | None | Triển khai các trang Chat/Voice, Robot Management, Pomodoro & Audit Logs |
| `P5-05` | Phase 5 | `apps/web`, `tests` | Kiểm chứng Phase 5: `tsc --noEmit`, `npm run build`, Vitest component/unit tests, E2E Web-to-Backend-to-Simulator (Playwright / live regression) & push checkpoint Phase 5 | P0 | `P5-03`, `P5-04` | `TODO` | `TODO` | — | None | Chạy toàn bộ test suite Phase 5, cập nhật Ledger & push |
| `P6-01` | Phase 6 | `apps/mobile` (Scaffold & Core) | Khởi tạo dự án Flutter + Dart + Riverpod (`pubspec.yaml`, routing, theme, Dio API client `/api/v1`, RFC 9457 parser, secure storage) | P1 | Phase 2, Phase 3 | `TODO` | `BLOCKED` | Chưa có code trong `apps/mobile` | **BLOCKED (Toolchain):** Flutter SDK chưa được cài đặt trên máy hiện tại | Sinh mã nguồn chuẩn Flutter/Riverpod (`IMPLEMENTED`) và ghi nhận rõ trạng thái chờ Flutter SDK để chạy `flutter analyze`/`test` |
| `P6-02` | Phase 6 | `apps/mobile` (Auth, IoT & WSS) | Màn hình đăng nhập JWT, danh sách & điều khiển thiết bị IoT qua REST + WSS realtime sync, đồng bộ trạng thái Robot | P1 | `P6-01` | `TODO` | `BLOCKED` | Hợp đồng [public-api.v1.yaml](../../packages/api-contracts/public-api.v1.yaml) | **BLOCKED (Toolchain):** Cần Flutter SDK / Android SDK để compile & widget-test | Triển khai feature modules (`auth`, `iot`, `realtime`) + unit/widget tests |
| `P6-03` | Phase 6 | `apps/mobile` (Pomodoro, Pairing & Tests) | Màn hình Pomodoro & nhắc lịch, quy trình cấp mã Pairing / hướng dẫn Wi-Fi Provisioning cho Robot, bộ widget & unit tests | P1 | `P6-02` | `TODO` | `BLOCKED` | — | **BLOCKED (Toolchain):** Chưa có Flutter SDK / Android Emulator để chạy `flutter test` & APK build | Hoàn thiện mã nguồn + tài liệu hướng dẫn build khi cài Flutter SDK |
| `P7-01` | Phase 7 | `apps/backend` (`automation`, `iot`) | Mở rộng Java Backend: Flyway migration cho bảng `automation_rules`, `automation_runs`, `telemetry_samples`; module `com.nova.automation` (Trigger -> Condition -> Action engine, guardrails & Audit Logs) | P0 | Phase 2, Phase 5 | `TODO` | `TODO` | Thiết kế [database-design.md](../03-contracts/database-design.md) & [LLD.md](../02-architecture/LLD.md) | None | Triển khai Flyway V4 + REST `/api/v1/automations` + Testcontainers tests |
| `P7-02` | Phase 7 | `firmware/iot-nodes`, `tools/iot-simulator` | Telemetry cảm biến định kỳ (nhiệt độ, độ ẩm, ánh sáng, chuyển động) theo [mqtt-telemetry.schema.json](../../packages/protocol-specs/mqtt-telemetry.schema.json), khung firmware node IoT ESP32 và nâng cấp `iot-simulator` | P1 | `P7-01` | `TODO` | `TODO` | Schema MQTT telemetry & simulator hiện có | Phần cứng IoT node vật lý ngoài simulator là tùy chọn | Nâng cấp `iot-simulator` + tạo scaffold `firmware/iot-nodes` + host tests |
| `P7-03` | Phase 7 | `infrastructure`, `apps/web`, `tests` | Kích hoạt cấu hình MQTT/TLS & kiểm chứng ACL chặt chẽ, giao diện Automation Rules & Telemetry Charts trên `apps/web`, E2E Sensor Telemetry -> Automation Rule -> IoT Command -> Audit Log | P0 | `P7-01`, `P7-02`, `P5-03` | `TODO` | `TODO` | — | None | Chạy Smart Hub E2E verification, cập nhật Ledger & push |
| `P8-01` | Phase 8 | `apps/backend` (`learning`), `apps/ai-engine` (`rag`) | Module `com.nova.learning` (Pomodoro persistence, reminders, study sessions, metadata tài liệu ở `core`) + `apps/ai-engine` schema `ai` (Alembic + `pgvector` embeddings, PDF ingestion, RAG retrieval + cascade delete `core` -> `ai`) | P0 | Phase 3.1, Phase 5 | `TODO` | `TODO` | `pgvector:pg16` đã chạy trên `:5433`; kiến trúc tách schema `core`/`ai` | None | Triển khai Alembic migration `ai`, pipeline ingestion/RAG & RAG Recall@k eval |
| `P8-02` | Phase 8 | `apps/ai-engine` (`memory`, `vision`) | Long-term Memory summarization & semantic recall theo `tenantId`/`userId`, cùng pipeline Vision/OCR single-shot (ảnh upload từ Web hoặc JPEG từ camera Robot) qua `AIProvider` abstraction | P1 | `P8-01` | `TODO` | `TODO` | `AIProvider` abstraction trong `apps/ai-engine` | Vision từ camera thật phụ thuộc xác minh OV3660 ở `P4-06` | Triển khai `memory` & `vision` endpoints nội bộ `/internal/v1/*` + pytest + Mock/Real eval |
| `P8-03` | Phase 8 | `apps/ai-engine` (`speech`), `firmware/robot` | Nâng cấp thử nghiệm **Voice Phase B** (Streaming audio, VAD, Wake Word `"NOVA ơi"`, Opus codec, Interruption) dựa trên kết quả benchmark Phase A | P2 | `P4-06`, `P8-01` | `TODO` | `BLOCKED` | Spec [ws-audio-control.schema.json](../../packages/protocol-specs/ws-audio-control.schema.json) | **BLOCKED:** Phụ thuộc benchmark Phase A vật lý trên `COM11` (`P4-06`) | Triển khai prototype streaming/VAD trên simulator & AI Engine trước khi port sang ESP32 |
| `P9-01` | Phase 9 | `hardware`, `apps/web` (3D) | Thiết kế vỏ robot 3D bằng **Blender 5.2** (xuất file `.STL` in 3D + mô hình `.GLB` tối ưu) và tích hợp **Three.js / WebGL Digital Twin** vào `apps/web` đồng bộ trạng thái FSM/9 biểu cảm thời gian thực qua WSS | P1 | `P5-03`, `P4-03` | `TODO` | `TODO` | Tài liệu [simulation-and-digital-twin.md](../05-engineering/simulation-and-digital-twin.md) | Cần đo kích thước cơ khí thực tế của bo mạch/LCD/loa trước khi chốt bản in `.STL` cuối | Xây dựng Digital Twin scene Three.js + script/asset Blender 5.2 |
| `P9-02` | Phase 9 | `firmware/robot`, `apps/backend` | Quy trình cập nhật **OTA Firmware** an toàn (`ota_0`/`ota_1`, kiểm tra SHA-256 & rollback tự động) quản lý từ Java Backend và hiển thị trạng thái trên `apps/web` | P1 | `P4-06`, `P5-04` | `TODO` | `BLOCKED` | Bảng phân vùng `ota_0`/`ota_1` đã có sẵn trên `firmware/robot` (`76%` free `ota_0`) | **BLOCKED:** Xác minh OTA thực tế cần thiết bị `COM11` đã qua cổng Flash (`P4-06`) | Thiết kế & triển khai API metadata OTA + kiểm thử host trước khi thử vật lý |
| `P9-03` | Phase 9 | `.github/workflows`, `tools/benchmark`, `docs` | Thiết lập **CI/CD** (GitHub Actions cho Java Testcontainers, Python pytest, Web build/test, Firmware host+C tests, `validate_phase0.py`), bộ benchmark hiệu năng/RAM/latency & hoàn thiện tài liệu bảo vệ **NOVA v1.0** | P0 | Phase 5–9 | `TODO` | `TODO` | `scripts/validate-phase4.ps1`, [testing-strategy.md](../05-engineering/testing-strategy.md) | None | Tạo workflow CI, tổng hợp số liệu benchmark & chốt Release Gate NOVA v1.0 |

---

## 5. Quy tắc Cập nhật Ledger & Đẩy Nhánh (Push Policy)

1. **Tính trung thực kiểm chứng:** Không bao giờ gán `PHYSICAL_VERIFIED` cho hạng mục chưa chạy trên phần cứng thật, và không gán `COMPILE_VERIFIED`/`HOST_TEST_VERIFIED` khi thiếu toolchain (như Flutter SDK ở Phase 6).
2. **Đẩy nhánh sau mỗi pha hoàn thành:** Thực hiện `git push origin main` sau khi hoàn thành và xác minh sạch từng pha (tuyệt đối không dùng `--force`, luôn chạy `validate_phase0.py` và kiểm tra `git ls-files` trước khi commit/push).
3. **Liên kết tài liệu liên quan:**
   - Tổng quan tiến độ toàn dự án: [project-progress.md](./project-progress.md)
   - Kế hoạch chi tiết Phase 4: [phase-4-master-plan.md](./phase-4-master-plan.md)
   - Báo cáo & ma trận kiểm chứng Phase 4: [phase-4-completion-report.md](./phase-4-completion-report.md)
   - Lộ trình phát triển gốc Phase 0–9: [development-roadmap.md](../05-engineering/development-roadmap.md)
