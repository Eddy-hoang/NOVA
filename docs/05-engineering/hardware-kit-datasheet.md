# NOVA AIoT — Verified Hardware Kit Datasheet (ESP32-S3-40P Integrated Carrier + Peripherals)

> **Nguồn tài liệu:** Thông số tổng hợp trực tiếp từ bộ datasheet nhà sản xuất do chủ thiết bị cung cấp (`2026-12-13`), đối chiếu với cấu hình firmware thực tế tại [nova_board_config.h](../../firmware/robot/components/board/include/nova_board_config.h).

---

## 1. Bo mạch mở rộng tích hợp (ESP32-S3-40P Carrier Board)

- **Tên gọi thiết kế:** Mạch mở rộng tích hợp `ESP32-S3-40P GPIO` (`ESP32-S3-CAM` silkscreen ở mặt sau).
- **Kích thước PCB tổng thể:** **`41.1 mm × 77.2 mm`**.
- **Thành phần tích hợp sẵn trên carrier:**
  - Bộ khuếch đại âm thanh I2S **`MAX98357A`** (cắm/hàn sẵn).
  - Micro MEMS I2S **`INMP441`** (hoặc chip tương đương thay thế cùng chuẩn chân I2S 24-bit do INMP441 gốc đã ngừng sản xuất).
  - Đầu cắm **SPI LCD 8 chân** (`GND, VCC, SCL, SDA, RST, DC, CS, BL`).
  - Cụm gắn loa **`3010`** mặt sau + jack **loa ngoài `XH2.54`**.
  - Mạch **sạc/xả pin 5V tích hợp**, công tắc nguồn **3 chân** và jack **pin ngoài `XH2.54`**.

---

## 2. Vi điều khiển & Tài nguyên ESP32-S3

- **Wi-Fi:** IEEE `802.11 b/g/n` (2.4 GHz, băng thông `20 MHz` / `40 MHz`, `1T1R` tối đa `150 Mbps`), hỗ trợ Station, SoftAP, STA+SoftAP, `802.11 mc FTM`, Beacon TSF phần cứng, 4× giao diện Wi-Fi ảo. *(Lưu ý datasheet: khi ESP32-S3 quét ở chế độ STA, kênh SoftAP sẽ đổi theo.)*
- **Bluetooth:** Bluetooth 5 LE + Bluetooth Mesh, công suất phát tới `20 dBm` (dùng chung PA và anten với Wi-Fi), tốc độ `125 Kbps / 500 Kbps / 1 Mbps / 2 Mbps`, hỗ trợ Advertising Extensions, Multiple Advertisement Sets, CSA #2.
- **Ngoại vi & Giao tiếp phần cứng:**
  - `45 × GPIO`, `4 × SPI`, `1 × LCD` song song (8–16 bit RGB/I8080/MOTO6800, hỗ trợ chuyển đổi RGB565/YUV422/YUV420/YUV411), `1 × DVP 8–16 bit camera`, `3 × UART`, `2 × I2C`, `2 × I2S`, `1 × RMT (TX/RX)`, `1 × Pulse Counter`, `8-ch LEDC PWM`, `1 × USB OTG Full-Speed`, `1 × USB Serial/JTAG`, `2 × MCPWM`, `1 × SDIO Host (2 slots)`, `GDMA` (5 RX + 5 TX), `1 × TWAI (CAN 2.0)`.
  - Analog & Timer: `2 × 12-bit SAR ADC` (tới 20 kênh), `1 × Temperature sensor`, `14 × Touch GPIO`, `4 × 54-bit GP Timer`, `1 × 52-bit System Timer`, `3 × Watchdog Timer`.

---

## 3. Màn hình LCD SPI 1.54 inch (`1.54TFT-SPI-ST7789 Ver:1.1`)

| Thông số | Giá trị nhà sản xuất |
| :--- | :--- |
| **Kích thước hiển thị chéo** | `1.54 inch` |
| **Độ phân giải** | **`240 × 240`** (RGB màu) |
| **Chip điều khiển (Driver IC)** | **`ST7789`** |
| **Giao tiếp** | **4-wire SPI** (chân cắm 8-pin: `GND, VCC, SCL, SDA, RST, DC, CS, BL`) |
| **Điện áp cấp** | `2.8V ~ 3.3V` |
| **Kích thước tấm nền (Screen)** | `31.52 × 33.72 × 1.94 mm` |
| **Vùng hiển thị hữu ích (Active Area)** | `27.72 × 27.72 mm` |
| **Kích thước toàn module PCB** | `32.0 × 43.7 × 2.58 mm` |
| **Nhiệt độ hoạt động** | `-20°C ~ 70°C` |

