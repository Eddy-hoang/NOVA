# Hardware Test Plan — Kế hoạch Kiểm thử Phần cứng Độc lập (12 Bài Test)

> **Quy tắc An toàn:** Không tự ý flash firmware, xóa Flash hay đổi eFuse trong Phase 1. Các bài test phụ thuộc firmware thử nghiệm (`Test 05` – `Test 12`) giữ trạng thái **`Pending (Phase 4)`** cho tới khi người dùng phê duyệt flash hoặc nạp firmware kiểm tra.

---

## Bảng Tổng hợp Trạng thái 12 Bài Test

| ID | Tên Bài Test | Trạng thái hiện tại | Ghi chú |
| :---: | :--- | :---: | :--- |
| `HT-01` | USB Connection & COM Port Enumeration | **PASS** | `CH343` phát hiện tại `COM11` |
| `HT-02` | Boot Log Inspection (Read-Only) | **PASS** | Phát hiện `xiaozhi 2.5.3` (`ESP-IDF v6.1`), Octal PSRAM 8MB |
| `HT-03` | Chip Identification (`esptool chip-id`) | **PASS** | `ESP32-S3 (QFN56) rev v0.2`, 240MHz, MAC `30:ed:a0:29:4c:5c` |
| `HT-04` | Flash & PSRAM Identification (`esptool flash-id`) | **PASS** | 16MB Quad Flash (`eFuse 3.3V`) + 8MB Octal PSRAM |
| `HT-05` | Wi-Fi Connectivity & RSSI Stability | `Pending (Phase 4)` | Cần firmware test hoặc đọc thông tin Wi-Fi |
| `HT-06` | SPI LCD Display Verification | `Pending (Phase 4)` | Cần xác định Controller & Resolution trước |
| `HT-07` | I2S Microphone Capture (`INMP441`) | `Pending (Phase 4)` | Chờ test firmware đọc mẫu 16kHz PCM |
| `HT-08` | I2S Speaker Playback (`MAX98357A`) | `Pending (Phase 4)` | Chờ test firmware phát sine wave / WAV 16kHz |
| `HT-09` | Camera Capture (`OV3660`) | `Pending (Phase 4)` | Chờ xác nhận pinout OV3660 |
| `HT-10` | Combined Peripheral Operation | `Pending (Phase 4)` | Chờ các bài test đơn lẻ pass |
| `HT-11` | Power Stability & Brownout Test | `Pending` | Cần USB power meter / nguồn 5V 2A |
| `HT-12` | Resource Usage Monitoring (SRAM/PSRAM/CPU) | `Partial` | Mới quan sát boot log `free sram: 132687` ở firmware gốc |

---

## Chi tiết 12 Bài Test Độc lập

### `HT-01` — USB Connection
- **Objective:** Xác nhận máy tính Windows nhận đúng chip cầu nối USB-Serial của bo ESP32-S3.
- **Prerequisites:** Cáp USB-C truyền dữ liệu tốt; driver WCH CH343/CP2102 đã cài trên Windows.
- **Required hardware:** Board ESP32-S3 + Cáp USB-C.
- **Safety checks:** Không cấp nguồn ngoài song song trước khi kiểm tra mạch cách ly nguồn 5V.
- **Procedure:** Cắm cáp USB vào cổng UART của board và chạy `scripts/audit-environment.ps1`.
- **Expected result:** Thiết bị xuất hiện ổn định ở Device Manager dưới dạng `COMx`.
- **Acceptance criteria:** Không chập chờn disconnect/reconnect trong 60 giây.
- **Common errors:** Cáp chỉ có dây nguồn (không có dây data), thiếu driver CH343.
- **Actual result:** Phát hiện `USB-Enhanced-SERIAL CH343 (COM11)` (`wch.cn`, `USB\VID_1A86&PID_55D3\5CE5009073`).
- **Verification status:** **PASS (2026-12-01)**.

