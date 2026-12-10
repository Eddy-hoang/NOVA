# Pin Mapping & Conflict Analysis — ESP32-S3-WROOM-1-N16R8-CAM

> **Quy tắc phân loại bằng chứng:** Tài liệu này tách bạch rõ giữa: (1) **Verified (Read-Only Hardware Probe)**, (2) **Reported & Matched Reference (`bread-compact-wifi-s3cam`)**, (3) **ESP32-S3 Datasheet Constraints**, và (4) **Candidate / Unverified Physically (`TBD`)**.

---

## 1. Bằng chứng đã Xác minh Read-Only trên `COM11` (2026-12-01)
- **USB Serial Adapter (Windows PnP):** `USB-Enhanced-SERIAL CH343 (COM11)` (`wch.cn`, nối tới UART0 `GPIO43/44` của ESP32-S3, không phải Native USB-OTG `GPIO19/20`).
- **Chip & Bộ nhớ (`esptool v5.7.0` read-only):**
  - Chip: `ESP32-S3 (QFN56) (revision v0.2)`, `240 MHz`, Crystal `40 MHz`, `MAC: 30:ed:a0:29:4c:5c`.
  - Flash: **`16 MB` Quad SPI** (`Manufacturer: 68`, `Device: 4018`, `4 data lines`).
  - PSRAM: **`8 MB` Embedded Octal PSRAM (`AP_3v3`)**.
- **Bảo mật & eFuse (`espefuse` read-only):**
  - `Secure Boot`: **Disabled**
  - `Flash Encryption`: **Disabled** (`SPI_BOOT_CRYPT_CNT: 0x0`)
  - `DIS_DOWNLOAD_MODE`: **False**, `ENABLE_SECURITY_DOWNLOAD`: **False**
  - **`VDD_SPI_FORCE = True (0b1)`**, **`VDD_SPI_TIEH = VDD_SPI connects to VDD3P3_RTC_IO (0b1)`** -> **`Flash voltage (VDD_SPI) set to 3.3V by efuse.`**
  - *Kết luận an toàn `GPIO45`:* Vì eFuse đã khóa cứng `VDD_SPI = 3.3V`, việc gắn `LCD CS` vào `GPIO45` **không thể** gây đổi áp Flash sang `1.8V` lúc reset!

---

## 2. Sơ đồ Chân Ngoại vi (Khớp mẫu Xiaozhi `bread-compact-wifi-s3cam`)

| Ngoại vi | Tín hiệu | GPIO | Phân tích Xung đột & Biện pháp Bảo vệ Firmware | Trạng thái |
| :--- | :--- | :---: | :--- | :--- |
| **INMP441 (I2S Mic)** | `WS` | `GPIO1` | Tự do, không trùng PSRAM/Flash/UART0 | Reported & Matched — Chờ test thu âm thật |
| | `SCK` | `GPIO2` | Tự do | Reported & Matched — Chờ test thu âm thật |
| | `SD` | `GPIO42` | MTMS JTAG (an toàn vì không dùng JTAG ngoài) | Reported & Matched — Chờ test thu âm thật |
| **MAX98357A (I2S Amp)** | `DIN` | `GPIO39` | MTCK JTAG (an toàn vì không dùng JTAG ngoài) | Reported & Matched — Chờ test phát âm thật |
| | `BCLK` | `GPIO40` | MTDO JTAG (an toàn vì không dùng JTAG ngoài) | Reported & Matched — Chờ test phát âm thật |
| | `LRC` | `GPIO41` | MTDI JTAG (an toàn vì không dùng JTAG ngoài) | Reported & Matched — Chờ test phát âm thật |
| **SPI LCD** | `SCL` (SCLK) | `GPIO19` | Trùng `USB_D-` (Native USB-OTG). **An toàn** vì nạp/log qua CH343 UART0 và `sdkconfig.defaults` tắt USB-CDC/JTAG (`CONFIG_ESP_CONSOLE_SECONDARY_NONE=y`). | Conflict Mitigated — Chờ test LCD thật |
| | `SDA` (MOSI) | `GPIO20` | Trùng `USB_D+` (Native USB-OTG). An toàn khi tắt USB-CDC/JTAG. | Conflict Mitigated — Chờ test LCD thật |
| | `RST` | `GPIO21` | GPIO thông thường | Reported & Matched — Chờ test LCD thật |
| | `DC` | `GPIO47` | GPIO thông thường | Reported & Matched — Chờ test LCD thật |
| | `CS` | `GPIO45` | **Strapping pin `VDD_SPI` ĐÃ XÁC MINH AN TOÀN** nhờ eFuse `VDD_SPI_FORCE=1, TIEH=3.3V`. | **eFuse Verified Safe** — Chờ test LCD thật |
| | `BLK` | `GPIO38` | Điều khiển đèn nền LEDC PWM | Reported & Matched — Chờ test LCD thật |
| **PTT Button** | `BTN` | `GPIO0` | Nút BOOT mặc định (an toàn sau boot), đổi được qua Kconfig `NOVA_PTT_BUTTON_GPIO`. | Candidate — Chờ test nút bấm thật |
| **OV3660 Camera** | `XCLK/PCLK/VSYNC/HREF/SIOC/SIOD/D0..D7` | `15,13,6,7,5,4` + `11,9,8,10,12,18,17,16` | Khớp mẫu `bread-compact-wifi-s3cam`, không trùng Mic/Amp/LCD/PSRAM/Flash. Đang **tắt mặc định** (`NOVA_CAMERA_VERIFIED=n`). | **Candidate / Unverified Physically** |

---

## 3. Các Chân Bắt buộc Dành riêng (Kiểm tra tự động trong `test_firmware_logic.py`)
- **`GPIO26–GPIO32`:** Nội bộ nối 16MB Quad SPI Flash (**cấm dùng**).
- **`GPIO33–GPIO37`:** Dành riêng cho 8MB Octal PSRAM (`N16R8`) theo khuyến cáo datasheet Espressif & ESP-IDF v5.4 (**tuyệt đối cấm dùng toàn dải `GPIO33–GPIO37`**).
- **`GPIO43 (U0TXD), GPIO44 (U0RXD)`:** Nối tới chip CH343 trên `COM11` (**chỉ dùng cho UART0 Console/Flash**).
