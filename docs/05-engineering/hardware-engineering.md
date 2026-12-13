# Hardware Engineering & Verification Checklist — ESP32-S3-WROOM-1-N16R8-CAM

> **Nguyên tắc An toàn Phần cứng:** Tài liệu này chỉ ghi nhận các thông số chắc chắn của module **ESP32-S3-WROOM-1-N16R8**. Mọi chân đấu nối đặc thù theo từng biến thể board phát triển (Camera pinout, LCD controller, độ phân giải, nguồn cấp thực tế) **KHÔNG ĐƯỢC SUY ĐOÁN** và được đánh dấu **`TBD — Verification Required`** để kiểm tra thực tế ở Phase 1.

---

## 1. Nhận diện Phần cứng & Thông số Lõi (Board Identification)
- **Module mục tiêu:** `ESP32-S3-WROOM-1-N16R8-CAM` (đã xác minh Read-Only trên `COM11` ngày `2026-12-01`).
- **Vi điều khiển (Verified via `esptool v5.7.0`):** `ESP32-S3 (QFN56) (revision v0.2)`, Dual Core + LP Core, 240 MHz, Crystal `40MHz`, MAC `30:ed:a0:29:4c:5c`.
- **Cổng giao tiếp (Verified via Windows PnP + UART Log):** `USB-Enhanced-SERIAL CH343 (COM11)` (`VID_1A86&PID_55D3`), nối vào `GPIO43 (U0TXD)` và `GPIO44 (U0RXD)`.
- **Bộ nhớ (Verified via `esptool` & UART Boot Log):**
  - Flash: **16 MB** (`Manufacturer: 68`, `Device: 4018`), chế độ `quad (4 data lines)`, **`Flash voltage set by eFuse: 3.3V`**.
  - PSRAM: **8 MB Octal PSRAM** (`AP 64Mbit`, Speed `80MHz`), chiếm các chân nội bộ `GPIO35`, `GPIO36`, `GPIO37` — **TUYỆT ĐỐI KHÔNG dùng 3 chân này cho ngoại vi ngoài**.
- **Firmware hiện có trên bo (Observed Read-Only):** `xiaozhi v2.5.3` (built with `ESP-IDF v6.1`, Oct 31 2026). Cần đánh giá sao lưu 16MB Flash trước khi ghi đè ở Phase 4.

> Xem thêm bộ thông số datasheet chính thức của bo kit thực tế (carrier board `41.1 × 77.2 mm`, LCD `1.54TFT-SPI-ST7789 Ver:1.1`, `INMP441`, `MAX98357A`, loa `3010` 8Ω 2W, mạch nguồn pin 5V, camera `OV3660-21`) tại [hardware-kit-datasheet.md](./hardware-kit-datasheet.md), cũng như [esp32-s3-n16r8-cam-pinmap.md](../../hardware/pin-mapping/esp32-s3-n16r8-cam-pinmap.md), [hardware-verification-checklist.md](hardware-verification-checklist.md) và [hardware-test-plan.md](hardware-test-plan.md).

---

## 2. Phân tích Xung đột Chân GPIO (GPIO Conflict Analysis)

> [!CAUTION]
> Các chân dưới đây có rủi ro xung đột cao trên hệ thống ESP32-S3-WROOM-1-N16R8-CAM. Bắt buộc kiểm tra schematic/board silkscreen ở Phase 1 trước khi gán driver!