### `HT-02` — Boot Log Inspection
- **Objective:** Đọc log khởi động UART0 ở tốc độ 115200 baud mà không ghi đè Flash.
- **Prerequisites:** `HT-01` PASS; `pyserial` trong `.venv-tools`.
- **Required hardware:** Board cắm `COM11`.
- **Safety checks:** Chỉ mở cổng ở chế độ đọc (`read`), không gửi lệnh phá hủy.
- **Procedure:** Mở `COM11` tại `115200 8N1` và đọc luồng log trong 3–4 giây.
- **Expected result:** Thấy thông báo ROM bootloader `ESP-ROM:esp32s3`, khởi tạo PSRAM và ứng dụng hiện tại.
- **Acceptance criteria:** Log chữ rõ ràng, không ký tự rác sai baudrate, không báo `Brownout detector was triggered`.
- **Common errors:** Sai baudrate (không phải 115200), cổng COM đang bị terminal khác chiếm.
- **Actual result:** Log rõ ràng: `octal_psram` 8MB 80MHz, `GPIO 44 and 43` console UART, firmware `xiaozhi v2.5.3` (`ESP-IDF v6.1`), `free sram: 132687`.
- **Verification status:** **PASS (2026-12-01)**.

### `HT-03` — Chip Identification
- **Objective:** Xác minh chính xác dòng chip, revision và địa chỉ MAC bằng `esptool`.
- **Prerequisites:** `esptool` trong `.venv-tools`.
- **Required hardware:** Board cắm `COM11`.
- **Safety checks:** Chỉ dùng lệnh read-only `chip-id`.
- **Procedure:** Chạy `scripts/check-esp32-readonly.ps1 -Port COM11`.
- **Expected result:** Trả về `ESP32-S3`, CPU 240MHz, có Wi-Fi/BLE và PSRAM.
- **Acceptance criteria:** Không lỗi timeout kết nối stub flasher.
- **Common errors:** Nhấn sai cổng COM hoặc chưa nhả nút BOOT khi cần.
- **Actual result:** `ESP32-S3 (QFN56) (revision v0.2)`, `Embedded PSRAM 8MB (AP_3v3)`, Crystal `40MHz`, MAC `30:ed:a0:29:4c:5c`.
- **Verification status:** **PASS (2026-12-01)**.

### `HT-04` — Flash & PSRAM Identification
- **Objective:** Xác nhận dung lượng Flash 16MB, chế độ SPI và điện áp Flash trong eFuse.
- **Prerequisites:** `HT-03` PASS.
- **Required hardware:** Board cắm `COM11`.
- **Safety checks:** Chỉ dùng lệnh read-only `flash-id`.
- **Procedure:** Chạy `esptool --port COM11 flash-id`.
- **Expected result:** Phát hiện Flash 16MB và điện áp eFuse 3.3V.
- **Acceptance criteria:** `Detected flash size: 16MB`.
- **Common errors:** Flash size báo 0 hoặc Unknown nếu lỗi tiếp xúc hoặc eFuse sai.
- **Actual result:** `Manufacturer: 68`, `Device: 4018`, `Detected flash size: 16MB`, `Flash type set in eFuse: quad (4 data lines)`, `Flash voltage set by eFuse: 3.3V`.
- **Verification status:** **PASS (2026-12-01)**.

### `HT-05` — Wi-Fi Connectivity
- **Objective:** Kiểm tra kết nối Wi-Fi 2.4GHz ổn định và RSSI của bo mạch.
- **Prerequisites:** `HT-04` PASS; sao lưu firmware gốc nếu nạp firmware test mới.
- **Required hardware:** Board ESP32-S3 + Router Wi-Fi 2.4GHz.
- **Safety checks:** Kiểm tra dòng đỉnh khi Wi-Fi TX (~350mA).
- **Procedure:** Chạy firmware mẫu `wifi/station` kết nối AP local và ping 100 gói.
- **Expected result:** Nhận IP DHCP thành công, RSSI > -75 dBm.
- **Acceptance criteria:** Packet loss < 1%, không brownout reset.
- **Common errors:** Kết nối nhầm SSID 5GHz (ESP32-S3 chỉ hỗ trợ 2.4GHz).
- **Actual result:** *Chưa thực hiện*.
- **Verification status:** **Pending (Phase 4)**.

