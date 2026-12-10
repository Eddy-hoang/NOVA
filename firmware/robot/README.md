# NOVA AIoT — ESP32-S3 Robot Firmware (Phase 4)

> **Trạng thái hiện tại:** **Compile Verified (`nova_robot.bin` = 775,312 bytes, 82% free in `ota_0`) — CHƯA FLASH LÊN THIẾT BỊ THẬT (Dừng tại Firmware Safety Review Gate).**

## 1. Tổng quan Kiến trúc (ESP-IDF v5.4.4, `esp32s3`)
Firmware `nova_robot` được tổ chức theo cấu trúc component chuẩn của ESP-IDF v5.4.4, tuân thủ ranh giới Option B:
- **Không lưu Gemini/OpenAI API key** trong firmware; toàn bộ suy luận AI do Java Backend (`apps/backend`) điều phối qua Python AI Engine (`apps/ai-engine`).
- **Không chứa Wi-Fi SSID/Password hoặc device token cứng** trong mã nguồn; lưu trong phân vùng NVS (`nova_config`).
- **Tắt USB-CDC/USB-JTAG** (`CONFIG_ESP_CONSOLE_UART_DEFAULT=y`, `CONFIG_ESP_CONSOLE_SECONDARY_NONE=y`) để tránh xung đột với `GPIO19/20` (LCD SPI), sử dụng hoàn toàn chip cầu nối **CH343 UART0 (`GPIO43/44`)**.

```text
firmware/robot/
├── CMakeLists.txt
├── partitions.csv                  # 16MB OTA-ready (nvs, otadata, ota_0 4MB, ota_1 4MB, storage 4MB)
├── sdkconfig.defaults              # esp32s3, 16MB QIO, 8MB Octal PSRAM, UART0-only console
├── main/
│   ├── Kconfig.projbuild           # Feature flags (ST7789 & OV3660 disabled by default)
│   └── app_main.c                  # Entry point, PTT loop, diagnostics
├── components/
│   ├── board/                      # Centralized GPIO pin map (nova_board_config.h)
│   ├── state_machine/              # 10-state thread-safe FreeRTOS FSM
│   ├── audio/                      # INMP441 RX + MAX98357A TX + strict RIFF/WAVE header parser/stripper
│   ├── config/                     # NVS configuration store
│   ├── display/                    # LEDC PWM backlight (GPIO38) + guarded ST7789 stub
│   └── network/                    # Wi-Fi STA backoff, /api/v1/robots/provision, /voice-turn (PSRAM)
└── tests/
    └── test_firmware_logic.py      # Host-side contract & unit tests (8/8 pytest)
```

## 2. Lệnh Kiểm tra, Build & Monitor (Không ghi Flash)

```powershell
# 1. Kiểm tra toolchain ESP-IDF v5.4.4 và cổng COM (read-only)
.\scripts\firmware-env-check.ps1

# 2. Biên dịch firmware cho esp32s3 (không flash)
.\scripts\firmware-build.ps1

# 3. Chạy kiểm thử logic & hợp đồng phía host (pytest)
.\tools\.venv-sim\Scripts\pytest.exe -v .\firmware\robot\tests

# 4. Đọc serial log (chỉ đọc, không flash)
.\scripts\firmware-monitor.ps1 -Port COM11

# 5. Sao lưu toàn bộ 16MB Flash firmware gốc Xiaozhi (yêu cầu xác nhận thủ công)
.\scripts\firmware-backup.ps1 -Port COM11 -ConfirmBackup
```

## 3. Lưu ý Mạng LAN & Windows Firewall
- ESP32-S3 **không thể** truy cập `localhost` hoặc `127.0.0.1` của máy host.
- Khi kiểm thử thật sau khi được duyệt flash, cấu hình `NOVA_DEFAULT_BACKEND_URL` trỏ tới địa chỉ IP LAN của máy chạy Java Backend (ví dụ `http://192.168.1.x:8080/api/v1`) và đảm bảo Windows Firewall cho phép kết nối TCP đến cổng `8080` trong mạng Private LAN.
