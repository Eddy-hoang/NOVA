# NOVA AIoT — Phase 4 Progress & Verification Matrix Report

> **Ngày báo cáo:** 2026-12-11  
> **Trạng thái Phase 4:** **Partially Complete / In Progress (Awaiting Flash Authorization & Physical Acceptance)**  
> **Checkpoint mới nhất ngày 2026-12-11.** Phase 9 đang triển khai. Đã flash COM11, boot và chạy loopback. Sau khi lưu địa chỉ backend LAN mới và reset, UART xác nhận wifi=1 và ws=1. Backend 13/13, Web 30/30 (tuần tự). NOVA v1.0 chưa đạt release gate. [phase-9-progress-report.md](./phase-9-progress-report.md)

---

> Các bảng bên dưới ghi lại thời điểm trước lần flash. Kết quả sau flash nằm trong báo cáo Phase 9.

## 1. M4.0 Closure & Read-Only Diagnostics (Đã kiểm chứng)
- **Xoay vòng `GEMINI_API_KEY`:** Đã xác minh bằng so sánh SHA-256 cục bộ (`GEMINI_KEY_ROTATED=True`, không in lộ khóa).
- **Tập đánh giá tiếng Việt độc lập (Held-Out 20 ca):** [vietnamese_heldout_eval_20.json](../../apps/ai-engine/eval/vietnamese_heldout_eval_20.json) trên `gemini:gemini-3.5-flash-lite` đạt **Intent Accuracy `100.0%` (`20/20`)**, **Tool Selection `100.0%`**, **Argument Accuracy `100.0%`**, **Clarification Accuracy `100.0%`**, **Unauthorized Proposals `0`**, **False Success Claims `0`**, `avgLatencyMs = 2891.0 ms`.
- **Backup Xiaozhi 16MB & Phân tích Binary Read-Only:** File backup `xiaozhi-backup-20261201-224419.bin` đủ `16,777,216 bytes`, SHA-256 `38EB5693DFB8B1422984BA616C8D9EE3097C18D313E5DB4129F23386C8011867`. Quét ASCII read-only xác nhận target `bread-compact-wifi-s3cam` (`CompactWifiBoardS3Cam::InitializeLcdDisplay`, `SPI3_HOST`), `ST7789` (13 hits; `ST7735`/`ILI9341`/`GC9A01`: 0 hits), `OV3660`/`OV2640`/`OV5640` (2 hits mỗi loại), `iot_button_new_gpio_device`.
- **Kiểm tra Read-Only `COM11` (trên bản build cũ `eed9e93-dirty`, không flash/erase):** `diag` báo `state=CONNECTING wifi=0 provisioned=1 hardwareUid=nova-esp32s3-30eda0294c5c backend=http://192.168.1.102:8080/api/v1 vol=60 bright=75`; `mic 2000` thu `32000` mẫu (`31998` nonzero, `out_rms=0.1645`, `clipped=0`).

---

## 2. Kết quả Kiểm chứng Tự động Mới nhất (`validate-phase4.ps1`)

Chạy `powershell -ExecutionPolicy Bypass -File scripts/validate-phase4.ps1` vào 2026-12-11 (Exit Code **`0`**, thời gian `1m14s`):

| Bước kiểm tra | Công cụ / Phạm vi | Kết quả quan sát thực tế |
| :--- | :--- | :--- |
| **Phase 0 Validator** | [validate_phase0.py](../../scripts/validate_phase0.py) | `59` required paths, `15` ADRs, `152` internal markdown links, `23` Mermaid blocks — **`0` errors** |
| **OpenAPI 3.1.0 & Compose** | `openapi-spec-validator`, `docker compose` | `public-api.v1.yaml: OK`, `internal-ai-api.v1.yaml: OK`, `docker-compose.yml` valid, `acl.conf` sạch |
| **Simulators (Robot + IoT)** | `tools\.venv-sim\Scripts\pytest.exe` | **`9 passed in 0.30s`** |
| **Java Backend Testcontainers** | `mvnw.cmd test` (JDK 21 + `pgvector:pg16` + Flyway V1–V3) | **`Tests run: 8, Failures: 0, Errors: 0, Skipped: 0`** (`AuthIntegrationTest`: 1, `ConversationAndAiToolIntegrationTest`: 3, `IotCommandIntegrationTest`: 1, `RobotAndSecurityIntegrationTest`: 2 gồm `robotWebSocketAuthHeartbeatAndCommandAckFlow`, `TenantMigrationTest`: 1) |
| **Python AI Engine** | `apps\ai-engine\.venv\Scripts\pytest.exe` | **`13 passed, 3 skipped`** (`test_real_providers.py` skip khi chạy offline không gọi API trả phí) |
| **ESP-IDF v5.4.4 Env & Build** | `firmware-env-check.ps1`, `firmware-build.ps1` (`ninja -j 1`) | `bootloader.bin = 0x5760` (`32%` free), `nova_robot.bin = 0xf1230` (`987,696 bytes`, `76%` free in `ota_0`), `COM11` CH343 detected |
| **Firmware Host + Compiled C Tests** | [test_firmware_logic.py](../../firmware/robot/tests/test_firmware_logic.py) + [c_unit_runner.c](../../firmware/robot/tests/c_unit_runner.c) | **`15 passed in 2.70s`** (gồm `test_compiled_c_unit_suite_passes`: `8` C unit tests, `3,882` assertions passed, `0` failed, gồm test parity 40-line multi-band `240x240` cho cả 9 biểu cảm) |
| **Git Secret Hygiene** | `git ls-files .env apps/ai-engine/.models backups firmware/robot/build` | **EMPTY** (`0` tệp bí mật/nhạy cảm bị theo dõi; `git push` không được gọi) |