---

## 4. Hệ thống Âm thanh (INMP441 + MAX98357A + Loa 3010/3013)

- **Micro (`INMP441` / chip thay thế tương thích chân I2S):**
  - Micro MEMS đa hướng cổng đáy, giao tiếp số 24-bit I2S.
  - Trên bo carrier, chân **`L/R` được nối tắt với `GND` → xuất dữ liệu ở kênh Trái (Left channel)**. Điều này khớp với kết quả đo thực tế trước đó trên `COM11` (`INMP441 stats: chosen=L`).
- **Mạch khuếch đại (`MAX98357A` Class-D I2S Amp):**
  - Công suất Class-D tới `3.2W` (datasheet mạch mở rộng ghi tham chiếu dòng `MAX98358`/`MAX98357A`, module tím trên bo ghi `MAX98357A I2S Amp`).
  - Chân **`SD` nối tắt với `Vin` (`3V3 / 3.3V`)** → chip luôn ở trạng thái bật (không điều khiển tắt/bật chân SD bằng GPIO).
  - Ngõ ra loa `Audio+` / `Audio-` nối tới loa trực tiếp hoặc qua jack `XH2.54`.
- **Loa (`3010/3013`):** Trở kháng **`8 Ω`**, công suất **`2 W`**, đường kính **`30 mm`**, khoảng cách hai chân cắm **`15 mm`**.

---

## 5. Mô-đun Nguồn & Pin Sạc/Xả 5V Tích hợp

| Thông số | Giá trị nhà sản xuất |
| :--- | :--- |
| **Loại pin tương thích** | Pin Li-ion `3.7V` đơn cell (18650 hoặc LiPo nối song song) |
| **Ngõ vào sạc** | `4.5V – 5.5V`, tối đa `1.2A` (**ổn định `1A`**) |
| **Ngưỡng bảo vệ pin** | Ngắt sạc đầy `4.2V`; bảo vệ xả quá áp thấp **`2.9V`** |
| **Dòng chờ (Standby)** | `~0.8 mA` |
| **Ngõ ra boost 5V (chạy pin)** | Dòng danh định **`~450 mA`**; ở tải `1A` áp sụt xuống **`4.9V – 4.5V`** |
| **Đèn báo trạng thái** | Đang sạc: **đèn xanh lá nháy** · Đầy: **xanh lá sáng liên tục** · Xả có tải: **đèn xanh dương sáng** (không tải tắt) |

> [!WARNING]
> **Ràng buộc dòng khi chạy bằng pin (450 mA boost):** Khi chỉ cấp nguồn từ pin Li-ion (không cắm USB-C 5V), không nên để loa ở `100%` âm lượng đồng thời với Wi-Fi TX công suất cao và camera hoạt động cùng lúc để tránh sụt áp `4.5V` gây reset brownout. Trên firmware hiện tại (`vol=60`, `bright=75`, camera single-shot theo yêu cầu), mức tải phù hợp hơn cho thử nghiệm.

---

## 6. Module Camera (`OV3660-21` FPC 24-Pin)

- **Bản vẽ cơ khí (`TITLE: OV3660-21`):** Đầu cáp FPC **24 chân** (`NC` ở pin 1, 23, 24; dài từ tâm module tới mép pad `21.00 mm`, đầu cảm biến `8.00 × 8.00 mm`, dày tổng `5.30 mm`, lỗ lens `Ø6.20 mm`).
- **Thông số quang học:** Thấu kính `4P + 650nm IR`, tiêu cự `EFL 4.2 ± 5% mm`, khẩu độ `F/2.8 ± 5%`, góc nhìn `D60° / H 49.5°`, méo hình `< 1%`.
- **Nguồn cảm biến:** `AVDD 2.7–3.0V (2.8V)`, `DOVDD 1.8V/2.8V`, `DVDD 1.5V ± 5%`.

> [!NOTE]
> **Trạng thái xác minh Camera (`2026-12-15`):** Trên bản vẽ tiêu đề ghi `OV3660-21`, trong khi ô bảng thông số điện có dòng chữ in nhầm từ bản mẫu khác (`GC2145@1/5"`). Thực tế trên mạch `COM11` đã bật `CONFIG_NOVA_CAMERA_VERIFIED=y` cùng `CONFIG_NOVA_EDGE_VISION_ENABLE=y` (`espressif/esp-who`), chụp ảnh JPEG và gửi phân tích Vision/Face thành công tới `/api/v1/robots/vision-analyze`. Nếu dùng bo mới chưa kiểm chứng chân camera, vẫn nên tắt cờ này trước khi đo kiểm.

---