| GPIO | Chức năng mặc định / Ràng buộc phần cứng ESP32-S3 | Rủi ro xung đột trong NOVA | Trạng thái |
| :--- | :--- | :--- | :--- |
| **GPIO19, GPIO20** | **USB OTG Full-Speed D- (GPIO19) & D+ (GPIO20)** | Nếu board dùng cổng USB-OTG trực tiếp cho Serial/JTAG flash & debug mà bạn gán GPIO19/20 cho I2S/LCD/Nút bấm → **mất kết nối USB nạp code / debug ngay lập tức**. | **Critical — Cấm dùng làm IO thường nếu đang dùng USB-OTG** |
| **GPIO45** | **Strapping Pin (`VDD_SPI` Voltage Select)** | Lúc reset/boot, nếu bị kéo lên mức CAO (3.3V) bởi mạch ngoài (pull-up trên I2C/LCD/nút bấm), `VDD_SPI` có thể chuyển nhầm sang 1.8V thay vì 3.3V → **lỗi không đọc được Flash/PSRAM hoặc không boot**. | **Critical — Kiểm tra kỹ mức logic lúc boot; tránh gắn tải kéo lên** |
| **GPIO0, GPIO3, GPIO46** | **Strapping Pins** (Boot mode / JTAG / ROM log) | Không gắn thiết bị kéo giữ mức logic cố định làm sai chế độ boot (`GPIO0=0` vào chế độ Download). | High — Chỉ dùng nút Boot (GPIO0) cho PTT sau khi đã boot xong nếu cần |
| **GPIO35, GPIO36, GPIO37** | **Octal PSRAM (`R8`) SPI Bus** | Dùng cho ngoại vi ngoài sẽ làm crash ngay khi cấp phát PSRAM (Camera/Audio buffer/LVGL). | **Cấm sử dụng cho ngoại vi** |
| **Camera D0..D7, XCLK, PCLK, VSYNC, HREF, SIOD, SIOC** | Dành cho sensor camera (ví dụ OV2640/OV3660 — `TBD` theo board thực tế) | Nhiều board `-CAM` đấu sẵn các chân này lên header hoặc dùng chung I2C. Phải đo thông mạch/đọc schematic của đúng board đang cầm trên tay. | `TBD — Verification Required` |

---

## 3. Bảng Ánh xạ Chân Dự kiến (GPIO Mapping — Cần Xác minh Phase 1)

| Ngoại vi | Giao tiếp | Chân dự kiến | Trạng thái xác minh |
| :--- | :--- | :--- | :--- |
| **Camera Module** | DVP 8-bit + I2C SCCB | `TBD` (đối chiếu schematic đúng mã board mua) | `Verification Required` |
| **Màn hình LCD** | SPI + DC/RST/CS/BL | Controller (`ST7789` / `ILI9341` / `GC9A01` — `TBD`), Resolution (`TBD`), Pins (`TBD`) | `Verification Required` |
| **Micro (INMP441 hoặc tương đương)** | I2S RX (`SCK`, `WS`, `SD`) | Chọn trên nhóm GPIO tự do sau khi trừ Camera + PSRAM + USB19/20 + Strapping | `TBD — Proposed I2S Bus 0` |
| **Loa + Amp (MAX98357A hoặc tương đương)** | I2S TX (`BCLK`, `LRC`, `DIN`) | Chọn GPIO tự do hoặc dùng chung clock I2S tùy topology | `TBD — Proposed I2S Bus 1` |
| **Nút Push-to-Talk (PTT) & LED Status** | GPIO Input (Pull-up) / Output | Tránh GPIO35-37, GPIO19-20, GPIO45 | `TBD` |

---

## 4. Ngân sách Nguồn (Power Budget Analysis — Draft)

> Các con số dòng đỉnh dưới đây mang tính tham chiếu lý thuyết ban đầu; phải đo thực tế bằng USB power meter / đồng hồ dòng ở Phase 1.