Ngoài ra:
- Kiểm tra biên dịch chặt (`xtensa-esp32s3-elf-gcc` `-Wall -Wextra -Werror`) đã pass với `0` cảnh báo/lỗi trên từng module mới: `nova_ws_client.c`, `nova_emotion.c`, `nova_display.c` (`-DCONFIG_NOVA_LCD_ENABLE_ST7789=1`), `nova_camera.c` (`-DCONFIG_NOVA_CAMERA_VERIFIED=1`), và `nova_input.c` (`-DCONFIG_NOVA_PTT_GPIO_VERIFIED=1`).
- Build liên kết ESP-IDF v5.4.4 với cả 3 cờ phần cứng bật tạm trong thư mục `%TEMP%` (`CONFIG_NOVA_LCD_ENABLE_ST7789=y`, `CONFIG_NOVA_CAMERA_VERIFIED=y`, `CONFIG_NOVA_PTT_GPIO_VERIFIED=y`) đã pass `[1073/1073]` (`nova_robot.bin = 1,058,288 bytes` / `0x1025f0`, `75%` free `ota_0`, đã dọn sạch `%TEMP%`, giữ `sdkconfig` gốc nguyên vẹn).
- Kiểm thử E2E liên dịch vụ trực tiếp ở chế độ Mock (`AI_PROVIDER_MODE=mock`, `:8000` + `:8080` + Postgres + Mosquitto + Robot/IoT simulators) đã pass **`21/21` bước** ([e2e_phase2.py](../../tests/e2e_phase2.py)) và **`27/27` bước** ([e2e_phase3.py](../../tests/e2e_phase3.py), gồm offline resilience step 27).

---

## 3. Ma trận Phân loại Trạng thái Kiểm chứng Phase 4 (Nghiêm ngặt)

> **Quy tắc trạng thái:** Chỉ đánh dấu `Physical Hardware Verified` cho các hạng mục đã thực sự chạy kiểm chứng trên phần cứng thật. Toàn bộ tính năng mới trong bản build `0xf1230` (`987,696 bytes`) giữ ở mức `Implemented` / `Compile Verified` / `Host Test Verified` / `Not Verified` cho tới khi được cấp phép Flash và nghiệm thu vật lý.

