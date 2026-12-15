# Hardware Verification Checklist — ESP32-S3-WROOM-1-N16R8-CAM & ESP32-WROOM-32 IoT Node

> **Cập nhật lần cuối:** `2026-12-15`  
> **Tiến độ hiện tại:** **14 / 15 hạng mục đã xác minh thực tế** trên phần cứng `COM11` (`ESP32-S3-40P Carrier`) và node IoT `ESP32-WROOM-32`; còn **1 hạng mục** đo dòng tổng bằng USB power meter giữ trạng thái `Pending (TBD)` để bảo toàn kỷ luật không tự suy đoán thông số đo.

---

## 1. Board Identification & Core Memory (`ESP32-S3`, `COM11`)
- [x] **Xác định chính xác bo ESP32-S3:** `ESP32-S3 (QFN56) (revision v0.2)`, Dual Core + LP Core `240 MHz`, Crystal `40 MHz`, MAC `30:ed:a0:29:4c:5c` *(Verified via `esptool` on `COM11`)*.
- [x] **Xác minh 16 MB Flash & 8 MB PSRAM:**
  - Flash: `Detected flash size: 16MB`, Manufacturer `68`, Device `4018`, `quad (4 data lines)`, `Flash voltage set by eFuse: 3.3V` (`VDD_SPI_FORCE=1`).
  - PSRAM: `Found 8MB PSRAM device` (`octal_psram`, AP 64Mbit, Speed `80 MHz`).
- [x] **Xác định cổng USB và phương thức nạp firmware:** Cổng **CH343 USB-to-UART Bridge (`COM11`)**, `VID_1A86&PID_55D3`, nối vào `GPIO43 (U0TXD)` và `GPIO44 (U0RXD)`.

## 2. Boot Log & Backup Strategy
- [x] **Kiểm tra kết nối USB Serial & Boot Log ban đầu:** Đã đọc boot log firmware gốc `xiaozhi` v2.5.3 trước khi flash.
- [x] **Sao lưu firmware Xiaozhi 16MB trước khi ghi đè:** Đã backup đầy đủ ngoài Git (`backups/esp32-xiaozhi/xiaozhi-backup-20261201-224419.bin`, `16,777,216 bytes`, SHA-256 `38EB5693DFB8B1422984BA616C8D9EE3097C18D313E5DB4129F23386C8011867`).

## 3. Microphone & Speaker (`INMP441` & `MAX98357A`)
- [x] **Xác minh GPIO & thu âm INMP441:** `WS=GPIO1`, `SCK=GPIO2`, `SD=GPIO42`, `L/R=GND` (kênh trái) — đã thu mẫu thực tế (`32,000` samples, `clipped=0`) và đàm thoại giọng nói tiếng Việt qua nút BOOT (`PTT`).
- [x] **Xác minh GPIO & phát loa MAX98357A:** `DIN=GPIO39`, `BCLK=GPIO40`, `LRC=GPIO41`, `SD` nối `3V3` — đã phát âm thanh `tone`, `loopback` và giọng nói TTS từ AI Engine.
- [x] **Xác minh điện áp cấp nguồn:** Cả `MAX98357A` (`Vin -> 3V3`) và `INMP441` (`VDD -> 3V3`) trên bo carrier tích hợp theo [hardware-kit-datasheet.md](./hardware-kit-datasheet.md).
- [x] **Xác minh thông số loa:** Loa `3010/3013`, trở kháng **`8 Ω`**, công suất **`2 W`**, đường kính `30 mm`.

## 4. LCD, Camera, PTT & GPIO Conflicts
- [x] **Xác định IC điều khiển & hiển thị LCD:** **`ST7789`** trên `SPI3_HOST` (`CONFIG_NOVA_LCD_ENABLE_ST7789=y`, `CONFIG_NOVA_LCD_INVERT_COLOR=n` cho nền đen sâu & mắt cyan sáng).
- [x] **Xác định độ phân giải LCD:** **`240 × 240`** (tấm nền `1.54TFT-SPI-ST7789 Ver:1.1`).
- [x] **Xác minh Camera OV3660 & nút BOOT PTT:** `CONFIG_NOVA_CAMERA_VERIFIED=y`, `CONFIG_NOVA_EDGE_VISION_ENABLE=y`, `CONFIG_NOVA_PTT_GPIO_VERIFIED=y` (`GPIO0`); đã chụp ảnh thực tế (`see describe`, `face_scan` với `espressif/esp-who`) và bấm BOOT nói chuyện thành công.
- [x] **Kiểm tra xung đột GPIO19, GPIO20, GPIO45 và GPIO33–37:**
  - `GPIO33–37`: Dành riêng cho **Octal PSRAM 8MB** — cấm sử dụng.
  - `GPIO19, GPIO20`: Gắn cho LCD (`SCL`, `SDA`), đã tắt Native USB-CDC/JTAG (`CONFIG_ESP_CONSOLE_SECONDARY_NONE=y`).
  - `GPIO45`: Gắn cho LCD `CS`, an toàn nhờ eFuse `VDD_SPI_FORCE=1 (3.3V)`.

## 5. Power, Connectivity & External IoT Node
- [ ] **Đo dòng tiêu thụ tổng thực tế bằng USB power meter** khi chạy đồng thời Wi-Fi + LCD + Loa + Camera (`TBD` — cần giữ âm lượng ở mức vừa khi chạy pin boost `450 mA` theo datasheet).
- [x] **Kiểm tra kết nối Wi-Fi, WebSocket & IoT vật lý:**
  - Robot `ESP32-S3` (`COM11`): `wifi=1 provisioned=1 ws=1` kết nối ổn định tới Java Backend và hiển thị `ONLINE` trên Web Studio.
  - Node IoT `ESP32-WROOM-32` (`D4:D4:DA:1A:A4:40`): điều khiển thực tế **Đèn học (`GPIO 27`)** và **Quạt bàn (`GPIO 26`)** qua [esp_http_bridge.py](../../scripts/esp_http_bridge.py) ↔ Mosquitto (`ONLINE`, `ACKNOWLEDGED`).
