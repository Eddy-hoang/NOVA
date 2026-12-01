# Hardware Verification Checklist — ESP32-S3-WROOM-1-N16R8-CAM

> **Tiến độ hiện tại:** **5 / 15 hạng mục đã xác minh Read-Only qua COM11 (`2026-12-01`)**; 10 hạng mục còn lại giữ trạng thái **Pending** cho tới khi có ảnh bo mạch/schematic hoặc chạy thử nghiệm ngoại vi an toàn.

---

## 1. Board Identification & Core Memory
- [x] **Xác định chính xác bo ESP32-S3:** `ESP32-S3 (QFN56) (revision v0.2)`, Dual Core + LP Core 240MHz, Crystal 40MHz, MAC `30:ed:a0:29:4c:5c` *(Verified via `esptool v5.7.0` on `COM11`)*.
- [x] **Xác minh 16 MB Flash & 8 MB PSRAM:**
  - Flash: `Detected flash size: 16MB`, Manufacturer `68`, Device `4018`, `quad (4 data lines)`, `Flash voltage set by eFuse: 3.3V` *(Verified via `esptool`)*.
  - PSRAM: `Found 8MB PSRAM device` (`octal_psram`, AP 64Mbit, Speed `80MHz`) *(Verified via `esptool` & UART boot log)*.
- [x] **Xác định cổng USB và phương thức nạp firmware:** Cổng **CH343 USB-to-UART Bridge (`COM11`)**, `VID_1A86&PID_55D3`, nối vào `GPIO43 (U0TXD)` và `GPIO44 (U0RXD)` *(Verified via Windows PnP + UART boot log)*.

## 2. Boot Log & Backup Strategy
- [x] **Kiểm tra kết nối USB Serial & Boot Log hiện tại:** Board đang chạy sẵn firmware `xiaozhi` v2.5.3 (compile `Oct 31 2026`, built with `ESP-IDF v6.1`), free SRAM sau khởi động ~132 KB *(Verified Read-Only via COM11)*.
- [ ] **Sao lưu firmware Xiaozhi 16MB hiện có trước khi ghi đè:** *Pending (Khuyến nghị chạy `esptool --port COM11 read-flash 0 0x1000000 xiaozhi_backup_16mb.bin` ở Phase 4 trước khi flash NOVA firmware)*.

## 3. Microphone & Speaker (`INMP441` & `MAX98357A`)
- [ ] **Xác minh GPIO INMP441** (`WS=GPIO1`, `SCK=GPIO2`, `SD=GPIO42` là *User-Reported*; chưa test thu âm thực tế).
- [ ] **Xác minh GPIO MAX98357A** (`DIN=GPIO39`, `BCLK=GPIO40`, `LRC=GPIO41` là *User-Reported*; chưa test phát loa thực tế).
- [ ] **Kiểm tra điện áp cấp nguồn** cho Amp MAX98357A (5V vs 3.3V) và Mic INMP441 (3.3V).
- [ ] **Kiểm tra thông số loa** (trở kháng Ω và công suất W thực tế).

## 4. LCD, Camera & GPIO Conflicts
- [ ] **Xác định IC điều khiển LCD** (`ST7789` / `ILI9341` / `GC9A01` — `TBD`).
- [ ] **Xác định độ phân giải LCD** (`240x240` / `240x320` / khác — `TBD`).
- [ ] **Xác minh toàn bộ GPIO Camera OV3660** (`D0..D7, XCLK, PCLK, VSYNC, HREF, SIOD, SIOC` — `TBD`).
- [x] **Kiểm tra xung đột GPIO19, GPIO20, GPIO45 và GPIO35–37:**
  - `GPIO35–37`: Đã xác nhận board dùng **Octal PSRAM 8MB** → **cấm tuyệt đối** dùng 3 chân này.
  - `GPIO19, GPIO20`: Reported gắn cho LCD (`SCL`, `SDA`). Vì board dùng chip **CH343** nạp code nên không làm hỏng cổng nạp UART, nhưng **cấm bật Native USB-OTG** trong firmware.
  - `GPIO45`: Reported gắn cho LCD `CS`. Đã xác nhận từ `esptool` rằng **`Flash voltage set by eFuse: 3.3V`** (giảm nguy cơ đổi nhầm 1.8V), tuy nhiên vẫn cần kiểm tra điện trở pull-up trên chân CS lúc boot ở Phase 4.

## 5. Power & Connectivity
- [ ] **Đánh giá nguồn điện và dòng tiêu thụ thực tế** (USB power meter khi Wi-Fi + LCD + Loa + Camera chạy đồng thời).
- [ ] **Kiểm tra khả năng kết nối Wi-Fi** với firmware thử nghiệm ở Phase 4.