| Hạng mục / Workstream | Trạng thái cao nhất đạt được | Chi tiết bằng chứng & Ràng buộc hiện tại |
| :--- | :--- | :--- |
| Khám phá chip, Flash, PSRAM, eFuse trên `COM11` | **Physical Hardware Verified** *(Read-Only)* | `ESP32-S3 rev v0.2`, `16MB Quad Flash`, `8MB Octal PSRAM`, `Secure Boot=Disabled`, `Flash Encryption=Disabled`, `VDD_SPI_FORCE=1 (3.3V)` |
| Sao lưu 16MB Flash gốc Xiaozhi `v2.5.3` | **Physical Hardware Verified** *(Read-Only Dump)* | `16,777,216 bytes` (`xiaozhi-backup-20261201-224419.bin`, SHA-256 khớp), không nằm trong Git |
| Boot Phase 4A, Loa MAX98357A & Micro INMP441 | **Physical Hardware Verified** *(Bản build 2026-12-01 `eed9e93-dirty`)* | Boot `SPI SRAM memory test OK`, `tone` nghe thật, `mic 2000` thu `32000` mẫu (`31998` nonzero) |
| WebSocket Client Firmware (`protocol/nova_ws_client.c`) | **Implemented**, **Compile Verified**, **Host Test Verified** | RFC 6455, `X-Device-Token`, `HEARTBEAT` 15s, backoff `1s->16s`, `SET_VOLUME`/`SET_BRIGHTNESS` ACK; strict GCC `0` warnings; pass host test; **Not Verified** trên `COM11` |
| Backend WebSocket Auth, Heartbeat & Command ACK | **Implemented**, **Host Test Verified** *(Testcontainers)* | `robotWebSocketAuthHeartbeatAndCommandAckFlow` trong [RobotAndSecurityIntegrationTest.java](../../apps/backend/src/test/java/com/nova/robot/RobotAndSecurityIntegrationTest.java) pass (`2/2` suite) |
| Engine 9 Biểu cảm & RGB565 Renderer (`emotion/`) | **Implemented**, **Compile Verified**, **Host Test Verified** | 9 biểu cảm tách rời 10-state FSM + badge `mic_active`/`cam_active` + hook `#ifdef CONFIG_NOVA_LVGL_ENABLE`; strict GCC `0` warnings; pass host test |
| Driver ST7789 Guarded (`display/nova_display.c`) | **Implemented**, **Compile Verified**, **Host Test Verified** | `SPI3_HOST`, `240x240` default, **tắt mặc định** (`CONFIG_NOVA_LCD_ENABLE_ST7789=n`); `SET_BRIGHTNESS` trả `FAILED` ACK khi chưa sẵn sàng; **Not Verified** hiển thị LCD vật lý |
| Driver Camera OV3660 Guarded (`camera/nova_camera.c`) | **Implemented**, **Compile Verified**, **Host Test Verified** | Single-shot DVP PSRAM DMA (`esp_driver_cam` + `esp_driver_i2c`), **tắt mặc định** (`CONFIG_NOVA_CAMERA_VERIFIED=n`), trả `ESP_ERR_NOT_SUPPORTED` khi chưa bật; **Not Verified** chụp JPEG vật lý |
| Debounced PTT Input & `GPIO0` Guard (`input/nova_input.c`) | **Implemented**, **Compile Verified**, **Host Test Verified** | Debounce 30ms + long-press 2000ms + `ptt [press\|release\|long]`, **tắt physical GPIO ISR mặc định** (`CONFIG_NOVA_PTT_GPIO_VERIFIED=n`); **Not Verified** nút bấm vật lý |
| Tích hợp `app_main.c` + `Kconfig.projbuild` + Build ESP-IDF v5.4.4 | **Implemented**, **Compile Verified**, **Host Test Verified** | Build `nova_robot.bin = 987,696 bytes` (`0xf1230`, `76%` free `ota_0`), guarded link `[1073/1073]` pass, `15/15` tests (`3,882` C assertions) trong [test_firmware_logic.py](../../firmware/robot/tests/test_firmware_logic.py) |
| Flash bản build mới (`0xf1230`), Wi-Fi STA runtime & `pair` | **Not Verified** *(Awaiting Flash Authorization)* | Chờ người dùng cấp phép flash lên `COM11` và cung cấp thông số Wi-Fi LAN |
| Physical Voice (`talk` / `loopback` nghe thật) & STT giọng thật | **Not Verified** *(Blocked on Flash & Wi-Fi)* | Cần flash bản mới + kết nối Wi-Fi/Backend + xác nhận nghe âm thanh thật từ người dùng |
| Physical WebSocket Runtime, ST7789 Visual, OV3660 JPEG & Physical AIoT E2E | **Not Verified** *(Blocked on Flash & Hardware Flag Verification)* | Chỉ bật `CONFIG_NOVA_*` và nghiệm thu sau khi flash và kiểm tra từng ngoại vi trên `COM11` |
| Soak Test 2h/8–24h & Final Phase 4 Acceptance Demo | **Not Verified** | Chưa thực hiện |

---

## 4. Checkpoint lịch sử trước lần flash — Cổng Cấp phép Flash & Nghiệm thu Vật lý
1. Các thay đổi mã nguồn Wave 1–4 hiện đang ở trạng thái **chưa commit** trên nhánh `main` (chỉ có commit checkpoint `4b0c0f3` từ trước Wave 2; **không chạy `git push`**).
2. Không thực hiện flash/erase `COM11` khi chưa có xác nhận rõ ràng của người dùng.
3. Sau khi được cấp phép flash `scripts/firmware-flash.ps1` (hoặc `idf.py -p COM11 flash`) và kết nối Wi-Fi + `pair`:
   - Kiểm tra nghiệm thu vật lý theo thứ tự: Boot/Diag -> Wi-Fi + `pair` -> WebSocket `HEARTBEAT` & `SET_VOLUME` ACK -> Physical Voice (`loopback` / `talk`) -> Xác minh từng cờ `CONFIG_NOVA_LCD_ENABLE_ST7789`, `CONFIG_NOVA_PTT_GPIO_VERIFIED`, `CONFIG_NOVA_CAMERA_VERIFIED` -> Physical AIoT E2E -> Soak test & benchmark.