### `HT-06` — LCD Display
- **Objective:** Xác định chính xác IC điều khiển (`ST7789`/`ILI9341`/khác), độ phân giải và kiểm chứng chân `SCL=19, SDA=20, RST=21, DC=47, CS=45, BLK=38`.
- **Prerequisites:** Kiểm tra ảnh/schematic kit; tắt USB-OTG trong `sdkconfig`; sao lưu firmware gốc.
- **Required hardware:** Board ESP32-S3 + Màn hình LCD SPI.
- **Safety checks:** Đảm bảo không bật USB CDC/OTG trên GPIO19/20; kiểm tra điện áp đèn nền `BLK`.
- **Procedure:** Chạy driver LVGL/esp_lcd tối thiểu tô 3 màu R-G-B và vẽ lưới tọa độ.
- **Expected result:** Hiển thị đúng màu, không ngược trục X/Y, không nhiễu sọc.
- **Acceptance criteria:** Ảnh hiển thị sắc nét, đúng biên màn hình.
- **Common errors:** Sai `color_space` (RGB vs BGR), sai offset X/Y, quên bật `BLK=GPIO38`.
- **Actual result:** *Chưa thực hiện*.
- **Verification status:** **Pending (Phase 4)**.

### `HT-07` — Microphone Capture (`INMP441`)
- **Objective:** Kiểm chứng thu âm I2S 16kHz 16-bit mono trên `WS=1, SCK=2, SD=42`.
- **Prerequisites:** Đấu nối đúng `VCC=3.3V`, `GND`, `L/R=GND` (kênh trái).
- **Required hardware:** Board ESP32-S3 + INMP441.
- **Safety checks:** Không cấp 5V vào INMP441 (chỉ dùng 3.3V).
- **Procedure:** Chạy firmware đọc I2S DMA trong 3 giây, gửi/dump mẫu PCM sang PC kiểm tra dạng sóng.
- **Expected result:** Sóng âm phản ứng rõ khi nói, không bị kẹt giá trị 0 hoặc `0xFFFF`.
- **Acceptance criteria:** Tín hiệu rõ, không clipping liên tục.
- **Common errors:** Quên nối chân `L/R` xuống GND/VDD khiến dữ liệu nổi (floating); nhầm WS/SCK.
- **Actual result:** *Chưa thực hiện*.
- **Verification status:** **Pending (Phase 4)**.

### `HT-08` — Speaker Playback (`MAX98357A`)
- **Objective:** Kiểm chứng phát âm thanh I2S 16kHz trên `DIN=39, BCLK=40, LRC=41`.
- **Prerequisites:** Xác định trở kháng loa (4Ω/8Ω) và đường nguồn 5V cho MAX98357A.
- **Required hardware:** Board ESP32-S3 + MAX98357A + Loa + Nguồn 5V ổn định.
- **Safety checks:** Giới hạn biên độ phần mềm ~50% lúc thử lần đầu tránh sốc dòng gây sập nguồn USB.
- **Procedure:** Phát âm sin 440Hz và file giọng nói mẫu 16kHz.
- **Expected result:** Âm thanh rõ, không rè vỡ tiếng, không reset chip.
- **Acceptance criteria:** Phát hết đoạn mẫu không brownout.
- **Common errors:** Lấy nguồn 3.3V yếu trên board cấp cho loa gây reset khi âm lượng lớn.
- **Actual result:** *Chưa thực hiện*.
- **Verification status:** **Pending (Phase 4)**.