| Thành phần | Điện áp | Dòng điển hình / Đỉnh (Ước tính) | Trạng thái |
| :--- | :---: | :--- | :--- |
| ESP32-S3 (Wi-Fi TX Active) | 3.3V | ~240–350 mA peak | Tham chiếu datasheet |
| Camera Sensor Active | 3.3V / 2.8V / 1.2V (LDO trên board) | ~100–160 mA (`TBD`) | `Verification Required` |
| LCD + Backlight | 3.3V | ~60–150 mA (`TBD`) | `Verification Required` |
| Audio Amp MAX98357A (Loa 4Ω 3W) | 5V (khuyến nghị lấy từ đường 5V, không lấy qua LDO 3.3V yếu) | ~400–700 mA peak (`TBD`) | `Verification Required` |
| **Tổng dự phòng nguồn cấp 5V** | **5.0V DC** | **Khuyến nghị adapter tối thiểu 5V / 2A** + tụ lọc 470µF gần rail loa | `Proposed` |

---

## 5. Hardware Verification Checklist (Cổng Phase 1 — Bắt buộc trước Phase 4)
- [ ] Chụp ảnh mặt trước/sau board, ghi chính xác tên/mã in trên PCB.
- [ ] Cắm USB kiểm tra `esptool.py chip_id` và `esptool.py flash_id` (xác nhận 16MB Flash + 8MB Octal PSRAM).
- [ ] Xác định cổng nạp là **USB-UART Bridge (CH340/CP2102)** hay **Native USB-OTG (GPIO19/20)**.
- [ ] Kiểm tra toàn bộ pinout camera thực tế bằng schematic nhà bán hoặc test example `esp32-camera` tối thiểu.
- [ ] Kiểm tra driver LCD, độ phân giải thực tế và hướng xoay màn hình.
- [ ] Kiểm tra chân GPIO45 lúc boot có bị kéo lên bởi mạch ngoài không.
- [ ] Test ghi âm I2S micro + phát âm thanh I2S loa không bị brownout reset.

---

## 6. Sơ đồ Đấu nối Khối (Wiring Architecture) & Chiến lược Flash Firmware

```mermaid
flowchart LR
    PSU["Nguồn 5V 2A USB-C"] -->|"5V"| AMP["Audio Amp I2S (Loa)"]
    PSU -->|"5V → LDO 3.3V"| ESP["ESP32-S3-WROOM-1-N16R8-CAM"]
    MIC["Micro I2S (INMP441)"] -->|"I2S RX (TBD Pins)"| ESP
    ESP -->|"I2S TX (TBD Pins)"| AMP
    ESP <-->|"SPI (TBD Pins)"| LCD["Màn hình LCD (TBD Controller)"]
    ESP <-->|"DVP/SCCB (TBD Pins)"| CAM["Camera Sensor (TBD)"]
    BTN["Nút PTT + LED Trạng thái"] <-->|"Safe GPIO (TBD)"| ESP
```

- **Chiến lược Flash Firmware:** Dùng `idf.py build flash monitor` (ESP-IDF v5.x); kích hoạt bảng phân vùng (Partition Table) hỗ trợ OTA (`factory` / `ota_0` / `ota_1`) trên 16MB Flash ở Phase 4; bật PSRAM Octal mode trong `menuconfig`.
- **Bill of Materials (BOM) tối thiểu Phase 1–4:** Kit ESP32-S3-WROOM-1-N16R8-CAM, Micro I2S INMP441, Amp MAX98357A + Loa 4Ω 3W, màn hình SPI LCD (nếu kit chưa tích hợp), nút nhấn PTT, dây Dupont/Breadboard, cáp USB-C truyền dữ liệu tốt, đồng hồ đo dòng USB.
- **Xử lý sự cố thường gặp (Troubleshooting):**
  - *Boot loop / Brownout:* Cấp nguồn qua cổng khác hoặc nguồn 5V 2A riêng cho đường loa.
  - *Không nhận cổng COM trên Windows:* Kiểm tra cáp data vs cáp sạc; phân biệt cổng `USB` (GPIO19/20) với cổng `UART` (nếu board có 2 cổng USB-C).
  - *PSRAM init failed:* Kiểm tra lại cấu hình Octal PSRAM vs Quad PSRAM trong `menuconfig` và đảm bảo không đấu tải vào GPIO35–37 / GPIO45.
