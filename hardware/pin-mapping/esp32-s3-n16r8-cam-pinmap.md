# Pin Mapping & Conflict Analysis — ESP32-S3-WROOM-1-N16R8-CAM

> **Quy tắc phân loại bằng chứng:** Tài liệu này tách bạch rõ giữa: (1) **Bằng chứng đo đạc phần cứng/phần mềm**, (2) **Thông số người dùng báo cáo từ bộ kit**, (3) **Datasheet chính thức ESP32-S3**, và (4) **Giả định / Chưa xác minh (`TBD`)**.

---

## 1. Bằng chứng đã xác minh trên COM11
- **USB Serial Adapter (Detected via Windows PnP):** `USB-Enhanced-SERIAL CH343 (COM11)` (`wch.cn`, `USB\VID_1A86&PID_55D3\5CE5009073`).
  - *Ý nghĩa kỹ thuật:* Board đang giao tiếp với máy tính qua chip cầu nối USB-to-UART **CH343** (nối vào UART0 của ESP32-S3), không phải cổng Native USB-OTG (`GPIO19/20`).
- **Thông số chip & Flash (`esptool` read-only):** Sẽ được cập nhật chính xác từ đầu ra của `scripts/check-esp32-readonly.ps1`.

---

## 2. Sơ đồ chân do Người dùng cung cấp (User-Reported — Chờ xác minh thực tế)

| Ngoại vi | Tín hiệu | GPIO (Reported) | Ghi chú Datasheet / Cảnh báo Xung đột | Trạng thái |
| :--- | :--- | :---: | :--- | :--- |
| **INMP441 (I2S Mic)** | `WS` | `GPIO1` | Chân RTC/ADC tự do, không xung đột PSRAM/Strapping | Reported — Chờ test thu âm |
| | `SCK` | `GPIO2` | Chân RTC/ADC tự do | Reported — Chờ test thu âm |
| | `SD` | `GPIO42` | Chân MTMS JTAG (an toàn nếu không dùng JTAG ngoài) | Reported — Chờ test thu âm |
| **MAX98357A (I2S Amp)** | `DIN` | `GPIO39` | Chân MTCK JTAG (an toàn nếu không dùng JTAG ngoài) | Reported — Chờ test phát âm |
| | `BCLK` | `GPIO40` | Chân MTDO JTAG (an toàn nếu không dùng JTAG ngoài) | Reported — Chờ test phát âm |
| | `LRC` | `GPIO41` | Chân MTDI JTAG (an toàn nếu không dùng JTAG ngoài) | Reported — Chờ test phát âm |
| **SPI LCD** | `SCL` (SCLK) | `GPIO19` | **CẢNH BÁO:** Là `USB_D-` (Native USB OTG) trên ESP32-S3! Vì board nạp qua CH343 nên không kẹt cổng nạp, nhưng **mất chức năng USB-OTG** nếu bật USB OTG trong firmware. | Reported — **Conflict Analyzed** |
| | `SDA` (MOSI) | `GPIO20` | **CẢNH BÁO:** Là `USB_D+` (Native USB OTG). Tương tự GPIO19, tuyệt đối không bật `CONFIG_ESP_CONSOLE_USB_CDC` / TinyUSB cùng lúc với LCD! | Reported — **Conflict Analyzed** |
| | `RST` | `GPIO21` | GPIO thông thường | Reported — Chờ test LCD |
| | `DC` | `GPIO47` | GPIO thông thường (chỉ output/input) | Reported — Chờ test LCD |
| | `CS` | `GPIO45` | **CRITICAL STRAPPING PIN (`VDD_SPI`)!** Nếu mạch LCD có điện trở kéo lên (pull-up) trên chân CS giữ GPIO45 ở mức `1` lúc reset, ESP32-S3 có thể chọn sai áp Flash `1.8V` thay vì `3.3V` và **không boot được** (trừ khi eFuse cố định `VDD_SPI`). | Reported — **CRITICAL CHECK REQUIRED** |
| | `BLK` | `GPIO38` | GPIO thông thường (điều khiển đèn nền PWM) | Reported — Chờ test LCD |
| **OV3660 Camera** | `D0..D7, XCLK, PCLK, VSYNC, HREF, SIOD, SIOC` | `TBD` | Chưa có sơ đồ chân camera cụ thể của board này; kiểm tra để chắc chắn không đụng GPIO 1, 2, 19–21, 35–42, 45, 47. | **TBD — Verification Required** |

---

## 3. Các chân Bắt buộc Dành riêng theo Datasheet ESP32-S3-WROOM-1-N16R8
- **`GPIO26–GPIO32`:** Nội bộ nối SPI Flash (cấm dùng).
- **`GPIO33–GPIO37` (đặc biệt `GPIO35, GPIO36, GPIO37` trên bản Octal PSRAM `R8`):** Dành riêng cho 8 MB Octal PSRAM — **TUYỆT ĐỐI CẤM** gán cho ngoại vi ngoài.
- **`GPIO0, GPIO3, GPIO45, GPIO46`:** Các chân Strapping khi Reset/Boot.
- **`GPIO43 (U0TXD), GPIO44 (U0RXD)`:** Nối tới chip CH343 trên COM11 cho Serial log và nạp firmware.
