# NOVA AIoT — Phase 4 Progress & Pre-Flash Safety Gate Report

> **Ngày báo cáo:** 2026-12-01  
> **Trạng thái Phase 4:** **Partially Complete — Build Verified, Stopped at Firmware Safety Review Gate Prior to First Flash**  
> **Quyết định phần cứng:** **CHƯA FLASH / CHƯA XÓA FLASH / CHƯA THAY ĐỔI EFUSE.** Firmware gốc Xiaozhi `v2.5.3` trên `ESP32-S3` (`COM11`) vẫn nguyên vẹn 100%.

---

## 1. M4.0 Closure (Đóng các điều kiện từ Phase 3.1)
- **Xoay vòng `GEMINI_API_KEY`:** Đã xác minh bằng so sánh SHA-256 cục bộ (`GEMINI_KEY_ROTATED=True`, không in lộ khóa).
- **Tập đánh giá tiếng Việt độc lập (Held-Out 20 ca):**
  - File: [vietnamese_heldout_eval_20.json](../../apps/ai-engine/eval/vietnamese_heldout_eval_20.json) (chạy không tinh chỉnh lại prompt, trên `gemini:gemini-3.5-flash-lite`).
  - Kết quả: **Intent Accuracy `100.0%` (`20/20`)**, **Tool Selection `100.0%`**, **Argument Accuracy `100.0%`**, **Clarification Accuracy `100.0%`**, **Unauthorized Proposals `0`**, **False Success Claims `0`**, `avgLatencyMs = 2891.0 ms`.
- **Hồi quy toàn hệ thống (`scripts/validate-phase3.ps1`):** `Exit 0` (`validate_phase0.py` `0` lỗi, OpenAPI 3.1 `OK`, Simulator `9/9`, Java Testcontainers `5/5 suites`, Python AI Engine `13 passed, 3 skipped`).
- **STT trên giọng người thật (User Mic Benchmark):** Chưa đo (cần file ghi âm giọng người thật từ người dùng để so sánh với `faster-whisper:tiny` vs `small` — giữ trạng thái *Pending*).

---

## 2. Phân loại Trạng thái Kiểm chứng Phase 4

| Hạng mục | Phân loại Kiểm chứng | Kết quả / Ghi chú |
| :--- | :--- | :--- |
| Khám phá chip, Flash, PSRAM, eFuse trên `COM11` | **Physical Hardware Verified (Read-Only)** | `ESP32-S3 rev v0.2`, `16MB Quad Flash`, `8MB Octal PSRAM`, `Secure Boot=Disabled`, `Flash Encryption=Disabled`, `VDD_SPI_FORCE=1 (3.3V)` |
| Biên dịch `firmware/robot/` với ESP-IDF v5.4.4 | **Compile Verified** | `nova_robot.bin = 775,312 bytes` (`0xbd490`), `ota_0 = 4 MB` (`82%` trống), `bootloader.bin = 22,368 bytes` (`32%` trống), `0` lỗi biên dịch |
| Kiểm thử logic & hợp đồng firmware phía host | **Host/Simulator Verified** | `8/8 passed` ([test_firmware_logic.py](../../firmware/robot/tests/test_firmware_logic.py)) |
| Script vận hành an toàn Windows PowerShell | **Host/Simulator Verified** | `firmware-env-check.ps1`, `firmware-build.ps1`, `firmware-monitor.ps1`, `firmware-backup.ps1` (khóa xác nhận), `validate-phase4.ps1` |
| Sao lưu 16MB Flash gốc Xiaozhi `v2.5.3` | **Physical Hardware Verified (Read-Only Dump)** | Đã sao lưu đầy đủ `16,777,216 bytes` (`xiaozhi-backup-20261201-224419.bin`, SHA-256 `38EB5693DFB8B1422984BA616C8D9EE3097C18D313E5DB4129F23386C8011867`, `backup-metadata.json`), không bị Git theo dõi |
| Flash lần đầu & Boot thực tế (`COM11`) | **Physical Hardware Verified (Review Gate 4A PASSED)** | `16MB` QIO (`boya`), `8MB` Octal PSRAM (`SPI SRAM memory test OK`, `8,382,848+ B` free), `UART0 GPIO43/44`, `NVS` OK, `0` boot loop / watchdog |
| Loa MAX98357A, Micro INMP441 & UART Console | **Physical Hardware Verified (Phase 4B Partial)** | `tone 440 600` (`err=ESP_OK`, người dùng xác nhận nghe được âm thanh thật; đã bật `auto_clear = true` + zero-flush I2S TX); `mic` thu sống (`32000` mẫu / 2s, `31996` nonzero; đã hiệu chỉnh `shift=16, gain=1.0`); `vol`/`bright` NVS OK |
| Device Voice API (`POST /api/v1/robots/voice-turn`) | **Backend & OpenAPI Verified** | Bảo vệ bằng `X-Device-Token` SHA-256 lookup, pass Java Testcontainers + OpenAPI 3.1; firmware đã hỗ trợ HTTP PSRAM accumulator & giải mã `audioBase64` |
| Wi-Fi kết nối thật, Pairing `pair`, Physical Voice `talk`, LCD SPI, Camera OV3660 | **Not Verified — Next Steps** | Sẵn sàng test ngay khi cấp Wi-Fi SSID/password + LAN IP qua UART console (`wifi` -> `pair` -> `talk`) |

---

## 3. Cấu trúc Firmware đã Triển khai (`firmware/robot/`)
- **Board & Pin Config:** [nova_board_config.h](../../firmware/robot/components/board/include/nova_board_config.h) — kiểm tra tự động không trùng chân Flash (`GPIO26-32`), Octal PSRAM (`GPIO35-37`), UART0 (`GPIO43-44`).
- **Partition Table (16MB OTA):** [partitions.csv](../../firmware/robot/partitions.csv) — `nvs`, `otadata`, `phy_init`, `ota_0 (4MB)`, `ota_1 (4MB)`, `storage (4MB)`.
- **SDK Defaults:** [sdkconfig.defaults](../../firmware/robot/sdkconfig.defaults) — `esp32s3`, 16MB QIO, 8MB Octal PSRAM 80MHz, **UART0 Console ONLY** (`CONFIG_ESP_CONSOLE_SECONDARY_NONE=y`).
- **Components:** `board`, `state_machine` (10 trạng thái + FreeRTOS mutex), `audio` (INMP441 RX + MAX98357A TX + `nova_wav` cắt header RIFF/WAVE nghiêm ngặt trước khi đẩy I2S), `config` (NVS), `display` (LEDC PWM `GPIO38` + ST7789 tắt mặc định), `network` (Wi-Fi backoff, `/api/v1/robots/provision`, `/api/v1/conversations/{id}/voice-turn` dùng PSRAM).

---

## 4. Điểm dừng Bắt buộc — Firmware Safety Review Gate
Không thực hiện bất kỳ thao tác flash/erase/eFuse nào cho tới khi người dùng duyệt 9 hạng mục của **Firmware Safety Review Gate** và cho phép thực hiện bước:
1. Chạy `.\scripts\firmware-backup.ps1 -Port COM11 -ConfirmBackup` để lưu ảnh 16MB Flash gốc Xiaozhi (`16,777,216 bytes` + SHA-256).
2. Flash `nova_robot.bin` lên `COM11` và tiến hành kiểm tra phần cứng vật lý từng bước (Serial -> Wi-Fi -> Speaker -> Mic -> Provisioning -> Physical Voice E2E).