### `HT-09` — Camera Capture (`OV3660`)
- **Objective:** Xác nhận pinout thực tế của cảm biến `OV3660` và chụp thành công khung hình JPEG.
- **Prerequisites:** Có sơ đồ chân camera của kit; kiểm tra không trùng chân Mic/Loa/LCD.
- **Required hardware:** Board ESP32-S3-CAM + Module OV3660.
- **Safety checks:** Cắm đúng chiều cáp FPC camera trước khi cấp điện.
- **Procedure:** Khởi tạo `esp32-camera` với Octal PSRAM frame buffer, chụp 1 ảnh QVGA/VGA.
- **Expected result:** Init sensor `OV3660` thành công, trả kích thước frame JPEG > 0 bytes.
- **Acceptance criteria:** Ảnh hợp lệ, không sập `PSRAM`.
- **Common errors:** Sai chân `PWDN`/`RESET`/`XCLK` hoặc xung đột GPIO với ngoại vi khác.
- **Actual result:** *Chưa thực hiện*.
- **Verification status:** **Pending (Phase 4 / Phase 8)**.

### `HT-10` — Combined Peripheral Operation
- **Objective:** Kiểm tra hoạt động đồng thời Wi-Fi + LCD + Mic + Loa (tình huống Voice MVP).
- **Prerequisites:** `HT-05`, `HT-06`, `HT-07`, `HT-08` PASS.
- **Required hardware:** Toàn bộ mạch Robot lắp ghép.
- **Safety checks:** Theo dõi nhiệt độ LDO và dòng đỉnh nguồn.
- **Procedure:** Chạy kịch bản giữ màn hình LVGL, thu âm 5s qua I2S, gửi WSS lên PC và phát TTS qua loa.
- **Expected result:** Hoàn thành 10 chu kỳ liên tiếp không treo/reset.
- **Acceptance criteria:** 10/10 chu kỳ thành công.
- **Common errors:** Xung đột kênh DMA hoặc thiếu bộ nhớ heap nội bộ (internal SRAM).
- **Actual result:** *Chưa thực hiện*.
- **Verification status:** **Pending (Phase 4)**.

### `HT-11` — Power Stability
- **Objective:** Đo dòng trung bình và dòng đỉnh (mA) trong các trạng thái Idle, Wi-Fi TX, Loa max.
- **Prerequisites:** Đồng hồ đo dòng USB / nguồn chuẩn 5V 2A.
- **Required hardware:** Bộ kit + USB Power Meter.
- **Safety checks:** Ngắt nguồn ngay nếu sụt áp xuống dưới 4.5V trên rail 5V.
- **Procedure:** Ghi nhận dòng & áp trong 15 phút vận hành kịch bản tổng hợp.
- **Expected result:** Điện áp ổn định, không kích hoạt `Brownout detector`.
- **Acceptance criteria:** 0 lần brownout reset trong 30 phút.
- **Common errors:** Dùng cổng USB laptop công suất thấp (500mA) cho tải loa + Wi-Fi.
- **Actual result:** *Chưa thực hiện*.
- **Verification status:** **Pending (Phase 4)**.

### `HT-12` — Resource Usage Monitoring
- **Objective:** Đo mức chiếm dụng Internal SRAM, Octal PSRAM và %CPU giữa các task FreeRTOS.
- **Prerequisites:** Firmware NOVA chạy ổn định trên board.
- **Required hardware:** Board cắm `COM11`.
- **Safety checks:** Chỉ đọc telemetry qua UART/WSS.
- **Procedure:** Log `heap_caps_get_free_size(MALLOC_CAP_INTERNAL)` và `MALLOC_CAP_SPIRAM` định kỳ mỗi 5s.
- **Expected result:** Internal SRAM trống luôn duy trì ngưỡng an toàn cho Wi-Fi/TLS stack (> 40 KB).
- **Acceptance criteria:** Không có memory leak giảm dần theo thời gian.
- **Common errors:** Cấp phát buffer âm thanh/LVGL lớn vào Internal SRAM thay vì PSRAM.
- **Actual result:** Mới ghi nhận chỉ số tham chiếu từ firmware `xiaozhi` đang cài sẵn (`free sram: 132687`, `minimal sram: 39812`).
- **Verification status:** **Partial (Reference baseline observed; NOVA firmware Pending Phase 4)**.