## 7. Bảng Ánh xạ Chân GPIO Chính thức từ Nhà Sản Xuất

Tất cả các chân dưới đây **khớp 100%** với `#define` trong [nova_board_config.h](../../firmware/robot/components/board/include/nova_board_config.h):

| Phân hệ | Tín hiệu trên module | Chân ESP32-S3 | Ghi chú phần cứng |
| :--- | :--- | :---: | :--- |
| **INMP441 (I2S RX)** | `WS` / `SCK` / `SD` | `GPIO1` / `GPIO2` / `GPIO42` | `VDD -> 3V3`, `GND -> GND`, **`L/R` nối tắt `GND` (kênh Trái)** |
| **MAX98357A (I2S TX)** | `DIN` / `BCLK` / `LRC` | `GPIO39` / `GPIO40` / `GPIO41` | `Vin -> 3V3`, **`SD` nối tắt `Vin` (luôn bật)**, `GND -> GND` |
| **SPI LCD (8-Pin ST7789)** | `SCL` / `SDA` / `RST` / `DC` / `CS` / `BLK` | `GPIO19` / `GPIO20` / `GPIO21` / `GPIO47` / `GPIO45` / `GPIO38` | `VCC -> 3V3`, `GND -> GND`. Đã khóa `USB-CDC/JTAG` & xác nhận `VDD_SPI=3.3V` |

---

## 8. Ghi chú Tích hợp Code & Vỏ 3D (Firmware & Blender)

1. **Firmware (`firmware/robot/`):**
   - `nova_board_config.h`: Đã dùng đúng 100% bảng chân mục 7.
   - `sdkconfig` đang bật trên `COM11`: `CONFIG_NOVA_LCD_ENABLE_ST7789=y` (`240 × 240`, `CONFIG_NOVA_LCD_INVERT_COLOR=n`), `CONFIG_NOVA_PTT_GPIO_VERIFIED=y` (`GPIO0`), `CONFIG_NOVA_CAMERA_VERIFIED=y`, `CONFIG_NOVA_EDGE_VISION_ENABLE=y`.
   - `nova_display.c` & `nova_emotion.c`: Hiển thị 9 biểu cảm động + lớp **Pomodoro Countdown (`MM:SS`)** và **Notification Banner** đồng bộ qua WebSocket (`SHOW_POMODORO`, `NOTIFY`).
   - `nova_audio_io.c`: Tự động chọn kênh mạnh hơn (`L_rms16 > R_rms16` → chọn đúng `L` khi `L/R=GND`), có lọc DC-offset & auto-gain cho chip MEMS thay thế INMP441.
   - Chế độ dùng pin: giữ âm lượng mặc định khoảng `60–75%` khi dùng pin 5V boost `450 mA` để tránh sụt áp.
2. **Thiết kế vỏ 3D (`hardware/3d-models/`):**
   - Khi chuyển từ mô hình ý tưởng (`nova_robot.stl`) sang bản in lắp bo mạch thật, cần khoét/bố trí khoang dựa trên kích thước carrier **`41.1 × 77.2 mm`**, cửa sổ màn hình **`27.72 × 27.72 mm`** (module LCD `32.0 × 43.7 mm`), khoang loa tròn **`Ø30 mm`** và hốc pin `18650`/LiPo nếu sử dụng nguồn pin.

---

## 9. Node IoT Ngoại vi Đã Tích hợp (`ESP32-DevKitC WROOM-32`)

Bên cạnh Robot `ESP32-S3`, hệ thống đã tích hợp một node IoT thực tế điều khiển 2 kênh relay qua cầu nối HTTP ↔ MQTT ([esp_http_bridge.py](../../scripts/esp_http_bridge.py)):

| Thành phần | Thông số / Chân GPIO | Trạng thái |
| :--- | :--- | :--- |
| **Vi điều khiển** | `ESP32-DevKitC WROOM-32` (`MAC: D4:D4:DA:1A:A4:40`) | `PHYSICAL_VERIFIED` |
| **Đèn học (`Den hoc`)** | Relay trên **`GPIO 27`** (mức kích `HIGH`), HTTP `/lamp/on`, `/lamp/off` | `PHYSICAL_VERIFIED` (`ACKNOWLEDGED`) |
| **Quạt bàn (`Quat ban`)** | Relay trên **`GPIO 26`** (mức kích `HIGH`), HTTP `/fan/on`, `/fan/off` | `PHYSICAL_VERIFIED` (`ACKNOWLEDGED`) |
| **Trạng thái & Cầu nối** | HTTP `/status` ↔ `scripts/esp_http_bridge.py` ↔ Mosquitto `127.0.0.1:1883` | `INTEGRATION_VERIFIED` |
